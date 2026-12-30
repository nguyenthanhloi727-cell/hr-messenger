package com.hr.messenger;

import com.hr.messenger.client.ChatClient;
import com.hr.messenger.client.ClientSession;
import com.hr.messenger.client.ClientSession.ChatMessage;
import com.hr.messenger.common.Packet;
import com.hr.messenger.common.PacketType;
import com.hr.messenger.common.Role;
import com.hr.messenger.crypto.KeyStoreManager;
import com.hr.messenger.server.AuthService;
import com.hr.messenger.server.ChatServer;
import com.hr.messenger.server.InMemoryMessageDao;
import com.hr.messenger.server.UserAccount;
import com.hr.messenger.server.UserDao;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Test "đóng vai người dùng": server THẬT (ChatServer + ClientHandler + TLS) với DAO giả lập hành vi SQL Server
 * (đọc ra bản sao mới, tên không phân biệt hoa/thường), client THẬT (ChatClient + ClientSession).
 */
class EndToEndTest {

    private static final String ADMIN_PASS = "admin-mat-khau-1";
    private static Path keystore;
    private static final char[] KS_PASS = "test-keystore-pass".toCharArray();

    /** Giống SqlUserDao: trả bản sao, khóa tra cứu không phân biệt hoa/thường (collation mặc định của SQL Server). */
    static class SqlLikeUserDao implements UserDao {
        private final Map<String, UserAccount> rows = new ConcurrentHashMap<>();

        private static String k(String n) {
            return n.toLowerCase();
        }

        private static UserAccount copy(UserAccount u) {
            UserAccount c = new UserAccount(u.getUsername(), u.getPasswordHash(), u.getRole(), u.getPublicKey());
            c.setLocked(u.isLocked());
            c.restoreLockState(u.getFailedAttempts(), u.getLockedUntilMillis());
            return c;
        }

        @Override public boolean insert(UserAccount u) {
            return rows.putIfAbsent(k(u.getUsername()), copy(u)) == null;
        }
        @Override public UserAccount findByUsername(String n) {
            UserAccount u = rows.get(k(n));
            return u == null ? null : copy(u);
        }
        @Override public List<UserAccount> findAll() {
            List<UserAccount> all = new ArrayList<>();
            rows.values().forEach(u -> all.add(copy(u)));
            return all;
        }
        @Override public long count() { return rows.size(); }
        @Override public void update(UserAccount u) { rows.put(k(u.getUsername()), copy(u)); }
    }

    private SqlLikeUserDao users;
    private ChatServer server;
    private int port;
    private Path tmp;
    private final List<ChatClient> clients = new ArrayList<>();

    @BeforeAll
    static void taoKeystore() throws Exception {
        keystore = Files.createTempFile("e2e-server", ".p12");
        Files.delete(keystore);
        Process pr = new ProcessBuilder("keytool", "-genkeypair", "-alias", "test", "-keyalg", "RSA", "-keysize", "2048",
                "-validity", "1", "-keystore", keystore.toString(), "-storetype", "PKCS12",
                "-storepass", new String(KS_PASS), "-keypass", new String(KS_PASS),
                "-dname", "CN=Test, OU=Test, O=Test, L=Test, S=Test, C=VN").redirectErrorStream(true).start();
        pr.getInputStream().readAllBytes();
        assertTrue(pr.waitFor(30, TimeUnit.SECONDS) && pr.exitValue() == 0);
        keystore.toFile().deleteOnExit();
    }

    @BeforeEach
    void khoiDongServer(@TempDir Path dir) throws Exception {
        tmp = dir;
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(keystore)) {
            ks.load(in, KS_PASS);
        }
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(ks, KS_PASS);
        SSLContext ctx = SSLContext.getInstance("TLSv1.3");
        ctx.init(kmf.getKeyManagers(), null, null);
        SSLServerSocketFactory factory = ctx.getServerSocketFactory();

        TrustManager trustAll = new X509TrustManager() {
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            public void checkClientTrusted(X509Certificate[] c, String a) { }
            public void checkServerTrusted(X509Certificate[] c, String a) { }
        };
        SSLContext clientCtx = SSLContext.getInstance("TLSv1.3");
        clientCtx.init(null, new TrustManager[] {trustAll}, new SecureRandom());
        SSLContext.setDefault(clientCtx);

        users = new SqlLikeUserDao();
        server = new ChatServer(0, users, new InMemoryMessageDao(),
                new AuthService(users, "admin", ADMIN_PASS), factory);
        Thread t = new Thread(() -> {
            try {
                server.start();
            } catch (IOException ignored) {
                // dừng ở @AfterEach
            }
        }, "e2e-server");
        t.setDaemon(true);
        t.start();
        long end = System.currentTimeMillis() + 5000;
        while (port == 0 && System.currentTimeMillis() < end) {
            try {
                port = server.getLocalPort();
            } catch (NullPointerException e) {
                Thread.sleep(20);
            }
        }
        assertTrue(port > 0, "server phải lắng nghe");
    }

    @AfterEach
    void dung() throws Exception {
        for (ChatClient c : clients) {
            c.close();
        }
        server.stop();
    }

    private ClientSession newSession(String keyDirName) throws Exception {
        ChatClient c = new ChatClient("127.0.0.1", port);
        c.connect();
        clients.add(c);
        return new ClientSession(c, new KeyStoreManager(tmp.resolve(keyDirName)));
    }

    private ClientSession signUp(String user, String pass) throws Exception {
        ClientSession s = newSession("keys-" + user);
        s.register(user, pass.toCharArray());
        s.login(user, pass.toCharArray());
        return s;
    }

    private static BlockingQueue<ChatMessage> inbox(ClientSession s) {
        BlockingQueue<ChatMessage> q = new LinkedBlockingQueue<>();
        s.onIncomingMessage(q::add);
        return q;
    }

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

        // staff nhắn cho admin được (admin đã có khóa công khai thật)
        bob.sendMessage("admin", "chao sep");
        BlockingQueue<ChatMessage> q = inbox(admin);
        assertEquals("chao sep", q.poll(5, TimeUnit.SECONDS).text());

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
