package com.hr.messenger.client.ui;

import com.hr.messenger.client.ChatClient;
import com.hr.messenger.client.ClientSession;
import com.hr.messenger.crypto.KeyStoreManager;
import com.hr.messenger.server.ChatServer;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.function.Consumer;
import javax.swing.JOptionPane;
import javax.swing.SwingWorker;

/**
 * Màn hình đăng nhập (JFrame Form của NetBeans).
 *
 * <p>Phần {@code initComponents} do NetBeans GUI builder sinh ra, không sửa tay. Logic đăng
 * nhập/đăng ký nằm ở {@link #btnDangNhapActionPerformed}, chỉ gọi {@link ChatClient} và
 * {@link ClientSession} — không thao tác socket hay mã hóa trực tiếp ở đây. Việc đăng
 * nhập/đăng ký chạy trong {@link SwingWorker} để không treo luồng giao diện; cập nhật giao
 * diện sau khi xong luôn qua {@code invokeLater} (được {@link SwingWorker#done()} đảm bảo).</p>
 */
public class LoginFrame extends javax.swing.JFrame {

    private final Consumer<ClientSession> onLoginSuccess;

    /**
     * @param onLoginSuccess gọi lại (trên Event Dispatch Thread) với {@link ClientSession} đã
     *                        đăng nhập thành công; màn hình này sẽ tự đóng sau khi gọi.
     */
    public LoginFrame(Consumer<ClientSession> onLoginSuccess) {
        this.onLoginSuccess = onLoginSuccess;
        initComponents();
        txtPort.setText(String.valueOf(ChatServer.DEFAULT_PORT));
        txtHost.setText("localhost");
        setLocationRelativeTo(null);
    }

    // Variables declaration - do not modify//GEN-BEGIN:variables
    private javax.swing.JButton btnDangNhap;
    private javax.swing.JCheckBox chkDangKyMoi;
    private javax.swing.JLabel jLabel1;
    private javax.swing.JLabel jLabel2;
    private javax.swing.JLabel jLabel3;
    private javax.swing.JLabel jLabel4;
    private javax.swing.JLabel lblStatus;
    private javax.swing.JPasswordField txtPassword;
    private javax.swing.JTextField txtHost;
    private javax.swing.JTextField txtPort;
    private javax.swing.JTextField txtUsername;
    // End of variables declaration//GEN-END:variables

    /**
     * Phần do NetBeans GUI builder sinh ra (nền xanh trong IDE) — không sửa tay, chỉ chỉnh
     * lại qua màn hình thiết kế (Design) của NetBeans.
     */
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {

        jLabel1 = new javax.swing.JLabel();
        jLabel2 = new javax.swing.JLabel();
        jLabel3 = new javax.swing.JLabel();
        jLabel4 = new javax.swing.JLabel();
        txtHost = new javax.swing.JTextField();
        txtPort = new javax.swing.JTextField();
        txtUsername = new javax.swing.JTextField();
        txtPassword = new javax.swing.JPasswordField();
        chkDangKyMoi = new javax.swing.JCheckBox();
        btnDangNhap = new javax.swing.JButton();
        lblStatus = new javax.swing.JLabel();

        setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);
        setTitle("Đăng nhập - HR Messenger");
        setResizable(false);

        jLabel1.setText("Server:");
        jLabel2.setText("Cổng:");
        jLabel3.setText("Tên đăng nhập:");
        jLabel4.setText("Mật khẩu:");

        chkDangKyMoi.setText("Tài khoản mới (đăng ký)");

        btnDangNhap.setText("Đăng nhập");
        btnDangNhap.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnDangNhapActionPerformed(evt);
            }
        });

        lblStatus.setForeground(new java.awt.Color(178, 34, 34));
        lblStatus.setText(" ");

        javax.swing.GroupLayout layout = new javax.swing.GroupLayout(getContentPane());
        getContentPane().setLayout(layout);
        layout.setHorizontalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(layout.createSequentialGroup()
                        .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addComponent(jLabel1)
                            .addComponent(jLabel2)
                            .addComponent(jLabel3)
                            .addComponent(jLabel4))
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addComponent(txtHost)
                            .addComponent(txtPort)
                            .addComponent(txtUsername)
                            .addComponent(txtPassword)))
                    .addComponent(chkDangKyMoi)
                    .addComponent(lblStatus, javax.swing.GroupLayout.DEFAULT_SIZE, 260, Short.MAX_VALUE)
                    .addGroup(layout.createSequentialGroup()
                        .addGap(0, 0, Short.MAX_VALUE)
                        .addComponent(btnDangNhap)))
                .addContainerGap())
        );
        layout.setVerticalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(jLabel1)
                    .addComponent(txtHost, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(jLabel2)
                    .addComponent(txtPort, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(jLabel3)
                    .addComponent(txtUsername, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(jLabel4)
                    .addComponent(txtPassword, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addComponent(chkDangKyMoi)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addComponent(btnDangNhap)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(lblStatus)
                .addContainerGap(javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE))
        );

        pack();
    }// </editor-fold>//GEN-END:initComponents

    private void btnDangNhapActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnDangNhapActionPerformed
        String host = txtHost.getText().trim();
        String portText = txtPort.getText().trim();
        String user = txtUsername.getText().trim();
        char[] password = txtPassword.getPassword();
        boolean dangKyMoi = chkDangKyMoi.isSelected();

        if (host.isEmpty() || portText.isEmpty() || user.isEmpty() || password.length == 0) {
            lblStatus.setText("Nhập đủ server, cổng, tên đăng nhập và mật khẩu.");
            return;
        }
        int port;
        try {
            port = Integer.parseInt(portText);
        } catch (NumberFormatException e) {
            lblStatus.setText("Cổng không hợp lệ.");
            return;
        }

        btnDangNhap.setEnabled(false);
        lblStatus.setForeground(new java.awt.Color(178, 34, 34));
        lblStatus.setText("Đang kết nối...");

        new DangNhapWorker(host, port, user, password, dangKyMoi).execute();
    }//GEN-LAST:event_btnDangNhapActionPerformed

    /** Chạy kết nối + đăng ký (nếu chọn) + đăng nhập trên luồng nền, tránh treo UI. */
    private class DangNhapWorker extends SwingWorker<ClientSession, Void> {
        private final String host;
        private final int port;
        private final String user;
        private final char[] password;
        private final boolean dangKyMoi;

        DangNhapWorker(String host, int port, String user, char[] password, boolean dangKyMoi) {
            this.host = host;
            this.port = port;
            this.user = user;
            this.password = password;
            this.dangKyMoi = dangKyMoi;
        }

        @Override
        protected ClientSession doInBackground() throws Exception {
            Path keysDir = Paths.get(System.getProperty("user.home"), ".hr-messenger", "keys");
            ChatClient chatClient = new ChatClient(host, port);
            try {
                chatClient.connect();
                ClientSession session = new ClientSession(chatClient, new KeyStoreManager(keysDir));
                if (dangKyMoi) {
                    session.register(user, password);
                }
                session.login(user, password);
                return session;
            } catch (Exception e) {
                chatClient.close();
                throw e;
            }
        }

        @Override
        protected void done() {
            btnDangNhap.setEnabled(true);
            try {
                ClientSession session = get();
                lblStatus.setForeground(new java.awt.Color(0, 100, 0));
                lblStatus.setText("Đăng nhập thành công.");
                if (onLoginSuccess != null) {
                    onLoginSuccess.accept(session);
                }
                dispose();
            } catch (Exception e) {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                lblStatus.setForeground(new java.awt.Color(178, 34, 34));
                lblStatus.setText("Lỗi: " + cause.getMessage());
            }
        }
    }

    /** Chạy thử độc lập màn hình đăng nhập (ngoài {@code ClientMain}), phục vụ kiểm tra trong NetBeans. */
    public static void main(String[] args) {
        javax.swing.SwingUtilities.invokeLater(() -> new LoginFrame(session ->
                JOptionPane.showMessageDialog(null,
                        "Đăng nhập: " + session.getUsername() + " (" + session.getRole() + ")"))
                .setVisible(true));
    }
}
