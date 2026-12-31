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
import java.util.HashMap;
import java.util.Map;

/** Xử lý một client: đọc gói -> kiểm quyền -> làm việc -> trả lời. */
public class ClientHandler implements Runnable {
    private static final int MAX_BODY = 20_000; // giới hạn kích thước bản mã
    private static final int HISTORY_LIMIT = 200;
    private static final int AUDIT_LIMIT = 200;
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
            reply(p, Packet.error(user != null && user.getRole() == Role.HR_ADMIN
                    ? "Tài khoản quản trị không nhắn tin được" : "Bạn không có quyền thực hiện thao tác này"));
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
            case ADMIN_AUDIT_LOG -> onAdminAuditLog(p);
            case DEPT_LIST, DEPT_MEMBERS, DEPT_CREATE, DEPT_SET_HEAD, DEPT_ADD_MEMBER, DEPT_REMOVE_MEMBER,
                    SEND_DEPT_MESSAGE, GET_DEPT_HISTORY -> onDepartment(p);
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
            deliverDepartmentBacklog(acc);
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
            server.broadcast(new Packet(PacketType.DEPT_CHANGED)); // từ giờ người này nhận được tin phòng ban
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
        if (target.getRole() == Role.HR_ADMIN) {
            reply(p, Packet.error("Tài khoản quản trị không nhận tin nhắn"));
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

    /** Chỉ HR_ADMIN / HR_BOSS (đã kiểm ở AccessControl): khóa/mở khóa tài khoản; khóa thì kick phiên đang mở ngay. */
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
        if (target.getRole() == Role.HR_BOSS && user.getRole() != Role.HR_ADMIN) {
            reply(p, Packet.error("Không thể khóa tài khoản sếp"));
            return;
        }
        boolean changed = target.isLocked() != locked;
        target.setLocked(locked);
        server.users().update(target);
        if (locked) {
            server.kick(target.getUsername());
        }
        if (changed) {
            audit(locked ? "Khóa tài khoản" : "Mở khóa tài khoản", target.getUsername());
            // Để danh sách người dùng của mọi người cập nhật ngay, kể cả khi người bị khóa đang offline.
            broadcastUserStatus(target.getUsername(), false);
        }
        reply(p, Packet.ok(locked ? "Đã khóa " + target.getUsername() : "Đã mở khóa " + target.getUsername()));
    }

    /** Chỉ HR_ADMIN / HR_BOSS (đã kiểm ở AccessControl): đổi vai trò; luật chi tiết ở DepartmentService. */
    private void onAdminSetRole(Packet p) {
        UserAccount target = p.to == null ? null : server.users().findByUsername(p.to);
        if (target == null) {
            reply(p, Packet.error("Không có người dùng " + p.to));
            return;
        }
        Role role;
        try {
            role = Role.valueOf(p.extra.get("role"));
        } catch (IllegalArgumentException | NullPointerException e) {
            reply(p, Packet.error("Vai trò không hợp lệ"));
            return;
        }
        Role before = target.getRole();
        try {
            server.departments().changeRole(user, target, role);
        } catch (DepartmentService.DepartmentException e) {
            reply(p, Packet.error(e.getMessage()));
            return;
        }
        if (before != role) {
            audit("Đổi vai trò " + before + " → " + role, target.getUsername());
        }
        reply(p, Packet.ok("Đã đổi vai trò " + target.getUsername() + " thành " + role));
        server.broadcast(new Packet(PacketType.DEPT_CHANGED)); // phòng của sếp gồm mọi quản lí
    }

    private void onAdminAuditLog(Packet p) {
        Packet r = new Packet(PacketType.ADMIN_AUDIT_LOG);
        for (AuditEntry e : server.audit().recent(AUDIT_LIMIT)) {
            Packet item = new Packet();
            item.from = e.actor();
            item.to = e.target();
            item.text = e.action();
            item.timestamp = e.timestamp();
            r.items.add(item);
        }
        reply(p, r);
    }

    /**
     * Ghi nhật ký cho một thao tác quản trị ĐÃ làm xong. Ghi lỗi thì chỉ cảnh báo ở server: trả ERROR lúc này
     * sẽ làm người dùng tưởng thao tác chưa có hiệu lực.
     */
    private void audit(String action, String target) {
        try {
            server.audit().save(new AuditEntry(user.getUsername(), action, target, System.currentTimeMillis()));
        } catch (RuntimeException e) {
            ChatServer.log("CẢNH BÁO: không ghi được nhật ký quản trị (" + user.getUsername() + ", " + action + ", "
                    + target + "); đã chạy lại schema.sql chưa?");
        }
    }

    private String departmentName(long id) {
        Department d = server.departments().dao().findById(id);
        return d == null ? "?" : d.name();
    }

    /** Tên chuẩn trong CSDL (client có thể gõ khác hoa/thường hoặc thừa khoảng trắng). */
    private String canonicalName(String typed) {
        UserAccount u = server.users().findByUsername(typed.strip());
        return u == null ? typed.strip() : u.getUsername();
    }

    // ------------------------------------------------------------------ phòng ban

    private void onDepartment(Packet p) {
        try {
            DepartmentService depts = server.departments();
            switch (p.type) {
                case DEPT_LIST -> onDeptList(p);
                case DEPT_MEMBERS -> onDeptMembers(p);
                case SEND_DEPT_MESSAGE -> onSendDeptMessage(p);
                case GET_DEPT_HISTORY -> onGetDeptHistory(p);
                case DEPT_CREATE -> {
                    Department d = depts.create(user, p.text, p.to);
                    audit("Tạo phòng " + d.name() + ", chỉ định trưởng phòng", d.head());
                    deptChanged(p, "Đã tạo phòng " + d.name(), d.id());
                }
                case DEPT_SET_HEAD -> {
                    Department before = depts.dao().findById(deptId(p));
                    depts.setHead(user, deptId(p), p.to);
                    audit("Chỉ định trưởng phòng " + before.name(), canonicalName(p.to));
                    if (before.head() != null) {
                        audit("Thôi trưởng phòng " + before.name() + ", về nhân viên", before.head());
                    }
                    deptChanged(p, "Đã đổi trưởng phòng", deptId(p));
                }
                case DEPT_ADD_MEMBER -> {
                    depts.addMember(user, deptId(p), p.to);
                    audit("Thêm vào phòng " + departmentName(deptId(p)), canonicalName(p.to));
                    deptChanged(p, "Đã thêm " + p.to, deptId(p));
                }
                case DEPT_REMOVE_MEMBER -> {
                    depts.removeMember(user, deptId(p), p.to);
                    audit("Xóa khỏi phòng " + departmentName(deptId(p)), canonicalName(p.to));
                    deptChanged(p, "Đã xóa " + p.to + " khỏi phòng", deptId(p));
                }
                default -> throw new IllegalStateException("Gói không thuộc nhóm phòng ban: " + p.type);
            }
        } catch (DepartmentService.StaleMembersException e) {
            Packet err = Packet.error(e.getMessage());
            err.extra.put("staleMembers", "true");
            reply(p, err);
        } catch (DepartmentService.DepartmentException e) {
            reply(p, Packet.error(e.getMessage()));
        }
    }

    private static long deptId(Packet p) throws DepartmentService.DepartmentException {
        try {
            return Long.parseLong(p.extra.get("dept"));
        } catch (NumberFormatException e) {
            throw new DepartmentService.DepartmentException("Thiếu phòng ban");
        }
    }

    private void deptChanged(Packet request, String text, long id) {
        Packet ok = Packet.ok(text);
        ok.extra.put("dept", String.valueOf(id));
        reply(request, ok);
        server.broadcast(new Packet(PacketType.DEPT_CHANGED));
    }

    private void onDeptList(Packet p) {
        Packet r = new Packet(PacketType.DEPT_LIST);
        for (Department d : server.departments().visibleTo(user)) {
            Packet item = new Packet();
            item.text = d.name();
            item.extra.put("dept", String.valueOf(d.id()));
            item.extra.put("head", d.head() == null ? "" : d.head());
            item.extra.put("bossRoom", String.valueOf(d.bossRoom()));
            item.extra.put("member", String.valueOf(server.departments().isMember(d, user)));
            item.extra.put("manageable", String.valueOf(server.departments().canManage(d, user)));
            r.items.add(item);
        }
        reply(p, r);
    }

    private void onDeptMembers(Packet p) throws DepartmentService.DepartmentException {
        Packet r = new Packet(PacketType.DEPT_MEMBERS);
        for (UserAccount u : server.departments().membersFor(user, deptId(p))) {
            Packet item = new Packet();
            item.from = u.getUsername();
            item.extra.put("role", u.getRole().name());
            item.extra.put("online", String.valueOf(server.isOnline(u.getUsername())));
            item.extra.put("publicKey", u.hasNoPublicKey() ? "" : u.getPublicKey());
            r.items.add(item);
        }
        reply(p, r);
    }

    private void onSendDeptMessage(Packet p) throws DepartmentService.DepartmentException {
        String sig = p.extra.get(MessageCrypto.SIG_KEY);
        if (p.body == null || p.body.isEmpty() || p.body.length() > MAX_BODY || sig == null) {
            throw new DepartmentService.DepartmentException("Tin nhắn không hợp lệ");
        }
        Map<String, String> keys = new HashMap<>();
        for (Packet item : p.items) {
            keys.put(item.to, item.body);
        }
        DepartmentMessage m = server.departments().post(user, deptId(p), p.body, sig, keys);
        // Trả lời người gửi trước, đẩy sau: một người nhận mạng chậm không làm người gửi phải chờ.
        Packet ok = Packet.ok("Đã gửi");
        ok.extra.put("id", String.valueOf(m.id));
        ok.timestamp = m.timestamp;
        reply(p, ok);
        for (String member : m.keys.keySet()) {
            if (!member.equals(m.sender)) {
                pushDepartmentMessage(m, member);
            }
        }
    }

    private void pushDepartmentMessage(DepartmentMessage m, String member) {
        if (server.deliver(member, toPacket(m, member))) {
            server.departments().dao().markDelivered(m.id, member);
        }
    }

    private void deliverDepartmentBacklog(UserAccount acc) {
        for (DepartmentMessage m : server.departments().undelivered(acc)) {
            pushDepartmentMessage(m, acc.getUsername());
        }
    }

    private void onGetDeptHistory(Packet p) throws DepartmentService.DepartmentException {
        Packet r = new Packet(PacketType.DEPT_HISTORY);
        for (DepartmentMessage m : server.departments().history(user, deptId(p), HISTORY_LIMIT)) {
            r.items.add(toPacket(m, user.getUsername()));
        }
        reply(p, r);
    }

    private static Packet toPacket(DepartmentMessage m, String reader) {
        Packet p = new Packet(PacketType.INCOMING_DEPT_MESSAGE);
        p.from = m.sender;
        p.body = m.body;
        p.keyForRecipient = m.keys.get(reader);
        p.extra.put(MessageCrypto.SIG_KEY, m.sig);
        p.extra.put("dept", String.valueOf(m.departmentId));
        p.extra.put("id", String.valueOf(m.id));
        p.timestamp = m.timestamp;
        return p;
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
