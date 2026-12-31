package com.hr.messenger;

import com.hr.messenger.client.ClientSession;
import com.hr.messenger.client.ClientSession.AuditRecord;
import com.hr.messenger.client.ClientSession.UserInfo;
import com.hr.messenger.common.Role;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Danh sách người dùng có trạng thái (HR-25) và nhật ký quản trị (HR-26), chạy qua server/client thật. */
class AuditLogTest extends EndToEndSupport {

    private static final String BOSS_PASS = "sep-mat-khau-1";
    private static final String DEMO_PASS = "quan-ly-mat-khau-1";

    private ClientSession signIn(String user, String pass) throws Exception {
        ClientSession s = newSession("keys-" + user);
        s.login(user, pass.toCharArray());
        return s;
    }

    /** Các dòng nhật ký dạng "ai: việc - đối tượng", mới nhất trước. */
    private static List<String> nhatKy(ClientSession s) throws Exception {
        return s.auditLog().stream().map(a -> a.actor() + ": " + a.action() + " - " + a.target()).toList();
    }

    private static UserInfo tim(ClientSession s, String ten) throws Exception {
        return s.listUsers().stream().filter(u -> u.username().equals(ten)).findFirst().orElseThrow();
    }

    /** Chờ báo hiệu cho tới khi danh sách đạt trạng thái mong đợi (một thao tác có thể báo nhiều lần). */
    private static void choTrangThai(Semaphore bao, ClientSession s, String ten, boolean online, boolean khoa)
            throws Exception {
        while (true) {
            assertTrue(bao.tryAcquire(5, TimeUnit.SECONDS), "phải được báo khi " + ten + " đổi trạng thái");
            UserInfo u = tim(s, ten);
            if (u.online() == online && u.locked() == khoa) {
                return;
            }
        }
    }

    @Test
    void khoaVaDoiVaiTroDuocGhiMoiNhatTruoc() throws Exception {
        long truoc = System.currentTimeMillis();
        ClientSession admin = signIn("admin", ADMIN_PASS);
        signUp("Lan", "lan-mat-khau");
        assertTrue(admin.auditLog().isEmpty());

        admin.setUserLocked("lan", true); // gõ khác hoa/thường: nhật ký vẫn ghi tên chuẩn
        admin.setUserLocked("Lan", true); // không đổi gì thì không ghi
        admin.setUserLocked("Lan", false);
        admin.setUserRole("Lan", Role.HR_ADMIN);
        admin.setUserRole("Lan", Role.HR_ADMIN);

        assertEquals(List.of("admin: Đổi vai trò HR_STAFF → HR_ADMIN - Lan",
                "admin: Mở khóa tài khoản - Lan",
                "admin: Khóa tài khoản - Lan"), nhatKy(admin));
        for (AuditRecord a : admin.auditLog()) {
            assertTrue(a.timestamp() >= truoc && a.timestamp() <= System.currentTimeMillis());
        }
    }

    @Test
    void thaoTacBiTuChoiKhongGhiVaNhanVienQuanLiKhongXemDuoc() throws Exception {
        auth.seedBossAndManagers("sep", BOSS_PASS, DEMO_PASS);
        ClientSession admin = signIn("admin", ADMIN_PASS);
        ClientSession nam = signUp("nam", "nam-mat-khau");
        ClientSession quanLi = signIn("quanly1", DEMO_PASS);

        assertThrows(IOException.class, () -> admin.setUserRole("sep", Role.HR_STAFF));
        assertThrows(IOException.class, () -> admin.setUserLocked("admin", true));
        assertThrows(IOException.class, () -> admin.setUserRole("nam", Role.HR_BOSS));
        assertThrows(IOException.class, () -> nam.setUserLocked("quanly1", true));
        assertTrue(admin.auditLog().isEmpty());

        assertThrows(IOException.class, nam::auditLog);
        assertThrows(IOException.class, quanLi::auditLog);
    }

    @Test
    void thaoTacPhongBanDoiQuyenCungDuocGhi() throws Exception {
        auth.seedBossAndManagers("sep", BOSS_PASS, DEMO_PASS);
        ClientSession sep = signIn("sep", BOSS_PASS);
        signUp("an_nv", "an-mat-khau");
        signUp("binh_nv", "binh-mat-khau");

        long id = sep.createDepartment("Tuyển dụng", "an_nv");
        sep.addDepartmentMember(id, "binh_nv");
        sep.setDepartmentHead(id, "binh_nv");
        sep.removeDepartmentMember(id, "an_nv");

        assertEquals(List.of("sep: Xóa khỏi phòng Tuyển dụng - an_nv",
                "sep: Thôi trưởng phòng Tuyển dụng, về nhân viên - an_nv",
                "sep: Chỉ định trưởng phòng Tuyển dụng - binh_nv",
                "sep: Thêm vào phòng Tuyển dụng - binh_nv",
                "sep: Tạo phòng Tuyển dụng, chỉ định trưởng phòng - an_nv"), nhatKy(sep));
    }

    @Test
    void danhSachBaoKhiOnlineOfflineVaBiKhoa() throws Exception {
        ClientSession admin = signIn("admin", ADMIN_PASS);
        ClientSession an = signUp("an_nv", "an-mat-khau");
        Semaphore bao = new Semaphore(0);
        an.onUsersChanged(bao::release);

        ClientSession binh = signUp("binh_nv", "binh-mat-khau");
        choTrangThai(bao, an, "binh_nv", true, false);
        binh.logout();
        choTrangThai(bao, an, "binh_nv", false, false);
        admin.setUserLocked("binh_nv", true); // đang offline vẫn phải báo cho người khác
        choTrangThai(bao, an, "binh_nv", false, true);
        admin.setUserLocked("binh_nv", false);
        choTrangThai(bao, an, "binh_nv", false, false);
    }
}
