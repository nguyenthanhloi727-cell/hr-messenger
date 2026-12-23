package com.hr.messenger.server;

import java.util.List;

/**
 * Lưu lịch sử tin nhắn.
 * TODO: JdbcMessageDao. Gợi ý bảng MESSAGES(id, sender, recipient, body TEXT, key_sender TEXT, key_recipient TEXT, ts BIGINT).
 */
public interface MessageDao {
    void save(StoredMessage m);

    /** Lịch sử giữa hai người (cả hai chiều), cũ trước mới sau. */
    List<StoredMessage> history(String userA, String userB, int limit);
}
