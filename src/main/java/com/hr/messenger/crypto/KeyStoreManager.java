package com.hr.messenger.crypto;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.KeyFactory;
import java.util.Base64;
import javax.crypto.SecretKey;

/**
 * Quản lý khóa trên máy client: mỗi user một file keys/&lt;user&gt;.key.
 * Nội dung file = salt(16) || AES-GCM(khóa AES dẫn xuất từ mật khẩu, khóa riêng RSA).
 * Quên mật khẩu = mất khóa riêng = không đọc lại được lịch sử (đúng bản chất mã hóa đầu cuối).
 */
public final class KeyStoreManager {
    private final Path dir;

    public KeyStoreManager(Path dir) {
        this.dir = dir;
    }

    private Path fileOf(String username) {
        // chỉ cho phép ký tự an toàn, tránh path traversal kiểu "../../x"
        if (!username.matches("[A-Za-z0-9_.-]{1,32}")) {
            throw new IllegalArgumentException("Tên đăng nhập không hợp lệ");
        }
        return dir.resolve(username + ".key");
    }

    public boolean exists(String username) {
        return Files.exists(fileOf(username));
    }

    /** Sinh cặp khóa RSA mới và lưu khóa riêng (đã khóa bằng mật khẩu). Gọi khi đăng ký. */
    public KeyPair generateAndSave(String username, char[] password) throws IOException {
        KeyPair kp = CryptoUtil.newRsaKeyPair();
        save(username, kp.getPrivate(), password);
        return kp;
    }

    public void save(String username, PrivateKey priv, char[] password) throws IOException {
        byte[] salt = CryptoUtil.newSalt();
        SecretKey k = CryptoUtil.keyFromPassword(password, salt);
        String enc = CryptoUtil.aesEncrypt(k, Base64.getEncoder().encodeToString(CryptoUtil.encodePrivateKey(priv)));
        byte[] encBytes = enc.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        Files.createDirectories(dir);
        Files.write(fileOf(username), ByteBuffer.allocate(salt.length + encBytes.length).put(salt).put(encBytes).array());
    }

    /** Đọc lại cặp khóa; ném CryptoException nếu sai mật khẩu. */
    public KeyPair load(String username, char[] password) throws IOException, CryptoException {
        byte[] all = Files.readAllBytes(fileOf(username));
        byte[] salt = java.util.Arrays.copyOfRange(all, 0, 16);
        String enc = new String(all, 16, all.length - 16, java.nio.charset.StandardCharsets.US_ASCII);
        String b64 = CryptoUtil.aesDecrypt(CryptoUtil.keyFromPassword(password, salt), enc);
        PrivateKey priv = CryptoUtil.decodePrivateKey(Base64.getDecoder().decode(b64));
        return new KeyPair(derivePublic(priv), priv);
    }

    private static PublicKey derivePublic(PrivateKey priv) throws CryptoException {
        try {
            RSAPrivateCrtKey crt = (RSAPrivateCrtKey) priv;
            return KeyFactory.getInstance("RSA")
                    .generatePublic(new RSAPublicKeySpec(crt.getModulus(), crt.getPublicExponent()));
        } catch (java.security.GeneralSecurityException | ClassCastException e) {
            throw new CryptoException("Không suy ra được khóa công khai", e);
        }
    }
}
