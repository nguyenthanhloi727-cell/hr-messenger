package com.hr.messenger.client;

import com.hr.messenger.common.Packet;
import com.hr.messenger.common.PacketType;
import com.hr.messenger.common.Role;
import com.hr.messenger.crypto.CryptoException;
import com.hr.messenger.crypto.CryptoUtil;
import com.hr.messenger.crypto.KeyStoreManager;
import com.hr.messenger.crypto.MessageCrypto;

import java.io.IOException;
import java.security.KeyPair;
import java.security.PublicKey;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/**
 * Quản lý trạng thái đăng nhập của một phiên client: đăng ký/đăng nhập qua {@link ChatClient},
 * giữ cặp khóa RSA đã mở bằng {@link KeyStoreManager}, khóa công khai người khác (cache),
 * và gọi {@link MessageCrypto} để mã hóa/giải mã khi gửi/nhận tin.
 */
public class ClientSession {

    private static final long DEFAULT_TIMEOUT_MS = 10_000;
    /** Server giới hạn bản mã 20.000 ký tự Base64 (~14.000 byte bản rõ); chừa dư cho IV/tag GCM. */
    static final int MAX_PLAIN_BYTES = 14_000;
    /** Số lần gửi lại khi thành viên phòng ban đổi đúng lúc đang gửi. */
    private static final int MAX_SEND_ATTEMPTS = 3;

    private final ChatClient chatClient;
    private final KeyStoreManager keyStoreManager;
    private final Map<String, PublicKey> publicKeyCache = new ConcurrentHashMap<>();

    private volatile String username;
    private volatile Role role;
    private volatile KeyPair keyPair;
    private volatile Consumer<ChatMessage> incomingMessageListener;
    private volatile Consumer<DepartmentMessage> departmentMessageListener;
    private volatile Runnable departmentsChangedListener;
    private final List<Runnable> usersChangedListeners = new CopyOnWriteArrayList<>();

    /**
     * Tin server đẩy tới trước khi phiên sẵn sàng nhận (chưa đăng nhập xong hoặc giao diện chưa đăng ký
     * listener) — điển hình là tin gửi bù ngay sau LOGIN. Giữ lại ở đây rồi phát lại thay vì bỏ rơi.
     */
    private final Object deliveryLock = new Object();
    private final List<Packet> pendingIncoming = new ArrayList<>();
    private final List<Packet> pendingDepartment = new ArrayList<>();

    public ClientSession(ChatClient chatClient, KeyStoreManager keyStoreManager) {
        this.chatClient = chatClient;
        this.keyStoreManager = keyStoreManager;
        this.chatClient.onPush(PacketType.INCOMING_MESSAGE, p -> enqueuePush(pendingIncoming, p));
        this.chatClient.onPush(PacketType.INCOMING_DEPT_MESSAGE, p -> enqueuePush(pendingDepartment, p));
        this.chatClient.onPush(PacketType.DEPT_CHANGED, p -> fireUsersChanged());
        this.chatClient.onPush(PacketType.USER_STATUS, p -> fireUsersChanged());
    }

    public boolean isLoggedIn() {
        return username != null;
    }

    public String getUsername() {
        return username;
    }

    public Role getRole() {
        return role;
    }

    /**
     * Đăng ký tài khoản mới: sinh cặp khóa RSA trong bộ nhớ, gửi khóa công khai lên server, và CHỈ khi server
     * chấp nhận mới lưu khóa riêng (khóa bằng mật khẩu) xuống máy. Nếu server từ chối (ví dụ tên đã tồn tại)
     * thì không đụng tới file khóa riêng đang có trên máy.
     */
    public void register(String user, char[] password)
            throws IOException, InterruptedException, TimeoutException {
        KeyPair kp = CryptoUtil.newRsaKeyPair();
        Packet p = new Packet(PacketType.REGISTER);
        p.from = user;
        p.body = new String(password);
        p.extra.put("publicKey", CryptoUtil.encodePublicKey(kp.getPublic()));
        Packet reply = chatClient.sendAndWait(p, DEFAULT_TIMEOUT_MS);
        if (reply.type != PacketType.OK) {
            throw new IOException(reply.text != null ? reply.text : "Đăng ký thất bại");
        }
        keyStoreManager.save(user, kp.getPrivate(), password);
    }

    /** Đăng nhập: gửi LOGIN, nếu thành công mở khóa riêng đã lưu trên máy bằng mật khẩu vừa nhập. */
    public void login(String user, char[] password)
            throws IOException, InterruptedException, TimeoutException, CryptoException {
        Packet p = new Packet(PacketType.LOGIN);
        p.from = user;
        p.body = new String(password);
        Packet reply = chatClient.sendAndWait(p, DEFAULT_TIMEOUT_MS);
        if (reply.type != PacketType.OK) {
            throw new IOException(reply.text != null ? reply.text : "Đăng nhập thất bại");
        }
        try {
            this.keyPair = prepareKeyPair(user, password, reply.extra.get("publicKey"));
        } catch (IOException | CryptoException | InterruptedException | TimeoutException | RuntimeException e) {
            // Server đã coi mình online: báo đăng xuất để không kẹt phiên "ma" không dùng được.
            try {
                chatClient.sendAndWait(new Packet(PacketType.LOGOUT), DEFAULT_TIMEOUT_MS);
            } catch (IOException | InterruptedException | TimeoutException ignored) {
                // đang dọn dẹp sau lỗi, giữ nguyên lỗi gốc
            }
            throw e;
        }
        this.role = Role.valueOf(reply.extra.get("role"));
        // Server (SQL Server so khớp không phân biệt hoa/thường) trả tên chuẩn: dùng nó để nhận ra tin của chính mình.
        String canonical = reply.extra.get("username");
        this.username = canonical != null && !canonical.isEmpty() ? canonical : user;
        publicKeyCache.put(this.username, keyPair.getPublic());
        flushPendingIncoming();
    }

    /**
     * Lấy cặp khóa của {@code user} sau khi server chấp nhận đăng nhập. Tài khoản tạo sẵn (admin) chưa có khóa
     * công khai trên server: sinh (hoặc dùng lại file khóa trên máy) rồi gửi lên bằng SET_PUBLIC_KEY.
     * Ngược lại phải có file khóa riêng khớp với khóa công khai server đang giữ.
     */
    private KeyPair prepareKeyPair(String user, char[] password, String serverPublicKey)
            throws IOException, InterruptedException, TimeoutException, CryptoException {
        boolean serverHasKey = serverPublicKey != null && !serverPublicKey.isEmpty();
        if (!serverHasKey) {
            KeyPair kp;
            if (keyStoreManager.exists(user)) {
                kp = keyStoreManager.load(user, password);
            } else {
                kp = keyStoreManager.generateAndSave(user, password);
            }
            Packet set = new Packet(PacketType.SET_PUBLIC_KEY);
            set.extra.put("publicKey", CryptoUtil.encodePublicKey(kp.getPublic()));
            Packet r = chatClient.sendAndWait(set, DEFAULT_TIMEOUT_MS);
            if (r.type != PacketType.OK) {
                throw new IOException(r.text != null ? r.text : "Không đăng ký được khóa công khai");
            }
            return kp;
        }
        if (!keyStoreManager.exists(user)) {
            throw new IOException("Máy này chưa có khóa riêng của " + user
                    + " (tài khoản được đăng ký trên máy khác) nên không giải mã được tin nhắn.");
        }
        KeyPair kp = keyStoreManager.load(user, password);
        if (!CryptoUtil.encodePublicKey(kp.getPublic()).equals(serverPublicKey)) {
            throw new IOException("Khóa riêng trên máy không khớp khóa công khai của " + user
                    + " trên server (có thể đã bị ghi đè).");
        }
        return kp;
    }

    /** Báo khi kết nối tới server bị đứt ngoài ý muốn (server dừng, mất mạng, bị admin khóa/kick). */
    public void onDisconnected(Runnable listener) {
        chatClient.onDisconnected(listener);
    }

    /** Đóng hẳn kết nối (gọi sau {@link #logout()}, hoặc khi bỏ phiên) để không rò socket và luồng heartbeat. */
    public void close() {
        chatClient.close();
    }

    /** Đăng xuất, xóa trạng thái phiên (không xóa file khóa riêng đã lưu trên máy). */
    public void logout() throws IOException, InterruptedException, TimeoutException {
        if (!isLoggedIn()) {
            return;
        }
        chatClient.sendAndWait(new Packet(PacketType.LOGOUT), DEFAULT_TIMEOUT_MS);
        synchronized (deliveryLock) {
            username = null;
            role = null;
            keyPair = null;
            publicKeyCache.clear();
            pendingIncoming.clear();
            pendingDepartment.clear();
        }
    }

    /** Mã hóa và gửi một tin tới {@code to}; tự hỏi server lấy khóa công khai người nhận nếu chưa có trong cache. */
    public void sendMessage(String to, String plainText)
            throws IOException, InterruptedException, TimeoutException, CryptoException {
        requireLoggedIn();
        requireShortEnough(plainText);
        PublicKey recipientPub = publicKeyOf(to);
        Packet p = new Packet(PacketType.SEND_MESSAGE);
        p.to = to;
        MessageCrypto.encryptInto(p, plainText, keyPair.getPublic(), recipientPub, keyPair.getPrivate());
        Packet reply = chatClient.sendAndWait(p, DEFAULT_TIMEOUT_MS);
        if (reply.type != PacketType.OK) {
            throw new IOException(reply.text != null ? reply.text : "Gửi tin thất bại");
        }
    }

    /** Lấy lịch sử trò chuyện với {@code other} và giải mã từng tin trước khi trả về. */
    public List<ChatMessage> getHistory(String other)
            throws IOException, InterruptedException, TimeoutException, CryptoException {
        requireLoggedIn();
        Packet p = new Packet(PacketType.GET_HISTORY);
        p.to = other;
        Packet reply = chatClient.sendAndWait(p, DEFAULT_TIMEOUT_MS);
        if (reply.type != PacketType.HISTORY) {
            throw new IOException(reply.text != null ? reply.text : "Không lấy được lịch sử");
        }
        List<ChatMessage> result = new ArrayList<>();
        for (Packet item : reply.items) {
            try {
                result.add(decrypt(item));
            } catch (CryptoException e) {
                // Một tin hỏng/sai chữ ký không được làm mất cả lịch sử: hiện dòng báo thay cho tin đó.
                result.add(new ChatMessage(item.from, item.to, "[Không giải mã được tin này]", item.timestamp));
            }
        }
        return result;
    }

    /** Toàn bộ user kèm vai trò, trạng thái online, trạng thái khóa. */
    public List<UserInfo> listUsers() throws IOException, InterruptedException, TimeoutException {
        requireLoggedIn();
        Packet reply = chatClient.sendAndWait(new Packet(PacketType.USER_LIST), DEFAULT_TIMEOUT_MS);
        if (reply.type != PacketType.USER_LIST) {
            throw new IOException(reply.text != null ? reply.text : "Không lấy được danh sách người dùng");
        }
        List<UserInfo> result = new ArrayList<>();
        for (Packet item : reply.items) {
            result.add(new UserInfo(item.from, Role.valueOf(item.extra.get("role")),
                    Boolean.parseBoolean(item.extra.get("online")),
                    Boolean.parseBoolean(item.extra.get("locked"))));
        }
        return result;
    }

    // ------------------------------------------------------------------ phòng ban

    /** Các phòng ban mình thấy được (sếp thấy mọi phòng để quản lí, kể cả phòng không phải thành viên). */
    public List<DepartmentInfo> listDepartments() throws IOException, InterruptedException, TimeoutException {
        Packet reply = request(new Packet(PacketType.DEPT_LIST), PacketType.DEPT_LIST);
        List<DepartmentInfo> result = new ArrayList<>();
        for (Packet item : reply.items) {
            result.add(new DepartmentInfo(Long.parseLong(item.extra.get("dept")), item.text, item.extra.get("head"),
                    Boolean.parseBoolean(item.extra.get("bossRoom")),
                    Boolean.parseBoolean(item.extra.get("member")),
                    Boolean.parseBoolean(item.extra.get("manageable"))));
        }
        return result;
    }

    public List<DepartmentMember> departmentMembers(long departmentId)
            throws IOException, InterruptedException, TimeoutException {
        List<DepartmentMember> result = new ArrayList<>();
        for (Packet item : fetchMembers(departmentId)) {
            result.add(new DepartmentMember(item.from, Role.valueOf(item.extra.get("role")),
                    Boolean.parseBoolean(item.extra.get("online")), !item.extra.get("publicKey").isEmpty()));
        }
        return result;
    }

    /** Chỉ sếp: tạo phòng ban, {@code head} thành trưởng phòng. @return id phòng mới. */
    public long createDepartment(String name, String head) throws IOException, InterruptedException, TimeoutException {
        Packet p = new Packet(PacketType.DEPT_CREATE);
        p.text = name;
        p.to = head;
        return Long.parseLong(request(p, PacketType.OK).extra.get("dept"));
    }

    /** Chỉ sếp: đổi trưởng phòng. */
    public void setDepartmentHead(long departmentId, String head)
            throws IOException, InterruptedException, TimeoutException {
        request(departmentPacket(PacketType.DEPT_SET_HEAD, departmentId, head), PacketType.OK);
    }

    /** Sếp hoặc trưởng phòng đó. */
    public void addDepartmentMember(long departmentId, String user)
            throws IOException, InterruptedException, TimeoutException {
        request(departmentPacket(PacketType.DEPT_ADD_MEMBER, departmentId, user), PacketType.OK);
    }

    /** Sếp hoặc trưởng phòng đó. */
    public void removeDepartmentMember(long departmentId, String user)
            throws IOException, InterruptedException, TimeoutException {
        request(departmentPacket(PacketType.DEPT_REMOVE_MEMBER, departmentId, user), PacketType.OK);
    }

    /**
     * Nhắn một câu cho cả phòng. Khóa AES của tin được bọc riêng cho từng thành viên nên server không đọc được.
     * Người chưa đăng nhập lần nào thì chưa có khóa công khai, sẽ không đọc được tin này (xem
     * {@link DepartmentSendResult#unreachable()}).
     */
    public DepartmentSendResult sendDepartmentMessage(long departmentId, String plainText)
            throws IOException, InterruptedException, TimeoutException, CryptoException {
        requireLoggedIn();
        requireShortEnough(plainText);
        for (int attempt = 1;; attempt++) {
            Map<String, PublicKey> keys = new HashMap<>();
            List<String> unreachable = new ArrayList<>();
            for (Packet member : fetchMembers(departmentId)) {
                String encoded = member.extra.get("publicKey");
                if (encoded.isEmpty()) {
                    unreachable.add(member.from);
                    continue;
                }
                PublicKey known = publicKeyCache.get(member.from);
                if (known == null) {
                    known = CryptoUtil.decodePublicKey(encoded);
                    publicKeyCache.put(member.from, known);
                }
                keys.put(member.from, known);
            }
            Packet p = departmentPacket(PacketType.SEND_DEPT_MESSAGE, departmentId, null);
            MessageCrypto.encryptForDepartment(p, departmentId, plainText, keys, keyPair.getPrivate());
            Packet reply = chatClient.sendAndWait(p, DEFAULT_TIMEOUT_MS);
            if (reply.type == PacketType.OK) {
                return new DepartmentSendResult(new DepartmentMessage(Long.parseLong(reply.extra.get("id")),
                        departmentId, username, plainText, reply.timestamp), unreachable);
            }
            if (attempt == MAX_SEND_ATTEMPTS || !reply.extra.containsKey("staleMembers")) {
                throw new IOException(reply.text != null ? reply.text : "Gửi tin thất bại");
            }
        }
    }

    /** Lịch sử phòng ban, gồm các tin gửi từ lúc mình là thành viên. */
    public List<DepartmentMessage> getDepartmentHistory(long departmentId)
            throws IOException, InterruptedException, TimeoutException {
        Packet reply = request(departmentPacket(PacketType.GET_DEPT_HISTORY, departmentId, null),
                PacketType.DEPT_HISTORY);
        List<DepartmentMessage> result = new ArrayList<>();
        for (Packet item : reply.items) {
            try {
                result.add(decryptDepartment(item));
            } catch (CryptoException e) {
                result.add(new DepartmentMessage(Long.parseLong(item.extra.get("id")), departmentId, item.from,
                        "[Không giải mã được tin này]", item.timestamp));
            }
        }
        return result;
    }

    /** Nơi nhận tin phòng ban server đẩy tới, kể cả tin gửi bù sau khi đăng nhập. */
    public void onDepartmentMessage(Consumer<DepartmentMessage> listener) {
        this.departmentMessageListener = listener;
        flushPendingIncoming();
    }

    /** Báo khi phòng ban, thành viên, vai trò hoặc trạng thái online vừa đổi (chạy trên luồng nền). */
    public void onDepartmentsChanged(Runnable listener) {
        this.departmentsChangedListener = listener;
    }

    /** Báo khi có người online/offline, bị khóa/mở khóa hoặc đổi vai trò (chạy trên luồng nền). */
    public void onUsersChanged(Runnable listener) {
        usersChangedListeners.add(listener);
    }

    private void fireUsersChanged() {
        usersChangedListeners.forEach(Runnable::run);
        fireDepartmentsChanged();
    }

    private void fireDepartmentsChanged() {
        Runnable listener = departmentsChangedListener;
        if (listener != null) {
            listener.run();
        }
    }

    private List<Packet> fetchMembers(long departmentId) throws IOException, InterruptedException, TimeoutException {
        return request(departmentPacket(PacketType.DEPT_MEMBERS, departmentId, null), PacketType.DEPT_MEMBERS).items;
    }

    private static Packet departmentPacket(PacketType type, long departmentId, String to) {
        Packet p = new Packet(type);
        p.to = to;
        p.extra.put("dept", String.valueOf(departmentId));
        return p;
    }

    /** Gửi và chờ; phản hồi khác loại mong đợi thì ném lỗi kèm lý do server trả về. */
    private Packet request(Packet p, PacketType expected) throws IOException, InterruptedException, TimeoutException {
        requireLoggedIn();
        Packet reply = chatClient.sendAndWait(p, DEFAULT_TIMEOUT_MS);
        if (reply.type != expected) {
            throw new IOException(reply.text != null ? reply.text : "Máy chủ trả lời không hợp lệ");
        }
        return reply;
    }

    private DepartmentMessage decryptDepartment(Packet item) throws CryptoException {
        long departmentId = Long.parseLong(item.extra.get("dept"));
        try {
            String text = MessageCrypto.decryptFromDepartment(item, departmentId, keyPair.getPrivate(),
                    publicKeyOf(item.from));
            return new DepartmentMessage(Long.parseLong(item.extra.get("id")), departmentId, item.from, text,
                    item.timestamp);
        } catch (IOException | InterruptedException | TimeoutException e) {
            throw new CryptoException("Không lấy được khóa công khai của " + item.from, e);
        }
    }

    private static void requireShortEnough(String plainText) throws IOException {
        if (plainText.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_PLAIN_BYTES) {
            throw new IOException("Tin nhắn quá dài (tối đa khoảng " + MAX_PLAIN_BYTES / 1000 + " KB)");
        }
    }

    /** Chỉ HR_ADMIN: khóa/mở khóa {@code username}; nếu khóa, server kick ngay phiên đang mở của họ. */
    public void setUserLocked(String username, boolean locked)
            throws IOException, InterruptedException, TimeoutException {
        requireLoggedIn();
        Packet p = new Packet(PacketType.ADMIN_LOCK_USER);
        p.to = username;
        p.extra.put("locked", String.valueOf(locked));
        Packet reply = chatClient.sendAndWait(p, DEFAULT_TIMEOUT_MS);
        if (reply.type != PacketType.OK) {
            throw new IOException(reply.text != null ? reply.text : "Khóa/mở khóa thất bại");
        }
    }

    /** Chỉ HR_ADMIN: đổi vai trò của {@code username}. */
    public void setUserRole(String username, Role role)
            throws IOException, InterruptedException, TimeoutException {
        requireLoggedIn();
        Packet p = new Packet(PacketType.ADMIN_SET_ROLE);
        p.to = username;
        p.extra.put("role", role.name());
        Packet reply = chatClient.sendAndWait(p, DEFAULT_TIMEOUT_MS);
        if (reply.type != PacketType.OK) {
            throw new IOException(reply.text != null ? reply.text : "Đổi vai trò thất bại");
        }
    }

    /** Chỉ HR_ADMIN / HR_BOSS: nhật ký quản trị, mới nhất trước. */
    public List<AuditRecord> auditLog() throws IOException, InterruptedException, TimeoutException {
        List<AuditRecord> result = new ArrayList<>();
        for (Packet item : request(new Packet(PacketType.ADMIN_AUDIT_LOG), PacketType.ADMIN_AUDIT_LOG).items) {
            result.add(new AuditRecord(item.from, item.text, item.to, item.timestamp));
        }
        return result;
    }

    /** Fingerprint (SHA-256) khóa công khai của chính mình, để hiển thị cho người đối thoại đối chiếu. */
    public String ownFingerprint() {
        requireLoggedIn();
        return KeyStoreManager.fingerprint(keyPair.getPublic());
    }

    /** Fingerprint (SHA-256) khóa công khai của {@code user}; tự hỏi server lấy khóa nếu chưa có trong cache. */
    public String peerFingerprint(String user)
            throws IOException, InterruptedException, TimeoutException, CryptoException {
        requireLoggedIn();
        return KeyStoreManager.fingerprint(publicKeyOf(user));
    }

    /** Đăng ký nơi nhận tin mới server đẩy tới (đã giải mã sẵn) khi mình đang online. */
    public void onIncomingMessage(Consumer<ChatMessage> listener) {
        this.incomingMessageListener = listener;
        flushPendingIncoming();
    }

    private void enqueuePush(List<Packet> queue, Packet p) {
        synchronized (deliveryLock) {
            queue.add(p); // luôn xếp hàng rồi mới phát, để giữ đúng thứ tự với tin đang chờ
            deliverPendingLocked();
        }
    }

    /**
     * Phát lại các tin đã giữ khi cả hai điều kiện (đã đăng nhập, đã có listener) đều thỏa. Chạy trên luồng riêng
     * vì giải mã có thể phải hỏi server lấy khóa công khai — không được chặn luồng giao diện đang gọi vào đây.
     */
    private void flushPendingIncoming() {
        Thread t = new Thread(() -> {
            synchronized (deliveryLock) {
                deliverPendingLocked();
            }
        }, "client-session-flush-incoming");
        t.setDaemon(true);
        t.start();
    }

    /** Gọi khi đã giữ {@link #deliveryLock}: nếu phiên sẵn sàng thì giải mã và đưa từng tin lên listener theo thứ tự. */
    private void deliverPendingLocked() {
        drainLocked(pendingIncoming, incomingMessageListener, this::decrypt);
        drainLocked(pendingDepartment, departmentMessageListener, this::decryptDepartment);
    }

    private interface Decryptor<T> {
        T decrypt(Packet p) throws CryptoException;
    }

    private <T> void drainLocked(List<Packet> queue, Consumer<T> listener, Decryptor<T> decryptor) {
        if (listener == null || !isLoggedIn()) {
            return;
        }
        while (!queue.isEmpty()) {
            Packet p = queue.remove(0);
            try {
                listener.accept(decryptor.decrypt(p));
            } catch (CryptoException e) {
                // tin không giải mã được (sai chữ ký / dữ liệu hỏng): bỏ qua, không đưa lên giao diện
            }
        }
    }

    private ChatMessage decrypt(Packet item) throws CryptoException {
        boolean iAmSender = username.equals(item.from);
        try {
            PublicKey senderPub = iAmSender ? keyPair.getPublic() : publicKeyOf(item.from);
            String text = MessageCrypto.decrypt(item, keyPair.getPrivate(), iAmSender, senderPub);
            return new ChatMessage(item.from, item.to, text, item.timestamp);
        } catch (IOException | InterruptedException | TimeoutException e) {
            throw new CryptoException("Không lấy được khóa công khai của " + item.from, e);
        }
    }

    /** Khóa công khai của {@code user}, lấy từ cache hoặc hỏi server nếu chưa có. */
    private PublicKey publicKeyOf(String user)
            throws IOException, InterruptedException, TimeoutException, CryptoException {
        PublicKey cached = publicKeyCache.get(user);
        if (cached != null) {
            return cached;
        }
        Packet req = new Packet(PacketType.GET_PUBLIC_KEY);
        req.to = user;
        Packet reply = chatClient.sendAndWait(req, DEFAULT_TIMEOUT_MS);
        String publicKeyBase64 = reply.extra.get("publicKey");
        if (reply.type != PacketType.PUBLIC_KEY || publicKeyBase64 == null) {
            throw new IOException(reply.text != null ? reply.text : "Không lấy được khóa công khai của " + user);
        }
        PublicKey pub = CryptoUtil.decodePublicKey(publicKeyBase64);
        publicKeyCache.put(user, pub);
        return pub;
    }

    private void requireLoggedIn() {
        if (!isLoggedIn()) {
            throw new IllegalStateException("Chưa đăng nhập");
        }
    }

    /** Một tin đã giải mã xong, dùng để hiển thị trên giao diện. */
    public record ChatMessage(String from, String to, String text, long timestamp) {
    }

    /**
     * @param member     mình có trong phòng (đọc/nhắn được) hay không.
     * @param manageable mình được thêm/xóa thành viên phòng này hay không.
     */
    public record DepartmentInfo(long id, String name, String head, boolean bossRoom, boolean member,
            boolean manageable) {
    }

    /** @param hasKey false = chưa đăng nhập lần nào nên chưa nhận được tin mã hóa. */
    public record DepartmentMember(String username, Role role, boolean online, boolean hasKey) {
    }

    /** Một tin phòng ban đã giải mã; {@code id} tăng dần theo thứ tự gửi. */
    public record DepartmentMessage(long id, long departmentId, String from, String text, long timestamp) {
    }

    public record DepartmentSendResult(DepartmentMessage message, List<String> unreachable) {
    }

    /** Thông tin một user, dùng để hiển thị trong {@code ChatFrame} và {@code AdminFrame}. */
    public record UserInfo(String username, Role role, boolean online, boolean locked) {
    }

    /** Một dòng nhật ký quản trị: {@code actor} đã làm {@code action} với {@code target}. */
    public record AuditRecord(String actor, String action, String target, long timestamp) {
    }
}
