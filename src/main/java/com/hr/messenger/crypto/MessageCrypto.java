package com.hr.messenger.crypto;

import com.hr.messenger.common.Packet;
import java.security.PrivateKey;
import java.security.PublicKey;
import javax.crypto.SecretKey;

/**
 * Mã hóa lai (hybrid) cho một tin nhắn:
 *  1. Sinh khóa AES ngẫu nhiên cho riêng tin này, mã hóa nội dung bằng AES-GCM.
 *  2. Bọc khóa AES đó bằng RSA hai lần: một cho người nhận, một cho người gửi.
 * Server chỉ thấy bản mã nên không đọc được nội dung.
 */
public final class MessageCrypto {
    private MessageCrypto() {
    }

    /** Điền body, keyForSender, keyForRecipient vào gói. */
    public static void encryptInto(Packet packet, String plain, PublicKey senderPub, PublicKey recipientPub) {
        SecretKey aes = CryptoUtil.newAesKey();
        packet.body = CryptoUtil.aesEncrypt(aes, plain);
        packet.keyForSender = CryptoUtil.wrapKey(senderPub, aes);
        packet.keyForRecipient = CryptoUtil.wrapKey(recipientPub, aes);
    }

    /** @param iAmSender true nếu mình là người gửi tin này (dùng keyForSender), ngược lại dùng keyForRecipient. */
    public static String decrypt(Packet packet, PrivateKey myPrivateKey, boolean iAmSender) throws CryptoException {
        String wrapped = iAmSender ? packet.keyForSender : packet.keyForRecipient;
        SecretKey aes = CryptoUtil.unwrapKey(myPrivateKey, wrapped);
        return CryptoUtil.aesDecrypt(aes, packet.body);
    }
}
