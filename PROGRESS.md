# HR Messenger — Progress

> Mỗi phiên AI (của bất kỳ ai trong nhóm) chỉ làm **đúng 1 task chưa tick** trong bảng dưới, chọn task có STT nhỏ nhất đang "Chưa làm" — không tự chia việc theo người, không nhảy cóc chọn task mình thích. Thứ tự STT đã xếp để các task không sửa trùng file với nhau; nhảy cóc dễ gây conflict.
>
> **Quy trình 1 task:**
> 1. `git pull --rebase` trước khi bắt đầu — nếu task định làm vừa bị người khác tick, chọn task kế tiếp.
> 2. Code đúng trong phạm vi cột **File chính** (không sửa lan sang file của task khác).
> 3. Chạy theo cột **Test nhanh**, xanh mới được tick.
> 4. Tick trạng thái task này trong bảng, `git add`, `git commit -m "feat(hr-messenger): <mô tả> (HR-xx)"`, rồi **push thẳng nhánh main** (không PR) — xem CLAUDE.md.
>
> Quyết định lớn/đổi kiến trúc thì sửa PLAN.md, không sửa ở đây.

## Task 0 — Thiết lập (làm 1 lần, trước mọi task HR-xx)

| STT | Task | Việc cụ thể | Trạng thái |
|---|---|---|---|
| HR-00 | Tạo repo GitHub riêng cho HR Messenger | Tạo repo mới, đổi `origin` của thư mục `hr-messenger` (hoặc clone riêng ra ngoài worktree này) sang repo đó, push nhánh `main` lần đầu. | Xong |

## Danh sách task

| STT | Task | File chính | Test nhanh | Trạng thái |
|---|---|---|---|---|
| HR-01 | Sequence diagram + bảng giao thức mở rộng (mục 7, 9 PLAN.md) | `docs/sequence-diagrams.md` (mới) | Đọc lại khớp đúng 4 luồng: login, gửi tin, offline, bị kick | Xong |
| HR-02 | `Packet` thêm trường `requestId` | `common/Packet.java` | `mvn -q compile` | Xong |
| HR-03 | `PacketType` thêm `PING`, `ONLINE_LIST`, `USER_STATUS`, `ADMIN_SET_ROLE` (nếu thiếu) | `common/PacketType.java` | `mvn -q compile` | Xong |
| HR-04 | `AuthService`: admin tạo sẵn lúc khởi động từ biến môi trường, bỏ "người đăng ký đầu tiên làm admin" | `server/AuthService.java` | Unit test: khởi động server, admin login được, user thường đăng ký không thành admin | Xong |
| HR-05 | `AuthService` + `UserAccount`: đếm số lần sai liên tiếp, khóa 5 phút sau 5 lần sai | `server/AuthService.java`, `server/UserAccount.java` | Unit test: sai 5 lần → `ERROR` khóa; sai lần 6 trong 5 phút vẫn báo khóa; qua 5 phút login lại được | Xong |
| HR-06 | `AccessControl`: bổ sung quyền cho `LOGOUT`, `ONLINE_LIST`, `USER_STATUS`, `ADMIN_LOCK_USER`, `ADMIN_SET_ROLE` | `server/AccessControl.java` | Unit test theo bảng phân quyền mục 6 PLAN.md | Xong |
| HR-07 | `ChatServer`: đổi `newCachedThreadPool` → pool giới hạn, `ConcurrentHashMap` danh sách online | `server/ChatServer.java` | `mvn -q compile` + chạy server, 3 client giả lập kết nối không lỗi | Xong |
| HR-08 | `ClientHandler`: `requestId` ghép gói trả lời, `synchronized` khi ghi socket, `out.reset()` sau mỗi gói gửi, PING/`setSoTimeout` | `server/ClientHandler.java` | Test chat dài (vài nghìn gói) bộ nhớ không tăng dần; rút mạng 1 client → server đặt offline đúng sau timeout | Xong |
| HR-09 | SQL Server: `schema.sql` (bảng `users`, `messages`) + `SqlUserDao`, `SqlMessageDao` (JDBC) giữ nguyên interface `UserDao`/`MessageDao`; thêm `mssql-jdbc` vào `pom.xml` | `schema.sql` (mới), `server/SqlUserDao.java` (mới), `server/SqlMessageDao.java` (mới), `pom.xml` | Chạy `schema.sql` trong SSMS không lỗi; DAO CRUD qua unit test với DB dev | Xong |
| HR-10 | `ChatServer`: chuyển sang dùng `SqlUserDao`/`SqlMessageDao` thay `InMemory*Dao`; thêm TLS (`SSLServerSocket`), script tạo keystore self-signed cho demo | `server/ChatServer.java`, script tạo keystore (mới) | Server khởi động với TLS, client test bằng `SSLSocket` kết nối được | Xong |
| HR-11 | `KeyStoreManager`: sinh cặp RSA-2048, lưu `keys/<user>.key` mã hoá bằng PBKDF2+AES-GCM, chặn path traversal tên file | `crypto/KeyStoreManager.java` | Unit test: sinh khoá, mở lại bằng đúng/sai mật khẩu, thử tên file `../../etc` bị chặn | Xong |
| HR-12 | `MessageCrypto`/`CryptoUtil`: AES-256-GCM mã nội dung, bọc khoá AES bằng RSA-OAEP cho người gửi + người nhận, ký bản mã | `crypto/MessageCrypto.java`, `crypto/CryptoUtil.java` | Unit test: mã hoá rồi giải mã ra đúng nội dung, sai chữ ký bị từ chối | Xong |
| HR-13 | `client/ChatClient`: luồng nền đọc socket qua `SSLSocket`, dispatch theo `PacketType` | `client/ChatClient.java` (mới) | Kết nối thử tới server đang chạy, nhận được `OK` | Xong |
| HR-14 | `client/ClientSession`: quản lý trạng thái đăng nhập, gọi `KeyStoreManager`/`MessageCrypto` khi gửi/nhận | `client/ClientSession.java` (mới) | Login giả lập qua `ClientSession`, gửi 1 tin, server lưu đúng | Xong |
| HR-15 | `client/ClientMain` — điểm khởi chạy client (console tạm, chưa có UI) | `client/ClientMain.java` (mới) | Chạy `ClientMain`, login + gửi/nhận tin qua console | Xong |
| HR-16 | NetBeans: `LoginFrame` (JFrame Form) nối `ClientSession` | `client/ui/LoginFrame.form`, `client/ui/LoginFrame.java` (mới) | Mở NetBeans chạy thử, login đúng/sai đều phản hồi đúng trên UI | Xong |
| HR-17 | NetBeans: `ChatFrame` (JFrame Form) — gửi/nhận tin, lịch sử, `invokeLater` khi cập nhật UI từ luồng nền | `client/ui/ChatFrame.form`, `client/ui/ChatFrame.java` (mới) | 2 client Swing chat qua lại được, không treo UI | Xong |
| HR-18 | NetBeans: `AdminFrame` (JFrame Form) — khoá/mở khoá user, đổi vai trò, danh sách online | `client/ui/AdminFrame.form`, `client/ui/AdminFrame.java` (mới) | Admin khoá 1 user → phiên user đó đang mở bị đóng ngay (kick) | Xong |
| HR-19 | Offline delivery: cờ `delivered=false`, gửi bù khi người nhận online lại, phát `USER_STATUS` | `server/ClientHandler.java`, `server/SqlMessageDao.java`, `client/ChatFrame.java` | Gửi tin cho user offline → tin có `delivered=false`; user đó online lại nhận được bù | Xong |
| HR-20 | Fingerprint khoá công khai hiển thị trong `ChatFrame` để đối chiếu | `client/ui/ChatFrame.java`, `crypto/KeyStoreManager.java` | 2 client đối chiếu fingerprint khớp nhau | Xong |
| HR-21 | Chạy đủ bộ test mục 10 PLAN.md, ghi lại kết quả | `docs/TESTS.md` (mới) | Tất cả ca test mục 10 PLAN.md pass, có ghi chú | Xong |
| HR-22 | Hoàn thiện báo cáo: sequence diagram cuối cùng, bảng giao thức, bảng test case | `docs/REPORT.md` (mới) hoặc file báo cáo nhóm yêu cầu | Đọc lại đủ 3 mục theo yêu cầu mục 10 PLAN.md | Xong |
| HR-23 | `AppMain` (điểm khởi chạy Swing): mở `LoginFrame`, đăng nhập xong mở `ChatFrame` (+ `AdminFrame` nếu `HR_ADMIN`); đăng xuất ở màn nào cũng quay về `LoginFrame`. `pom.xml`: `maven-jar-plugin` đặt `AppMain` làm Main-Class để NetBeans "Run Project" chạy thẳng vào UI thay vì console (`ClientMain`) | `client/ui/AppMain.java` (mới), `pom.xml` | `mvn -q compile`; mở project bằng NetBeans (Open Project → thư mục chứa `pom.xml`), Run Project ra `LoginFrame`, đăng nhập mở đúng `ChatFrame`/`AdminFrame` | Xong |
| HR-24 | Phòng ban: một người nhắn cả phòng thấy (mã hoá cho từng thành viên); tài khoản sếp tạo sẵn, vai trò quản lí, phòng "Ban quản lí" gồm sếp + mọi quản lí; sếp tạo phòng không giới hạn (mục 6, 7.3 PLAN.md) | `server/Department*.java`, `server/*DepartmentDao.java` (mới), `client/ui/DepartmentFrame.*` (mới), `common/`, `server/`, `client/`, `crypto/MessageCrypto.java`, `schema.sql` | `mvn test` (có `DepartmentTest`); chạy lại `schema.sql` không lỗi; sếp tạo phòng, trưởng phòng nhắn, nhân viên nhận trên UI | Xong |
| HR-25 | Danh sách người dùng trên màn chat: bấm chọn thay cho gõ tên, có trạng thái online, đánh dấu tin mới, tự cập nhật | `client/ui/ChatFrame.*`, `client/ClientSession.java` | `mvn test` (`AuditLogTest`); 4 client: người này online/offline/bị khóa thì danh sách người kia đổi ngay | Xong |
| HR-26 | Nhật ký quản trị: ai khóa/mở khóa ai, đổi vai trò, tạo phòng/đổi trưởng phòng/thêm bớt người, lúc nào; chỉ admin và sếp xem | `server/Audit*.java`, `server/*AuditDao.java` (mới), `server/ClientHandler.java`, `client/ui/AdminFrame.*`, `schema.sql` | `mvn test` (`AuditLogTest`); chạy lại `schema.sql`; admin khóa 1 user → hiện dòng nhật ký | Xong |
| HR-27 | Cửa sổ Phòng ban chỉ mở khi bấm nút "Phòng ban" (không tự bật lúc đăng nhập hay khi có tin; có tin thì nút đổi màu và báo ở màn chat), thêm nút "Thoát" | `client/ui/DepartmentFrame.*`, `client/ui/ChatFrame.java`, `client/ui/AppMain.java` | `mvn test`; đăng nhập nhân viên → chỉ hiện màn chat; bấm Phòng ban → mở, Thoát → đóng, vẫn đăng nhập | Xong |
| HR-28 | Admin toàn quyền quản lí (tài khoản, vai trò quản lí, phòng ban, khóa được cả sếp) nhưng không gửi/nhận tin; đăng nhập admin chỉ có màn quản trị kèm nút "Phòng ban". Đóng hết cửa sổ thì client tự ngắt kết nối | `server/AccessControl.java`, `server/DepartmentService.java`, `server/ClientHandler.java`, `client/ui/*`, `PLAN.md` mục 6 | `mvn test` (`DepartmentTest`); đăng nhập admin → tạo phòng được, không có màn chat; nhân viên không thấy admin trong danh sách | Xong |

## Ghi chú chống chồng chéo
- Các task **liên tiếp cùng 1 file** (vd HR-04/HR-05 cùng `AuthService.java`) phải làm **tuần tự**, không chạy song song 2 phiên AI trên cùng file.
- Nếu có nhiều người/nhiều phiên AI cùng lúc: luôn `git pull --rebase` trước, lấy task chưa tick có STT nhỏ nhất, và chỉ sửa đúng cột "File chính" — nhờ vậy dù chạy đồng thời cũng khó đụng file nhau vì thứ tự đã tách theo nhóm file (common → server → SQL/TLS → crypto → client → UI → tích hợp → test/báo cáo).
