package com.hr.messenger.server;

import java.util.List;

/**
 * Truy cập dữ liệu người dùng. Hiện có InMemoryUserDao để chạy thử.
 * TODO: viết JdbcUserDao (MySQL/SQLite...) implements UserDao rồi đổi trong ChatServer.
 */
public interface UserDao {
    /** @return false nếu tên đã tồn tại. */
    boolean insert(UserAccount user);

    UserAccount findByUsername(String username);

    List<UserAccount> findAll();

    long count();

    /** Gọi sau khi sửa role/locked để lưu lại (với DAO trong bộ nhớ thì không cần làm gì). */
    void update(UserAccount user);
}
