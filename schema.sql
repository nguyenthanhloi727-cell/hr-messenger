-- HR Messenger (HR-09) — lược đồ SQL Server, xem mục 9 PLAN.md.
-- Chạy trong SSMS bằng tài khoản có quyền tạo database/bảng (không dùng sa khi chạy ứng dụng thật).

IF DB_ID(N'HRMessenger') IS NULL
BEGIN
    CREATE DATABASE HRMessenger;
END
GO

USE HRMessenger;
GO

IF OBJECT_ID(N'dbo.users', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.users (
        username            NVARCHAR(32)  NOT NULL PRIMARY KEY,
        password_hash       NVARCHAR(255) NOT NULL,
        role                NVARCHAR(20)  NOT NULL,
        public_key          NVARCHAR(MAX) NOT NULL,
        locked              BIT           NOT NULL CONSTRAINT DF_users_locked DEFAULT (0),
        failed_attempts     INT           NOT NULL CONSTRAINT DF_users_failed_attempts DEFAULT (0),
        locked_until_millis BIGINT        NOT NULL CONSTRAINT DF_users_locked_until DEFAULT (0)
    );
END
GO

IF OBJECT_ID(N'dbo.messages', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.messages (
        id                BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        sender            NVARCHAR(32)  NOT NULL CONSTRAINT FK_messages_sender REFERENCES dbo.users(username),
        recipient         NVARCHAR(32)  NOT NULL CONSTRAINT FK_messages_recipient REFERENCES dbo.users(username),
        body              NVARCHAR(MAX) NOT NULL,
        key_for_sender    NVARCHAR(MAX) NULL,
        key_for_recipient NVARCHAR(MAX) NULL,
        sig               NVARCHAR(MAX) NULL,
        ts                BIGINT        NOT NULL,
        delivered         BIT           NOT NULL CONSTRAINT DF_messages_delivered DEFAULT (0)
    );

    CREATE INDEX IX_messages_conversation ON dbo.messages (sender, recipient, ts);
END
GO

-- Phòng ban (HR-24). Phòng của sếp (boss_room = 1) có head NULL, thành viên suy ra từ vai trò.
IF OBJECT_ID(N'dbo.departments', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.departments (
        id        BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        name      NVARCHAR(50) NOT NULL CONSTRAINT UQ_departments_name UNIQUE,
        head      NVARCHAR(32) NULL CONSTRAINT FK_departments_head REFERENCES dbo.users(username),
        boss_room BIT          NOT NULL CONSTRAINT DF_departments_boss_room DEFAULT (0)
    );
END
GO

-- username là khóa chính: mỗi người chỉ thuộc một phòng ban.
IF OBJECT_ID(N'dbo.department_members', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.department_members (
        username      NVARCHAR(32) NOT NULL PRIMARY KEY CONSTRAINT FK_department_members_user REFERENCES dbo.users(username),
        department_id BIGINT       NOT NULL CONSTRAINT FK_department_members_dept REFERENCES dbo.departments(id)
    );
END
GO

IF OBJECT_ID(N'dbo.department_messages', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.department_messages (
        id            BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        department_id BIGINT        NOT NULL CONSTRAINT FK_department_messages_dept REFERENCES dbo.departments(id),
        sender        NVARCHAR(32)  NOT NULL CONSTRAINT FK_department_messages_sender REFERENCES dbo.users(username),
        body          NVARCHAR(MAX) NOT NULL,
        sig           NVARCHAR(MAX) NOT NULL,
        ts            BIGINT        NOT NULL
    );

    CREATE INDEX IX_department_messages_dept ON dbo.department_messages (department_id, id);
END
GO

-- Khóa AES của tin, bọc riêng cho từng thành viên; ai không có dòng ở đây thì không đọc được tin.
IF OBJECT_ID(N'dbo.department_message_keys', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.department_message_keys (
        message_id  BIGINT        NOT NULL CONSTRAINT FK_department_message_keys_msg REFERENCES dbo.department_messages(id),
        username    NVARCHAR(32)  NOT NULL CONSTRAINT FK_department_message_keys_user REFERENCES dbo.users(username),
        wrapped_key NVARCHAR(MAX) NOT NULL,
        delivered   BIT           NOT NULL CONSTRAINT DF_department_message_keys_delivered DEFAULT (0),
        CONSTRAINT PK_department_message_keys PRIMARY KEY (message_id, username)
    );

    CREATE INDEX IX_department_message_keys_user ON dbo.department_message_keys (username, delivered);
END
GO

-- Nhật ký quản trị (HR-26): ai khóa ai, đổi quyền lúc nào. Ứng dụng chỉ INSERT và SELECT bảng này.
IF OBJECT_ID(N'dbo.admin_audit', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.admin_audit (
        id     BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        actor  NVARCHAR(32)  NOT NULL CONSTRAINT FK_admin_audit_actor REFERENCES dbo.users(username),
        action NVARCHAR(200) NOT NULL,
        target NVARCHAR(32)  NOT NULL CONSTRAINT FK_admin_audit_target REFERENCES dbo.users(username),
        ts     BIGINT        NOT NULL
    );
END
GO
