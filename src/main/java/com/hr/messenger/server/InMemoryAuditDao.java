package com.hr.messenger.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Bản chạy thử, mất dữ liệu khi tắt server. */
public class InMemoryAuditDao implements AuditDao {
    private final List<AuditEntry> all = new ArrayList<>();

    @Override
    public synchronized void save(AuditEntry entry) {
        all.add(entry);
    }

    @Override
    public synchronized List<AuditEntry> recent(int limit) {
        List<AuditEntry> r = new ArrayList<>(all.subList(Math.max(0, all.size() - limit), all.size()));
        Collections.reverse(r);
        return r;
    }
}
