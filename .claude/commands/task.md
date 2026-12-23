---
description: Làm task tiếp theo trong PROGRESS.md theo đúng quy trình (1 task/phiên), luôn trả lời bằng tiếng Việt.
---

**Luôn trả lời người dùng bằng tiếng Việt trong lệnh này, kể cả khi họ gõ tiếng Anh.**

Thực hiện đúng quy trình bắt buộc trong CLAUDE.md và PROGRESS.md:

1. `git pull --rebase` để lấy tick/commit mới nhất. Nếu task định làm đã bị tick bởi người khác, chọn task kế tiếp.
2. Đọc PROGRESS.md, chọn task có **STT nhỏ nhất** đang "Chưa làm" trong bảng "Danh sách task" (không tự chọn task theo sở thích).
3. Đọc PLAN.md phần liên quan để hiểu rõ yêu cầu của task đó trước khi sửa code.
4. Chỉ sửa file nằm trong phạm vi cột **File chính** của task đang làm — không sửa lan sang file của task khác.
5. Chạy đúng lệnh ở cột **Test nhanh** tương ứng. Chỉ tick khi test xanh.
6. Tick trạng thái task thành "Xong" trong PROGRESS.md.
7. `git add` các file đã đổi (kể cả PROGRESS.md), `git commit -m "feat(hr-messenger): <mô tả ngắn> (HR-xx)"`.
8. Trước khi push: test xanh + `git pull --rebase` lại lần nữa để chắc chắn không bị lệch.
9. Push thẳng vào nhánh `main` (không tạo PR, không để trên nhánh phụ).

Không được:
- Hardcode mật khẩu admin, khoá riêng RSA, mật khẩu keystore trong code.
- Tự đổi thứ tự task trong PROGRESS.md.
- Dùng float/double cho các phép tính liên quan an toàn (độ dài khoá, offset buffer...).

Sau khi xong, báo cáo ngắn gọn bằng tiếng Việt: đã làm task nào, sửa file gì, kết quả test, đã commit/push chưa.
