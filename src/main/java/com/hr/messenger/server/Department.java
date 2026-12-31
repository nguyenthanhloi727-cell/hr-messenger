package com.hr.messenger.server;

/**
 * Một phòng ban.
 *
 * @param head     tên đăng nhập trưởng phòng; {@code null} với phòng của sếp.
 * @param bossRoom true = phòng "sếp + mọi quản lí": thành viên suy ra từ vai trò, không lưu trong department_members.
 */
public record Department(long id, String name, String head, boolean bossRoom) {
}
