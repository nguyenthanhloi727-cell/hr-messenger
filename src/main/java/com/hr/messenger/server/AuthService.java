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
        // Khóa công khai thật sự sẽ do client của admin cung cấp khi đăng nhập lần đầu;
        // sinh tạm một cặp RSA ở đây chỉ để thỏa ràng buộc UserAccount cần publicKey.
        String publicKeyBase64 = CryptoUtil.encodePublicKey(CryptoUtil.newRsaKeyPair().getPublic());
        UserAccount admin = new UserAccount(username, CryptoUtil.hashPassword(password.toCharArray()),
                Role.HR_ADMIN, publicKeyBase64);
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

    public UserAccount login(String username, char[] password) throws AuthException {
        UserAccount acc = username == null ? null : users.findByUsername(username);
        long now = System.currentTimeMillis();
        if (acc != null && acc.isAutoLocked(now)) {
            throw new AuthException("Tài khoản tạm khóa do sai mật khẩu nhiều lần, thử lại sau");
        }
        // Cùng một thông báo cho "không có user" và "sai mật khẩu" để không lộ tài khoản nào tồn tại.
        if (acc == null || !CryptoUtil.verifyPassword(password, acc.getPasswordHash())) {
            if (acc != null) {
                acc.incrementFailedAttempts();
                if (acc.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
                    acc.lockFor(LOCK_DURATION_MILLIS, now);
                }
            }
            throw new AuthException("Sai tên đăng nhập hoặc mật khẩu");
        }
        if (acc.isLocked()) {
            throw new AuthException("Tài khoản đã bị khóa");
        }
        acc.resetFailedAttempts();
        return acc;
    }
}
