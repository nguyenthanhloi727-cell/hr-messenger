package com.hr.messenger.server;

import com.hr.messenger.common.Role;

/**
 * Tài khoản phía server. Bảng USERS: username, password_hash, role, public_key, locked,
 * failed_attempts, locked_until.
 */
public class UserAccount {
    private final String username;
    private final String passwordHash;
    private Role role;
    private String publicKey;         // Base64 X.509, khóa công khai RSA; rỗng = chưa có (admin tạo sẵn)
    private boolean locked;           // khóa thủ công bởi admin (ADMIN_LOCK_USER)
    private int failedAttempts;       // số lần sai mật khẩu liên tiếp
    private long lockedUntilMillis;   // 0 = không bị tạm khóa do sai mật khẩu

    public UserAccount(String username, String passwordHash, Role role, String publicKey) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.role = role;
        this.publicKey = publicKey;
    }

    public String getUsername() { return username; }
    public String getPasswordHash() { return passwordHash; }
    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }
    public String getPublicKey() { return publicKey; }
    public void setPublicKey(String publicKey) { this.publicKey = publicKey; }

    /** true nếu tài khoản chưa có khóa công khai thật (admin tạo sẵn lúc khởi động, chưa đăng nhập lần nào). */
    public boolean hasNoPublicKey() { return publicKey == null || publicKey.isEmpty(); }
    public boolean isLocked() { return locked; }
    public void setLocked(boolean locked) { this.locked = locked; }

    public int getFailedAttempts() { return failedAttempts; }

    public long getLockedUntilMillis() { return lockedUntilMillis; }

    /** Khôi phục trạng thái chống dò mật khẩu đã lưu trong CSDL (DAO gọi khi đọc bản ghi lên). */
    public void restoreLockState(int failedAttempts, long lockedUntilMillis) {
        this.failedAttempts = failedAttempts;
        this.lockedUntilMillis = lockedUntilMillis;
    }

    public void incrementFailedAttempts() { failedAttempts++; }

    /** Đặt lại số lần sai và gỡ khóa tạm (gọi sau khi đăng nhập đúng). */
    public void resetFailedAttempts() {
        failedAttempts = 0;
        lockedUntilMillis = 0;
    }

    /** Tạm khóa (do sai mật khẩu nhiều lần) đến thời điểm {@code nowMillis + durationMillis}. */
    public void lockFor(long durationMillis, long nowMillis) {
        lockedUntilMillis = nowMillis + durationMillis;
    }

    /**
     * true nếu đang trong thời gian tạm khóa do sai mật khẩu. Nếu thời hạn khóa đã qua thì
     * tự gỡ khóa và đặt lại số lần sai trước khi trả về false.
     */
    public boolean isAutoLocked(long nowMillis) {
        if (lockedUntilMillis != 0 && nowMillis >= lockedUntilMillis) {
            resetFailedAttempts();
        }
        return lockedUntilMillis != 0 && nowMillis < lockedUntilMillis;
    }
}
