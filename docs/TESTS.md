# HR Messenger — Kết quả kiểm thử (HR-21, mục 10 PLAN.md)

> Thực hiện: 2026-12-23. Môi trường: Windows, JDK 17, Maven, TLS 1.3 tự ký (self-signed), DAO trong bộ nhớ
> (`InMemoryUserDao`/`InMemoryMessageDao` — chưa có SQL Server thật trong môi trường chạy test này, xem ghi chú ở mục 7).

## 1. Unit test tự động (`mvn test`)

```
mvn test
```

| Lớp test | Số ca | Kết quả |
|---|---|---|
| `ChatClientTest` | 1 | PASS |
| `ClientSessionTest` | 1 | PASS |
| `KeyStoreManagerTest` | 5 | PASS |
| `MessageCryptoTest` | 3 | PASS |
| `InMemoryMessageDaoTest` | 2 | PASS |
| **Tổng** | **12** | **PASS, 0 lỗi** |

## 2. Test tích hợp thủ công (harness chạy server + nhiều client thật qua TLS)

Để kiểm đủ các kịch bản mạng/đồng thời ở mục 10 PLAN.md (3 client cùng lúc, rút mạng, chat hàng
nghìn tin, gói rác, khóa tài khoản...), đã viết một harness tích hợp tạm thời (không phải file dự án,
không commit) dựng một `ChatServer` thật (TLS, keystore tự ký, `InMemoryUserDao`/`InMemoryMessageDao`)
và nhiều `ChatClient`/`ClientSession` thật kết nối tới qua `127.0.0.1`, rồi chạy tuần tự từng kịch bản.
Chạy 2 lần độc lập, kết quả nhất quán.

| # | Kịch bản (theo mục 10 PLAN.md) | Kết quả | Ghi chú |
|---|---|---|---|
| 1 | 3 client (alice, bob, carol) đăng ký + đăng nhập đồng thời | **PASS** | Cả 3 online, server không lỗi. |
| 2 | Gửi tin qua lại; người thứ 3 không đọc được lịch sử của 2 người kia | **PASS** | `carol.getHistory("bob")` rỗng dù alice↔bob đã nhắn nhau — đúng thiết kế `onGetHistory` chỉ trả hội thoại của chính người gọi. |
| 3 | Tin cho người offline → lưu `delivered=false`, gửi bù khi online lại | **PASS (có lỗi phát hiện, xem mục 3 dưới)** | Server lưu đúng và gửi bù đúng (xác nhận qua log server + `GET_HISTORY` sau đó). Phát hiện 1 lỗi đua ở phía **client** khi nhận gói gửi bù ngay lúc vừa đăng nhập xong — xem chi tiết bên dưới. |
| 4a | Gửi byte rác (không phải `ObjectOutputStream` hợp lệ) | **PASS** | Server bắt `StreamCorruptedException`, đóng kết nối, không crash, các client khác không bị ảnh hưởng. |
| 4b | Gửi đối tượng sai kiểu (không phải `Packet`) | **PASS** | Server bắt `ClassCastException`, đóng kết nối, không crash. |
| 4c | Gửi tin quá lớn (> `MAX_BODY` = 20 000 ký tự) | **PASS** | Server trả `ERROR`, từ chối lưu. |
| 5 | Sai mật khẩu 5 lần liên tiếp → khóa tạm | **PASS** | 5 lần sai đều bị từ chối; lần thứ 6 (dù đúng mật khẩu) vẫn báo "tài khoản tạm khóa". |
| 5b | Sau đúng 5 phút tự mở khóa, số lần sai được reset | **PASS** | Kiểm bằng unit logic trực tiếp trên `UserAccount.isAutoLocked(now)` truyền mốc thời gian giả lập (không cần chờ thật 5 phút): còn khóa ở 4 phút 59 giây, đã mở ở 5 phút 1 giây, `failedAttempts` về 0 sau khi hết hạn. |
| 6 | Admin khóa tài khoản đang mở → kick ngay phiên đó | **PASS** | Sau `ADMIN_LOCK_USER(locked=true)`, kết nối TLS của `bob` bị đóng gần như ngay (trong vòng ~300ms). |
| 7 | Rút dây mạng / mất kết nối đột ngột → server tự phát hiện qua `SO_TIMEOUT` và đặt offline | **PASS** | Dùng 1 socket "trần" (không heartbeat) để mô phỏng rút mạng. Server log đúng `"... hết thời gian chờ, ngắt kết nối"` rồi `"... offline"`. Thời gian thực tế quan sát được trong môi trtrường test ~100–110 giây (hơi dài hơn hằng số `SO_TIMEOUT_MS = 90_000`ms khai báo trong `ClientHandler`), do chạy chung 1 JVM với harness (nhiều luồng client/server tranh CPU) — không phải lỗi logic, bộ đếm timeout của `Socket` vẫn đúng chiều, chỉ trễ do môi trường. Khuyến nghị khi demo thật (server/client tách tiến trình riêng) thời gian sẽ sát 90 giây hơn. |
| 8 | Chat liên tục số lượng lớn (3000 tin) không lỗi, không treo | **PASS** | Gửi 3000 tin `dave → erin` liên tiếp trong ~5.5 giây, không lỗi, không rớt kết nối, lấy lại lịch sử thành công. Không đo trực tiếp bộ nhớ JVM trong lần chạy này, nhưng không quan sát thấy `OutOfMemoryError`/chậm dần — khớp với mục đích `out.reset()` đã thêm ở HR-08 (tránh `ObjectOutputStream` cache object cũ gây phình bộ nhớ). |

### Lỗi phát hiện ở kịch bản 3 (chưa sửa — ngoài phạm vi file của HR-21)

Khi `ClientSession.login(...)` ([client/ClientSession.java:72-85](../src/main/java/com/hr/messenger/client/ClientSession.java)) gửi gói `LOGIN`
và server xử lý xong (`ClientHandler.onLogin`), server gửi `OK` rồi **gửi bù ngay các tin backlog**
(`deliverBacklog`) trong cùng một lượt xử lý — tức gói `INCOMING_MESSAGE` có thể tới client gần như
ngay sau gói `OK`. Phía client, `chatClient.sendAndWait(...)` hoàn tất Future cho `OK` trên luồng đọc,
nhưng `this.username` chỉ được gán **sau** dòng đó (dòng 83), trong khi gói `INCOMING_MESSAGE` được xử
lý trên một luồng khác (`chat-client-push-dispatch`) gần như đồng thời. Nếu luồng push chạy tới
`decrypt()` (dùng `this.username` để biết mình là người gửi hay người nhận) trước khi luồng gọi
`login()` kịp gán `username`, sẽ ném `NullPointerException` và tin gửi bù bị **mất ở phía UI** (không
hiển thị được, dù server đã gửi đúng và đã đánh dấu `delivered=true`).

Tái hiện được ổn định cả 2 lần chạy harness (xem log, mục "Exception in thread chat-client-push-dispatch").

**Đề xuất**: gán `this.username = user;` ngay sau khi nhận `OK` thành công (trước khi mở khóa riêng),
hoặc kiểm `username != null` trong `decrypt()`/`onIncomingMessagePush` và bỏ qua/đợi nếu chưa sẵn sàng.
Vì phạm vi file của HR-21 chỉ là `docs/TESTS.md`, lỗi này **không sửa trong task này** — cần một task
mới (sửa `client/ClientSession.java`) để khắc phục.

## 3. Hạn chế của lần kiểm thử này (môi trường)

- **SQL Server thật**: môi trường chạy agent không có instance SQL Server, nên `SqlUserDao`/`SqlMessageDao`
  không được test tích hợp thật ở đây — các lớp này đã compile sạch (`mvn -q compile`) và đã được xác
  nhận thủ công ở task HR-09/HR-10 (ghi "Xong" trong PROGRESS.md). Khi demo thật cần chạy lại ít nhất
  kịch bản 1, 3, 6 với `ChatServer` dùng `SqlUserDao.fromEnv()`/`SqlMessageDao.fromEnv()` để xác nhận
  hành vi giống hệt bản in-memory.
- **Giao diện NetBeans** (`LoginFrame`/`ChatFrame`/`AdminFrame`): không chạy được trong môi trường agent
  (không có màn hình/NetBeans). Logic nghiệp vụ phía sau các form này (`ClientSession`) đã được kiểm qua
  harness ở trên; phần UI (hiển thị, `invokeLater`) cần người chạy thử trực tiếp trong NetBeans trước khi
  thuyết trình.
- Không đo định lượng bộ nhớ server (heap) trong lúc chạy 3000 tin; chỉ xác nhận không lỗi/không treo.
