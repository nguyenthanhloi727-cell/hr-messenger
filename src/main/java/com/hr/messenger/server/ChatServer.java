package com.hr.messenger.server;

import com.hr.messenger.common.Packet;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Điểm vào của server: lắng nghe TCP, mỗi client một luồng (ClientHandler).
 * Chạy: lớp này có main(). Trong NetBeans: chuột phải file -> Run File.
 */
public class ChatServer {
    public static final int DEFAULT_PORT = 5555;
    /** Số luồng client tối đa — chặn tấn công mở tràn kết nối làm cạn tài nguyên. */
    public static final int MAX_CLIENTS = 200;

    private final int port;
    private final UserDao userDao;
    private final MessageDao messageDao;
    private final AuthService auth;
    private final ExecutorService pool = Executors.newFixedThreadPool(MAX_CLIENTS);
    /** username -> handler của người đang online. */
    private final Map<String, ClientHandler> online = new ConcurrentHashMap<>();
    private volatile ServerSocket serverSocket;
    private volatile boolean running;

    public ChatServer(int port, UserDao userDao, MessageDao messageDao) {
        this.port = port;
        this.userDao = userDao;
        this.messageDao = messageDao;
        this.auth = new AuthService(userDao);
    }

    public void start() throws IOException {
        serverSocket = new ServerSocket(port);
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

    void markOnline(String username, ClientHandler h) { online.put(username, h); }
    void markOffline(String username, ClientHandler h) { online.remove(username, h); }

    /** Đẩy gói tới người nhận nếu họ đang online. @return true nếu đã gửi. */
    boolean deliver(String username, Packet p) {
        ClientHandler h = online.get(username);
        return h != null && h.send(p);
    }

    static void log(String s) {
        // KHÔNG log mật khẩu, khóa, nội dung tin nhắn.
        System.out.println("[server] " + s);
    }

    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : DEFAULT_PORT;
        // TODO: đổi sang JdbcUserDao / JdbcMessageDao khi đã nối CSDL.
        new ChatServer(port, new InMemoryUserDao(), new InMemoryMessageDao()).start();
    }
}
