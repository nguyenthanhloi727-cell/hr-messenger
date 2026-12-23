package com.hr.messenger.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Bản chạy thử, mất dữ liệu khi tắt server. Thay bằng JDBC khi làm thật. */
public class InMemoryUserDao implements UserDao {
    private final Map<String, UserAccount> users = new ConcurrentHashMap<>();

    @Override
    public boolean insert(UserAccount user) {
        return users.putIfAbsent(user.getUsername(), user) == null;
    }

    @Override
    public UserAccount findByUsername(String username) {
        return users.get(username);
    }

    @Override
    public List<UserAccount> findAll() {
        return new ArrayList<>(users.values());
    }

    @Override
    public long count() {
        return users.size();
    }

    @Override
    public void update(UserAccount user) {
        users.put(user.getUsername(), user);
    }
}
