package com.hr.messenger.server;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/** Bản chạy thử, mất dữ liệu khi tắt server. */
public class InMemoryMessageDao implements MessageDao {
    private final List<StoredMessage> all = new ArrayList<>();
    private final AtomicLong seq = new AtomicLong();

    @Override
    public synchronized void save(StoredMessage m) {
        m.id = seq.incrementAndGet();
        all.add(m);
    }

    @Override
    public synchronized List<StoredMessage> history(String a, String b, int limit) {
        List<StoredMessage> r = new ArrayList<>();
        for (StoredMessage m : all) {
            boolean ab = m.sender.equals(a) && m.recipient.equals(b);
            boolean ba = m.sender.equals(b) && m.recipient.equals(a);
            if (ab || ba) {
                r.add(m);
            }
        }
        return r.size() <= limit ? r : new ArrayList<>(r.subList(r.size() - limit, r.size()));
    }
}
