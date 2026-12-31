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
            PacketType.USER_STATUS, PacketType.DEPT_LIST, PacketType.DEPT_MEMBERS,
            PacketType.SEND_DEPT_MESSAGE, PacketType.GET_DEPT_HISTORY);
    /** Quản lí chỉ thao tác được trên phòng mình: DepartmentService kiểm tiếp. */
    private static final Set<PacketType> MANAGER_ONLY = EnumSet.of(
            PacketType.DEPT_ADD_MEMBER, PacketType.DEPT_REMOVE_MEMBER);
    private static final Set<PacketType> BOSS_ONLY = EnumSet.of(
            PacketType.DEPT_CREATE, PacketType.DEPT_SET_HEAD);
    private static final Set<PacketType> ADMIN_ONLY = EnumSet.of(
            PacketType.ADMIN_LOCK_USER, PacketType.ADMIN_SET_ROLE, PacketType.ADMIN_AUDIT_LOG);

    /** Admin toàn quyền quản lí nhưng không nhắn tin. */
    private static final Set<PacketType> MESSAGING = EnumSet.of(
            PacketType.SEND_MESSAGE, PacketType.SEND_DEPT_MESSAGE);

    private AccessControl() {
    }

    /** @param role null nếu chưa đăng nhập */
    public static boolean isAllowed(Role role, PacketType type) {
        if (role == null) {
            return ANONYMOUS.contains(type);
        }
        if (role == Role.HR_ADMIN && MESSAGING.contains(type)) {
            return false;
        }
        return STAFF.contains(type) || switch (role) {
            case HR_BOSS, HR_ADMIN -> ADMIN_ONLY.contains(type) || MANAGER_ONLY.contains(type) || BOSS_ONLY.contains(type);
            case HR_MANAGER -> MANAGER_ONLY.contains(type);
            case HR_STAFF -> false;
        };
    }
}
