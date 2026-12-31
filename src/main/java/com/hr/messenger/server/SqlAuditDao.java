package com.hr.messenger.server;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** DAO nhật ký quản trị dùng JDBC với SQL Server (bảng {@code admin_audit} trong schema.sql). */
public class SqlAuditDao implements AuditDao {

    private final String url;
    private final String dbUsername;
    private final String dbPassword;

    public SqlAuditDao(String url, String dbUsername, String dbPassword) {
        this.url = url;
        this.dbUsername = dbUsername;
        this.dbPassword = dbPassword;
    }

    /** Đọc chuỗi nối từ các biến môi trường khai báo ở {@link SqlUserDao}. */
    public static SqlAuditDao fromEnv() {
        return new SqlAuditDao(SqlUserDao.requireEnv(SqlUserDao.DB_URL_ENV),
                SqlUserDao.requireEnv(SqlUserDao.DB_USERNAME_ENV),
                SqlUserDao.requireEnv(SqlUserDao.DB_PASSWORD_ENV));
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url, dbUsername, dbPassword);
    }

    @Override
    public void save(AuditEntry e) {
        String sql = "INSERT INTO admin_audit (actor, action, target, ts) VALUES (?, ?, ?, ?)";
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, e.actor());
            ps.setString(2, e.action());
            ps.setString(3, e.target());
            ps.setLong(4, e.timestamp());
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw new RuntimeException("Không ghi được nhật ký quản trị vào CSDL", ex);
        }
    }

    @Override
    public List<AuditEntry> recent(int limit) {
        String sql = "SELECT TOP (?) actor, action, target, ts FROM admin_audit ORDER BY id DESC";
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, limit);
            List<AuditEntry> result = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(new AuditEntry(rs.getString("actor"), rs.getString("action"),
                            rs.getString("target"), rs.getLong("ts")));
                }
            }
            return result;
        } catch (SQLException ex) {
            throw new RuntimeException("Không đọc được nhật ký quản trị từ CSDL", ex);
        }
    }
}
