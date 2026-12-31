package com.hr.messenger.client.ui;

import com.hr.messenger.client.ClientSession;
import com.hr.messenger.common.Role;

import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.SwingUtilities;

/**
 * Điểm khởi chạy client bằng giao diện Swing (JFrame Form): mở {@link LoginFrame}, đăng nhập
 * xong thì mở {@link ChatFrame}, {@link DepartmentFrame} (admin không thuộc phòng nào nên chỉ mở khi bấm nút),
 * và thêm {@link AdminFrame} nếu là {@link Role#HR_ADMIN} hoặc {@link Role#HR_BOSS}.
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
        DepartmentFrame[] deptRef = new DepartmentFrame[1];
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
            if (deptRef[0] != null) {
                deptRef[0].ketThuc();
            }
            session.close();
            showLogin();
        };

        deptRef[0] = new DepartmentFrame(session);
        chatRef[0] = new ChatFrame(session, goBack, () -> deptRef[0].setVisible(true));
        chatRef[0].setVisible(true);
        if (session.getRole() != Role.HR_ADMIN) {
            deptRef[0].setLocation(chatRef[0].getX() + 40, chatRef[0].getY() + 40);
            deptRef[0].setVisible(true);
        }

        if (session.getRole() == Role.HR_ADMIN || session.getRole() == Role.HR_BOSS) {
            adminRef[0] = new AdminFrame(session, goBack);
            adminRef[0].setVisible(true);
        }
    }
}
