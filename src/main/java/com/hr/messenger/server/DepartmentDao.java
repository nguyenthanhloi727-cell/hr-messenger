package com.hr.messenger.server;

import java.util.List;

/** Lưu phòng ban, thành viên và tin nhắn phòng ban. */
public interface DepartmentDao {
    /**
     * Tạo phòng; nếu {@code head != null} thì thêm luôn người đó làm thành viên.
     *
     * @return phòng vừa tạo, hoặc {@code null} nếu trùng tên hay {@code head} đã thuộc phòng khác.
     */
    Department create(String name, String head, boolean bossRoom);

    Department findById(long id);

    List<Department> findAll();

    /** Đổi trưởng phòng (người mới phải là thành viên của phòng). */
    void setHead(long departmentId, String username);

    /** Mỗi người thuộc tối đa một phòng. @return id phòng, hoặc {@code null} nếu chưa thuộc phòng nào. */
    Long departmentOf(String username);

    List<String> members(long departmentId);

    /** @return false nếu người này đã thuộc một phòng. */
    boolean addMember(long departmentId, String username);

    void removeMember(long departmentId, String username);

    /** Lưu tin cùng khóa của từng người; bản của chính người gửi coi như đã nhận. */
    void saveMessage(DepartmentMessage m);

    /** Tin mà {@code username} có khóa để đọc, cũ trước mới sau. */
    List<DepartmentMessage> history(long departmentId, String username, int limit);

    /** Tin (của mọi phòng) chưa đẩy được tới {@code username}, cũ trước mới sau. */
    List<DepartmentMessage> undelivered(String username);

    void markDelivered(long messageId, String username);
}
