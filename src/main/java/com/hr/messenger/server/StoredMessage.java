package com.hr.messenger.server;

/** Tin nhắn lưu ở server. body là BẢN MÃ; server không có khóa để đọc. */
public class StoredMessage {
    public long id;
    public String sender;
    public String recipient;
    public String body;
    public String keyForSender;
    public String keyForRecipient;
    /** Chữ ký (Base64) của bản mã {@link #body}, ký bằng khóa riêng người gửi — xem {@code MessageCrypto}. */
    public String sig;
    public long timestamp;
    /** true nếu đã đẩy được tới người nhận (lúc gửi hoặc gửi bù sau đó); false = còn nợ, chờ người nhận online lại. */
    public boolean delivered;
}
