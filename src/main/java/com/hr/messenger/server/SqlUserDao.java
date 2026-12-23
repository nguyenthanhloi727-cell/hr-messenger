package com.hr.messenger.server;

import com.hr.messenger.common.Role;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * DAO người dùng dùng JDBC với SQL Server (bảng {@code users} trong schema.sql).
 * Mở một kết nối mới cho mỗi lần gọi; quy mô đồ án nhỏ nên không cần connection pool.
 *
 * <p>Giới hạn hiện tại: {@link UserAccount} chưa có getter cho thời điểm hết khóa tạm
 * (locked_until_millis), nên {@link #update} không ghi lại cột này và bản ghi đọc lên
 * (findByUsername/findAll) luôn coi như không bị khóa tạm. Cột vẫn có sẵn trong bảng để
 * dùng khi nối DAO này với AuthService/ChatServer (xem task HR-10 trong PROGRESS.md).
 */
public class SqlUserDao implements UserDao {

    /** Tên biến môi trường chứa thông tin kết nối SQL Server. */
    public static final String DB_URL_ENV = "HR_DB_URL";
    public static final String DB_USERNAME_ENV = "HR_DB_USERNAME";
    public static final String DB_PASSWORD_ENV = "HR_DB_PASSWORD";

    /** SQL Server: vi phạm ràng buộc PRIMARY KEY hoặc UNIQUE INDEX. */
    private static final int SQL_ERROR_PRIMARY_KEY_VIOLATION = 2627;
    private static final int SQL_ERROR_UNIQUE_INDEX_VIOLATION = 2601;

    private final String url;
    private final String dbUsername;
    private final String dbPassword;

    public SqlUserDao(String url, String dbUsername, String dbPassword) {
        this.url = url;
        this.dbUsername = dbUsername;
        this.dbPassword = dbPassword;
    }

    /** Đọc chuỗi nối từ {@link #DB_URL_ENV}/{@link #DB_USERNAME_ENV}/{@link #DB_PASSWORD_ENV}. */
    public static SqlUserDao fromEnv() {
        return new SqlUserDao(requireEnv(DB_URL_ENV), requireEnv(DB_USERNAME_ENV), requireEnv(DB_PASSWORD_ENV));
    }

    static String requireEnv(String name) {
        String value = System.getenv(name);
        if (value == null || value.isEmpty()) {
            throw new IllegalStateException("Thiếu biến môi trường " + name);
        }
        return value;
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url, dbUsername, dbPassword);
    }

    @Override
    public boolean insert(UserAccount user) {
        String sql = "INSERT INTO users (username, password_hash, role, public_key, locked, failed_attempts, "
                + "locked_until_millis) VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, user.getUsername());
            ps.setString(2, user.getPasswordHash());
            ps.setString(3, user.getRole().name());
            ps.setString(4, user.getPublicKey());
            ps.setBoolean(5, user.isLocked());
            ps.setInt(6, user.getFailedAttempts());
            ps.setLong(7, 0L);
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            if (isDuplicateKey(e)) {
                return false;
            }
            throw new RuntimeException("Không thêm được user vào CSDL", e);
        }
    }

    @Override
    public UserAccount findByUsername(String username) {
        String sql = "SELECT username, password_hash, role, public_key, locked, failed_attempts "
                + "FROM users WHERE username = ?";
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Không đọc được user từ CSDL", e);
        }
    }

    @Override
    public List<UserAccount> findAll() {
        String sql = "SELECT username, password_hash, role, public_key, locked, failed_attempts FROM users";
        List<UserAccount> result = new ArrayList<>();
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.add(mapRow(rs));
            }
            return result;
        } catch (SQLException e) {
            throw new RuntimeException("Không đọc được danh sách user từ CSDL", e);
        }
    }

    @Override
    public long count() {
        String sql = "SELECT COUNT(*) FROM users";
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        } catch (SQLException e) {
            throw new RuntimeException("Không đếm được số user trong CSDL", e);
        }
    }

    @Override
    public void update(UserAccount user) {
        String sql = "UPDATE users SET role = ?, locked = ?, failed_attempts = ? WHERE username = ?";
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, user.getRole().name());
            ps.setBoolean(2, user.isLocked());
            ps.setInt(3, user.getFailedAttempts());
            ps.setString(4, user.getUsername());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Không cập nhật được user trong CSDL", e);
        }
    }

    private UserAccount mapRow(ResultSet rs) throws SQLException {
        UserAccount user = new UserAccount(rs.getString("username"), rs.getString("password_hash"),
                Role.valueOf(rs.getString("role")), rs.getString("public_key"));
        user.setLocked(rs.getBoolean("locked"));
        int failedAttempts = rs.getInt("failed_attempts");
        for (int i = 0; i < failedAttempts; i++) {
            user.incrementFailedAttempts();
        }
        return user;
    }

    private boolean isDuplicateKey(SQLException e) {
        return e.getErrorCode() == SQL_ERROR_PRIMARY_KEY_VIOLATION || e.getErrorCode() == SQL_ERROR_UNIQUE_INDEX_VIOLATION;
    }
}
