package com.hr.messenger.client;

import com.hr.messenger.crypto.KeyStoreManager;
import com.hr.messenger.server.ChatServer;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Scanner;

/**
 * Điểm khởi chạy client dạng console (tạm thời, chưa có giao diện Swing).
 *
 * <p>Dùng để demo/test luồng đăng nhập + gửi/nhận tin qua {@link ClientSession} trước khi
 * các màn hình NetBeans ({@code LoginFrame}, {@code ChatFrame}, {@code AdminFrame}) sẵn sàng.</p>
 *
 * <p>Lệnh hỗ trợ sau khi đăng nhập:</p>
 * <ul>
 *   <li>{@code /send <user> <nội dung>} — gửi tin đã mã hóa tới {@code user}</li>
 *   <li>{@code /history <user>} — xem lại lịch sử chat với {@code user}</li>
 *   <li>{@code /logout} — đăng xuất rồi thoát</li>
 * </ul>
 */
public final class ClientMain {

    private ClientMain() {
    }

    public static void main(String[] args) throws Exception {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : ChatServer.DEFAULT_PORT;
        Path keysDir = Paths.get(System.getProperty("user.home"), ".hr-messenger", "keys");

        try (ChatClient chatClient = new ChatClient(host, port);
             Scanner scanner = new Scanner(System.in)) {
            chatClient.connect();
            ClientSession session = new ClientSession(chatClient, new KeyStoreManager(keysDir));
            session.onIncomingMessage(msg ->
                    System.out.println("\n[tin mới] " + msg.from() + ": " + msg.text()));

            dangNhapHoacDangKy(session, scanner);
            System.out.println("Đăng nhập thành công: " + session.getUsername()
                    + " (" + session.getRole() + ")");

            vongLapLenh(session, scanner);
        }
    }

    private static void dangNhapHoacDangKy(ClientSession session, Scanner scanner) throws Exception {
        while (!session.isLoggedIn()) {
            System.out.print("Tên đăng nhập: ");
            String user = scanner.nextLine().trim();
            System.out.print("Mật khẩu: ");
            char[] password = scanner.nextLine().toCharArray();

            System.out.print("Tài khoản mới? (y/N): ");
            String answer = scanner.nextLine().trim();
            try {
                if (answer.equalsIgnoreCase("y")) {
                    session.register(user, password);
                    System.out.println("Đăng ký thành công, đang đăng nhập...");
                }
                session.login(user, password);
            } catch (Exception e) {
                System.out.println("Lỗi: " + e.getMessage());
            }
        }
    }

    private static void vongLapLenh(ClientSession session, Scanner scanner) {
        System.out.println("Gõ /send <user> <nội dung>, /history <user> hoặc /logout");
        while (session.isLoggedIn()) {
            System.out.print("> ");
            if (!scanner.hasNextLine()) {
                break;
            }
            String line = scanner.nextLine();
            if (line.isBlank()) {
                continue;
            }
            try {
                xuLyLenh(session, line);
            } catch (Exception e) {
                System.out.println("Lỗi: " + e.getMessage());
            }
        }
    }

    private static void xuLyLenh(ClientSession session, String line) throws Exception {
        if (line.equals("/logout")) {
            session.logout();
            System.out.println("Đã đăng xuất.");
            return;
        }
        if (line.startsWith("/send ")) {
            String rest = line.substring("/send ".length());
            int sep = rest.indexOf(' ');
            if (sep < 0) {
                System.out.println("Cú pháp: /send <user> <nội dung>");
                return;
            }
            String to = rest.substring(0, sep);
            String text = rest.substring(sep + 1);
            session.sendMessage(to, text);
            System.out.println("Đã gửi tới " + to);
            return;
        }
        if (line.startsWith("/history ")) {
            String other = line.substring("/history ".length()).trim();
            List<ClientSession.ChatMessage> history = session.getHistory(other);
            for (ClientSession.ChatMessage msg : history) {
                System.out.println("[" + msg.from() + " -> " + msg.to() + "] " + msg.text());
            }
            return;
        }
        System.out.println("Lệnh không hợp lệ. Gõ /send <user> <nội dung>, /history <user> hoặc /logout");
    }
}
