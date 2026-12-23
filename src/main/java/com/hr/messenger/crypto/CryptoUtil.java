package com.hr.messenger.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Các hàm mã hóa cơ bản: AES-GCM (nội dung), RSA-OAEP (bọc khóa), PBKDF2 (mật khẩu). */
public final class CryptoUtil {
    private static final SecureRandom RNG = new SecureRandom();
    private static final int GCM_IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final int PBKDF2_ITERATIONS = 120_000;
    private static final String RSA_TRANSFORM = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding";
    private static final String SIGNATURE_ALGO = "SHA256withRSA";

    private CryptoUtil() {
    }

    // ---------- AES-GCM: mã hóa nội dung tin nhắn ----------

    public static SecretKey newAesKey() {
        try {
            KeyGenerator kg = KeyGenerator.getInstance("AES");
            kg.init(256);
            return kg.generateKey();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Trả về Base64( iv || ciphertext+tag ). Mỗi lần mã hóa dùng IV ngẫu nhiên mới. */
    public static String aesEncrypt(SecretKey key, String plain) {
        try {
            byte[] iv = new byte[GCM_IV_BYTES];
            RNG.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Ném CryptoException nếu sai khóa hoặc dữ liệu bị sửa (GCM tự kiểm tra toàn vẹn). */
    public static String aesDecrypt(SecretKey key, String base64) throws CryptoException {
        try {
            ByteBuffer buf = ByteBuffer.wrap(Base64.getDecoder().decode(base64));
            byte[] iv = new byte[GCM_IV_BYTES];
            buf.get(iv);
            byte[] ct = new byte[buf.remaining()];
            buf.get(ct);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            return new String(c.doFinal(ct), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | RuntimeException e) {
            throw new CryptoException("Không giải mã được (sai khóa hoặc dữ liệu bị sửa)", e);
        }
    }

    // ---------- RSA: khóa người dùng + bọc khóa AES ----------

    public static KeyPair newRsaKeyPair() {
        try {
            KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
            g.initialize(2048);
            return g.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String wrapKey(PublicKey recipient, SecretKey aesKey) {
        try {
            Cipher c = Cipher.getInstance(RSA_TRANSFORM);
            c.init(Cipher.ENCRYPT_MODE, recipient);
            return Base64.getEncoder().encodeToString(c.doFinal(aesKey.getEncoded()));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static SecretKey unwrapKey(PrivateKey priv, String wrappedBase64) throws CryptoException {
        try {
            Cipher c = Cipher.getInstance(RSA_TRANSFORM);
            c.init(Cipher.DECRYPT_MODE, priv);
            return new SecretKeySpec(c.doFinal(Base64.getDecoder().decode(wrappedBase64)), "AES");
        } catch (GeneralSecurityException | RuntimeException e) {
            throw new CryptoException("Không mở được khóa tin nhắn (sai khóa riêng?)", e);
        }
    }

    public static String encodePublicKey(PublicKey k) {
        return Base64.getEncoder().encodeToString(k.getEncoded());
    }

    public static PublicKey decodePublicKey(String base64) throws CryptoException {
        try {
            return KeyFactory.getInstance("RSA")
                    .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(base64)));
        } catch (GeneralSecurityException | RuntimeException e) {
            throw new CryptoException("Khóa công khai không hợp lệ", e);
        }
    }

    public static byte[] encodePrivateKey(PrivateKey k) {
        return k.getEncoded();
    }

    public static PrivateKey decodePrivateKey(byte[] pkcs8) throws CryptoException {
        try {
            return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(pkcs8));
        } catch (GeneralSecurityException e) {
            throw new CryptoException("Khóa riêng không hợp lệ", e);
        }
    }

    // ---------- PBKDF2: băm mật khẩu & dẫn xuất khóa từ mật khẩu ----------

    public static byte[] newSalt() {
        byte[] s = new byte[16];
        RNG.nextBytes(s);
        return s;
    }

    public static byte[] pbkdf2(char[] password, byte[] salt, int iterations) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, 256);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Khóa AES dẫn xuất từ mật khẩu, dùng để khóa file khóa riêng trên máy client. */
    public static SecretKey keyFromPassword(char[] password, byte[] salt) {
        return new SecretKeySpec(pbkdf2(password, salt, PBKDF2_ITERATIONS), "AES");
    }

    /** Định dạng lưu CSDL: iterations:saltBase64:hashBase64. Server lưu chuỗi này, không lưu mật khẩu. */
    public static String hashPassword(char[] password) {
        byte[] salt = newSalt();
        byte[] hash = pbkdf2(password, salt, PBKDF2_ITERATIONS);
        return PBKDF2_ITERATIONS + ":" + Base64.getEncoder().encodeToString(salt)
                + ":" + Base64.getEncoder().encodeToString(hash);
    }

    public static boolean verifyPassword(char[] password, String stored) {
        try {
            String[] parts = stored.split(":");
            int iter = Integer.parseInt(parts[0]);
            byte[] salt = Base64.getDecoder().decode(parts[1]);
            byte[] expected = Base64.getDecoder().decode(parts[2]);
            return java.security.MessageDigest.isEqual(expected, pbkdf2(password, salt, iter));
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ---------- Chữ ký số: xác thực người gửi của bản mã ----------

    /** Ký dữ liệu bằng khóa riêng người gửi, trả về Base64(chữ ký). */
    public static String sign(PrivateKey signerPriv, byte[] data) {
        try {
            Signature s = Signature.getInstance(SIGNATURE_ALGO);
            s.initSign(signerPriv);
            s.update(data);
            return Base64.getEncoder().encodeToString(s.sign());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Kiểm chữ ký bằng khóa công khai người gửi. False nếu sai chữ ký hoặc dữ liệu đã bị sửa. */
    public static boolean verify(PublicKey signerPub, byte[] data, String signatureBase64) {
        try {
            Signature s = Signature.getInstance(SIGNATURE_ALGO);
            s.initVerify(signerPub);
            s.update(data);
            return s.verify(Base64.getDecoder().decode(signatureBase64));
        } catch (GeneralSecurityException | RuntimeException e) {
            return false;
        }
    }

    public static byte[] randomBytes(int n) {
        byte[] b = new byte[n];
        RNG.nextBytes(b);
        return b;
    }
}
