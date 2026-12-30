package com.hr.messenger.client;

import com.hr.messenger.common.Packet;
import com.hr.messenger.common.PacketType;
import com.hr.messenger.crypto.KeyStoreManager;
import com.hr.messenger.crypto.MessageCrypto;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.Socket;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLServerSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Test tích hợp nhẹ cho {@link ClientSession}: dựng một server TLS tối thiểu mô phỏng
 * REGISTER/LOGIN/GET_PUBLIC_KEY/SEND_MESSAGE giống {@code ClientHandler}, rồi cho hai
 * phiên (alice, bob) đăng nhập và gửi một tin để kiểm tra server lưu đúng và nội dung
 * giải mã lại đúng như bản gốc.
 */
class ClientSessionTest {

    private SSLServerSocket serverSocket;
    private Thread acceptThread;
    private volatile boolean serverRunning;

    private final Map<String, String> publicKeysByUser = new HashMap<>();
    private final Map<String, List<Packet>> backlogByUser = new HashMap<>();
    private final List<Packet> savedMessages = Collections.synchronizedList(new ArrayList<>());

    @BeforeEach
    void khoiDongServerTlsToiThieu(@TempDir Path tempDir) throws Exception {
        Path keystorePath = tempDir.resolve("test-server.p12");
        char[] password = "test-keystore-pass".toCharArray();
        taoKeystoreTuKy(keystorePath, password);

        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        try (InputStream in = java.nio.file.Files.newInputStream(keystorePath)) {
            keyStore.load(in, password);
        }
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(keyStore, password);
        SSLContext serverCtx = SSLContext.getInstance("TLSv1.3");
        serverCtx.init(kmf.getKeyManagers(), null, null);
        SSLServerSocketFactory factory = serverCtx.getServerSocketFactory();
        serverSocket = (SSLServerSocket) factory.createServerSocket(0);

        // ChatClient dùng SSLSocketFactory.getDefault(), nhưng SSLContext mặc định của JVM chỉ đọc
        // javax.net.ssl.trustStore MỘT LẦN rồi cache suốt vòng đời JVM — nếu nhiều test TLS (ví dụ
        // ChatClientTest) chạy chung JVM với cert tự ký khác nhau sẽ xung đột theo thứ tự chạy. Ghi đè
        // thẳng bằng SSLContext.setDefault() với trust-all (chỉ dùng cho test nội bộ) để không phụ
        // thuộc test nào chạy trước.
        SSLContext.setDefault(trustAllClientContext());

        serverRunning = true;
        acceptThread = new Thread(this::chayServer, "test-tls-server");
        acceptThread.setDaemon(true);
        acceptThread.start();
    }

    @AfterEach
    void dungServer() throws IOException {
        serverRunning = false;
        if (serverSocket != null) {
            serverSocket.close();
        }
    }

    /** SSLContext tin cậy mọi chứng chỉ — chỉ dùng để client test kết nối server tự ký, không ảnh hưởng code thật. */
    private static SSLContext trustAllClientContext() throws Exception {
        TrustManager trustAll = new X509TrustManager() {
            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }

            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType) {
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType) {
            }
        };
        SSLContext ctx = SSLContext.getInstance("TLSv1.3");
        ctx.init(null, new TrustManager[] { trustAll }, new SecureRandom());
        return ctx;
    }

    @Test
    void loginRoiGuiMotTinThiServerLuuDung(@TempDir Path tempDir) throws Exception {
        char[] alicePass = "mat-khau-alice".toCharArray();
        char[] bobPass = "mat-khau-bob".toCharArray();

        try (ChatClient aliceClient = new ChatClient("127.0.0.1", serverSocket.getLocalPort());
                ChatClient bobClient = new ChatClient("127.0.0.1", serverSocket.getLocalPort())) {
            aliceClient.connect();
            bobClient.connect();

            KeyStoreManager aliceKeys = new KeyStoreManager(tempDir.resolve("alice-keys"));
            KeyStoreManager bobKeys = new KeyStoreManager(tempDir.resolve("bob-keys"));
            ClientSession alice = new ClientSession(aliceClient, aliceKeys);
            ClientSession bob = new ClientSession(bobClient, bobKeys);

            alice.register("alice", alicePass);
            bob.register("bob", bobPass);
            alice.login("alice", alicePass);
            bob.login("bob", bobPass);

            assertTrue(alice.isLoggedIn());
            assertEquals("alice", alice.getUsername());

            alice.sendMessage("bob", "Xin chao Bob");

            assertEquals(1, savedMessages.size());
            Packet stored = savedMessages.get(0);
            assertEquals("alice", stored.from);
            assertEquals("bob", stored.to);

            // Server chỉ thấy bản mã; giải mã lại bằng khóa riêng của bob để xác nhận đúng nội dung gốc.
            KeyPair bobKeyPair = bobKeys.load("bob", bobPass);
            KeyPair aliceKeyPair = aliceKeys.load("alice", alicePass);
            String plain = MessageCrypto.decrypt(stored, bobKeyPair.getPrivate(), false, aliceKeyPair.getPublic());
            assertEquals("Xin chao Bob", plain);
        }
    }

    @Test
    void dangKyTrungTenKhongGhiDeKhoaRiengTrenMay(@TempDir Path tempDir) throws Exception {
        char[] pass = "mat-khau-that".toCharArray();
        try (ChatClient c1 = new ChatClient("127.0.0.1", serverSocket.getLocalPort());
                ChatClient c2 = new ChatClient("127.0.0.1", serverSocket.getLocalPort())) {
            c1.connect();
            c2.connect();
            KeyStoreManager keys = new KeyStoreManager(tempDir.resolve("keys"));
            new ClientSession(c1, keys).register("dave", pass);
            KeyPair truoc = keys.load("dave", pass);

            // Người khác (cùng máy) đăng ký trùng tên với mật khẩu khác -> server từ chối.
            ClientSession ke = new ClientSession(c2, keys);
            assertThrows(IOException.class, () -> ke.register("dave", "mat-khau-khac".toCharArray()));

            KeyPair sau = keys.load("dave", pass); // vẫn mở được bằng mật khẩu cũ
            assertEquals(truoc.getPublic(), sau.getPublic());
        }
    }

    @Test
    void tinGuiBuNhanDuocDuLaListenerDangKySauKhiLogin(@TempDir Path tempDir) throws Exception {
        char[] alicePass = "mat-khau-alice".toCharArray();
        char[] bobPass = "mat-khau-bob".toCharArray();
        try (ChatClient aliceClient = new ChatClient("127.0.0.1", serverSocket.getLocalPort());
                ChatClient bobClient = new ChatClient("127.0.0.1", serverSocket.getLocalPort())) {
            aliceClient.connect();
            bobClient.connect();
            KeyStoreManager aliceKeys = new KeyStoreManager(tempDir.resolve("alice-keys"));
            KeyStoreManager bobKeys = new KeyStoreManager(tempDir.resolve("bob-keys"));
            ClientSession alice = new ClientSession(aliceClient, aliceKeys);
            ClientSession bob = new ClientSession(bobClient, bobKeys);
            alice.register("alice", alicePass);
            bob.register("bob", bobPass);

            // Server giữ sẵn một tin alice -> bob (bob đang offline) để đẩy ngay sau LOGIN của bob.
            KeyPair aliceKp = aliceKeys.load("alice", alicePass);
            KeyPair bobKp = bobKeys.load("bob", bobPass);
            Packet backlog = new Packet(PacketType.INCOMING_MESSAGE);
            backlog.from = "alice";
            backlog.to = "bob";
            MessageCrypto.encryptInto(backlog, "tin gui bu", aliceKp.getPublic(), bobKp.getPublic(), aliceKp.getPrivate());
            backlog.timestamp = System.currentTimeMillis();
            backlogByUser.put("bob", new ArrayList<>(List.of(backlog)));

            bob.login("bob", bobPass);
            Thread.sleep(300); // tin gửi bù đã tới client trước khi giao diện kịp đăng ký listener

            BlockingQueue<ClientSession.ChatMessage> got = new LinkedBlockingQueue<>();
            bob.onIncomingMessage(got::add);

            ClientSession.ChatMessage m = got.poll(5, TimeUnit.SECONDS);
            assertNotNull(m, "tin gửi bù phải được phát lại khi listener đăng ký");
            assertEquals("alice", m.from());
            assertEquals("tin gui bu", m.text());
        }
    }

    @Test
    void adminTaoSanLanDauDangNhapThiTuSinhVaGuiKhoaCongKhai(@TempDir Path tempDir) throws Exception {
        char[] pass = "mat-khau-admin".toCharArray();
        try (ChatClient c = new ChatClient("127.0.0.1", serverSocket.getLocalPort())) {
            c.connect();
            KeyStoreManager keys = new KeyStoreManager(tempDir.resolve("admin-keys"));
            ClientSession admin = new ClientSession(c, keys);

            admin.login("admin", pass); // server chưa có khóa của admin, máy chưa có file khóa

            assertTrue(admin.isLoggedIn());
            assertTrue(keys.exists("admin"));
            assertEquals(com.hr.messenger.common.Role.HR_ADMIN, admin.getRole());
            assertEquals(com.hr.messenger.crypto.CryptoUtil.encodePublicKey(keys.load("admin", pass).getPublic()),
                    publicKeysByUser.get("admin"));
        }
    }

    private void taoKeystoreTuKy(Path keystorePath, char[] password) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(
                "keytool", "-genkeypair",
                "-alias", "test",
                "-keyalg", "RSA", "-keysize", "2048", "-validity", "1",
                "-keystore", keystorePath.toString(), "-storetype", "PKCS12",
                "-storepass", new String(password), "-keypass", new String(password),
                "-dname", "CN=Test, OU=Test, O=Test, L=Test, S=Test, C=VN");
        pb.redirectErrorStream(true);
        Process proc = pb.start();
        proc.getInputStream().readAllBytes();
        boolean finished = proc.waitFor(30, TimeUnit.SECONDS);
        assertTrue(finished && proc.exitValue() == 0, "keytool phải tạo keystore test thành công");
    }

    private void chayServer() {
        while (serverRunning) {
            try {
                Socket s = serverSocket.accept();
                new Thread(() -> phucVuMotClient(s)).start();
            } catch (IOException e) {
                // server đang dừng, bình thường
            }
        }
    }

    /** Mô phỏng tối giản ClientHandler: đủ REGISTER/LOGIN/GET_PUBLIC_KEY/SEND_MESSAGE để test ClientSession. */
    private void phucVuMotClient(Socket s) {
        String loggedInUser = null;
        List<Packet> backlogs = null;
        try (s) {
            ObjectOutputStream out = new ObjectOutputStream(s.getOutputStream());
            out.flush();
            ObjectInputStream in = new ObjectInputStream(s.getInputStream());
            while (true) {
                Packet p = (Packet) in.readObject();
                Packet reply;
                switch (p.type) {
                    case REGISTER -> {
                        synchronized (publicKeysByUser) {
                            if (publicKeysByUser.containsKey(p.from)) {
                                reply = Packet.error("Tên đăng nhập đã tồn tại");
                            } else {
                                publicKeysByUser.put(p.from, p.extra.get("publicKey"));
                                reply = Packet.ok("Đăng ký thành công");
                            }
                        }
                    }
                    case LOGIN -> {
                        loggedInUser = p.from;
                        reply = Packet.ok("Đăng nhập thành công");
                        reply.extra.put("role", "admin".equals(p.from) ? "HR_ADMIN" : "HR_STAFF");
                        String key = publicKeysByUser.get(p.from);
                        reply.extra.put("publicKey", key == null ? "" : key);
                        backlogs = backlogByUser.remove(p.from); // gửi bù ngay sau trả lời LOGIN, như ClientHandler
                    }
                    case SET_PUBLIC_KEY -> {
                        publicKeysByUser.put(loggedInUser, p.extra.get("publicKey"));
                        reply = Packet.ok("Đã lưu khóa công khai");
                    }
                    case GET_PUBLIC_KEY -> {
                        reply = new Packet(PacketType.PUBLIC_KEY);
                        reply.to = p.to;
                        reply.extra.put("publicKey", publicKeysByUser.get(p.to));
                    }
                    case SEND_MESSAGE -> {
                        Packet storedCopy = new Packet(PacketType.SEND_MESSAGE);
                        storedCopy.from = loggedInUser; // giống server thật: lấy theo phiên đăng nhập
                        storedCopy.to = p.to;
                        storedCopy.body = p.body;
                        storedCopy.keyForSender = p.keyForSender;
                        storedCopy.keyForRecipient = p.keyForRecipient;
                        storedCopy.extra.putAll(p.extra);
                        storedCopy.timestamp = System.currentTimeMillis();
                        savedMessages.add(storedCopy);
                        reply = Packet.ok("Đã gửi");
                    }
                    default -> reply = Packet.error("Loại gói không hỗ trợ trong test");
                }
                reply.requestId = p.requestId;
                synchronized (out) {
                    out.writeObject(reply);
                    out.flush();
                    out.reset();
                    if (backlogs != null) {
                        for (Packet b : backlogs) {
                            out.writeObject(b);
                            out.flush();
                            out.reset();
                        }
                        backlogs = null;
                    }
                }
            }
        } catch (IOException | ClassNotFoundException e) {
            // client ngắt kết nối, bình thường khi test kết thúc
        }
    }
}
