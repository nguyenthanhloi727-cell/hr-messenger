package com.hr.messenger.crypto;

import com.hr.messenger.common.Packet;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.PublicKey;
import javax.crypto.SecretKey;

/**
 * Mã hóa lai (hybrid) cho một tin nhắn:
 *  1. Sinh khóa AES ngẫu nhiên cho riêng tin này, mã hóa nội dung bằng AES-GCM.
 *  2. Bọc khóa AES đó bằng RSA hai lần: một cho người nhận, một cho người gửi.
 *  3. Ký bản mã bằng khóa riêng người gửi để người nhận xác thực nguồn gốc.
 * Server chỉ thấy bản mã nên không đọc được nội dung.
 */
public final class MessageCrypto {
    /** Khóa dùng trong Packet.extra để lưu chữ ký Base64 của bản mã (body). */
    public static final String SIG_KEY = "sig";

    private MessageCrypto() {
    }

    /** Điền body, keyForSender, keyForRecipient và chữ ký (extra[SIG_KEY]) vào gói. */
    public static void encryptInto(Packet packet, String plain, PublicKey senderPub, PublicKey recipientPub,
            PrivateKey senderPriv) {
        SecretKey aes = CryptoUtil.newAesKey();
        packet.body = CryptoUtil.aesEncrypt(aes, plain);
        packet.keyForSender = CryptoUtil.wrapKey(senderPub, aes);
        packet.keyForRecipient = CryptoUtil.wrapKey(recipientPub, aes);
        packet.extra.put(SIG_KEY, CryptoUtil.sign(senderPriv, bodyBytes(packet)));
    }

    /**
     * Kiểm chữ ký người gửi rồi giải mã nội dung.
     *
     * @param senderPub khóa công khai của người gửi tin, dùng để xác thực chữ ký.
     * @param iAmSender true nếu mình là người gửi tin này (dùng keyForSender), ngược lại dùng keyForRecipient.
     * @throws CryptoException nếu chữ ký sai, body bị sửa, hoặc không mở/giải mã được.
     */
    public static String decrypt(Packet packet, PrivateKey myPrivateKey, boolean iAmSender, PublicKey senderPub)
            throws CryptoException {
        String signature = packet.extra.get(SIG_KEY);
        if (signature == null || !CryptoUtil.verify(senderPub, bodyBytes(packet), signature)) {
            throw new CryptoException("Chữ ký người gửi không hợp lệ", null);
        }
        String wrapped = iAmSender ? packet.keyForSender : packet.keyForRecipient;
        SecretKey aes = CryptoUtil.unwrapKey(myPrivateKey, wrapped);
        return CryptoUtil.aesDecrypt(aes, packet.body);
    }

    private static byte[] bodyBytes(Packet packet) {
        return packet.body.getBytes(StandardCharsets.UTF_8);
    }
}
