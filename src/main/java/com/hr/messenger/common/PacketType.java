package com.hr.messenger.common;

/** Các loại gói tin trao đổi giữa client và server. */
public enum PacketType {
    // --- xác thực ---
    REGISTER,           // client -> server: from, body = mật khẩu, extra["publicKey"]
    LOGIN,              // client -> server: from, body = mật khẩu
    LOGOUT,
    // --- khóa ---
    GET_PUBLIC_KEY,     // client -> server: to = tên người cần lấy khóa
    PUBLIC_KEY,         // server -> client: to, extra["publicKey"]
    SET_PUBLIC_KEY,     // client -> server: extra["publicKey"], chỉ khi tài khoản chưa có khóa (admin tạo sẵn)
    // --- nhắn tin ---
    SEND_MESSAGE,       // client -> server: to, body (đã mã hóa), keyForSender, keyForRecipient
    INCOMING_MESSAGE,   // server -> client: tin mới đẩy tới người nhận đang online
    GET_HISTORY,        // client -> server: to = người đối thoại
    HISTORY,            // server -> client: items
    USER_LIST,          // client <-> server: items rỗng -> danh sách tên trong extra / items
    ONLINE_LIST,        // client <-> server: danh sách người đang online
    USER_STATUS,        // server -> client: báo người khác online/offline
    // --- quản trị (chỉ HR_ADMIN) ---
    ADMIN_LOCK_USER,    // to = tên cần khóa/mở khóa, extra["locked"] = true/false
    ADMIN_SET_ROLE,     // to = tên, extra["role"]
    // --- heartbeat ---
    PING,               // client -> server: định kỳ 15-30 giây, server trả OK
    // --- phản hồi chung ---
    OK,
    ERROR               // text = lý do
}
