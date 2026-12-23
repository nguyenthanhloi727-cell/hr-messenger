package com.hr.messenger.crypto;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.security.KeyPair;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeyStoreManagerTest {

    @Test
    void sinhKhoaRoiMoLaiBangDungMatKhauThiDocDuocDungKhoaRieng(@TempDir Path tempDir) throws Exception {
        KeyStoreManager mgr = new KeyStoreManager(tempDir);
        char[] matKhau = "mat-khau-dung-123".toCharArray();

        KeyPair goc = mgr.generateAndSave("nguoidung1", matKhau);
        assertTrue(mgr.exists("nguoidung1"));

        KeyPair docLai = mgr.load("nguoidung1", matKhau);

        assertArrayEquals(goc.getPrivate().getEncoded(), docLai.getPrivate().getEncoded());
        assertArrayEquals(goc.getPublic().getEncoded(), docLai.getPublic().getEncoded());
    }

    @Test
    void moLaiBangSaiMatKhauThiBiTuChoi(@TempDir Path tempDir) throws IOException {
        KeyStoreManager mgr = new KeyStoreManager(tempDir);
        mgr.generateAndSave("nguoidung2", "mat-khau-dung".toCharArray());

        assertThrows(CryptoException.class, () -> mgr.load("nguoidung2", "mat-khau-sai".toCharArray()));
    }

    @Test
    void fingerprintTinhTuCungKhoaCongKhaiThiKhopNhau(@TempDir Path tempDir) throws Exception {
        KeyStoreManager mgr = new KeyStoreManager(tempDir);
        char[] matKhau = "mat-khau-dung-123".toCharArray();
        KeyPair goc = mgr.generateAndSave("nguoidung3", matKhau);

        // Mô phỏng 2 client: một bên có sẵn khóa gốc, một bên vừa mở lại từ đĩa — fingerprint
        // của cùng một khóa công khai phải khớp nhau để hai bên đối chiếu.
        KeyPair docLai = mgr.load("nguoidung3", matKhau);
        assertEquals(KeyStoreManager.fingerprint(goc.getPublic()), KeyStoreManager.fingerprint(docLai.getPublic()));
    }

    @Test
    void fingerprintCuaHaiKhoaKhacNhauThiKhongKhop(@TempDir Path tempDir) throws Exception {
        KeyStoreManager mgr = new KeyStoreManager(tempDir);
        KeyPair a = mgr.generateAndSave("nguoidung4", "mat-khau".toCharArray());
        KeyPair b = mgr.generateAndSave("nguoidung5", "mat-khau".toCharArray());

        assertFalse(KeyStoreManager.fingerprint(a.getPublic()).equals(KeyStoreManager.fingerprint(b.getPublic())));
    }

    @Test
    void tenDangNhapKieuPathTraversalBiChan(@TempDir Path tempDir) {
        KeyStoreManager mgr = new KeyStoreManager(tempDir);
        char[] matKhau = "mat-khau".toCharArray();

        assertThrows(IllegalArgumentException.class, () -> mgr.generateAndSave("../../etc/passwd", matKhau));
        assertFalse(java.nio.file.Files.exists(tempDir.resolve("..").resolve("..").resolve("etc").resolve("passwd.key")));
    }
}
