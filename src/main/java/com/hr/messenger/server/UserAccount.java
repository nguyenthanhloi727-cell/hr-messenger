package com.hr.messenger.server;

import com.hr.messenger.common.Role;

/** Tài khoản phía server. Bảng USERS: username, password_hash, role, public_key, locked. */
public class UserAccount {
    private final String username;
    private final String passwordHash;
    private Role role;
    private final String publicKey;   // Base64 X.509, khóa công khai RSA
    private boolean locked;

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
    public boolean isLocked() { return locked; }
    public void setLocked(boolean locked) { this.locked = locked; }
}
