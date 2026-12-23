# HR Messenger — Báo cáo (HR-22, mục 10 PLAN.md)

> Tổng hợp 3 mục báo cáo theo yêu cầu "Danh mục nộp báo cáo" ở mục 10 [PLAN.md](../PLAN.md):
> sequence diagram, bảng giao thức, bảng test case và kết quả. Nội dung dưới đây tổng hợp lại từ
> [docs/sequence-diagrams.md](sequence-diagrams.md) (HR-01) và [docs/TESTS.md](TESTS.md) (HR-21) —
> xem 2 file đó để biết chi tiết/ghi chú đầy đủ.

## 1. Sequence diagram

Bốn luồng theo yêu cầu: đăng nhập, gửi tin, offline (gửi bù), bị kick. Xem đầy đủ cú pháp Mermaid
tại [docs/sequence-diagrams.md](sequence-diagrams.md#1-luồng-đăng-nhập-login), các mục 1–4.

| Luồng | Tóm tắt | Chi tiết |
|---|---|---|
| Đăng nhập (`LOGIN`) | Client gửi `LOGIN`; server tra `AuthService`/DB; sai mật khẩu 5 lần liên tiếp thì khóa 5 phút; đúng thì trả `OK {role}` và broadcast `USER_STATUS online=true`. | [Mục 1](sequence-diagrams.md#1-luồng-đăng-nhập-login) |
| Gửi tin (`SEND_MESSAGE`) | Client lấy khóa công khai người nhận, mã AES-GCM nội dung, bọc khóa AES bằng RSA-OAEP cho cả 2 bên, ký bản mã; server gán `from` theo phiên (không tin client), lưu DB, đẩy ngay nếu người nhận online. | [Mục 2](sequence-diagrams.md#2-luồng-gửi-tin-send_message) |
| Offline / gửi bù | Người nhận offline → lưu `delivered=false`; khi họ đăng nhập lại, server lấy các tin `delivered=false` và gửi bù theo thứ tự thời gian, rồi broadcast `USER_STATUS online=true`. | [Mục 3](sequence-diagrams.md#3-luồng-gửi-bù-tin-offline-người-nhận-online-lại) |
| Bị kick (`ADMIN_LOCK_USER`) | Admin khóa tài khoản → server kiểm quyền (chỉ `HR_ADMIN`), đặt trạng thái khóa trong DB, nếu phiên đang mở thì đóng socket ngay và broadcast `USER_STATUS online=false`. | [Mục 4](sequence-diagrams.md#4-luồng-bị-khóa--bị-kick-admin_lock_user) |

## 2. Bảng giao thức

Bảng gói tin đầy đủ (mở rộng từ mục 7.1 PLAN.md, thêm trường dữ liệu mang theo và gói phản hồi
tương ứng) — xem [docs/sequence-diagrams.md, mục 5](sequence-diagrams.md#5-bảng-giao-thức-mở-rộng):

| Gói | Hướng | Trường chính | Phản hồi | Ghi chú |
|---|---|---|---|---|
| `LOGIN` | C→S | `requestId`, `username`, `passwordHash` | `OK {role}` hoặc `ERROR` | Sai 5 lần liên tiếp → khóa 5 phút |
| `LOGOUT` | C→S | `requestId` | `OK` | Server xóa khỏi danh sách online, broadcast `USER_STATUS` |
| `GET_PUBLIC_KEY` | C→S | `requestId`, `username` | `PUBLIC_KEY {username, publicKey}` hoặc `ERROR` | |
| `PUBLIC_KEY` | S→C | `requestId`, `username`, `publicKey` | — | Trả lời cho `GET_PUBLIC_KEY` |
| `SEND_MESSAGE` | C→S | `requestId`, `to`, `cipherText`, `keyForSender`, `keyForRecipient`, `signature` | `OK` hoặc `ERROR` | `from` do server gán theo phiên, không nhận từ client |
| `INCOMING_MESSAGE` | S→C | `from`, `cipherText`, `keyForRecipient`, `signature`, `sentAt` | — | Đẩy ngay nếu người nhận online; gửi bù khi họ online lại |
| `GET_HISTORY` | C→S | `requestId`, `withUser`, `beforeMessageId` (phân trang) | `HISTORY {messages[]}` hoặc `ERROR` | Tối đa 50 tin/lần, chỉ trả hội thoại của chính người gọi |
| `HISTORY` | S→C | `requestId`, `messages[]` | — | Trả lời cho `GET_HISTORY` |
| `ONLINE_LIST` | C→S | `requestId` | `ONLINE_LIST {usernames[]}` | Dùng chung type cho cả yêu cầu và phản hồi |
| `USER_STATUS` | S→C | `username`, `online` | — | Server tự phát khi có người đăng nhập/thoát/bị kick/hết hạn PING |
| `ADMIN_LOCK_USER` | C→S | `requestId`, `targetUsername`, `lock` | `OK` hoặc `ERROR` | Chỉ `HR_ADMIN`; khóa thì kick phiên đang mở |
| `ADMIN_SET_ROLE` | C→S | `requestId`, `targetUsername`, `role` | `OK` hoặc `ERROR` | Chỉ `HR_ADMIN` |
| `PING` | C→S | `requestId` | `OK` | Client gửi định kỳ 15–30s; server `setSoTimeout` 60–90s |
| `OK` | S→C | `requestId`, dữ liệu tùy gói | — | Phản hồi thành công chung |
| `ERROR` | S→C | `requestId` (nếu có), `message` | — | Phản hồi lỗi chung, không lộ chi tiết nhạy cảm |

## 3. Bảng test case và kết quả

Kết quả đầy đủ (môi trường, lệnh chạy, ghi chú chi tiết) ở [docs/TESTS.md](TESTS.md). Tóm tắt:

### 3.1 Unit test tự động (`mvn test`)

| Lớp test | Số ca | Kết quả |
|---|---|---|
| `ChatClientTest` | 1 | PASS |
| `ClientSessionTest` | 1 | PASS |
| `KeyStoreManagerTest` | 5 | PASS |
| `MessageCryptoTest` | 3 | PASS |
| `InMemoryMessageDaoTest` | 2 | PASS |
| **Tổng** | **12** | **PASS, 0 lỗi** |

### 3.2 Test tích hợp thủ công (mục 10 PLAN.md)

| # | Kịch bản | Kết quả | Ghi chú |
|---|---|---|---|
| 1 | 3 client đăng ký + đăng nhập đồng thời | PASS | Cả 3 online, server không lỗi |
| 2 | Gửi tin qua lại; người thứ 3 không đọc được lịch sử của 2 người kia | PASS | `getHistory` chỉ trả hội thoại của chính người gọi |
| 3 | Tin cho người offline → `delivered=false`, gửi bù khi online lại | PASS (phát hiện 1 lỗi đua ở client, xem TESTS.md) | Server lưu/gửi bù đúng; lỗi đua nằm ngoài phạm vi file HR-21 |
| 4a | Gửi byte rác | PASS | Server bắt `StreamCorruptedException`, không crash |
| 4b | Gửi đối tượng sai kiểu | PASS | Server bắt `ClassCastException`, không crash |
| 4c | Gửi tin quá lớn (> `MAX_BODY`) | PASS | Server trả `ERROR`, từ chối lưu |
| 5 | Sai mật khẩu 5 lần liên tiếp → khóa tạm | PASS | Lần thứ 6 dù đúng mật khẩu vẫn báo đang khóa |
| 5b | Sau 5 phút tự mở khóa, reset số lần sai | PASS | Kiểm bằng mốc thời gian giả lập |
| 6 | Admin khóa tài khoản đang mở → kick ngay | PASS | Kết nối TLS đóng trong ~300ms |
| 7 | Rút mạng đột ngột → server tự phát hiện qua `SO_TIMEOUT`, đặt offline | PASS | Thời gian thực tế hơi dài hơn hằng số do tranh CPU trong môi trường test, không phải lỗi logic |
| 8 | Chat liên tục 3000 tin không lỗi, không treo | PASS | ~5.5 giây, không OOM/chậm dần |

### 3.3 Hạn chế của lần kiểm thử (môi trường)

- Không có instance SQL Server thật trong môi trường agent → `SqlUserDao`/`SqlMessageDao` chỉ compile sạch, chưa test tích hợp thật ở đây (đã xác nhận thủ công ở HR-09/HR-10).
- Giao diện NetBeans (`LoginFrame`/`ChatFrame`/`AdminFrame`) chưa chạy được trong môi trường agent (không có màn hình/NetBeans) — cần người chạy thử trực tiếp trước khi thuyết trình.
- Phát hiện 1 lỗi đua (race condition) ở `client/ClientSession.java` khi nhận gói gửi bù ngay sau khi đăng nhập xong (chi tiết ở TESTS.md, mục "Lỗi phát hiện ở kịch bản 3") — cần một task riêng để sửa, không nằm trong phạm vi HR-21/HR-22.
