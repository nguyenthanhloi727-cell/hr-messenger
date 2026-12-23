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

/** DAO lịch sử tin nhắn dùng JDBC với SQL Server (bảng {@code messages} trong schema.sql). */
public class SqlMessageDao implements MessageDao {

    private final String url;
    private final String dbUsername;
    private final String dbPassword;

    public SqlMessageDao(String url, String dbUsername, String dbPassword) {
        this.url = url;
        this.dbUsername = dbUsername;
        this.dbPassword = dbPassword;
    }

    /** Đọc chuỗi nối từ các biến môi trường khai báo ở {@link SqlUserDao}. */
    public static SqlMessageDao fromEnv() {
        return new SqlMessageDao(SqlUserDao.requireEnv(SqlUserDao.DB_URL_ENV),
                SqlUserDao.requireEnv(SqlUserDao.DB_USERNAME_ENV),
                SqlUserDao.requireEnv(SqlUserDao.DB_PASSWORD_ENV));
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url, dbUsername, dbPassword);
    }

    @Override
    public void save(StoredMessage m) {
        String sql = "INSERT INTO messages (sender, recipient, body, key_for_sender, key_for_recipient, sig, ts) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, m.sender);
            ps.setString(2, m.recipient);
            ps.setString(3, m.body);
            ps.setString(4, m.keyForSender);
            ps.setString(5, m.keyForRecipient);
            ps.setString(6, m.sig);
            ps.setLong(7, m.timestamp);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    m.id = keys.getLong(1);
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Không lưu được tin nhắn vào CSDL", e);
        }
    }

    @Override
    public List<StoredMessage> history(String userA, String userB, int limit) {
        String sql = "SELECT TOP (?) id, sender, recipient, body, key_for_sender, key_for_recipient, sig, ts "
                + "FROM messages WHERE (sender = ? AND recipient = ?) OR (sender = ? AND recipient = ?) "
                + "ORDER BY ts DESC, id DESC";
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, limit);
            ps.setString(2, userA);
            ps.setString(3, userB);
            ps.setString(4, userB);
            ps.setString(5, userA);
            List<StoredMessage> result = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(mapRow(rs));
                }
            }
            Collections.reverse(result); // cũ trước, mới sau
            return result;
        } catch (SQLException e) {
            throw new RuntimeException("Không đọc được lịch sử tin nhắn từ CSDL", e);
        }
    }

    private StoredMessage mapRow(ResultSet rs) throws SQLException {
        StoredMessage m = new StoredMessage();
        m.id = rs.getLong("id");
        m.sender = rs.getString("sender");
        m.recipient = rs.getString("recipient");
        m.body = rs.getString("body");
        m.keyForSender = rs.getString("key_for_sender");
        m.keyForRecipient = rs.getString("key_for_recipient");
        m.sig = rs.getString("sig");
        m.timestamp = rs.getLong("ts");
        return m;
    }
}
