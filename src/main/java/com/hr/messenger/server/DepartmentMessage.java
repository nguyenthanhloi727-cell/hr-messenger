package com.hr.messenger.server;

import java.util.HashMap;
import java.util.Map;

/** Tin nhắn phòng ban lưu ở server. body là BẢN MÃ; mỗi thành viên có một bản khóa AES bọc riêng. */
public class DepartmentMessage {
    public long id;
    public long departmentId;
    public String sender;
    public String body;
    public String sig;
    public long timestamp;
    /** username -> khóa AES đã bọc. Khi đọc từ DAO chỉ chứa khóa của người đang hỏi. */
    public Map<String, String> keys = new HashMap<>();
}
