# HR Messenger: kế hoạch (v2)

Ứng dụng nhắn tin client-server có mã hóa cho phòng Nhân sự.
Mục tiêu theo đề: xác thực tài khoản, nhắn tin cá nhân, lưu lịch sử, mã hóa/giải mã nội dung trước khi truyền, quản lý khóa và quyền truy cập cơ bản.

> Cập nhật file này mỗi khi nhóm chốt hoặc đổi quyết định. Dòng "Trạng thái" ở mục 11 phản ánh tiến độ thật.

## 1. Quyết định đã chốt / còn mở

| Hạng mục | Quyết định | Trạng thái |
|---|---|---|
| Ngôn ngữ, build | Java 17, Maven, mở bằng NetBeans | Chốt |
| Giao diện | Java Swing, tạo bằng **JFrame Form** của NetBeans (GUI builder) | Chốt |
| Kết nối | TCP socket + ObjectStream, có TLS | Chốt |
| Lưu trữ | **SQL Server** (quản lý bằng SSMS, theo cách lớp đang học). Thay cho SQLite ở bản v2 | Chờ xác nhận với lớp/thầy |
| Admin | Tạo sẵn lúc khởi động server (không lấy người đăng ký đầu tiên) | Chốt |
| Chống dò mật khẩu | Bắt buộc: sai 5 lần thì khóa 5 phút | Chốt |
| Thứ tự làm | Chốt phạm vi + giao thức, compile + test server, rồi mới làm client | Chốt |
| **Mã hóa nội dung** | Phương án 1 (hybrid RSA+AES + TLS) hay phương án 2 (chỉ TLS) | **MỞ: cần nhóm/thầy chốt** |

### Mã hóa: hai phương án
Đề ghi "mã hóa/giải mã nội dung **trước khi truyền**" và "**quản lý khóa**", nên cách hiểu an toàn là bắt buộc mã hóa ở tầng ứng dụng.

- **Phương án 1 (đề xuất):** giữ hybrid RSA+AES đầu cuối, thêm TLS cho đường truyền, thêm fingerprint khóa và chữ ký người gửi.
- **Phương án 2:** chỉ TLS. Chỉ chọn nếu thầy xác nhận không yêu cầu mã hóa nội dung ở tầng ứng dụng. Khi đó bỏ: quản lý file khóa riêng `keys/<user>.key` (và kiểm tra path traversal), `keyForSender`, `keyForRecipient`.

Mọi bước ở mục 11 phụ thuộc vào câu này.

## 2. Công nghệ

| Hạng mục | Chọn |
|---|---|
| Ngôn ngữ / IDE | Java 17, NetBeans, Maven |
| Giao diện | Swing |
| Kết nối | TCP + `ObjectStream`, TLS (`SSLServerSocket` / `SSLSocket`) |
| CSDL | SQL Server qua JDBC (thêm `com.microsoft.sqlserver:mssql-jdbc` vào `pom.xml`). Chuỗi nối mẫu: `jdbc:sqlserver://localhost:1433;databaseName=HRMessenger;encrypt=true;trustServerCertificate=true` |

**Chuẩn bị SQL Server:** bật giao thức TCP/IP và cổng 1433 trong SQL Server Configuration Manager, bật chế độ xác thực SQL Server and Windows, tạo login riêng cho ứng dụng (không dùng `sa`). User/mật khẩu CSDL đặt trong biến môi trường hoặc file cấu hình không commit. Tạo bảng bằng file `schema.sql` chạy trong SSMS.

**Quy ước giao diện (JFrame Form):** mỗi màn hình là một JFrame Form trong `client/ui/` (`LoginFrame`, `ChatFrame`, `AdminFrame`). Phần code do NetBeans sinh (`initComponents`, khối có nền xanh, file `.form`) không sửa tay. Logic viết ở các hàm sự kiện (`actionPerformed`...) và chỉ gọi `ChatClient`/`ClientSession`, không đưa socket hay mã hóa vào lớp giao diện. Cập nhật giao diện từ luồng nền phải qua `SwingUtilities.invokeLater`.

## 3. Kiến trúc

```
┌──────────── CLIENT (Swing) ────────────┐        ┌──────────────── SERVER ────────────────┐
│ LoginFrame / ChatFrame / AdminFrame    │        │ ChatServer (cổng 5555, thread pool)    │
│        │                               │  TLS   │   └─ ClientHandler (1 luồng / client)  │
│ ChatClient (luồng nền đọc socket)      │ ◄────► │        ├─ AccessControl (kiểm quyền)   │
│ ClientSession, MessageCrypto,          │ Packet │        ├─ AuthService (đăng nhập)      │
│ KeyStoreManager (nếu làm E2E)          │        │        └─ UserDao / MessageDao (SQLite)│
└────────────────────────────────────────┘        └────────────────────────────────────────┘
```

Mọi giao tiếp đi qua lớp `Packet` có trường `type`.

## 4. Cấu trúc thư mục

```
hr-messenger/
├─ pom.xml
├─ PLAN.md
└─ src/main/java/com/hr/messenger/
   ├─ common/   Packet, PacketType, Role
   ├─ crypto/   CryptoUtil, MessageCrypto, KeyStoreManager, CryptoException
   ├─ server/   ChatServer, ClientHandler, AuthService, AccessControl,
   │            UserAccount, StoredMessage, UserDao, MessageDao (+ bản SQLite)
   └─ client/   ChatClient, ClientSession, ClientMain, ui/ (làm trong NetBeans)
```

## 5. Thiết kế mã hóa (nếu chọn phương án 1)

**Khóa mỗi người dùng**
- Đăng ký: client sinh cặp RSA-2048, gửi khóa công khai lên server.
- Khóa riêng nằm ở `keys/<user>.key` trên máy client, khóa bằng mật khẩu (PBKDF2 sinh khóa, AES-GCM mã hóa). Tên file được kiểm tra chống path traversal.

**Gửi một tin**
1. Sinh khóa AES-256 ngẫu nhiên cho riêng tin này, mã hóa nội dung bằng AES-GCM (IV ngẫu nhiên, có kiểm tra toàn vẹn).
2. Bọc khóa AES bằng RSA-OAEP cho người nhận (`keyForRecipient`) và cho chính mình (`keyForSender`, để đọc lại lịch sử).
3. Ký bản mã bằng khóa riêng người gửi (chữ ký người gửi).
4. Gửi `{bản mã, keyForSender, keyForRecipient, chữ ký}`.

**Nhận / đọc lại:** kiểm chữ ký, dùng khóa riêng mở khóa AES, giải mã nội dung.

**Fingerprint khóa:** hiển thị hash khóa công khai của người đối thoại để hai bên đối chiếu, chống bị thay khóa.

**Mật khẩu:** server lưu PBKDF2 (120.000 vòng) + salt, không lưu mật khẩu gốc.

Server chỉ thấy bản mã nên không đọc được nội dung tin nhắn.

## 6. Phân quyền

| Thao tác | HR_STAFF | HR_MANAGER | HR_ADMIN | HR_BOSS |
|---|---|---|---|---|
| Đăng nhập, nhắn 1-1, xem lịch sử của mình, danh sách user / online | ✔ | ✔ | ✘ nhắn tin (gửi và nhận), chỉ xem danh sách | ✔ |
| Nhắn và đọc tin phòng ban mình thuộc về | ✔ | ✔ | ✘ | chỉ phòng "Ban quản lí" |
| Thêm/xóa nhân viên của phòng | ✘ | phòng mình | mọi phòng | mọi phòng |
| Tạo phòng ban (không giới hạn), đổi trưởng phòng, chỉ định quản lí | ✘ | ✘ | ✔ | ✔ |
| Khóa/mở khóa tài khoản, đổi vai trò | ✘ | ✘ | ✔ (khóa được cả sếp) | ✔ |
| Xem nhật ký quản trị | ✘ | ✘ | ✔ | ✔ |

- **Admin toàn quyền quản lí, không nhắn tin (HR-28):** admin làm được mọi thao tác quản lí tài khoản và phòng ban; server từ chối tin admin gửi và tin gửi tới admin. Client của admin không có màn chat, danh sách ở màn chat không hiện admin.
- **Sếp** (`HR_BOSS`) tạo sẵn lúc khởi động từ `HR_BOSS_USERNAME` (mặc định `sep`) / `HR_BOSS_PASSWORD`. Không ai gán được vai trò này hay đổi vai trò tài khoản sếp; chỉ admin khóa/mở khóa được.
- **Trưởng phòng = quản lí:** được sếp hoặc admin chọn làm trưởng phòng thì tự thành `HR_MANAGER`; bị thay thì về `HR_STAFF` và ở lại phòng.
- Đặt `HR_DEMO_PASSWORD` thì server tạo sẵn 2 quản lí mẫu `quanly1`, `quanly2` (chỉ dùng khi demo).
- Quyền kiểm ở server (`AccessControl`). Client chỉ ẩn nút.
- Server tự gán người gửi theo phiên đăng nhập, không tin `from` do client gửi.
- Lịch sử chỉ trả cuộc trò chuyện của chính người đăng nhập.
- Admin được tạo sẵn lúc khởi động server. **Mật khẩu admin không viết cứng trong code**: lấy từ biến môi trường hoặc file cấu hình không commit.
- Khóa tài khoản thì **kick luôn phiên đang mở**.
- **Nhật ký quản trị (HR-26):** server ghi mỗi thao tác khóa/mở khóa, đổi vai trò và quản lí phòng ban đã làm xong (ai, việc gì, với ai, lúc nào). Thao tác bị từ chối hoặc không đổi gì thì không ghi. Ứng dụng không có chức năng sửa/xóa nhật ký; ghi lỗi thì server chỉ cảnh báo ở console, thao tác vẫn có hiệu lực.

## 7. Giao thức

### 7.1 Gói tin
Mỗi gói có `requestId` để ghép gói trả lời với đúng yêu cầu, tách khỏi tin server tự đẩy.

| Gói | Hướng | Mục đích |
|---|---|---|
| REGISTER (nếu còn tự đăng ký) / LOGIN / LOGOUT | C→S | Xác thực |
| GET_PUBLIC_KEY / PUBLIC_KEY | C↔S | Lấy khóa công khai |
| SET_PUBLIC_KEY | C→S | Tài khoản tạo sẵn (admin) đăng ký khóa công khai một lần ở lần đăng nhập đầu; server từ chối nếu đã có khóa |
| SEND_MESSAGE | C→S | Gửi tin |
| INCOMING_MESSAGE | S→C | Đẩy tin tới người nhận đang online |
| GET_HISTORY / HISTORY | C↔S | Lịch sử, 50 tin một lần |
| ONLINE_LIST | C↔S | Danh sách người đang online |
| USER_STATUS | S→C | Báo người khác online/offline |
| USER_LIST | C↔S | Mọi người dùng kèm vai trò, online, khóa (danh sách bấm chọn ở màn chat) |
| ADMIN_LOCK_USER / ADMIN_SET_ROLE | C→S | Quản trị |
| ADMIN_AUDIT_LOG | C↔S | Nhật ký quản trị, 200 dòng mới nhất; chỉ admin và sếp |
| DEPT_LIST / DEPT_MEMBERS | C↔S | Phòng mình thấy được / thành viên kèm khóa công khai |
| DEPT_CREATE / DEPT_SET_HEAD | C→S | Sếp hoặc admin: tạo phòng, đổi trưởng phòng |
| DEPT_ADD_MEMBER / DEPT_REMOVE_MEMBER | C→S | Sếp, admin hoặc trưởng phòng đó |
| DEPT_CHANGED | S→C | Phòng ban/thành viên/vai trò vừa đổi, client tải lại |
| SEND_DEPT_MESSAGE / INCOMING_DEPT_MESSAGE | C→S / S→C | Nhắn cả phòng (kèm khóa bọc cho từng thành viên) / đẩy tới từng người |
| GET_DEPT_HISTORY / DEPT_HISTORY | C↔S | Lịch sử phòng, chỉ gồm tin người hỏi có khóa |
| PING | C→S | Heartbeat: client gửi định kỳ 15–30 giây/lần; server trả OK |
| OK / ERROR | S→C | Phản hồi chung |

### 7.2 Luồng chính
1. **Đăng nhập:** `LOGIN` → server kiểm băm, kiểm khóa, kiểm số lần sai → trả vai trò.
2. **Gửi tin:** `GET_PUBLIC_KEY` → mã hóa → `SEND_MESSAGE`. Server lưu. Người nhận online thì đẩy `INCOMING_MESSAGE` ngay, offline thì để cờ `delivered = false`.
3. **Người nhận online lại:** server gửi bù các tin `delivered = false`, rồi đánh dấu.
4. **Lịch sử:** `GET_HISTORY` (phân trang 50 tin) → client tự giải mã.
5. **Bị khóa:** admin gửi `ADMIN_LOCK_USER` → server khóa, đóng phiên đang mở của người đó.

Sequence diagram cho 4 luồng trên (đăng nhập, gửi tin, offline, bị kick) nằm ở mục 9.

### 7.3 Phòng ban (HR-24)
- **Thành viên:** mỗi người thuộc tối đa một phòng; mỗi phòng một trưởng phòng; mọi thành viên đều nhắn được. Sếp và admin quản lí mọi phòng nhưng không nằm trong phòng nên không nhận, không đọc được tin.
- **"Ban quản lí":** phòng tạo sẵn gồm sếp và mọi `HR_MANAGER`, tính theo vai trò nên không thêm/xóa tay.
- **Mã hóa:** mỗi tin một khóa AES; client bọc khóa đó bằng RSA cho từng thành viên và ký bản mã kèm id phòng (không chép tin sang phòng khác được). Server vẫn không đọc được nội dung.
- **Server kiểm** danh sách khóa phải khớp đúng thành viên lúc lưu; lệch (vừa thêm/xóa người) thì trả ERROR `staleMembers`, client lấy lại danh sách và gửi lại.
- **Hệ quả:** người mới vào không đọc được tin cũ; tài khoản tạo sẵn chưa đăng nhập lần nào chưa có khóa nên không nhận được tin, người gửi được báo tên.

## 8. Độ ổn định

**Server**
- Thread pool giới hạn số luồng (không dùng cachedThreadPool).
- `ConcurrentHashMap` cho danh sách online.
- Khóa (`synchronized`) khi ghi socket, gọi `out.reset()` sau mỗi gói.
- `ObjectInputFilter` chỉ cho giải tuần tự hóa lớp của mình + `java.lang` / `java.util`.
- Giới hạn độ dài tên, mật khẩu, kích thước tin. Gói rác, sai kiểu, quá lớn thì bỏ và báo ERROR.
- Báo lỗi đăng nhập chung chung, không lộ tài khoản nào tồn tại.
- Không log mật khẩu, khóa, nội dung tin.
- Heartbeat: client tắt ngang hoặc mất Wi-Fi thì TCP không báo ngay, server vẫn thấy người đó "online". Nên client gửi `PING` định kỳ 15–30 giây, server đặt `socket.setSoTimeout(...)` (ví dụ 60–90 giây, lớn hơn chu kỳ PING). Hết hạn mà không có gói nào thì server đóng socket, đặt offline và phát `USER_STATUS`.
- `out.reset()` gọi sau mỗi gói gửi đi (không chỉ định kỳ), để `ObjectOutputStream` không giữ cache tham chiếu đối tượng và phình bộ nhớ khi chat lâu.

**Client**
- Một luồng nền đọc socket liên tục.
- Cập nhật giao diện qua `SwingUtilities.invokeLater`, không đụng Swing từ luồng nền.

## 9. Lược đồ CSDL (SQL Server)

Kiểu dữ liệu gợi ý: `NVARCHAR` cho chuỗi tiếng Việt, `DATETIME2` cho thời gian (lưu UTC), `BIT` cho cờ, `NVARCHAR(MAX)` cho bản mã và khóa.

**users**: tên đăng nhập (khóa chính), mật khẩu băm, vai trò, khóa công khai, trạng thái khóa, số lần sai liên tiếp, thời điểm hết khóa.

**messages**: id, người gửi, người nhận, nội dung (bản mã), (các khóa bọc nếu E2E), chữ ký, thời gian, cờ `delivered`.

**departments / department_members / department_messages / department_message_keys** (HR-24): phòng ban, thành viên (khóa chính là username nên mỗi người một phòng), bản mã của tin, và khóa bọc + cờ `delivered` cho từng người nhận. CSDL đã có từ trước chỉ cần chạy lại `schema.sql`.

**admin_audit** (HR-26): người làm, việc, đối tượng, thời gian. Cũng cần chạy lại `schema.sql` để có bảng này.

## 10. Kiểm thử và báo cáo

**Test**
- 3 client chạy cùng lúc.
- Rút dây mạng / tắt Wi-Fi giữa chừng: sau thời gian `setSoTimeout` server dọn phiên và đặt offline đúng.
- Chat liên tục lâu (hàng nghìn tin): bộ nhớ server không tăng dần (kiểm `out.reset()`).
- Gửi gói rác, gói sai kiểu, gói quá lớn.
- Sai mật khẩu 5 lần thì bị khóa 5 phút.
- Tin cho người offline được gửi bù khi họ online lại.
- Khóa tài khoản thì phiên đang mở bị đóng.
- Người này không đọc được lịch sử của người khác.

**Danh mục nộp báo cáo**
- Sequence diagram: đăng nhập, gửi tin, offline, bị kick.
- Bảng giao thức (mục 7.1, mở rộng thêm trường dùng và phản hồi).
- Bảng test case và kết quả.

## 11. Kế hoạch thực hiện

| Bước | Việc | Trạng thái |
|---|---|---|
| 1 | Chốt phạm vi và giao thức: bảng gói tin, sequence diagram, lược đồ 2 bảng; chốt mục 1 (mã hóa) | Chờ chốt |
| 2 | Server: thread pool, TLS, `requestId`, PING, phân quyền, chống dò mật khẩu | Một phần bản nháp (chưa compile) |
| 3 | Lưu trữ SQL Server (`schema.sql` + JDBC DAO), admin tạo sẵn lúc khởi động | Chưa làm |
| 4 | Compile và test server (mục 10) | Chưa làm |
| 5 | Client: luồng nền, `invokeLater` | Chưa làm |
| 6 | Giao diện NetBeans: Login, Chat, Admin | Chưa làm |
| 7 | Báo cáo | Chưa làm |

## 12. Hiện trạng code (bản nháp, chưa compile)

Đã viết: `common/`, `crypto/`, `server/` (kèm DAO in-memory). Khác với plan v2 ở các điểm:

- `AuthService`: đang cho người đăng ký đầu tiên làm admin, cần đổi sang admin tạo sẵn.
- `AuthService`: chưa có đếm số lần sai và khóa 5 phút.
- `AccessControl`: thiếu quyền cho LOGOUT, ONLINE_LIST, USER_STATUS.
- `ChatServer`: đang dùng `newCachedThreadPool`, cần đổi sang pool giới hạn.
- `Packet`: chưa có `requestId`; `PacketType`: chưa có PING, ONLINE_LIST, USER_STATUS.
- `InMemory*Dao`: thay bằng DAO JDBC cho SQL Server.
- Chưa có TLS, kick phiên khi bị khóa, cờ `delivered`, phân trang 50 tin, chữ ký người gửi, fingerprint.
- Chưa có `client/`.

## 13. Phân việc gợi ý

| Phần | Nội dung |
|---|---|
| A | Server: SQL Server, chống dò mật khẩu, chức năng admin, trạng thái online |
| B | Client: `ChatClient`, `LoginFrame`, `ChatFrame` |
| C | `AdminFrame`, báo cáo, sequence diagram, test case |

## 14. Hạn chế đã biết
- Nếu E2E: khóa riêng nằm trên một máy; đăng nhập máy khác hoặc quên mật khẩu thì không đọc lại được lịch sử cũ.
- Phòng ban chưa có đổi tên, giải tán; chưa có nhóm chat tự do ngoài phòng ban.
- Mỗi tài khoản chỉ một phiên: đăng nhập nơi khác thì phiên cũ bị đóng. Admin không thể tự khóa / tự đổi vai trò của chính mình (tránh mất hết admin).
- Vai trò và trạng thái khóa được server đọc lại mỗi gói tin, nên đổi vai trò/khóa có hiệu lực ngay với phiên đang mở.
- Lịch sử chat: tin không giải mã được hiển thị "[Không giải mã được tin này]" thay vì làm hỏng cả lịch sử.
