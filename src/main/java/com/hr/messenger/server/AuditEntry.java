package com.hr.messenger.server;

/**
 * Một dòng nhật ký quản trị: ai ({@code actor}) làm gì ({@code action}) với ai ({@code target}), lúc nào.
 * Không bao giờ chứa mật khẩu, khóa hay nội dung tin nhắn.
 */
public record AuditEntry(String actor, String action, String target, long timestamp) {
}
