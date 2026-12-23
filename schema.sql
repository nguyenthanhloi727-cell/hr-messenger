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
