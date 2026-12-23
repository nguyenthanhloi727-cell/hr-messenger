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

    /** Tin đã lưu cho {@code recipient} nhưng chưa gửi được lúc đó (delivered=false), cũ trước mới sau. */
    List<StoredMessage> undelivered(String recipient);

    /** Đánh dấu một tin đã gửi bù xong (delivered=true). */
    void markDelivered(long id);
}
