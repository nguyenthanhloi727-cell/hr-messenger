package com.hr.messenger.client.ui;

import com.hr.messenger.client.ClientSession;
import com.hr.messenger.common.Role;

import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.SwingUtilities;

/**
 * Điểm khởi chạy client bằng giao diện Swing (JFrame Form): mở {@link LoginFrame}, đăng nhập
 * xong thì mở {@link ChatFrame} (trừ admin: toàn quyền quản lí nhưng không nhắn tin), {@link DepartmentFrame} (tạo sẵn để nhận tin, chỉ hiện khi bấm nút "Phòng ban"),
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

        deptRef[0] = new DepartmentFrame(session, m -> {
            if (chatRef[0] != null) {
                chatRef[0].baoTinPhongBan(m.from());
            }
        });
        // Cửa sổ phòng ban được tạo sẵn nên dù đang ẩn vẫn giữ chương trình chạy: người dùng đóng hết cửa sổ (nút X)
        // thì tự ngắt kết nối, nếu không họ vẫn hiện online và chương trình chạy ngầm mãi.
        WindowAdapter khiDongHet = new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                boolean conMo = deptRef[0].isVisible() || (chatRef[0] != null && chatRef[0].isVisible())
                        || (adminRef[0] != null && adminRef[0].isVisible());
                if (!conMo && backToLogin.compareAndSet(false, true)) {
                    deptRef[0].ketThuc();
                    session.close();
                }
            }
        };
        deptRef[0].addWindowListener(khiDongHet);
        if (session.getRole() != Role.HR_ADMIN) {
            chatRef[0] = new ChatFrame(session, goBack, deptRef[0]::hien);
            chatRef[0].addWindowListener(khiDongHet);
            chatRef[0].setVisible(true);
        }

        if (session.getRole() == Role.HR_ADMIN || session.getRole() == Role.HR_BOSS) {
            adminRef[0] = new AdminFrame(session, goBack, deptRef[0]::hien);
            adminRef[0].addWindowListener(khiDongHet);
            adminRef[0].setVisible(true);
        }
        javax.swing.JFrame chinh = chatRef[0] != null ? chatRef[0] : adminRef[0];
        deptRef[0].setLocation(chinh.getX() + 40, chinh.getY() + 40);
    }
}
