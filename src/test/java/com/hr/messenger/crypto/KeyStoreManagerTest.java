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
    void tenDangNhapKieuPathTraversalBiChan(@TempDir Path tempDir) {
        KeyStoreManager mgr = new KeyStoreManager(tempDir);
        char[] matKhau = "mat-khau".toCharArray();

        assertThrows(IllegalArgumentException.class, () -> mgr.generateAndSave("../../etc/passwd", matKhau));
        assertFalse(java.nio.file.Files.exists(tempDir.resolve("..").resolve("..").resolve("etc").resolve("passwd.key")));
    }
}
