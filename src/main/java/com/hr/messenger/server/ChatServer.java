package com.hr.messenger.server;

import com.hr.messenger.common.Packet;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocketFactory;

/**
 * Điểm vào của server: lắng nghe TCP qua TLS, mỗi client một luồng (ClientHandler).
 * Chạy: lớp này có main(). Trong NetBeans: chuột phải file -> Run File.
 */
public class ChatServer {
    public static final int DEFAULT_PORT = 5555;
    /** Số luồng client tối đa — chặn tấn công mở tràn kết nối làm cạn tài nguyên. */
    public static final int MAX_CLIENTS = 200;

    /** Tên biến môi trường chứa đường dẫn keystore TLS (PKCS12) và mật khẩu của nó. */
    public static final String KEYSTORE_PATH_ENV = "HR_KEYSTORE_PATH";
    public static final String KEYSTORE_PASSWORD_ENV = "HR_KEYSTORE_PASSWORD";

    private final int port;
    private final UserDao userDao;
    private final MessageDao messageDao;
    private final AuthService auth;
    private final DepartmentService departments;
    private final AuditDao auditDao;
    private final ExecutorService pool = Executors.newFixedThreadPool(MAX_CLIENTS);
    /** username -> handler của người đang online. */
    private final Map<String, ClientHandler> online = new ConcurrentHashMap<>();
    private volatile ServerSocket serverSocket;
    private volatile boolean running;

    private final SSLServerSocketFactory socketFactory; // null = nạp keystore từ biến môi trường lúc start()

    public ChatServer(int port, UserDao userDao, MessageDao messageDao) {
        this(port, userDao, messageDao, new InMemoryDepartmentDao());
    }

    public ChatServer(int port, UserDao userDao, MessageDao messageDao, DepartmentDao departmentDao) {
        this(port, userDao, messageDao, departmentDao, new InMemoryAuditDao(), new AuthService(userDao), null);
    }

    /** Dùng cho test tích hợp: truyền sẵn AuthService (admin tạo sẵn) và factory TLS thay vì đọc biến môi trường. */
    public ChatServer(int port, UserDao userDao, MessageDao messageDao, AuthService auth,
            SSLServerSocketFactory socketFactory) {
        this(port, userDao, messageDao, new InMemoryDepartmentDao(), new InMemoryAuditDao(), auth, socketFactory);
    }

    public ChatServer(int port, UserDao userDao, MessageDao messageDao, DepartmentDao departmentDao, AuditDao auditDao,
            AuthService auth, SSLServerSocketFactory socketFactory) {
        this.port = port;
        this.userDao = userDao;
        this.messageDao = messageDao;
        this.auth = auth;
        this.departments = new DepartmentService(userDao, departmentDao);
        this.auditDao = auditDao;
        this.socketFactory = socketFactory;
    }

    public void start() throws IOException {
        try {
            SSLServerSocketFactory factory = socketFactory != null ? socketFactory : createSslServerSocketFactory();
            serverSocket = factory.createServerSocket(port);
        } catch (GeneralSecurityException e) {
            throw new IOException("Không khởi tạo được TLS cho server", e);
        }
        running = true;
        log("Server lắng nghe cổng " + serverSocket.getLocalPort());
        while (running) {
            try {
                Socket s = serverSocket.accept();
                pool.execute(new ClientHandler(s, this));
            } catch (IOException e) {
                if (running) {
                    log("accept lỗi: " + e.getMessage());
                }
            }
        }
    }

    public void stop() throws IOException {
        running = false;
        if (serverSocket != null) {
            serverSocket.close();
        }
        pool.shutdownNow();
    }

    public int getLocalPort() {
        return serverSocket.getLocalPort();
    }

    // ---- các dịch vụ dùng chung cho ClientHandler ----
    UserDao users() { return userDao; }
    MessageDao messages() { return messageDao; }
    AuthService auth() { return auth; }
    DepartmentService departments() { return departments; }
    AuditDao audit() { return auditDao; }

    /** Mỗi tài khoản một phiên: phiên cũ (nếu có) bị đóng để không còn phiên "ma" không nhận được tin đẩy. */
    void markOnline(String username, ClientHandler h) {
        ClientHandler old = online.put(username, h);
        if (old != null && old != h) {
            old.disconnect();
        }
    }

    /** @return true nếu {@code h} đúng là phiên đang online của {@code username} và đã được gỡ. */
    boolean markOffline(String username, ClientHandler h) { return online.remove(username, h); }

    boolean isOnline(String username) { return online.containsKey(username); }

    /** Đẩy gói tới người nhận nếu họ đang online. @return true nếu đã gửi. */
    boolean deliver(String username, Packet p) {
        ClientHandler h = online.get(username);
        return h != null && h.send(p);
    }

    /** Đẩy gói tới mọi người đang online. */
    void broadcast(Packet p) {
        for (ClientHandler h : online.values()) {
            h.send(p);
        }
    }

    /** Đóng ngay phiên đang mở của {@code username} nếu đang online (dùng khi admin khóa tài khoản). */
    boolean kick(String username) {
        ClientHandler h = online.get(username);
        if (h == null) {
            return false;
        }
        h.disconnect();
        return true;
    }

    static void log(String s) {
        // KHÔNG log mật khẩu, khóa, nội dung tin nhắn.
        System.out.println("[server] " + s);
    }

    /**
     * Nạp keystore PKCS12 từ {@link #KEYSTORE_PATH_ENV} (mật khẩu ở {@link #KEYSTORE_PASSWORD_ENV})
     * để tạo factory TLS cho {@link ServerSocket}. Mật khẩu keystore không viết cứng trong code.
     */
    private static SSLServerSocketFactory createSslServerSocketFactory()
            throws IOException, GeneralSecurityException {
        String keystorePath = requireEnv(KEYSTORE_PATH_ENV);
        char[] password = requireEnv(KEYSTORE_PASSWORD_ENV).toCharArray();
        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        try (InputStream in = new FileInputStream(keystorePath)) {
            keyStore.load(in, password);
        }
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(keyStore, password);
        SSLContext ctx = SSLContext.getInstance("TLSv1.3");
        ctx.init(kmf.getKeyManagers(), null, null);
        return ctx.getServerSocketFactory();
    }

    private static String requireEnv(String name) {
        String value = System.getenv(name);
        if (value == null || value.isEmpty()) {
            throw new IllegalStateException("Thiếu biến môi trường " + name);
        }
        return value;
    }

    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : DEFAULT_PORT;
        UserDao users = SqlUserDao.fromEnv();
        new ChatServer(port, users, SqlMessageDao.fromEnv(), SqlDepartmentDao.fromEnv(), SqlAuditDao.fromEnv(),
                new AuthService(users), null).start();
    }
}
