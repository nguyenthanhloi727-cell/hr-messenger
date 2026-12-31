package com.hr.messenger.server;

import java.util.List;

/** Nhật ký quản trị: chỉ ghi thêm và đọc, cố ý không có hàm sửa/xóa. */
public interface AuditDao {
    void save(AuditEntry entry);

    /** @return tối đa {@code limit} dòng, mới nhất trước. */
    List<AuditEntry> recent(int limit);
}
