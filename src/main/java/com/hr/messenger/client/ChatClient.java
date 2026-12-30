package com.hr.messenger.client;

import com.hr.messenger.common.Packet;
import com.hr.messenger.common.PacketType;

import java.io.EOFException;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.SocketException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;

/**
 * Luồng nền của client: mở kết nối TLS tới {@code ChatServer}, gửi/nhận {@link Packet}
 * và phân phát (dispatch) theo {@link PacketType}.
 *
 * <p>Gói do chính client gửi đi (có {@code requestId}) được ghép với gói trả lời tương ứng
 * qua {@link #send(Packet)}. Gói server tự đẩy (không ghép với yêu cầu nào, ví dụ
 * {@code INCOMING_MESSAGE}, {@code USER_STATUS}) được phát cho listener đã đăng ký qua
 * {@link #onPush(PacketType, Consumer)}.</p>
 */
public class ChatClient implements AutoCloseable {

    /** Đường dẫn truststore PKCS12 (tùy chọn) dùng để tin cậy chứng chỉ tự ký của server demo. */
    public static final String TRUSTSTORE_PATH_ENV = "HR_TRUSTSTORE_PATH";
    public static final String TRUSTSTORE_PASSWORD_ENV = "HR_TRUSTSTORE_PASSWORD";

    /** Client gửi PING định kỳ (15-30 giây) để server biết còn sống. */
    public static final int PING_INTERVAL_SECONDS = 20;
    private static final long DEFAULT_REQUEST_TIMEOUT_MS = 10_000;

    private final String host;
    private final int port;

    private SSLSocket socket;
    private ObjectOutputStream out;
    private ObjectInputStream in;
    private Thread readerThread;
    private ScheduledExecutorService heartbeat;
    private ExecutorService pushDispatcher;
    private volatile boolean running;
    private volatile boolean closedByUser;
    private final java.util.List<Runnable> disconnectListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    private final Map<String, CompletableFuture<Packet>> pending = new ConcurrentHashMap<>();
    private final Map<PacketType, Consumer<Packet>> pushListeners = new ConcurrentHashMap<>();

    public ChatClient(String host, int port) {
        this.host = host;
        this.port = port;
    }

    /** Mở kết nối TLS, bắt đầu luồng đọc nền và heartbeat PING định kỳ. */
    public synchronized void connect() throws IOException, GeneralSecurityException {
        if (running) {
            return;
        }
        SSLSocketFactory factory = createSslSocketFactory();
        socket = (SSLSocket) factory.createSocket(host, port);
        out = new ObjectOutputStream(socket.getOutputStream());
        out.flush();
        in = new ObjectInputStream(socket.getInputStream());
        // Chỉ cho giải tuần tự hóa lớp của mình + java.lang/java.util (đối xứng với server).
        in.setObjectInputFilter(ObjectInputFilter.Config.createFilter(
                "com.hr.messenger.common.*;java.lang.*;java.util.*;maxdepth=10;!*"));
        running = true;

        pushDispatcher = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "chat-client-push-dispatch");
            t.setDaemon(true);
            return t;
        });

        readerThread = new Thread(this::readLoop, "chat-client-reader");
        readerThread.setDaemon(true);
        readerThread.start();

        heartbeat = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "chat-client-heartbeat");
            t.setDaemon(true);
            return t;
        });
        heartbeat.scheduleAtFixedRate(this::sendPing, PING_INTERVAL_SECONDS, PING_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    public boolean isConnected() {
        return running && socket != null && !socket.isClosed();
    }

    /**
     * Gửi một gói và trả về {@link CompletableFuture} sẽ hoàn tất khi nhận được gói trả lời
     * có cùng {@code requestId} (sinh mới nếu gói chưa có).
     */
    public CompletableFuture<Packet> send(Packet p) {
        if (p.requestId == null) {
            p.requestId = UUID.randomUUID().toString();
        }
        CompletableFuture<Packet> future = new CompletableFuture<>();
        if (!isConnected()) {
            future.completeExceptionally(new IOException("Mất kết nối tới server"));
            return future;
        }
        pending.put(p.requestId, future);
        try {
            writePacket(p);
        } catch (IOException e) {
            pending.remove(p.requestId);
            future.completeExceptionally(e);
        }
        return future;
    }

    /** Giống {@link #send(Packet)} nhưng chờ đồng bộ tối đa {@code timeoutMs}. */
    public Packet sendAndWait(Packet p, long timeoutMs)
            throws IOException, InterruptedException, TimeoutException {
        try {
            return send(p).get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof IOException io) {
                throw io;
            }
            throw new IOException("Gửi gói thất bại", cause);
        }
    }

    public Packet sendAndWait(Packet p) throws IOException, InterruptedException, TimeoutException {
        return sendAndWait(p, DEFAULT_REQUEST_TIMEOUT_MS);
    }

    /**
     * Đăng ký nơi được báo khi kết nối bị ĐỨT ngoài ý muốn (server dừng, mất mạng, bị kick do admin khóa tài khoản).
     * Không gọi khi chính client chủ động {@link #close()}. Gọi trên luồng đọc nền, không phải luồng giao diện.
     */
    public void onDisconnected(Runnable listener) {
        disconnectListeners.add(listener);
    }

    /** Đăng ký nơi nhận các gói server tự đẩy (không phải trả lời 1 request) theo loại. */
    public void onPush(PacketType type, Consumer<Packet> listener) {
        pushListeners.put(type, listener);
    }

    private void sendPing() {
        try {
            writePacket(new Packet(PacketType.PING));
        } catch (IOException e) {
            // Mất kết nối: luồng đọc sẽ phát hiện và dừng; không cần làm gì thêm ở đây.
        }
    }

    private void readLoop() {
        try {
            while (running) {
                Packet p = (Packet) in.readObject();
                dispatch(p);
            }
        } catch (EOFException | SocketException e) {
            // server đóng kết nối, coi như bình thường khi dừng client
        } catch (IOException | ClassNotFoundException | ClassCastException e) {
            // mất kết nối hoặc gói không hợp lệ: dừng luồng đọc
        } finally {
            running = false;
            // Đánh thức mọi request đang chờ ngay, khỏi phải đợi hết timeout 10 giây.
            IOException lost = new IOException("Mất kết nối tới server");
            for (CompletableFuture<Packet> f : pending.values()) {
                f.completeExceptionally(lost);
            }
            pending.clear();
            if (!closedByUser) {
                for (Runnable l : disconnectListeners) {
                    try {
                        l.run();
                    } catch (RuntimeException ignored) {
                        // listener giao diện lỗi không được làm hỏng việc dọn dẹp
                    }
                }
            }
        }
    }

    private void dispatch(Packet p) {
        if (p == null || p.type == null) {
            return;
        }
        if (p.requestId != null) {
            CompletableFuture<Packet> future = pending.remove(p.requestId);
            if (future != null) {
                future.complete(p);
                return;
            }
        }
        Consumer<Packet> listener = pushListeners.get(p.type);
        if (listener != null) {
            // Chạy trên luồng riêng: listener (ví dụ giải mã tin) có thể gọi lại sendAndWait
            // (ví dụ GET_PUBLIC_KEY) — nếu chạy ngay trên luồng đọc này sẽ tự khóa chính mình,
            // vì future đó chỉ được hoàn tất khi luồng đọc tiếp tục đọc gói tiếp theo.
            pushDispatcher.execute(() -> listener.accept(p));
        }
    }

    /** Ghi một gói; đồng bộ hóa vì luồng heartbeat và luồng gọi {@link #send} có thể ghi cùng lúc. */
    private synchronized void writePacket(Packet p) throws IOException {
        out.writeObject(p);
        out.flush();
        out.reset(); // tránh ObjectOutputStream cache đối tượng cũ, giống ClientHandler phía server
    }

    @Override
    public void close() {
        closedByUser = true;
        running = false;
        if (heartbeat != null) {
            heartbeat.shutdownNow();
        }
        if (pushDispatcher != null) {
            pushDispatcher.shutdownNow();
        }
        for (CompletableFuture<Packet> f : pending.values()) {
            f.cancel(false);
        }
        pending.clear();
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
                // đóng khi dọn dẹp, không cần báo lỗi
            }
        }
        if (readerThread != null) {
            readerThread.interrupt();
        }
    }

    /**
     * Nếu {@link #TRUSTSTORE_PATH_ENV} được cấu hình thì chỉ tin cậy đúng chứng chỉ trong đó
     * (dùng cho chứng chỉ tự ký của server demo). Nếu không, dùng truststore mặc định của JVM.
     */
    private static SSLSocketFactory createSslSocketFactory() throws IOException, GeneralSecurityException {
        String truststorePath = System.getenv(TRUSTSTORE_PATH_ENV);
        if (truststorePath == null || truststorePath.isEmpty()) {
            return (SSLSocketFactory) SSLSocketFactory.getDefault();
        }
        String password = System.getenv(TRUSTSTORE_PASSWORD_ENV);
        if (password == null || password.isEmpty()) {
            throw new IllegalStateException("Thiếu biến môi trường " + TRUSTSTORE_PASSWORD_ENV);
        }
        KeyStore trustStore = KeyStore.getInstance("PKCS12");
        try (InputStream in = new FileInputStream(truststorePath)) {
            trustStore.load(in, password.toCharArray());
        }
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(trustStore);
        SSLContext ctx = SSLContext.getInstance("TLSv1.3");
        ctx.init(null, tmf.getTrustManagers(), null);
        return ctx.getSocketFactory();
    }
}
