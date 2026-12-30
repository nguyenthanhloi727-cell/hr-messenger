package com.hr.messenger.server;

import com.hr.messenger.common.Role;
import com.hr.messenger.crypto.CryptoUtil;

/** Đăng ký / đăng nhập. Mật khẩu chỉ lưu dạng băm PBKDF2 có salt. */
public class AuthService {
    public static class AuthException extends Exception {
        public AuthException(String message) {
            super(message);
        }
    }

    /** Tên biến môi trường chứa tài khoản admin tạo sẵn lúc khởi động server. */
    public static final String ADMIN_USERNAME_ENV = "HR_ADMIN_USERNAME";
    public static final String ADMIN_PASSWORD_ENV = "HR_ADMIN_PASSWORD";
    private static final String DEFAULT_ADMIN_USERNAME = "admin";

    /** Chống dò mật khẩu: sai liên tiếp quá số này thì tạm khóa. */
    static final int MAX_FAILED_ATTEMPTS = 5;
    /** Thời gian tạm khóa sau khi sai mật khẩu quá số lần cho phép. */
    static final long LOCK_DURATION_MILLIS = 5L * 60L * 1000L;

    private final UserDao users;

    public AuthService(UserDao users) {
        this.users = users;
        ensureAdminAccount();
    }

    /**
     * Tạo sẵn tài khoản HR_ADMIN lúc khởi động từ biến môi trường {@link #ADMIN_USERNAME_ENV} /
     * {@link #ADMIN_PASSWORD_ENV}, thay cho việc lấy người đăng ký đầu tiên làm admin.
     * Mật khẩu admin không viết cứng trong code: không đặt {@link #ADMIN_PASSWORD_ENV} thì bỏ qua.
     */
    private void ensureAdminAccount() {
        String password = System.getenv(ADMIN_PASSWORD_ENV);
        if (password == null || password.isEmpty()) {
            return;
        }
        String username = System.getenv(ADMIN_USERNAME_ENV);
        if (username == null || username.isEmpty()) {
            username = DEFAULT_ADMIN_USERNAME;
        }
        if (users.findByUsername(username) != null) {
            return;
        }
        // Chưa có khóa công khai: client của admin tự sinh cặp khóa ở lần đăng nhập đầu rồi gửi lên
        // bằng SET_PUBLIC_KEY (xem setPublicKeyIfMissing). Không sinh khóa tạm ở server vì khóa riêng
        // tương ứng sẽ không tồn tại trên máy admin -> không giải mã được tin nhắn.
        UserAccount admin = new UserAccount(username, CryptoUtil.hashPassword(password.toCharArray()),
                Role.HR_ADMIN, "");
        users.insert(admin);
    }

    public UserAccount register(String username, char[] password, String publicKeyBase64) throws AuthException {
        if (username == null || !username.matches("[A-Za-z0-9_.-]{3,32}")) {
            throw new AuthException("Tên đăng nhập 3-32 ký tự: chữ, số, _ . -");
        }
        if (password == null || password.length < 6 || password.length > 128) {
            throw new AuthException("Mật khẩu 6-128 ký tự");
        }
        if (publicKeyBase64 == null || publicKeyBase64.isEmpty()) {
            throw new AuthException("Thiếu khóa công khai");
        }
        // Tự đăng ký chỉ tạo được HR_STAFF; admin phải được tạo sẵn lúc khởi động server.
        UserAccount acc = new UserAccount(username, CryptoUtil.hashPassword(password), Role.HR_STAFF, publicKeyBase64);
        if (!users.insert(acc)) {
            throw new AuthException("Tên đăng nhập đã tồn tại");
        }
        return acc;
    }

    /**
     * Cho tài khoản tạo sẵn (chưa có khóa công khai) đăng ký khóa của mình một lần duy nhất.
     * Đã có khóa rồi thì từ chối, không cho ghi đè (tránh thay khóa để nghe lén).
     */
    public void setPublicKeyIfMissing(UserAccount acc, String publicKeyBase64) throws AuthException {
        if (publicKeyBase64 == null || publicKeyBase64.isEmpty()) {
            throw new AuthException("Thiếu khóa công khai");
        }
        synchronized (acc) {
            if (!acc.hasNoPublicKey()) {
                throw new AuthException("Tài khoản đã có khóa công khai");
            }
            acc.setPublicKey(publicKeyBase64);
            users.update(acc);
        }
    }

    public UserAccount login(String username, char[] password) throws AuthException {
        UserAccount acc = username == null ? null : users.findByUsername(username);
        long now = System.currentTimeMillis();
        if (acc != null) {
            boolean hadLock = acc.getLockedUntilMillis() != 0;
            boolean autoLocked = acc.isAutoLocked(now);
            if (hadLock && !autoLocked) {
                users.update(acc); // hết hạn khóa tạm: isAutoLocked đã đặt lại bộ đếm, lưu lại
            }
            if (autoLocked) {
                throw new AuthException("Tài khoản tạm khóa do sai mật khẩu nhiều lần, thử lại sau");
            }
        }
        // Cùng một thông báo cho "không có user" và "sai mật khẩu" để không lộ tài khoản nào tồn tại.
        if (acc == null || !CryptoUtil.verifyPassword(password, acc.getPasswordHash())) {
            if (acc != null) {
                acc.incrementFailedAttempts();
                if (acc.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
                    acc.lockFor(LOCK_DURATION_MILLIS, now);
                }
                // Với DAO dùng CSDL, findByUsername trả bản sao mới mỗi lần: phải ghi lại thì
                // số lần sai / thời hạn khóa mới được nhớ cho lần đăng nhập kế tiếp.
                users.update(acc);
            }
            throw new AuthException("Sai tên đăng nhập hoặc mật khẩu");
        }
        if (acc.isLocked()) {
            throw new AuthException("Tài khoản đã bị khóa");
        }
        if (acc.getFailedAttempts() != 0 || acc.getLockedUntilMillis() != 0) {
            acc.resetFailedAttempts();
            users.update(acc);
        }
        return acc;
    }
}
