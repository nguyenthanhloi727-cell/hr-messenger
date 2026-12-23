# HR Messenger

Ứng dụng nhắn tin client-server có mã hoá cho phòng Nhân sự (đồ án riêng, thuyết trình/demo thứ 5). Repo độc lập, không liên quan đồ án ShopPC-Website.

Đặc tả chi tiết: [PLAN.md](PLAN.md). Danh sách việc: [PROGRESS.md](PROGRESS.md).

## Quy trình làm việc (bắt buộc)

- Mỗi phiên AI chỉ làm **đúng 1 task** chưa tick trong PROGRESS.md (1 task = 1 context), chọn task có STT nhỏ nhất đang "Chưa làm". Không tự chia việc theo người — ai nhờ AI đọc PROGRESS.md cũng lấy task tiếp theo trong bảng, không chọn task mình thích để tránh 2 phiên cùng sửa 1 file.
- Trước khi bắt đầu: `git pull --rebase` để lấy tick/commit mới nhất. Nếu task định làm đã bị tick bởi người khác, chọn task kế tiếp.
- Chỉ sửa file trong phạm vi cột "File chính" của task đang làm trong PROGRESS.md.
- Làm xong task: chạy test theo cột "Test nhanh" tương ứng → xanh mới tick trạng thái.
- Sau khi tick: `git add` các file đã đổi (kể cả PROGRESS.md), `git commit`, rồi **push thẳng vào nhánh `main`** (không tạo PR, không để trên nhánh phụ). Trước khi push: test xanh + `git pull --rebase`.
- Commit message dạng: `feat(hr-messenger): <mô tả ngắn> (HR-xx)`.
- Quyết định lớn/đổi kiến trúc (ví dụ đổi phương án mã hoá, đổi CSDL) thì ghi vào PLAN.md, không ghi ở PROGRESS.md.

## Không được làm

- Hardcode mật khẩu admin, khoá riêng RSA, mật khẩu keystore trong code — chỉ lấy từ biến môi trường / file cấu hình không commit.
- Tự đổi thứ tự task trong PROGRESS.md để làm trước cho tiện — thứ tự đã xếp theo nhóm file (common → server → SQL/TLS → crypto → client → UI → tích hợp → test/báo cáo) để tránh 2 task cùng lúc đụng 1 file.
- Dùng float/double cho các phép tính liên quan an toàn (độ dài khoá, offset buffer...).
