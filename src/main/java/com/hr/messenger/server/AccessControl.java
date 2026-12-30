package com.hr.messenger.server;

import com.hr.messenger.common.PacketType;
import com.hr.messenger.common.Role;
import java.util.EnumSet;
import java.util.Set;

/** Phân quyền cơ bản: vai trò nào được gửi loại gói nào. Kiểm tra ở server, client chỉ ẩn nút. */
public final class AccessControl {
    private static final Set<PacketType> ANONYMOUS = EnumSet.of(PacketType.REGISTER, PacketType.LOGIN);
    private static final Set<PacketType> STAFF = EnumSet.of(
            PacketType.LOGOUT, PacketType.GET_PUBLIC_KEY, PacketType.SET_PUBLIC_KEY, PacketType.SEND_MESSAGE,
            PacketType.GET_HISTORY, PacketType.USER_LIST, PacketType.ONLINE_LIST,
            PacketType.USER_STATUS);
    private static final Set<PacketType> ADMIN_ONLY = EnumSet.of(
            PacketType.ADMIN_LOCK_USER, PacketType.ADMIN_SET_ROLE);

    private AccessControl() {
    }

    /** @param role null nếu chưa đăng nhập */
    public static boolean isAllowed(Role role, PacketType type) {
        if (role == null) {
            return ANONYMOUS.contains(type);
        }
        if (role == Role.HR_ADMIN) {
            return STAFF.contains(type) || ADMIN_ONLY.contains(type);
        }
        return STAFF.contains(type);
    }
}
