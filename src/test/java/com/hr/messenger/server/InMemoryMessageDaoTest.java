package com.hr.messenger.server;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Kiểm tra hành vi cờ {@code delivered} / gửi bù (HR-19): một tin lưu cho người nhận đang
 * offline giữ {@code delivered=false} cho tới khi được đánh dấu gửi bù xong.
 */
class InMemoryMessageDaoTest {

    @Test
    void tinChuaGuiDuocNamTrongUndeliveredChoDenKhiDanhDau() {
        InMemoryMessageDao dao = new InMemoryMessageDao();

        StoredMessage m = new StoredMessage();
        m.sender = "alice";
        m.recipient = "bob";
        m.body = "ban-ma";
        m.timestamp = System.currentTimeMillis();
        m.delivered = false; // bob đang offline lúc gửi, giống ClientHandler.onSendMessage
        dao.save(m);

        List<StoredMessage> backlog = dao.undelivered("bob");
        assertEquals(1, backlog.size());
        assertFalse(backlog.get(0).delivered);
        assertEquals("alice", backlog.get(0).sender);

        dao.markDelivered(backlog.get(0).id);

        assertTrue(dao.undelivered("bob").isEmpty());
        // Lịch sử vẫn thấy tin này dù đã gửi bù xong.
        List<StoredMessage> history = dao.history("alice", "bob", 50);
        assertEquals(1, history.size());
        assertTrue(history.get(0).delivered);
    }

    @Test
    void tinGuiLucNguoiNhanDangOnlineKhongNamTrongUndelivered() {
        InMemoryMessageDao dao = new InMemoryMessageDao();

        StoredMessage m = new StoredMessage();
        m.sender = "alice";
        m.recipient = "bob";
        m.body = "ban-ma";
        m.timestamp = System.currentTimeMillis();
        dao.save(m);
        dao.markDelivered(m.id); // giống ClientHandler khi deliver() trả về true ngay lúc gửi

        assertTrue(dao.undelivered("bob").isEmpty());
    }
}
