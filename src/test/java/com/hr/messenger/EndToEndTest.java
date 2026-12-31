package com.hr.messenger;

import com.hr.messenger.client.ChatClient;
import com.hr.messenger.client.ClientSession;
import com.hr.messenger.client.ClientSession.ChatMessage;
import com.hr.messenger.common.Packet;
import com.hr.messenger.common.PacketType;
import com.hr.messenger.common.Role;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Luồng chat 1-1, khóa, phân quyền: xem {@link EndToEndSupport} về server/client dùng trong test. */
class EndToEndTest extends EndToEndSupport {

    // ------------------------------------------------------------------ luồng chat thường

    @Test
    void chatTrucTiepOfflineBuVaLichSu() throws Exception {
        ClientSession alice = signUp("alice", "alice-pass-1");
        ClientSession bob = signUp("bob", "bob-pass-1");
        BlockingQueue<ChatMessage> bobInbox = inbox(bob);

        alice.sendMessage("bob", "xin chao bob");
        ChatMessage live = bobInbox.poll(5, TimeUnit.SECONDS);
        assertNotNull(live, "bob online phải nhận tin ngay");
        assertEquals("xin chao bob", live.text());

        // bob thoát, alice nhắn khi bob offline
        bob.logout();
        bob.close();
        alice.sendMessage("bob", "tin khi offline 1");
        alice.sendMessage("bob", "tin khi offline 2");

        // bob đăng nhập lại (máy cũ, khóa cũ), giao diện đăng ký listener SAU khi login như ChatFrame thật
        ClientSession bob2 = newSession("keys-bob");
        bob2.login("bob", "bob-pass-1".toCharArray());
        Thread.sleep(300);
        BlockingQueue<ChatMessage> q = inbox(bob2);
        assertEquals("tin khi offline 1", q.poll(5, TimeUnit.SECONDS).text());
        assertEquals("tin khi offline 2", q.poll(5, TimeUnit.SECONDS).text());

        List<ChatMessage> hist = bob2.getHistory("alice");
        assertEquals(3, hist.size());
        List<ChatMessage> histAlice = alice.getHistory("bob");
        assertEquals("xin chao bob", histAlice.get(0).text());
        assertEquals(3, histAlice.size());
        // tin backlog chỉ được gửi bù đúng 1 lần
        assertEquals(null, q.poll(500, TimeUnit.MILLISECONDS));
    }

    @Test
    void dangNhapKhacHoaThuongVanDocDuocTinCuaMinh() throws Exception {
        signUp("carol", "carol-pass-1");
        ClientSession dave = signUp("dave", "dave-pass-1");
        // đăng nhập lại carol bằng "CAROL" (SQL Server không phân biệt hoa/thường nên server chấp nhận)
        ClientSession carol = newSession("keys-carol");
        carol.login("CAROL", "carol-pass-1".toCharArray());
        carol.sendMessage("dave", "tin cua carol");
        dave.sendMessage("carol", "tra loi cua dave");

        List<ChatMessage> hist = carol.getHistory("dave");
        assertEquals(2, hist.size());
        assertEquals("tin cua carol", hist.get(0).text(), "tin của chính mình phải giải mã được");
        assertEquals("tra loi cua dave", hist.get(1).text());
    }

    @Test
    void tinQuaDaiBaoLoiRoRang() throws Exception {
        ClientSession a = signUp("erin", "erin-pass-1");
        signUp("frank", "frank-pass-1");
        IOException e = assertThrows(IOException.class, () -> a.sendMessage("frank", "x".repeat(20_000)));
        assertTrue(e.getMessage().contains("quá dài"), e.getMessage());
        // và tin dài vừa đủ vẫn gửi được, kể cả tiếng Việt nhiều byte
        a.sendMessage("frank", "ế".repeat(4_500));
    }

    @Test
    void lichSuKhongHongVayMotTinXau() throws Exception {
        ClientSession a = signUp("gina", "gina-pass-1");
        ClientSession h = signUp("hank", "hank-pass-1");
        a.sendMessage("hank", "tin tot");

        // ivy (tài khoản thật) gửi một tin "rác" thẳng qua socket (đăng nhập 1 nơi/tài khoản nên đóng phiên Swing của ivy trước)
        ClientSession ivySession = signUp("ivy", "ivy-pass-1");
        ivySession.logout();
        ivySession.close();
        Packet bad = new Packet(PacketType.SEND_MESSAGE);
        bad.to = "hank";
        bad.body = "AAAA";
        bad.keyForSender = "AAAA";
        bad.keyForRecipient = "AAAA";
        bad.extra.put("sig", "AAAA");
        ChatClient raw = new ChatClient("127.0.0.1", port);
        raw.connect();
        clients.add(raw);
        Packet login = new Packet(PacketType.LOGIN);
        login.from = "ivy";
        login.body = "ivy-pass-1";
        assertEquals(PacketType.OK, raw.sendAndWait(login).type);
        assertEquals(PacketType.OK, raw.sendAndWait(bad).type);
        a.sendMessage("hank", "tin tot 2");

        List<ChatMessage> hist = h.getHistory("ivy");
        assertEquals(1, hist.size());
        assertEquals("[Không giải mã được tin này]", hist.get(0).text());
        // và lịch sử với người khác vẫn đủ
        List<ChatMessage> histG = h.getHistory("gina");
        assertEquals(2, histG.size());
        assertEquals("tin tot", histG.get(0).text());
    }

    // ------------------------------------------------------------------ quản trị

    @Test
    void adminDangNhapLanDauVaQuanTri() throws Exception {
        ClientSession admin = newSession("keys-admin");
        admin.login("admin", ADMIN_PASS.toCharArray());
        assertEquals(Role.HR_ADMIN, admin.getRole());
        ClientSession bob = signUp("bob2", "bob2-pass-1");

        // admin không nhắn tin: không gửi được và không ai gửi tới được
        assertThrows(IOException.class, () -> bob.sendMessage("admin", "chao admin"));
        assertThrows(IOException.class, () -> admin.sendMessage("bob2", "chao bob"));

        assertEquals(2, admin.listUsers().size());
        admin.setUserRole("bob2", Role.HR_ADMIN);
        admin.setUserRole("bob2", Role.HR_STAFF);
    }

    @Test
    void nhanTinChoAdminChuaTungDangNhapBaoLoiChoNguoiGui() throws Exception {
        ClientSession bob = signUp("ivan", "ivan-pass-1");
        IOException e = assertThrows(IOException.class, () -> bob.sendMessage("admin", "co ai khong"));
        assertNotNull(e.getMessage());
        // server vẫn sống sau đó
        bob.listUsers();
    }

    @Test
    void adminKhongTuKhoaHayTuDoiVaiTro() throws Exception {
        ClientSession admin = newSession("keys-admin");
        admin.login("admin", ADMIN_PASS.toCharArray());
        assertThrows(IOException.class, () -> admin.setUserLocked("admin", true));
        assertThrows(IOException.class, () -> admin.setUserRole("admin", Role.HR_STAFF));
        assertFalse(admin.listUsers().get(0).locked());
    }

    @Test
    void khoaUserThiPhienDangMoBiDongVaClientDuocBao() throws Exception {
        ClientSession admin = newSession("keys-admin");
        admin.login("admin", ADMIN_PASS.toCharArray());
        ClientSession bob = signUp("judy", "judy-pass-1");
        CountDownLatch dropped = new CountDownLatch(1);
        bob.onDisconnected(dropped::countDown);

        admin.setUserLocked("judy", true);

        assertTrue(dropped.await(5, TimeUnit.SECONDS), "client bị kick phải được báo mất kết nối");
        long t0 = System.currentTimeMillis();
        assertThrows(IOException.class, () -> bob.sendMessage("admin", "con khong"));
        assertTrue(System.currentTimeMillis() - t0 < 3000, "không được chờ hết timeout 10 giây");

        // đăng nhập lại khi đang bị khóa -> bị từ chối; mở khóa -> vào được
        ClientSession again = newSession("keys-judy");
        assertThrows(IOException.class, () -> again.login("judy", "judy-pass-1".toCharArray()));
        admin.setUserLocked("judy", false);
        ClientSession again2 = newSession("keys-judy");
        again2.login("judy", "judy-pass-1".toCharArray());
        assertTrue(again2.isLoggedIn());
    }

    @Test
    void ha_vai_tro_co_hieu_luc_ngay_voi_phien_dang_mo() throws Exception {
        ClientSession admin1 = newSession("keys-admin");
        admin1.login("admin", ADMIN_PASS.toCharArray());
        ClientSession kate = signUp("kate", "kate-pass-1");
        admin1.setUserRole("kate", Role.HR_ADMIN);
        // kate đăng nhập lại để nhận vai trò admin
        kate.logout();
        kate.close();
        ClientSession kate2 = newSession("keys-kate");
        kate2.login("kate", "kate-pass-1".toCharArray());
        assertEquals(Role.HR_ADMIN, kate2.getRole());
        kate2.setUserLocked("admin", false); // được phép

        admin1.setUserRole("kate", Role.HR_STAFF);
        // phiên kate2 đang mở nhưng đã bị hạ quyền: không được dùng quyền admin nữa
        assertThrows(IOException.class, () -> kate2.setUserLocked("admin", true));
    }

    // ------------------------------------------------------------------ phiên & độ bền

    @Test
    void dangNhapMotTaiKhoanHaiNoiThiPhienCuBiDongVaBanMoiVanOnline() throws Exception {
        ClientSession first = signUp("liam", "liam-pass-1");
        ClientSession other = signUp("mona", "mona-pass-1");
        CountDownLatch firstDropped = new CountDownLatch(1);
        first.onDisconnected(firstDropped::countDown);

        ClientSession second = newSession("keys-liam");
        second.login("liam", "liam-pass-1".toCharArray());
        BlockingQueue<ChatMessage> q = inbox(second);

        assertTrue(firstDropped.await(5, TimeUnit.SECONDS), "phiên cũ phải bị đóng");
        other.sendMessage("liam", "gui cho ban moi");
        assertEquals("gui cho ban moi", q.poll(5, TimeUnit.SECONDS).text());
    }

    @Test
    void goiSaiCauTrucKhongLamChetPhienServer() throws Exception {
        ClientSession ok = signUp("nina", "nina-pass-1");
        ChatClient raw = new ChatClient("127.0.0.1", port);
        raw.connect();
        clients.add(raw);

        Packet broken = new Packet(PacketType.REGISTER);
        broken.from = "oscar";
        broken.body = "oscar-pass-1";
        broken.extra = null; // gói hỏng: thiếu map extra
        Packet r1 = raw.sendAndWait(broken);
        assertEquals(PacketType.ERROR, r1.type);

        // cùng kết nối vẫn dùng được
        Packet ping = new Packet(PacketType.PING);
        assertEquals(PacketType.OK, raw.sendAndWait(ping).type);
        ok.listUsers();
    }

    @Test
    void dangKyVoiKhoaCongKhaiRacBiTuChoi() throws Exception {
        ChatClient raw = new ChatClient("127.0.0.1", port);
        raw.connect();
        clients.add(raw);
        Packet reg = new Packet(PacketType.REGISTER);
        reg.from = "pete";
        reg.body = "pete-pass-1";
        reg.extra.put("publicKey", "khong-phai-khoa");
        Packet r = raw.sendAndWait(reg);
        assertEquals(PacketType.ERROR, r.type);
    }

    @Test
    void saiMatKhauNamLanKhoaTamKhiDaoTraBanSao() throws Exception {
        signUp("quinn", "quinn-pass-1");
        for (int i = 0; i < 5; i++) {
            ClientSession s = newSession("keys-quinn");
            assertThrows(IOException.class, () -> s.login("quinn", "sai-mat-khau".toCharArray()));
        }
        ClientSession s = newSession("keys-quinn");
        IOException e = assertThrows(IOException.class, () -> s.login("quinn", "quinn-pass-1".toCharArray()));
        assertTrue(e.getMessage().contains("tạm khóa"), e.getMessage());
    }

    @Test
    void dangXuatRoiDongThiServerThayOffline() throws Exception {
        ClientSession admin = newSession("keys-admin");
        admin.login("admin", ADMIN_PASS.toCharArray());
        ClientSession rob = signUp("rob", "rob-pass-1");
        assertTrue(admin.listUsers().stream().anyMatch(u -> u.username().equals("rob") && u.online()));
        rob.logout();
        rob.close();
        Thread.sleep(300);
        assertTrue(admin.listUsers().stream().anyMatch(u -> u.username().equals("rob") && !u.online()));
    }
}
