package com.hr.messenger;

import com.hr.messenger.client.ChatClient;
import com.hr.messenger.client.ClientSession;
import com.hr.messenger.common.Packet;
import com.hr.messenger.common.PacketType;
import com.hr.messenger.common.Role;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Phòng ban, tài khoản sếp và quyền quản lí (HR-24), chạy qua server/client thật như {@link EndToEndTest}. */
class DepartmentTest extends EndToEndSupport {

    private static final String BOSS_PASS = "sep-mat-khau-1";
    private static final String DEMO_PASS = "quan-ly-mat-khau-1";

    private ClientSession signIn(String user, String pass) throws Exception {
        ClientSession s = newSession("keys-" + user);
        s.login(user, pass.toCharArray());
        return s;
    }

    private static BlockingQueue<ClientSession.DepartmentMessage> deptInbox(ClientSession s) {
        BlockingQueue<ClientSession.DepartmentMessage> q = new LinkedBlockingQueue<>();
        s.onDepartmentMessage(q::add);
        return q;
    }

    private static void assertNhan(BlockingQueue<ClientSession.DepartmentMessage> q, String from, String text)
            throws Exception {
        ClientSession.DepartmentMessage m = q.poll(5, TimeUnit.SECONDS);
        assertNotNull(m, "phải nhận được tin: " + text);
        assertEquals(from, m.from());
        assertEquals(text, m.text());
    }

    private static List<String> tenThanhVien(ClientSession s, long dept) throws Exception {
        return s.departmentMembers(dept).stream().map(ClientSession.DepartmentMember::username).sorted().toList();
    }

    @Test
    void phongCuaSepGomSepVaMoiQuanLi() throws Exception {
        auth.seedBossAndManagers("sep", BOSS_PASS, DEMO_PASS);
        ClientSession sep = signIn("sep", BOSS_PASS);
        assertEquals(Role.HR_BOSS, sep.getRole());
        ClientSession.DepartmentInfo phong = sep.listDepartments().get(0);
        assertTrue(phong.bossRoom() && phong.member() && !phong.manageable());
        assertEquals(List.of("quanly1", "quanly2", "sep"), tenThanhVien(sep, phong.id()));

        ClientSession ql1 = signIn("quanly1", DEMO_PASS);
        BlockingQueue<ClientSession.DepartmentMessage> hop1 = deptInbox(ql1);
        // quanly2 chưa đăng nhập lần nào nên chưa có khóa: người gửi phải được báo.
        assertEquals(List.of("quanly2"), sep.sendDepartmentMessage(phong.id(), "tin 1").unreachable());
        assertNhan(hop1, "sep", "tin 1");

        ClientSession ql2 = signIn("quanly2", DEMO_PASS);
        BlockingQueue<ClientSession.DepartmentMessage> hop2 = deptInbox(ql2);
        BlockingQueue<ClientSession.DepartmentMessage> hopSep = deptInbox(sep);
        assertTrue(ql1.sendDepartmentMessage(phong.id(), "quản lí trả lời").unreachable().isEmpty());
        assertNhan(hop2, "quanly1", "quản lí trả lời");
        assertNhan(hopSep, "quanly1", "quản lí trả lời");
        assertEquals(1, ql2.getDepartmentHistory(phong.id()).size(), "không có tin gửi trước khi có khóa");
        assertEquals(2, sep.getDepartmentHistory(phong.id()).size());

        // Offline rồi online lại: nhận bù.
        ql2.logout();
        ql2.close();
        sep.sendDepartmentMessage(phong.id(), "tin khi vắng");
        assertNhan(deptInbox(signIn("quanly2", DEMO_PASS)), "sep", "tin khi vắng");

        // Nhân viên không thấy phòng này; admin thấy để quản lí. Cả hai không đọc, không nhắn được.
        ClientSession nhanVien = signUp("nhanvien", "nhanvien-pass");
        assertTrue(nhanVien.listDepartments().isEmpty());
        assertThrows(IOException.class, () -> nhanVien.departmentMembers(phong.id()));
        ClientSession admin = signIn("admin", ADMIN_PASS);
        assertEquals(3, admin.departmentMembers(phong.id()).size());
        for (ClientSession ngoai : List.of(nhanVien, admin)) {
            assertThrows(IOException.class, () -> ngoai.getDepartmentHistory(phong.id()));
            assertThrows(IOException.class, () -> ngoai.sendDepartmentMessage(phong.id(), "x"));
        }
    }

    @Test
    void truongPhongNhanMotCauCaPhongThayVaSepKhongCoTrongPhong() throws Exception {
        auth.seedBossAndManagers("sep", BOSS_PASS, null);
        ClientSession sep = signIn("sep", BOSS_PASS);
        ClientSession truong = signUp("truong", "truong-pass");
        ClientSession an = signUp("an.nv", "an-pass-1");
        ClientSession binh = signUp("binh", "binh-pass-1");
        ClientSession ngoai = signUp("ngoai", "ngoai-pass");

        CountDownLatch doi = new CountDownLatch(1);
        truong.onDepartmentsChanged(doi::countDown);
        long keToan = sep.createDepartment("Kế toán", "TRUONG"); // không phân biệt hoa/thường như SQL Server
        assertTrue(doi.await(5, TimeUnit.SECONDS), "người đang online phải được báo phòng ban vừa đổi");
        assertEquals(Role.HR_MANAGER, users.findByUsername("truong").getRole());
        assertEquals(2, truong.listDepartments().size(), "phòng mình + phòng của sếp");

        truong.addDepartmentMember(keToan, "an.nv");
        sep.addDepartmentMember(keToan, "binh");
        assertEquals(List.of("an.nv", "binh", "truong"), tenThanhVien(truong, keToan));

        BlockingQueue<ClientSession.DepartmentMessage> hopAn = deptInbox(an);
        BlockingQueue<ClientSession.DepartmentMessage> hopBinh = deptInbox(binh);
        BlockingQueue<ClientSession.DepartmentMessage> hopTruong = deptInbox(truong);
        BlockingQueue<ClientSession.DepartmentMessage> hopSep = deptInbox(sep);
        truong.sendDepartmentMessage(keToan, "8h sáng mai họp");
        assertNhan(hopAn, "truong", "8h sáng mai họp");
        assertNhan(hopBinh, "truong", "8h sáng mai họp");
        an.sendDepartmentMessage(keToan, "vâng");
        assertNhan(hopBinh, "an.nv", "vâng");
        assertNhan(hopTruong, "an.nv", "vâng");

        // Sếp quản lí được nhưng không nằm trong phòng: không nhận, không đọc, không nhắn.
        assertTrue(hopSep.isEmpty());
        assertThrows(IOException.class, () -> sep.getDepartmentHistory(keToan));
        assertThrows(IOException.class, () -> sep.sendDepartmentMessage(keToan, "x"));
        assertThrows(IOException.class, () -> ngoai.getDepartmentHistory(keToan));

        // Người mới không đọc được tin cũ; người bị xóa không đọc được gì nữa.
        truong.addDepartmentMember(keToan, "ngoai");
        assertTrue(ngoai.getDepartmentHistory(keToan).isEmpty());
        truong.removeDepartmentMember(keToan, "binh");
        truong.sendDepartmentMessage(keToan, "sau khi binh rời");
        assertNhan(hopAn, "truong", "sau khi binh rời");
        assertThrows(IOException.class, () -> binh.getDepartmentHistory(keToan));
        assertTrue(hopBinh.isEmpty());

        // Mỗi người một phòng; tên phòng không trùng; tạo bao nhiêu phòng cũng được.
        assertThrows(IOException.class, () -> sep.createDepartment("Kho", "truong"));
        assertThrows(IOException.class, () -> sep.createDepartment("kế toán", "binh"));
        long kho = sep.createDepartment("Kho", "binh");
        assertThrows(IOException.class, () -> truong.addDepartmentMember(kho, "ngoai"), "không phải phòng mình");
        assertThrows(IOException.class, () -> sep.addDepartmentMember(kho, "an.nv"), "an.nv đã ở Kế toán");
        for (int i = 0; i < 10; i++) {
            signUp("tp" + i + "x", "truongphong").close();
            sep.createDepartment("Phòng " + i, "tp" + i + "x");
        }
        assertEquals(13, sep.listDepartments().size());

        // Đổi trưởng phòng: người cũ thành nhân viên, mất quyền thêm người.
        assertThrows(IOException.class, () -> sep.removeDepartmentMember(keToan, "truong"));
        sep.setDepartmentHead(keToan, "an.nv");
        assertEquals(Role.HR_STAFF, users.findByUsername("truong").getRole());
        assertThrows(IOException.class, () -> truong.removeDepartmentMember(keToan, "ngoai"));
        an.removeDepartmentMember(keToan, "ngoai");
    }

    @Test
    void adminToanQuyenNhungKhongNhanTin() throws Exception {
        auth.seedBossAndManagers("sep", BOSS_PASS, DEMO_PASS);
        ClientSession admin = signIn("admin", ADMIN_PASS);
        ClientSession sep = signIn("sep", BOSS_PASS);
        ClientSession an = signUp("an.nv", "an-pass-1");
        signUp("binh", "binh-pass-1");

        // Quản lí phòng ban và vai trò quản lí như sếp.
        long kho = admin.createDepartment("Kho", "an.nv");
        assertEquals(Role.HR_MANAGER, users.findByUsername("an.nv").getRole());
        admin.addDepartmentMember(kho, "binh");
        admin.setDepartmentHead(kho, "binh");
        admin.removeDepartmentMember(kho, "an.nv");
        admin.setUserRole("an.nv", Role.HR_MANAGER);
        admin.setUserRole("an.nv", Role.HR_STAFF);
        assertEquals(2, admin.listDepartments().size());
        assertTrue(admin.listDepartments().stream().noneMatch(ClientSession.DepartmentInfo::member));

        // Không gửi, không nhận tin.
        assertThrows(IOException.class, () -> admin.sendMessage("an.nv", "x"));
        assertThrows(IOException.class, () -> admin.sendDepartmentMessage(kho, "x"));
        assertThrows(IOException.class, () -> an.sendMessage("admin", "x"));
        assertTrue(an.getHistory("admin").isEmpty());

        // Khóa được cả sếp, nhưng không ai đổi được vai trò sếp.
        assertThrows(IOException.class, () -> admin.setUserRole("sep", Role.HR_STAFF));
        assertThrows(IOException.class, () -> admin.setUserRole("binh", Role.HR_BOSS));
        CountDownLatch biKick = new CountDownLatch(1);
        sep.onDisconnected(biKick::countDown);
        admin.setUserLocked("sep", true);
        assertTrue(biKick.await(5, TimeUnit.SECONDS));
        admin.setUserLocked("sep", false);
        assertTrue(signIn("sep", BOSS_PASS).isLoggedIn());
    }

    @Test
    void quyenCuaSep() throws Exception {
        auth.seedBossAndManagers("sep", BOSS_PASS, DEMO_PASS);
        ClientSession sep = signIn("sep", BOSS_PASS);
        ClientSession nv = signUp("nhanvien", "nhanvien-pass");

        assertThrows(IOException.class, () -> nv.createDepartment("Lậu", "nhanvien"));
        assertThrows(IOException.class, () -> sep.setUserRole("nhanvien", Role.HR_BOSS));

        sep.setUserRole("nhanvien", Role.HR_MANAGER);
        assertEquals(1, nv.listDepartments().size(), "thành quản lí là vào phòng của sếp ngay");
        sep.setUserRole("nhanvien", Role.HR_STAFF);
        assertTrue(nv.listDepartments().isEmpty());

        sep.createDepartment("Kho", "nhanvien");
        assertThrows(IOException.class, () -> sep.setUserRole("nhanvien", Role.HR_STAFF), "đang là trưởng phòng");
        sep.setUserLocked("admin", true);
        assertTrue(users.findByUsername("admin").isLocked());
    }

    @Test
    void serverTuChoiTinPhongBanThieuKhoaCuaThanhVien() throws Exception {
        auth.seedBossAndManagers("sep", BOSS_PASS, DEMO_PASS);
        ClientSession sep = signIn("sep", BOSS_PASS);
        long phong = sep.listDepartments().get(0).id();
        signIn("quanly1", DEMO_PASS);

        ChatClient tho = new ChatClient("127.0.0.1", port);
        tho.connect();
        clients.add(tho);
        Packet login = new Packet(PacketType.LOGIN);
        login.from = "quanly1";
        login.body = DEMO_PASS;
        assertEquals(PacketType.OK, tho.sendAndWait(login).type);
        Packet p = new Packet(PacketType.SEND_DEPT_MESSAGE);
        p.extra.put("dept", String.valueOf(phong));
        p.extra.put("sig", "x");
        p.body = "x";
        Packet khoa = new Packet();
        khoa.to = "quanly1";
        khoa.body = "k";
        p.items.add(khoa); // cố tình bỏ sót sếp
        Packet r = tho.sendAndWait(p);
        assertEquals(PacketType.ERROR, r.type);
        assertTrue(r.extra.containsKey("staleMembers"));
        assertTrue(sep.getDepartmentHistory(phong).isEmpty());
    }
}
