package com.hr.messenger.client;

import com.hr.messenger.common.Packet;
import com.hr.messenger.common.PacketType;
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
import java.security.KeyStore;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLServerSocketFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Test tích hợp nhẹ: dựng một server TLS tối thiểu (tự phản hồi PING -> OK, giống
 * {@code ClientHandler}) để kiểm tra {@link ChatClient} kết nối và dispatch đúng.
 * Không dùng {@code ChatServer} thật vì lớp đó đọc keystore từ biến môi trường cố định.
 */
class ChatClientTest {

    private SSLServerSocket serverSocket;
    private Thread acceptThread;
    private volatile boolean serverRunning;

    @BeforeEach
    void khoiDongServerTlsToiThieu(@TempDir Path tempDir) throws Exception {
        Path keystorePath = tempDir.resolve("test-server.p12");
        char[] password = "test-keystore-pass".toCharArray();
        taoKeystoreTuKy(keystorePath, password);

        System.setProperty("javax.net.ssl.trustStore", keystorePath.toString());
        System.setProperty("javax.net.ssl.trustStorePassword", new String(password));

        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        try (InputStream in = java.nio.file.Files.newInputStream(keystorePath)) {
            keyStore.load(in, password);
        }
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(keyStore, password);
        SSLContext ctx = SSLContext.getInstance("TLSv1.3");
        ctx.init(kmf.getKeyManagers(), null, null);
        SSLServerSocketFactory factory = ctx.getServerSocketFactory();
        serverSocket = (SSLServerSocket) factory.createServerSocket(0);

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
        System.clearProperty("javax.net.ssl.trustStore");
        System.clearProperty("javax.net.ssl.trustStorePassword");
    }

    @Test
    void ketNoiToiServerDangChayThiNhanDuocOk() throws Exception {
        try (ChatClient client = new ChatClient("127.0.0.1", serverSocket.getLocalPort())) {
            client.connect();
            assertTrue(client.isConnected());

            Packet reply = client.sendAndWait(new Packet(PacketType.PING), 5_000);

            assertEquals(PacketType.OK, reply.type);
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

    private void phucVuMotClient(Socket s) {
        try (s) {
            ObjectOutputStream out = new ObjectOutputStream(s.getOutputStream());
            out.flush();
            ObjectInputStream in = new ObjectInputStream(s.getInputStream());
            while (true) {
                Packet p = (Packet) in.readObject();
                if (p.type == PacketType.PING) {
                    Packet ok = Packet.ok("pong");
                    ok.requestId = p.requestId;
                    out.writeObject(ok);
                    out.flush();
                    out.reset();
                }
            }
        } catch (IOException | ClassNotFoundException e) {
            // client ngắt kết nối, bình thường khi test kết thúc
        }
    }
}
