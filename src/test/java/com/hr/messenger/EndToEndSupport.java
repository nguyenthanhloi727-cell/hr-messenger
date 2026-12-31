package com.hr.messenger;

import com.hr.messenger.client.ChatClient;
import com.hr.messenger.client.ClientSession;
import com.hr.messenger.client.ClientSession.ChatMessage;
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
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Khung cho test "đóng vai người dùng": server THẬT (ChatServer + ClientHandler + TLS) với DAO giả lập hành vi SQL Server
 * (đọc ra bản sao mới, tên không phân biệt hoa/thường), client THẬT (ChatClient + ClientSession).
 */
abstract class EndToEndSupport {

    static final String ADMIN_PASS = "admin-mat-khau-1";
    static Path keystore;
    static final char[] KS_PASS = "test-keystore-pass".toCharArray();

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

    AuthService auth;
    SqlLikeUserDao users;
    ChatServer server;
    int port;
    Path tmp;
    final List<ChatClient> clients = new ArrayList<>();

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
        auth = new AuthService(users, "admin", ADMIN_PASS);
        server = new ChatServer(0, users, new InMemoryMessageDao(), auth, factory);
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

    ClientSession newSession(String keyDirName) throws Exception {
        ChatClient c = new ChatClient("127.0.0.1", port);
        c.connect();
        clients.add(c);
        return new ClientSession(c, new KeyStoreManager(tmp.resolve(keyDirName)));
    }

    ClientSession signUp(String user, String pass) throws Exception {
        ClientSession s = newSession("keys-" + user);
        s.register(user, pass.toCharArray());
        s.login(user, pass.toCharArray());
        return s;
    }

    static BlockingQueue<ChatMessage> inbox(ClientSession s) {
        BlockingQueue<ChatMessage> q = new LinkedBlockingQueue<>();
        s.onIncomingMessage(q::add);
        return q;
    }
}
