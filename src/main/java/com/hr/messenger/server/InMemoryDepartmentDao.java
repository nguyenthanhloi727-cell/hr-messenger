package com.hr.messenger.server;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Bản chạy thử, mất dữ liệu khi tắt server. */
public class InMemoryDepartmentDao implements DepartmentDao {
    private final Map<Long, Department> departments = new LinkedHashMap<>();
    private final Map<String, Long> memberOf = new LinkedHashMap<>();
    private final List<DepartmentMessage> messages = new ArrayList<>();
    /** "messageId|username" của các bản đã đẩy tới người nhận. */
    private final Set<String> delivered = new HashSet<>();
    private long departmentSeq;
    private long messageSeq;

    @Override
    public synchronized Department create(String name, String head, boolean bossRoom) {
        if (head != null && memberOf.containsKey(head)
                || departments.values().stream().anyMatch(d -> d.name().equalsIgnoreCase(name))) {
            return null;
        }
        Department d = new Department(++departmentSeq, name, head, bossRoom);
        departments.put(d.id(), d);
        if (head != null) {
            memberOf.put(head, d.id());
        }
        return d;
    }

    @Override
    public synchronized Department findById(long id) {
        return departments.get(id);
    }

    @Override
    public synchronized List<Department> findAll() {
        return new ArrayList<>(departments.values());
    }

    @Override
    public synchronized void setHead(long departmentId, String username) {
        departments.computeIfPresent(departmentId, (id, d) -> new Department(id, d.name(), username, d.bossRoom()));
    }

    @Override
    public synchronized Long departmentOf(String username) {
        return memberOf.get(username);
    }

    @Override
    public synchronized List<String> members(long departmentId) {
        List<String> r = new ArrayList<>();
        memberOf.forEach((user, dept) -> {
            if (dept == departmentId) {
                r.add(user);
            }
        });
        return r;
    }

    @Override
    public synchronized boolean addMember(long departmentId, String username) {
        return memberOf.putIfAbsent(username, departmentId) == null;
    }

    @Override
    public synchronized void removeMember(long departmentId, String username) {
        memberOf.remove(username, departmentId);
    }

    @Override
    public synchronized void saveMessage(DepartmentMessage m) {
        m.id = ++messageSeq;
        messages.add(m);
        delivered.add(m.id + "|" + m.sender);
    }

    @Override
    public synchronized List<DepartmentMessage> history(long departmentId, String username, int limit) {
        List<DepartmentMessage> r = new ArrayList<>();
        for (DepartmentMessage m : messages) {
            if (m.departmentId == departmentId && m.keys.containsKey(username)) {
                r.add(copyFor(m, username));
            }
        }
        return r.size() <= limit ? r : new ArrayList<>(r.subList(r.size() - limit, r.size()));
    }

    @Override
    public synchronized List<DepartmentMessage> undelivered(String username) {
        List<DepartmentMessage> r = new ArrayList<>();
        for (DepartmentMessage m : messages) {
            if (m.keys.containsKey(username) && !delivered.contains(m.id + "|" + username)) {
                r.add(copyFor(m, username));
            }
        }
        return r;
    }

    @Override
    public synchronized void markDelivered(long messageId, String username) {
        delivered.add(messageId + "|" + username);
    }

    private static DepartmentMessage copyFor(DepartmentMessage m, String username) {
        DepartmentMessage c = new DepartmentMessage();
        c.id = m.id;
        c.departmentId = m.departmentId;
        c.sender = m.sender;
        c.body = m.body;
        c.sig = m.sig;
        c.timestamp = m.timestamp;
        c.keys.put(username, m.keys.get(username));
        return c;
    }
}
