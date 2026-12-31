package com.hr.messenger.server;

import com.hr.messenger.common.Role;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Luật phòng ban và vai trò (mục 6 PLAN.md). Mọi thao tác đổi thành viên/vai trò và lưu tin đều synchronized
 * để danh sách người nhận của một tin luôn khớp với thành viên đúng lúc lưu.
 */
public class DepartmentService {
    /** Lỗi nghiệp vụ, thông báo hiển thị thẳng cho người dùng. */
    public static class DepartmentException extends Exception {
        public DepartmentException(String message) {
            super(message);
        }
    }

    /** Danh sách khóa client gửi lên không còn khớp thành viên hiện tại: client nên lấy lại danh sách rồi gửi lại. */
    public static class StaleMembersException extends DepartmentException {
        public StaleMembersException() {
            super("Danh sách thành viên vừa thay đổi, hãy gửi lại");
        }
    }

    static final String BOSS_ROOM_NAME = "Ban quản lí";
    private static final int MAX_NAME = 50;
    /** Khóa AES bọc RSA dài 344 ký tự Base64 với RSA-2048, 684 với RSA-4096. */
    private static final int MAX_WRAPPED_KEY = 1024;

    private final UserDao users;
    private final DepartmentDao dao;

    public DepartmentService(UserDao users, DepartmentDao dao) {
        this.users = users;
        this.dao = dao;
        if (dao.findAll().stream().noneMatch(Department::bossRoom)) {
            dao.create(BOSS_ROOM_NAME, null, true);
        }
    }

    DepartmentDao dao() { return dao; }

    // ------------------------------------------------------------------ xem

    /** Sếp và admin quản lí toàn bộ phòng ban. */
    private static boolean managesAll(UserAccount u) {
        return u.getRole() == Role.HR_BOSS || u.getRole() == Role.HR_ADMIN;
    }

    /** Phòng người này được thấy: phòng mình thuộc về; riêng sếp và admin thấy mọi phòng để quản lí. */
    public synchronized List<Department> visibleTo(UserAccount actor) {
        List<Department> r = new ArrayList<>();
        for (Department d : dao.findAll()) {
            if (managesAll(actor) || isMember(d, actor)) {
                r.add(d);
            }
        }
        return r;
    }

    public synchronized boolean isMember(Department d, UserAccount u) {
        if (d.bossRoom()) {
            return u.getRole() == Role.HR_BOSS || u.getRole() == Role.HR_MANAGER;
        }
        Long own = dao.departmentOf(u.getUsername());
        return own != null && own == d.id();
    }

    /** Sếp và admin quản lí mọi phòng, trưởng phòng quản lí phòng mình; phòng của sếp tự động nên không ai sửa tay. */
    public boolean canManage(Department d, UserAccount actor) {
        return !d.bossRoom() && (managesAll(actor) || actor.getUsername().equals(d.head()));
    }

    public synchronized List<UserAccount> membersFor(UserAccount actor, long id) throws DepartmentException {
        Department d = require(id);
        if (!managesAll(actor) && !isMember(d, actor) && !canManage(d, actor)) {
            throw new DepartmentException("Bạn không thuộc phòng ban này");
        }
        return members(d);
    }

    private List<UserAccount> members(Department d) {
        List<UserAccount> r = new ArrayList<>();
        if (d.bossRoom()) {
            for (UserAccount u : users.findAll()) {
                if (isMember(d, u)) {
                    r.add(u);
                }
            }
        } else {
            for (String name : dao.members(d.id())) {
                UserAccount u = users.findByUsername(name);
                if (u != null) {
                    r.add(u);
                }
            }
        }
        return r;
    }

    // ------------------------------------------------------------------ quản lí phòng

    /** Sếp hoặc admin tạo phòng, không giới hạn số lượng. Người được chọn làm trưởng phòng tự động thành quản lí. */
    public synchronized Department create(UserAccount actor, String rawName, String headName)
            throws DepartmentException {
        requireTop(actor);
        String name = rawName == null ? "" : rawName.strip();
        if (name.isEmpty() || name.length() > MAX_NAME || name.chars().anyMatch(Character::isISOControl)) {
            throw new DepartmentException("Tên phòng ban từ 1 đến " + MAX_NAME + " ký tự");
        }
        for (Department d : dao.findAll()) {
            if (d.name().equalsIgnoreCase(name)) {
                throw new DepartmentException("Đã có phòng ban tên " + d.name());
            }
        }
        UserAccount head = requireCandidate(headName);
        if (dao.departmentOf(head.getUsername()) != null) {
            throw new DepartmentException(head.getUsername() + " đã thuộc một phòng ban khác");
        }
        Department d = dao.create(name, head.getUsername(), false);
        if (d == null) {
            throw new DepartmentException("Tên phòng đã tồn tại hoặc trưởng phòng đã thuộc phòng khác");
        }
        saveRole(head, Role.HR_MANAGER);
        return d;
    }

    /** Sếp hoặc admin đổi trưởng phòng; người cũ ở lại phòng với vai trò nhân viên. */
    public synchronized void setHead(UserAccount actor, long id, String headName) throws DepartmentException {
        requireTop(actor);
        Department d = requireNormal(id);
        UserAccount head = requireCandidate(headName);
        if (head.getUsername().equals(d.head())) {
            throw new DepartmentException(head.getUsername() + " đang là trưởng phòng này");
        }
        Long own = dao.departmentOf(head.getUsername());
        if (own != null && own != id) {
            throw new DepartmentException(head.getUsername() + " đã thuộc một phòng ban khác");
        }
        if (own == null) {
            dao.addMember(id, head.getUsername());
        }
        dao.setHead(id, head.getUsername());
        saveRole(head, Role.HR_MANAGER);
        UserAccount old = d.head() == null ? null : users.findByUsername(d.head());
        if (old != null) {
            saveRole(old, Role.HR_STAFF);
        }
    }

    public synchronized void addMember(UserAccount actor, long id, String username) throws DepartmentException {
        Department d = requireManageable(actor, id);
        UserAccount u = requireUser(username);
        if (u.getRole() != Role.HR_STAFF) {
            throw new DepartmentException("Chỉ thêm được tài khoản nhân viên; mỗi phòng có một quản lí là trưởng phòng");
        }
        if (!dao.addMember(d.id(), u.getUsername())) {
            throw new DepartmentException(u.getUsername() + " đã thuộc một phòng ban");
        }
    }

    public synchronized void removeMember(UserAccount actor, long id, String username) throws DepartmentException {
        Department d = requireManageable(actor, id);
        UserAccount u = requireUser(username);
        if (u.getUsername().equals(d.head())) {
            throw new DepartmentException("Không xóa được trưởng phòng; hãy đổi trưởng phòng trước");
        }
        Long own = dao.departmentOf(u.getUsername());
        if (own == null || own != id) {
            throw new DepartmentException(u.getUsername() + " không thuộc phòng này");
        }
        dao.removeMember(id, u.getUsername());
    }

    /** Đổi vai trò theo lệnh của sếp hoặc admin. Không ai được đổi thành/đổi khỏi vai trò sếp. */
    public synchronized void changeRole(UserAccount actor, UserAccount target, Role role) throws DepartmentException {
        if (target.getUsername().equals(actor.getUsername())) {
            throw new DepartmentException("Không thể tự đổi vai trò của chính mình");
        }
        if (target.getRole() == Role.HR_BOSS || role == Role.HR_BOSS) {
            throw new DepartmentException("Không đổi được vai trò sếp");
        }
        if (role != target.getRole() && dao.departmentOf(target.getUsername()) != null) {
            throw new DepartmentException(target.getUsername()
                    + " đang thuộc phòng ban: hãy đổi trưởng phòng hoặc xóa khỏi phòng trước");
        }
        saveRole(target, role);
    }

    // ------------------------------------------------------------------ nhắn tin

    /**
     * Lưu một tin phòng ban. Client phải gửi đủ khóa cho mọi thành viên đã có khóa công khai, không thiếu ai;
     * khóa thừa (người vừa bị xóa khỏi phòng) bị từ chối luôn để họ không đọc được tin.
     */
    public synchronized DepartmentMessage post(UserAccount sender, long id, String body, String sig,
            Map<String, String> keys) throws DepartmentException {
        Department d = require(id);
        if (!isMember(d, sender)) {
            throw new DepartmentException("Bạn không thuộc phòng ban này");
        }
        Map<String, String> expected = new HashMap<>();
        for (UserAccount u : members(d)) {
            if (!u.hasNoPublicKey()) {
                String key = keys.get(u.getUsername());
                if (key == null) {
                    throw new StaleMembersException();
                }
                if (key.isEmpty() || key.length() > MAX_WRAPPED_KEY) {
                    throw new DepartmentException("Tin nhắn không hợp lệ");
                }
                expected.put(u.getUsername(), key);
            }
        }
        if (expected.size() != keys.size()) {
            throw new StaleMembersException();
        }
        DepartmentMessage m = new DepartmentMessage();
        m.departmentId = id;
        m.sender = sender.getUsername();
        m.body = body;
        m.sig = sig;
        m.timestamp = System.currentTimeMillis();
        m.keys = expected;
        dao.saveMessage(m);
        return m;
    }

    public synchronized List<DepartmentMessage> history(UserAccount actor, long id, int limit)
            throws DepartmentException {
        if (!isMember(require(id), actor)) {
            throw new DepartmentException("Bạn không thuộc phòng ban này nên không xem được tin nhắn");
        }
        return dao.history(id, actor.getUsername(), limit);
    }

    /** Tin còn nợ của người vừa đăng nhập; bỏ qua phòng họ không còn thuộc về. */
    public synchronized List<DepartmentMessage> undelivered(UserAccount u) {
        List<DepartmentMessage> r = new ArrayList<>();
        for (DepartmentMessage m : dao.undelivered(u.getUsername())) {
            Department d = dao.findById(m.departmentId);
            if (d != null && isMember(d, u)) {
                r.add(m);
            }
        }
        return r;
    }

    // ------------------------------------------------------------------ kiểm tra

    private Department require(long id) throws DepartmentException {
        Department d = dao.findById(id);
        if (d == null) {
            throw new DepartmentException("Không có phòng ban này");
        }
        return d;
    }

    private Department requireNormal(long id) throws DepartmentException {
        Department d = require(id);
        if (d.bossRoom()) {
            throw new DepartmentException("Phòng " + d.name() + " tự động gồm sếp và mọi quản lí, không sửa tay");
        }
        return d;
    }

    private Department requireManageable(UserAccount actor, long id) throws DepartmentException {
        Department d = requireNormal(id);
        if (!canManage(d, actor)) {
            throw new DepartmentException("Chỉ sếp, admin hoặc trưởng phòng này được thêm/xóa thành viên");
        }
        return d;
    }

    private static void requireTop(UserAccount actor) throws DepartmentException {
        if (!managesAll(actor)) {
            throw new DepartmentException("Chỉ sếp hoặc admin được thực hiện thao tác này");
        }
    }

    private UserAccount requireUser(String username) throws DepartmentException {
        UserAccount u = username == null || username.isBlank() ? null : users.findByUsername(username.strip());
        if (u == null) {
            throw new DepartmentException("Không có người dùng " + username);
        }
        return u;
    }

    private UserAccount requireCandidate(String username) throws DepartmentException {
        UserAccount u = requireUser(username);
        if (u.getRole() != Role.HR_MANAGER && u.getRole() != Role.HR_STAFF) {
            throw new DepartmentException("Trưởng phòng phải là quản lí hoặc nhân viên");
        }
        return u;
    }

    private void saveRole(UserAccount u, Role role) {
        if (u.getRole() != role) {
            u.setRole(role);
            users.update(u);
        }
    }
}
