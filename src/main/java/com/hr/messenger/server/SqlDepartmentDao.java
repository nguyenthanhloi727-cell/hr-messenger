package com.hr.messenger.server;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** DAO phòng ban dùng JDBC với SQL Server (các bảng {@code department*} trong schema.sql). */
public class SqlDepartmentDao implements DepartmentDao {

    /** SQL Server: vi phạm PRIMARY KEY / UNIQUE. */
    private static final int SQL_ERROR_CONSTRAINT_UNIQUE = 2627;
    private static final int SQL_ERROR_UNIQUE_INDEX = 2601;

    private final String url;
    private final String dbUsername;
    private final String dbPassword;

    public SqlDepartmentDao(String url, String dbUsername, String dbPassword) {
        this.url = url;
        this.dbUsername = dbUsername;
        this.dbPassword = dbPassword;
    }

    /** Đọc chuỗi nối từ các biến môi trường khai báo ở {@link SqlUserDao}. */
    public static SqlDepartmentDao fromEnv() {
        return new SqlDepartmentDao(SqlUserDao.requireEnv(SqlUserDao.DB_URL_ENV),
                SqlUserDao.requireEnv(SqlUserDao.DB_USERNAME_ENV),
                SqlUserDao.requireEnv(SqlUserDao.DB_PASSWORD_ENV));
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url, dbUsername, dbPassword);
    }

    private static RuntimeException loi(String viec, SQLException e) {
        return new RuntimeException("Không " + viec + " trong CSDL (đã chạy lại schema.sql bản mới chưa?)", e);
    }

    private static boolean isDuplicateKey(SQLException e) {
        return e.getErrorCode() == SQL_ERROR_CONSTRAINT_UNIQUE || e.getErrorCode() == SQL_ERROR_UNIQUE_INDEX;
    }

    @Override
    public Department create(String name, String head, boolean bossRoom) {
        try (Connection c = connect()) {
            c.setAutoCommit(false);
            try {
                long id;
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO departments (name, head, boss_room) VALUES (?, ?, ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, name);
                    ps.setString(2, head);
                    ps.setBoolean(3, bossRoom);
                    ps.executeUpdate();
                    id = generatedId(ps);
                }
                if (head != null) {
                    insertMember(c, id, head);
                }
                c.commit();
                return new Department(id, name, head, bossRoom);
            } catch (SQLException e) {
                c.rollback();
                if (isDuplicateKey(e)) {
                    return null;
                }
                throw e;
            }
        } catch (SQLException e) {
            throw loi("tạo được phòng ban", e);
        }
    }

    @Override
    public Department findById(long id) {
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(
                "SELECT id, name, head, boss_room FROM departments WHERE id = ?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapDepartment(rs) : null;
            }
        } catch (SQLException e) {
            throw loi("đọc được phòng ban", e);
        }
    }

    @Override
    public List<Department> findAll() {
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(
                "SELECT id, name, head, boss_room FROM departments ORDER BY id"); ResultSet rs = ps.executeQuery()) {
            List<Department> r = new ArrayList<>();
            while (rs.next()) {
                r.add(mapDepartment(rs));
            }
            return r;
        } catch (SQLException e) {
            throw loi("đọc được danh sách phòng ban", e);
        }
    }

    @Override
    public void setHead(long departmentId, String username) {
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(
                "UPDATE departments SET head = ? WHERE id = ?")) {
            ps.setString(1, username);
            ps.setLong(2, departmentId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw loi("đổi được trưởng phòng", e);
        }
    }

    @Override
    public Long departmentOf(String username) {
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(
                "SELECT department_id FROM department_members WHERE username = ?")) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : null;
            }
        } catch (SQLException e) {
            throw loi("đọc được phòng của user", e);
        }
    }

    @Override
    public List<String> members(long departmentId) {
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(
                "SELECT username FROM department_members WHERE department_id = ? ORDER BY username")) {
            ps.setLong(1, departmentId);
            List<String> r = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    r.add(rs.getString(1));
                }
            }
            return r;
        } catch (SQLException e) {
            throw loi("đọc được thành viên phòng", e);
        }
    }

    @Override
    public boolean addMember(long departmentId, String username) {
        try (Connection c = connect()) {
            insertMember(c, departmentId, username);
            return true;
        } catch (SQLException e) {
            if (isDuplicateKey(e)) {
                return false;
            }
            throw loi("thêm được thành viên", e);
        }
    }

    private static void insertMember(Connection c, long departmentId, String username) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO department_members (username, department_id) VALUES (?, ?)")) {
            ps.setString(1, username);
            ps.setLong(2, departmentId);
            ps.executeUpdate();
        }
    }

    @Override
    public void removeMember(long departmentId, String username) {
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(
                "DELETE FROM department_members WHERE department_id = ? AND username = ?")) {
            ps.setLong(1, departmentId);
            ps.setString(2, username);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw loi("xóa được thành viên", e);
        }
    }

    /** Tin và toàn bộ khóa ghi trong một transaction: không để tin thiếu khóa của ai đó. */
    @Override
    public void saveMessage(DepartmentMessage m) {
        try (Connection c = connect()) {
            c.setAutoCommit(false);
            try {
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO department_messages (department_id, sender, body, sig, ts) VALUES (?, ?, ?, ?, ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    ps.setLong(1, m.departmentId);
                    ps.setString(2, m.sender);
                    ps.setString(3, m.body);
                    ps.setString(4, m.sig);
                    ps.setLong(5, m.timestamp);
                    ps.executeUpdate();
                    m.id = generatedId(ps);
                }
                try (PreparedStatement ps = c.prepareStatement("INSERT INTO department_message_keys "
                        + "(message_id, username, wrapped_key, delivered) VALUES (?, ?, ?, ?)")) {
                    for (Map.Entry<String, String> k : m.keys.entrySet()) {
                        ps.setLong(1, m.id);
                        ps.setString(2, k.getKey());
                        ps.setString(3, k.getValue());
                        ps.setBoolean(4, k.getKey().equals(m.sender));
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
                c.commit();
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw loi("lưu được tin phòng ban", e);
        }
    }

    @Override
    public List<DepartmentMessage> history(long departmentId, String username, int limit) {
        String sql = "SELECT TOP (?) m.id, m.department_id, m.sender, m.body, m.sig, m.ts, k.wrapped_key "
                + "FROM department_messages m JOIN department_message_keys k ON k.message_id = m.id "
                + "WHERE m.department_id = ? AND k.username = ? ORDER BY m.id DESC";
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, limit);
            ps.setLong(2, departmentId);
            ps.setString(3, username);
            List<DepartmentMessage> r = readMessages(ps, username);
            Collections.reverse(r); // cũ trước, mới sau
            return r;
        } catch (SQLException e) {
            throw loi("đọc được lịch sử phòng ban", e);
        }
    }

    @Override
    public List<DepartmentMessage> undelivered(String username) {
        String sql = "SELECT m.id, m.department_id, m.sender, m.body, m.sig, m.ts, k.wrapped_key "
                + "FROM department_messages m JOIN department_message_keys k ON k.message_id = m.id "
                + "WHERE k.username = ? AND k.delivered = 0 ORDER BY m.id";
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, username);
            return readMessages(ps, username);
        } catch (SQLException e) {
            throw loi("đọc được tin phòng ban chưa gửi", e);
        }
    }

    @Override
    public void markDelivered(long messageId, String username) {
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(
                "UPDATE department_message_keys SET delivered = 1 WHERE message_id = ? AND username = ?")) {
            ps.setLong(1, messageId);
            ps.setString(2, username);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw loi("đánh dấu được tin phòng ban đã gửi", e);
        }
    }

    private static long generatedId(PreparedStatement ps) throws SQLException {
        try (ResultSet keys = ps.getGeneratedKeys()) {
            if (!keys.next()) {
                throw new SQLException("CSDL không trả về id vừa tạo");
            }
            return keys.getLong(1);
        }
    }

    private static Department mapDepartment(ResultSet rs) throws SQLException {
        return new Department(rs.getLong("id"), rs.getString("name"), rs.getString("head"), rs.getBoolean("boss_room"));
    }

    private static List<DepartmentMessage> readMessages(PreparedStatement ps, String username) throws SQLException {
        List<DepartmentMessage> r = new ArrayList<>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                DepartmentMessage m = new DepartmentMessage();
                m.id = rs.getLong("id");
                m.departmentId = rs.getLong("department_id");
                m.sender = rs.getString("sender");
                m.body = rs.getString("body");
                m.sig = rs.getString("sig");
                m.timestamp = rs.getLong("ts");
                m.keys.put(username, rs.getString("wrapped_key"));
                r.add(m);
            }
        }
        return r;
    }
}
