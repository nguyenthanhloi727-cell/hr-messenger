package com.hr.messenger.crypto;

import com.hr.messenger.common.Packet;
import com.hr.messenger.common.PacketType;
import java.security.KeyPair;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MessageCryptoTest {

    @Test
    void maHoaRoiGiaiMaRaDungNoiDung() throws CryptoException {
        KeyPair nguoiGui = CryptoUtil.newRsaKeyPair();
        KeyPair nguoiNhan = CryptoUtil.newRsaKeyPair();
        Packet goi = new Packet(PacketType.SEND_MESSAGE);

        MessageCrypto.encryptInto(goi, "Xin chao, day la tin nhan bi mat", nguoiGui.getPublic(),
                nguoiNhan.getPublic(), nguoiGui.getPrivate());

        String ngNhanDoc = MessageCrypto.decrypt(goi, nguoiNhan.getPrivate(), false, nguoiGui.getPublic());
        String ngGuiDocLai = MessageCrypto.decrypt(goi, nguoiGui.getPrivate(), true, nguoiGui.getPublic());

        assertEquals("Xin chao, day la tin nhan bi mat", ngNhanDoc);
        assertEquals("Xin chao, day la tin nhan bi mat", ngGuiDocLai);
    }

    @Test
    void saiKhoaCongKhaiNguoiGuiThiBiTuChoiVìChuKySai() {
        KeyPair nguoiGui = CryptoUtil.newRsaKeyPair();
        KeyPair nguoiNhan = CryptoUtil.newRsaKeyPair();
        KeyPair ke_gia_mao = CryptoUtil.newRsaKeyPair();
        Packet goi = new Packet(PacketType.SEND_MESSAGE);

        MessageCrypto.encryptInto(goi, "Noi dung", nguoiGui.getPublic(), nguoiNhan.getPublic(),
                nguoiGui.getPrivate());

        assertThrows(CryptoException.class,
                () -> MessageCrypto.decrypt(goi, nguoiNhan.getPrivate(), false, ke_gia_mao.getPublic()));
    }

    @Test
    void tinPhongBanMoiThanhVienDocDuocVaKhongChepSangPhongKhacDuoc() throws Exception {
        KeyPair nguoiGui = CryptoUtil.newRsaKeyPair();
        KeyPair an = CryptoUtil.newRsaKeyPair();
        Packet goi = new Packet(PacketType.SEND_DEPT_MESSAGE);
        MessageCrypto.encryptForDepartment(goi, 7, "Họp lúc 8h",
                java.util.Map.of("gui", nguoiGui.getPublic(), "an", an.getPublic()), nguoiGui.getPrivate());
        assertEquals(2, goi.items.size());
        goi.keyForRecipient = goi.items.stream().filter(k -> k.to.equals("an")).findFirst().orElseThrow().body;

        assertEquals("Họp lúc 8h",
                MessageCrypto.decryptFromDepartment(goi, 7, an.getPrivate(), nguoiGui.getPublic()));
        assertThrows(CryptoException.class,
                () -> MessageCrypto.decryptFromDepartment(goi, 8, an.getPrivate(), nguoiGui.getPublic()));
    }

    @Test
    void biSuaBanMaSauKhiKySeBiTuChoiKhiGiaiMa() {
        KeyPair nguoiGui = CryptoUtil.newRsaKeyPair();
        KeyPair nguoiNhan = CryptoUtil.newRsaKeyPair();
        Packet goi = new Packet(PacketType.SEND_MESSAGE);

        MessageCrypto.encryptInto(goi, "Noi dung goc", nguoiGui.getPublic(), nguoiNhan.getPublic(),
                nguoiGui.getPrivate());
        goi.body = goi.body.substring(0, goi.body.length() - 4) + "abcd";

        assertThrows(CryptoException.class,
                () -> MessageCrypto.decrypt(goi, nguoiNhan.getPrivate(), false, nguoiGui.getPublic()));
    }
}
