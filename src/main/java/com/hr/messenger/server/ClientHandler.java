package com.hr.messenger.server;

import com.hr.messenger.common.Packet;
import com.hr.messenger.common.PacketType;
import com.hr.messenger.common.Role;
import com.hr.messenger.crypto.MessageCrypto;
import java.io.EOFException;
import java.io.IOException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;

/** Xử lý một client: đọc gói -> kiểm quyền -> làm việc -> trả lời. */
public class ClientHandler implements Runnable {
    private static final int MAX_BODY = 20_000; // giới hạn kích thước bản mã
    private static final int HISTORY_LIMIT = 200;
    /**
     * Client gửi PING mỗi 15-30 giây; nếu quá thời gian này không nhận được gói nào
     * (kể cả PING) thì coi như mất kết nối, đóng socket và đặt offline.
     */
    private static final int SO_TIMEOUT_MS = 90_000;

    private final Socket socket;
    private final ChatServer server;
    private ObjectOutputStream out;
    private UserAccount user; // null cho tới khi đăng nhập thành công

    public ClientHandler(Socket socket, ChatServer server) {
        this.socket = socket;
        this.server = server;
    }

    @Override
    public void run() {
        try (socket) {
            socket.setSoTimeout(SO_TIMEOUT_MS);
            out = new ObjectOutputStream(socket.getOutputStream());
            out.flush();
            ObjectInputStream in = new ObjectInputStream(socket.getInputStream());
            // Chỉ cho giải tuần tự hóa các lớp của mình + java.lang/java.util (chống tấn công deserialization).
            in.setObjectInputFilter(ObjectInputFilter.Config.createFilter(
                    "com.hr.messenger.common.*;java.lang.*;java.util.*;maxdepth=10;!*"));
            while (true) {
                Packet p = (Packet) in.readObject();
                try {
                    handle(p);
                } catch (RuntimeException e) {
                    // Lỗi CSDL / gói sai cấu trúc: trả lỗi cho đúng yêu cầu này, không để chết cả phiên.
                    ChatServer.log("lỗi xử lý " + (p == null ? "?" : p.type) + ": " + e.getClass().getSimpleName());
                    reply(p, Packet.error("Lỗi máy chủ, thử lại sau"));
                }
            }
        } catch (SocketTimeoutException e) {
            // quá SO_TIMEOUT_MS không nhận được gói nào (kể cả PING) -> coi như mất kết nối
            ChatServer.log((user != null ? user.getUsername() : "client") + " hết thời gian chờ, ngắt kết nối");
        } catch (EOFException | SocketException e) {
            // client ngắt kết nối, bình thường
        } catch (IOException | ClassNotFoundException | ClassCastException e) {
            ChatServer.log("lỗi client: " + e.getClass().getSimpleName());
        } finally {
            if (user != null) {
                // Chỉ báo offline nếu đây vẫn là phiên đang online (phiên cũ bị đăng nhập nơi khác đè thì không báo).
                if (server.markOffline(user.getUsername(), this)) {
                    broadcastUserStatus(user.getUsername(), false);
                }
                ChatServer.log(user.getUsername() + " offline");
            }
        }
    }

    private void handle(Packet p) {
        if (p == null || p.type == null) {
            send(Packet.error("Gói tin không hợp lệ"));
            return;
        }
        if (p.type == PacketType.PING) {
            // Heartbeat: cho phép bất kỳ lúc nào (kể cả chưa đăng nhập), không qua AccessControl.
            reply(p, Packet.ok("pong"));
            return;
        }
        if (user != null && p.type != PacketType.LOGOUT) {
            // Đọc lại từ CSDL mỗi gói: đổi vai trò / khóa tài khoản có hiệu lực ngay, không chờ đăng nhập lại.
            UserAccount fresh = server.users().findByUsername(user.getUsername());
            if (fresh == null || fresh.isLocked()) {
                disconnect();
                return;
            }
            user = fresh;
        }
        if (!AccessControl.isAllowed(user == null ? null : user.getRole(), p.type)) {
            reply(p, Packet.error("Bạn không có quyền thực hiện thao tác này"));
            return;
        }
        switch (p.type) {
            case REGISTER -> onRegister(p);
            case LOGIN -> onLogin(p);
            case LOGOUT -> onLogout(p);
            case GET_PUBLIC_KEY -> onGetPublicKey(p);
            case SET_PUBLIC_KEY -> onSetPublicKey(p);
            case SEND_MESSAGE -> onSendMessage(p);
            case GET_HISTORY -> onGetHistory(p);
            case USER_LIST -> onUserList(p);
            case ADMIN_LOCK_USER -> onAdminLockUser(p);
            case ADMIN_SET_ROLE -> onAdminSetRole(p);
            default -> reply(p, Packet.error("Loại gói không hỗ trợ"));
        }
    }

    private void onRegister(Packet p) {
        try {
            server.auth().register(p.from, p.body == null ? null : p.body.toCharArray(), p.extra.get("publicKey"));
            reply(p, Packet.ok("Đăng ký thành công"));
        } catch (AuthService.AuthException e) {
            reply(p, Packet.error(e.getMessage()));
        }
    }

    private void onLogin(Packet p) {
        try {
            UserAccount acc = server.auth().login(p.from, p.body == null ? null : p.body.toCharArray());
            this.user = acc;
            server.markOnline(acc.getUsername(), this);
            Packet ok = Packet.ok("Đăng nhập thành công");
            ok.extra.put("role", acc.getRole().name());
            ok.extra.put("username", acc.getUsername());
            ok.extra.put("publicKey", acc.getPublicKey());
            reply(p, ok);
            deliverBacklog(acc.getUsername());
            broadcastUserStatus(acc.getUsername(), true);
            ChatServer.log(acc.getUsername() + " online");
        } catch (AuthService.AuthException e) {
            reply(p, Packet.error(e.getMessage()));
        }
    }

    private void onLogout(Packet p) {
        if (user != null) {
            String username = user.getUsername();
            server.markOffline(username, this);
            user = null;
            broadcastUserStatus(username, false);
        }
        reply(p, Packet.ok("Đã đăng xuất"));
    }

    /** Gửi bù các tin đã lưu lúc {@code username} offline (delivered=false), rồi đánh dấu đã gửi xong. */
    private void deliverBacklog(String username) {
        for (StoredMessage m : server.messages().undelivered(username)) {
            if (server.deliver(username, toPacket(m, PacketType.INCOMING_MESSAGE))) {
                server.messages().markDelivered(m.id);
            }
        }
    }

    /** Báo cho những user khác đang online biết {@code username} vừa online/offline. */
    private void broadcastUserStatus(String username, boolean online) {
        Packet status = new Packet(PacketType.USER_STATUS);
        status.from = username;
        status.extra.put("online", String.valueOf(online));
        for (UserAccount u : server.users().findAll()) {
            if (!u.getUsername().equals(username)) {
                server.deliver(u.getUsername(), status);
            }
        }
    }

    private void onSetPublicKey(Packet p) {
        try {
            server.auth().setPublicKeyIfMissing(user, p.extra.get("publicKey"));
            reply(p, Packet.ok("Đã lưu khóa công khai"));
        } catch (AuthService.AuthException e) {
            reply(p, Packet.error(e.getMessage()));
        }
    }

    private void onGetPublicKey(Packet p) {
        UserAccount target = p.to == null ? null : server.users().findByUsername(p.to);
        if (target == null || target.hasNoPublicKey()) {
            reply(p, Packet.error("Không có người dùng " + p.to + " hoặc người đó chưa có khóa công khai"));
            return;
        }
        Packet r = new Packet(PacketType.PUBLIC_KEY);
        r.to = target.getUsername();
        r.extra.put("publicKey", target.getPublicKey());
        reply(p, r);
    }

    private void onSendMessage(Packet p) {
        UserAccount target = p.to == null ? null : server.users().findByUsername(p.to);
        if (target == null || target.isLocked()) {
            reply(p, Packet.error("Người nhận không tồn tại hoặc đã bị khóa"));
            return;
        }
        if (p.body == null || p.body.isEmpty() || p.body.length() > MAX_BODY
                || p.keyForSender == null || p.keyForRecipient == null) {
            reply(p, Packet.error("Tin nhắn không hợp lệ"));
            return;
        }
        StoredMessage m = new StoredMessage();
        m.sender = user.getUsername();          // lấy từ phiên đăng nhập, KHÔNG tin p.from của client
        m.recipient = target.getUsername();
        m.body = p.body;
        m.keyForSender = p.keyForSender;
        m.keyForRecipient = p.keyForRecipient;
        m.sig = p.extra.get(MessageCrypto.SIG_KEY);
        m.timestamp = System.currentTimeMillis();
        m.delivered = false; // chỉ đặt true sau khi đẩy được tới người nhận, xem bên dưới
        server.messages().save(m);

        Packet in = toPacket(m, PacketType.INCOMING_MESSAGE);
        boolean delivered = server.deliver(target.getUsername(), in);
        if (delivered) {
            server.messages().markDelivered(m.id);
        }
        reply(p, Packet.ok(delivered ? "Đã gửi" : "Đã lưu, người nhận đang offline"));
    }

    private void onGetHistory(Packet p) {
        if (p.to == null) {
            reply(p, Packet.error("Thiếu người đối thoại"));
            return;
        }
        // Chỉ trả cuộc trò chuyện của CHÍNH người đang đăng nhập với p.to.
        Packet r = new Packet(PacketType.HISTORY);
        r.to = p.to;
        for (StoredMessage m : server.messages().history(user.getUsername(), p.to, HISTORY_LIMIT)) {
            r.items.add(toPacket(m, PacketType.INCOMING_MESSAGE));
        }
        reply(p, r);
    }

    private void onUserList(Packet p) {
        Packet r = new Packet(PacketType.USER_LIST);
        for (UserAccount u : server.users().findAll()) {
            Packet item = new Packet();
            item.from = u.getUsername();
            item.extra.put("role", u.getRole().name());
            item.extra.put("online", String.valueOf(server.isOnline(u.getUsername())));
            item.extra.put("locked", String.valueOf(u.isLocked()));
            r.items.add(item);
        }
        reply(p, r);
    }

    /** Chỉ HR_ADMIN (đã kiểm ở AccessControl): khóa/mở khóa tài khoản; khóa thì kick phiên đang mở ngay. */
    private void onAdminLockUser(Packet p) {
        UserAccount target = p.to == null ? null : server.users().findByUsername(p.to);
        boolean locked = Boolean.parseBoolean(p.extra.get("locked"));
        if (target == null) {
            reply(p, Packet.error("Không có người dùng " + p.to));
            return;
        }
        if (target.getUsername().equals(user.getUsername())) {
            reply(p, Packet.error("Không thể tự khóa chính mình"));
            return;
        }
        target.setLocked(locked);
        server.users().update(target);
        if (locked) {
            server.kick(target.getUsername());
        }
        reply(p, Packet.ok(locked ? "Đã khóa " + target.getUsername() : "Đã mở khóa " + target.getUsername()));
    }

    /** Chỉ HR_ADMIN (đã kiểm ở AccessControl): đổi vai trò tài khoản. */
    private void onAdminSetRole(Packet p) {
        UserAccount target = p.to == null ? null : server.users().findByUsername(p.to);
        if (target == null) {
            reply(p, Packet.error("Không có người dùng " + p.to));
            return;
        }
        if (target.getUsername().equals(user.getUsername())) {
            reply(p, Packet.error("Không thể tự đổi vai trò của chính mình"));
            return;
        }
        Role role;
        try {
            role = Role.valueOf(p.extra.get("role"));
        } catch (IllegalArgumentException | NullPointerException e) {
            reply(p, Packet.error("Vai trò không hợp lệ"));
            return;
        }
        target.setRole(role);
        server.users().update(target);
        reply(p, Packet.ok("Đã đổi vai trò " + target.getUsername() + " thành " + role));
    }

    private static Packet toPacket(StoredMessage m, PacketType type) {
        Packet p = new Packet(type);
        p.from = m.sender;
        p.to = m.recipient;
        p.body = m.body;
        p.keyForSender = m.keyForSender;
        p.keyForRecipient = m.keyForRecipient;
        p.extra.put(MessageCrypto.SIG_KEY, m.sig);
        p.timestamp = m.timestamp;
        return p;
    }

    /** Đóng socket ngay (dùng khi admin khóa tài khoản); vòng lặp đọc ở {@link #run} sẽ tự dọn dẹp (markOffline). */
    void disconnect() {
        try {
            socket.close();
        } catch (IOException ignored) {
            // đang kick, không cần báo lỗi
        }
    }

    /** Gửi gói trả lời, ghép requestId của gói yêu cầu để client khớp đúng với gói đã gửi. */
    private boolean reply(Packet request, Packet response) {
        response.requestId = request == null ? null : request.requestId;
        return send(response);
    }

    /** Gửi một gói cho client này (nhiều luồng có thể gọi cùng lúc nên synchronized). */
    synchronized boolean send(Packet p) {
        try {
            out.writeObject(p);
            out.flush();
            out.reset(); // tránh ObjectOutputStream cache đối tượng cũ
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
