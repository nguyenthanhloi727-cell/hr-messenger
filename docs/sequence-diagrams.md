# HR Messenger — Sequence diagram & bảng giao thức

> Tương ứng mục 7, 9, 10 của [PLAN.md](../PLAN.md). Dùng cho báo cáo (mục 10 PLAN.md: sequence diagram đăng nhập/gửi tin/offline/bị kick + bảng giao thức mở rộng).

## 1. Luồng đăng nhập (LOGIN)

```mermaid
sequenceDiagram
    participant C as Client (ChatClient)
    participant S as Server (ClientHandler)
    participant A as AuthService
    participant DB as SQL Server (UserDao)

    C->>S: LOGIN {requestId, username, passwordHash}
    S->>A: xác thực(username, passwordHash)
    A->>DB: lấy user theo username
    DB-->>A: UserAccount (hoặc không có)

    alt tài khoản đang bị khóa (chưa hết 5 phút)
        A-->>S: từ chối (đang khóa)
        S-->>C: ERROR {requestId, "Tài khoản tạm khóa, thử lại sau"}
    else sai mật khẩu
        A->>DB: tăng số lần sai liên tiếp
        alt vừa đủ 5 lần sai
            A->>DB: đặt trạng thái khóa 5 phút
        end
        A-->>S: từ chối (sai mật khẩu)
        S-->>C: ERROR {requestId, "Sai tên đăng nhập hoặc mật khẩu"}
    else đúng mật khẩu
        A->>DB: reset số lần sai = 0
        A-->>S: OK (role, publicKey)
        S->>S: đánh dấu phiên đã đăng nhập, thêm vào danh sách online
        S-->>C: OK {requestId, role}
        S-->>S: broadcast USER_STATUS {username, online=true} tới các client khác
    end
```

Ghi chú: thông báo lỗi dùng chung một câu cho cả "không tồn tại" lẫn "sai mật khẩu" để không lộ tài khoản nào tồn tại (mục 8 PLAN.md).

## 2. Luồng gửi tin (SEND_MESSAGE)

```mermaid
sequenceDiagram
    participant CA as Client A (người gửi)
    participant S as Server (ClientHandler)
    participant DB as SQL Server (MessageDao)
    participant CB as Client B (người nhận)

    CA->>S: GET_PUBLIC_KEY {requestId, username=B}
    S-->>CA: PUBLIC_KEY {requestId, publicKeyB}

    CA->>CA: sinh khóa AES-256 ngẫu nhiên, mã hóa nội dung (AES-GCM)
    CA->>CA: bọc khóa AES bằng RSA-OAEP cho B (keyForRecipient) và cho chính A (keyForSender)
    CA->>CA: ký bản mã bằng khóa riêng của A

    CA->>S: SEND_MESSAGE {requestId, to=B, cipherText, keyForSender, keyForRecipient, signature}
    S->>S: AccessControl kiểm quyền gửi tin, gán from=A theo phiên đăng nhập (không tin "from" của client)
    S->>DB: lưu message (from=A, to=B, cipherText, keys, signature, delivered=?)

    alt B đang online
        S->>DB: lưu delivered = true
        S-->>CB: INCOMING_MESSAGE {from=A, cipherText, keyForRecipient, signature}
        CB->>CB: kiểm chữ ký, mở khóa AES bằng khóa riêng B, giải mã nội dung
        S-->>CA: OK {requestId}
    else B đang offline
        S->>DB: lưu delivered = false
        S-->>CA: OK {requestId} (đã lưu, sẽ gửi bù khi B online lại)
    end
```

## 3. Luồng gửi bù tin offline (người nhận online lại)

```mermaid
sequenceDiagram
    participant CB as Client B
    participant S as Server (ClientHandler)
    participant DB as SQL Server (MessageDao)

    CB->>S: LOGIN {requestId, username=B, passwordHash}
    S-->>CB: OK {requestId, role}
    S->>S: thêm B vào danh sách online

    S->>DB: lấy các message to=B, delivered=false
    DB-->>S: danh sách tin chưa gửi

    loop mỗi tin chưa gửi (theo thứ tự thời gian)
        S-->>CB: INCOMING_MESSAGE {from, cipherText, keyForRecipient, signature}
        CB->>CB: kiểm chữ ký, giải mã
        S->>DB: cập nhật delivered = true
    end

    S-->>S: broadcast USER_STATUS {username=B, online=true}
```

## 4. Luồng bị khóa / bị kick (ADMIN_LOCK_USER)

```mermaid
sequenceDiagram
    participant AD as Admin (AdminFrame)
    participant S as Server (ClientHandler của Admin)
    participant AC as AccessControl
    participant DB as SQL Server (UserDao)
    participant SU as ClientHandler của user bị khóa
    participant U as Client bị khóa (ChatFrame)

    AD->>S: ADMIN_LOCK_USER {requestId, targetUsername, lock=true}
    S->>AC: kiểm quyền (chỉ HR_ADMIN)
    alt không đủ quyền
        AC-->>S: từ chối
        S-->>AD: ERROR {requestId, "Không đủ quyền"}
    else đủ quyền
        AC-->>S: cho phép
        S->>DB: đặt trạng thái khóa cho targetUsername
        S-->>AD: OK {requestId}

        alt targetUsername đang có phiên mở
            S->>SU: tín hiệu đóng phiên (kick)
            SU-->>U: ERROR {"Tài khoản của bạn đã bị khóa bởi quản trị viên"}
            SU->>SU: đóng socket, xóa khỏi danh sách online
            S-->>S: broadcast USER_STATUS {targetUsername, online=false}
        end
    end
```

## 5. Bảng giao thức mở rộng

Mở rộng từ bảng gói tin ở mục 7.1 PLAN.md — thêm trường dữ liệu mang theo và gói phản hồi tương ứng. Mọi gói đều có `requestId` (trừ các gói server tự đẩy, không gắn với yêu cầu cụ thể của client).

| Gói | Hướng | Trường chính | Phản hồi | Ghi chú |
|---|---|---|---|---|
| `LOGIN` | C→S | `requestId`, `username`, `passwordHash` | `OK {role}` hoặc `ERROR` | Sai 5 lần liên tiếp → khóa 5 phút |
| `LOGOUT` | C→S | `requestId` | `OK` | Server xóa khỏi danh sách online, broadcast `USER_STATUS` |
| `GET_PUBLIC_KEY` | C→S | `requestId`, `username` | `PUBLIC_KEY {username, publicKey}` hoặc `ERROR` | |
| `PUBLIC_KEY` | S→C | `requestId`, `username`, `publicKey` | — | Trả lời cho `GET_PUBLIC_KEY` |
| `SEND_MESSAGE` | C→S | `requestId`, `to`, `cipherText`, `keyForSender`, `keyForRecipient`, `signature` | `OK` hoặc `ERROR` | `from` do server gán theo phiên, không nhận từ client |
| `INCOMING_MESSAGE` | S→C | `from`, `cipherText`, `keyForRecipient`, `signature`, `sentAt` | — | Đẩy ngay nếu người nhận online; gửi bù khi họ online lại |
| `GET_HISTORY` | C→S | `requestId`, `withUser`, `beforeMessageId` (phân trang) | `HISTORY {messages[]}` hoặc `ERROR` | Tối đa 50 tin/lần, chỉ trả hội thoại của chính người gọi |
| `HISTORY` | S→C | `requestId`, `messages[]` (mỗi tin gồm `from`, `to`, `cipherText`, `keyForSender`/`keyForRecipient`, `signature`, `sentAt`, `delivered`) | — | Trả lời cho `GET_HISTORY` |
| `ONLINE_LIST` | C→S | `requestId` | `ONLINE_LIST {usernames[]}` | Dùng chung type cho cả yêu cầu và phản hồi, phân biệt qua có/không `requestId` gốc |
| `USER_STATUS` | S→C | `username`, `online` (true/false) | — | Server tự phát khi có người đăng nhập/thoát/bị kick/hết hạn PING |
| `ADMIN_LOCK_USER` | C→S | `requestId`, `targetUsername`, `lock` (true=khóa, false=mở) | `OK` hoặc `ERROR` | Chỉ `HR_ADMIN`; khóa thì kick phiên đang mở của `targetUsername` |
| `ADMIN_SET_ROLE` | C→S | `requestId`, `targetUsername`, `role` | `OK` hoặc `ERROR` | Chỉ `HR_ADMIN` |
| `PING` | C→S | `requestId` | `OK` | Client gửi định kỳ 15–30s; server `setSoTimeout` 60–90s, hết hạn thì coi như mất kết nối |
| `OK` | S→C | `requestId`, dữ liệu tùy gói (có thể rỗng) | — | Phản hồi thành công chung |
| `ERROR` | S→C | `requestId` (nếu có), `message` | — | Phản hồi lỗi chung; không lộ chi tiết nhạy cảm (vd tài khoản nào tồn tại) |

## 6. Đối chiếu với 4 luồng yêu cầu

| Luồng | Mục |
|---|---|
| Đăng nhập | Mục 1 |
| Gửi tin | Mục 2 |
| Offline (gửi bù) | Mục 3 |
| Bị kick | Mục 4 |
