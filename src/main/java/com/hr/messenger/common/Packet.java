package com.hr.messenger.common;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Gói tin gửi qua socket bằng ObjectOutputStream.
 * Một class dùng cho mọi loại gói để đơn giản; trường nào không dùng thì để null.
 */
public class Packet implements Serializable {
    private static final long serialVersionUID = 1L;

    public PacketType type;
    /** Ghép gói trả lời với đúng yêu cầu đã gửi; null nếu server tự đẩy (không phải trả lời 1 request cụ thể). */
    public String requestId;
    public String from;
    public String to;
    /** Nội dung chính. Với tin nhắn là bản MÃ HÓA (Base64). Với LOGIN/REGISTER là mật khẩu. */
    public String body;
    /** Khóa AES của tin đã được bọc bằng khóa công khai của người gửi (để người gửi đọc lại lịch sử). */
    public String keyForSender;
    /** Khóa AES của tin đã được bọc bằng khóa công khai của người nhận. */
    public String keyForRecipient;
    /** Thông báo cho người dùng (lỗi, kết quả). */
    public String text;
    public long timestamp;
    public Map<String, String> extra = new HashMap<>();
    public List<Packet> items = new ArrayList<>();

    public Packet() {
    }

    public Packet(PacketType type) {
        this.type = type;
    }

    public static Packet ok(String text) {
        Packet p = new Packet(PacketType.OK);
        p.text = text;
        return p;
    }

    public static Packet error(String text) {
        Packet p = new Packet(PacketType.ERROR);
        p.text = text;
        return p;
    }

    @Override
    public String toString() {
        // Cố tình không in body/key để khỏi lộ khi log.
        return "Packet{" + type + ", requestId=" + requestId + ", from=" + from + ", to=" + to + "}";
    }
}
