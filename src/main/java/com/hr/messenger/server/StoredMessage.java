package com.hr.messenger.server;

/** Tin nhắn lưu ở server. body là BẢN MÃ; server không có khóa để đọc. */
public class StoredMessage {
    public long id;
    public String sender;
    public String recipient;
    public String body;
    public String keyForSender;
    public String keyForRecipient;
    public long timestamp;
}
