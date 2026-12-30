package com.hr.messenger.client.ui;

import com.hr.messenger.client.ClientSession;
import com.hr.messenger.common.Role;

import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.SwingUtilities;

/**
 * Điểm khởi chạy client bằng giao diện Swing (JFrame Form): mở {@link LoginFrame}, đăng nhập
 * xong thì mở {@link ChatFrame} (và thêm {@link AdminFrame} nếu vai trò là {@link Role#HR_ADMIN}).
 * Đăng xuất ở màn hình nào cũng đóng các màn hình còn lại rồi quay về {@link LoginFrame}.
 */
public final class AppMain {

    private AppMain() {
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(AppMain::showLogin);
    }

    private static void showLogin() {
        new LoginFrame(AppMain::onLoginSuccess).setVisible(true);
    }

    private static void onLoginSuccess(ClientSession session) {
        ChatFrame[] chatRef = new ChatFrame[1];
        AdminFrame[] adminRef = new AdminFrame[1];
        AtomicBoolean backToLogin = new AtomicBoolean();
        // Đăng xuất ở màn nào, hay mất kết nối/bị kick, đều đi qua đây: chỉ chạy đúng một lần (kể cả khi cả
        // ChatFrame và AdminFrame cùng báo), đóng hết màn hình, đóng socket rồi mở lại LoginFrame.
        Runnable goBack = () -> {
            if (!backToLogin.compareAndSet(false, true)) {
                return;
            }
            if (chatRef[0] != null) {
                chatRef[0].dispose();
            }
            if (adminRef[0] != null) {
                adminRef[0].dispose();
            }
            session.close();
            showLogin();
        };

        chatRef[0] = new ChatFrame(session, goBack);
        chatRef[0].setVisible(true);

        if (session.getRole() == Role.HR_ADMIN) {
            adminRef[0] = new AdminFrame(session, goBack);
            adminRef[0].setVisible(true);
        }
    }
}
