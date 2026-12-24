package com.hr.messenger.client.ui;

import com.hr.messenger.client.ClientSession;
import com.hr.messenger.common.Role;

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
        AdminFrame[] adminFrameRef = new AdminFrame[1];
        ChatFrame chatFrame = new ChatFrame(session, () -> {
            if (adminFrameRef[0] != null) {
                adminFrameRef[0].dispose();
            }
            showLogin();
        });
        chatFrame.setVisible(true);

        if (session.getRole() == Role.HR_ADMIN) {
            AdminFrame adminFrame = new AdminFrame(session, () -> {
                chatFrame.dispose();
                showLogin();
            });
            adminFrameRef[0] = adminFrame;
            adminFrame.setVisible(true);
        }
    }
}
