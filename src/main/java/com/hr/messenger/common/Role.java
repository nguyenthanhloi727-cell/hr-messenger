package com.hr.messenger.common;

/** Vai trò trong công ty. */
public enum Role {
    HR_BOSS,    // sếp: quyền cao nhất, tạo sẵn lúc khởi động server; tạo phòng ban, chỉ định trưởng phòng
    HR_ADMIN,   // quản trị kỹ thuật: khóa tài khoản, đổi quyền (không đụng được tới sếp và quản lí)
    HR_MANAGER, // quản lí / trưởng phòng: quản lí thành viên phòng mình, có mặt trong phòng của sếp
    HR_STAFF    // nhân viên: nhắn tin, xem lịch sử của chính mình
}
