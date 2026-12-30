package com.hr.messenger.server;

import com.hr.messenger.common.Role;
import com.hr.messenger.crypto.CryptoUtil;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Chống dò mật khẩu và khóa công khai admin, với DAO "kiểu CSDL": mỗi lần đọc trả một bản sao mới
 * (như {@link SqlUserDao}) nên trạng thái chỉ được nhớ nếu AuthService gọi {@code update}.
 */
class AuthServiceTest {

    /** Giống SqlUserDao: lưu giá trị thô, findByUsername dựng đối tượng mới. */
    private static class CopyOnReadUserDao implements UserDao {
        private final Map<String, UserAccount> rows = new HashMap<>();

        private static UserAccount copy(UserAccount u) {
            UserAccount c = new UserAccount(u.getUsername(), u.getPasswordHash(), u.getRole(), u.getPublicKey());
            c.setLocked(u.isLocked());
            c.restoreLockState(u.getFailedAttempts(), u.getLockedUntilMillis());
            return c;
        }

        @Override public boolean insert(UserAccount u) {
            return rows.putIfAbsent(u.getUsername(), copy(u)) == null;
        }
        @Override public UserAccount findByUsername(String name) {
            UserAccount u = rows.get(name);
            return u == null ? null : copy(u);
        }
        @Override public List<UserAccount> findAll() {
            List<UserAccount> all = new ArrayList<>();
            rows.values().forEach(u -> all.add(copy(u)));
            return all;
        }
        @Override public long count() { return rows.size(); }
        @Override public void update(UserAccount u) { rows.put(u.getUsername(), copy(u)); }
    }

    private static String newPublicKey() {
        return CryptoUtil.encodePublicKey(CryptoUtil.newRsaKeyPair().getPublic());
    }

    @Test
    void saiNamLanThiKhoaDuKhiDaoTraBanSaoMoi() throws Exception {
        AuthService auth = new AuthService(new CopyOnReadUserDao());
        auth.register("alice", "dung-mat-khau".toCharArray(), newPublicKey());

        for (int i = 0; i < AuthService.MAX_FAILED_ATTEMPTS; i++) {
            assertThrows(AuthService.AuthException.class, () -> auth.login("alice", "sai-mat-khau".toCharArray()));
        }
        // Lần thứ 6: ngay cả mật khẩu đúng cũng phải bị từ chối vì đang khóa tạm.
        AuthService.AuthException e = assertThrows(AuthService.AuthException.class,
                () -> auth.login("alice", "dung-mat-khau".toCharArray()));
        assertTrue(e.getMessage().contains("tạm khóa"), e.getMessage());
    }

    @Test
    void daoNhoSoLanSaiNenDangNhapDungSeResetBoDem() throws Exception {
        CopyOnReadUserDao dao = new CopyOnReadUserDao();
        AuthService auth = new AuthService(dao);
        auth.register("bob", "dung-mat-khau".toCharArray(), newPublicKey());

        for (int i = 0; i < 3; i++) {
            assertThrows(AuthService.AuthException.class, () -> auth.login("bob", "sai-mat-khau".toCharArray()));
        }
        assertEquals(3, dao.findByUsername("bob").getFailedAttempts());

        auth.login("bob", "dung-mat-khau".toCharArray());
        assertEquals(0, dao.findByUsername("bob").getFailedAttempts());
    }

    @Test
    void hetHanKhoaTamThiDangNhapLaiDuoc() throws Exception {
        CopyOnReadUserDao dao = new CopyOnReadUserDao();
        AuthService auth = new AuthService(dao);
        auth.register("carol", "dung-mat-khau".toCharArray(), newPublicKey());
        UserAccount acc = dao.findByUsername("carol");
        acc.restoreLockState(AuthService.MAX_FAILED_ATTEMPTS, System.currentTimeMillis() - 1);
        dao.update(acc);

        assertNotNull(auth.login("carol", "dung-mat-khau".toCharArray()));
        assertEquals(0, dao.findByUsername("carol").getFailedAttempts());
        assertEquals(0L, dao.findByUsername("carol").getLockedUntilMillis());
    }

    @Test
    void khoaCongKhaiChiDatDuocMotLanChoTaiKhoanTaoSan() throws Exception {
        CopyOnReadUserDao dao = new CopyOnReadUserDao();
        UserAccount admin = new UserAccount("admin", CryptoUtil.hashPassword("mk-admin-123".toCharArray()),
                Role.HR_ADMIN, "");
        dao.insert(admin);
        AuthService auth = new AuthService(dao);

        UserAccount loggedIn = auth.login("admin", "mk-admin-123".toCharArray());
        assertTrue(loggedIn.hasNoPublicKey());

        String key = newPublicKey();
        auth.setPublicKeyIfMissing(loggedIn, key);
        assertEquals(key, dao.findByUsername("admin").getPublicKey());

        // Đã có khóa thì không được ghi đè.
        assertThrows(AuthService.AuthException.class, () -> auth.setPublicKeyIfMissing(loggedIn, newPublicKey()));
        assertFalse(dao.findByUsername("admin").hasNoPublicKey());
    }
}
