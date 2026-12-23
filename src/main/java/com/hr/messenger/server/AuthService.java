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

    private final UserDao users;

    public AuthService(UserDao users) {
        this.users = users;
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
        // Người đăng ký đầu tiên là HR_ADMIN, còn lại là HR_STAFF.
        // TODO: thực tế nên để admin tạo tài khoản thay vì cho tự đăng ký.
        Role role = users.count() == 0 ? Role.HR_ADMIN : Role.HR_STAFF;
        UserAccount acc = new UserAccount(username, CryptoUtil.hashPassword(password), role, publicKeyBase64);
        if (!users.insert(acc)) {
            throw new AuthException("Tên đăng nhập đã tồn tại");
        }
        return acc;
    }

    public UserAccount login(String username, char[] password) throws AuthException {
        UserAccount acc = username == null ? null : users.findByUsername(username);
        // Cùng một thông báo cho "không có user" và "sai mật khẩu" để không lộ tài khoản nào tồn tại.
        if (acc == null || !CryptoUtil.verifyPassword(password, acc.getPasswordHash())) {
            throw new AuthException("Sai tên đăng nhập hoặc mật khẩu");
        }
        if (acc.isLocked()) {
            throw new AuthException("Tài khoản đã bị khóa");
        }
        // TODO: đếm số lần sai liên tiếp rồi tạm khóa (chống đoán mật khẩu).
        return acc;
    }
}
