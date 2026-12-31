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
    // --- phòng ban (extra["dept"] = id phòng) ---
    DEPT_LIST,          // client <-> server: phòng mình thấy được (sếp thấy mọi phòng)
    DEPT_MEMBERS,       // client <-> server: thành viên kèm khóa công khai
    DEPT_CREATE,        // chỉ sếp: text = tên phòng, to = trưởng phòng
    DEPT_SET_HEAD,      // chỉ sếp: to = trưởng phòng mới
    DEPT_ADD_MEMBER,    // sếp / trưởng phòng: to = nhân viên
    DEPT_REMOVE_MEMBER, // sếp / trưởng phòng: to = nhân viên
    DEPT_CHANGED,       // server -> client: phòng ban/thành viên/vai trò vừa đổi, hãy tải lại
    SEND_DEPT_MESSAGE,  // client -> server: body (đã mã hóa), items = khóa bọc cho từng thành viên (to, body)
    INCOMING_DEPT_MESSAGE, // server -> client: tin phòng ban, keyForRecipient = khóa của người nhận
    GET_DEPT_HISTORY,   // client -> server
    DEPT_HISTORY,       // server -> client: items
    // --- quản trị (HR_ADMIN và HR_BOSS) ---
    ADMIN_LOCK_USER,    // to = tên cần khóa/mở khóa, extra["locked"] = true/false
    ADMIN_SET_ROLE,     // to = tên, extra["role"]
    ADMIN_AUDIT_LOG,    // client <-> server: nhật ký, items (from = người làm, to = đối tượng, text = việc, timestamp)
    // --- heartbeat ---
    PING,               // client -> server: định kỳ 15-30 giây, server trả OK
    // --- phản hồi chung ---
    OK,
    ERROR               // text = lý do
}
