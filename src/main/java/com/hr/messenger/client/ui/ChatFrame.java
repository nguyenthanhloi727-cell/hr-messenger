package com.hr.messenger.client.ui;

import com.hr.messenger.client.ClientSession;
import com.hr.messenger.client.ClientSession.ChatMessage;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;

/**
 * Màn hình chat chính (JFrame Form của NetBeans): gửi/nhận tin với một người, xem lại lịch sử.
 *
 * <p>Phần {@code initComponents} do NetBeans GUI builder sinh ra, không sửa tay. Logic chỉ gọi
 * {@link ClientSession} (đã lo mã hóa/giải mã) — không đụng socket hay mã hóa ở lớp giao diện
 * này. Gửi tin và tải lịch sử chạy trong {@link SwingWorker} để không treo UI; tin mới do
 * {@link ClientSession} đẩy tới từ luồng nền được đưa lên giao diện qua
 * {@link SwingUtilities#invokeLater(Runnable)}.</p>
 */
public class ChatFrame extends javax.swing.JFrame {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private final ClientSession session;
    private final Runnable onLogout;
    private final Runnable onPhongBan;

    /**
     * @param session  phiên đã đăng nhập, dùng để gửi/nhận và lấy lịch sử.
     * @param onLogout gọi lại (trên Event Dispatch Thread) sau khi đăng xuất xong; có thể
     *                 {@code null} nếu không cần mở lại màn hình đăng nhập.
     * @param onPhongBan mở cửa sổ phòng ban khi bấm nút "Phòng ban".
     */
    public ChatFrame(ClientSession session, Runnable onLogout, Runnable onPhongBan) {
        this.session = session;
        this.onLogout = onLogout;
        this.onPhongBan = onPhongBan;
        initComponents();
        setTitle("Trò chuyện - " + session.getUsername() + " (" + session.getRole() + ")");
        setLocationRelativeTo(null);
        session.onIncomingMessage(this::onIncomingMessage);
        session.onDisconnected(this::onMatKetNoi);
    }

    /**
     * Kết nối bị đứt ngoài ý muốn (server dừng, mất mạng, hoặc admin khóa tài khoản nên bị kick):
     * báo cho người dùng rồi quay về màn hình đăng nhập thay vì để màn hình "đơ" và mọi thao tác báo timeout.
     */
    private void onMatKetNoi() {
        SwingUtilities.invokeLater(() -> {
            JOptionPane.showMessageDialog(this,
                    "Mất kết nối tới server (server dừng, mạng lỗi hoặc tài khoản bị khóa).\nVui lòng đăng nhập lại.",
                    "Mất kết nối", JOptionPane.WARNING_MESSAGE);
            dispose();
            if (onLogout != null) {
                onLogout.run();
            }
        });
    }

    /**
     * Gọi từ luồng nền (push dispatcher của {@code ChatClient}) khi có tin mới được đẩy tới —
     * kể cả tin gửi bù server đẩy ngay sau khi đăng nhập lại (xem {@code ClientHandler.deliverBacklog}).
     */
    private void onIncomingMessage(ChatMessage msg) {
        SwingUtilities.invokeLater(() -> {
            String currentPeer = txtNguoiNhan.getText().trim();
            if (currentPeer.isEmpty() && !msg.from().equalsIgnoreCase(session.getUsername())) {
                // Chưa mở cuộc trò chuyện nào (vừa đăng nhập lại): tự mở cuộc của người gửi để tin gửi bù hiện ngay.
                txtNguoiNhan.setText(msg.from());
                currentPeer = msg.from();
            }
            if (currentPeer.equalsIgnoreCase(msg.from()) || currentPeer.equalsIgnoreCase(msg.to())) {
                appendDong(msg);
            } else if (!msg.from().equalsIgnoreCase(session.getUsername())) {
                // Không phải cuộc trò chuyện đang mở (thường là tin gửi bù lúc mình offline) — báo để bấm "Xem lịch sử".
                lblStatus.setForeground(new java.awt.Color(0, 0, 150));
                lblStatus.setText("Có tin mới từ " + msg.from() + " — bấm Xem lịch sử để xem.");
            }
        });
    }

    private void appendDong(ChatMessage msg) {
        boolean minhGui = msg.from().equalsIgnoreCase(session.getUsername());
        String nguoiHien = minhGui ? "Tôi" : msg.from();
        String gio = TIME_FORMAT.format(Instant.ofEpochMilli(msg.timestamp()));
        txtLichSu.append("[" + gio + "] " + nguoiHien + ": " + msg.text() + "\n");
    }

    // Variables declaration - do not modify//GEN-BEGIN:variables
    private javax.swing.JButton btnDangXuat;
    private javax.swing.JButton btnFingerprint;
    private javax.swing.JButton btnGui;
    private javax.swing.JButton btnPhongBan;
    private javax.swing.JButton btnXemLichSu;
    private javax.swing.JLabel jLabel1;
    private javax.swing.JLabel jLabel2;
    private javax.swing.JLabel lblStatus;
    private javax.swing.JScrollPane jScrollPane1;
    private javax.swing.JTextArea txtLichSu;
    private javax.swing.JTextField txtNguoiNhan;
    private javax.swing.JTextField txtNoiDung;
    // End of variables declaration//GEN-END:variables

    /**
     * Phần do NetBeans GUI builder sinh ra (nền xanh trong IDE) — không sửa tay, chỉ chỉnh
     * lại qua màn hình thiết kế (Design) của NetBeans.
     */
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {

        jLabel1 = new javax.swing.JLabel();
        txtNguoiNhan = new javax.swing.JTextField();
        btnXemLichSu = new javax.swing.JButton();
        jScrollPane1 = new javax.swing.JScrollPane();
        txtLichSu = new javax.swing.JTextArea();
        jLabel2 = new javax.swing.JLabel();
        txtNoiDung = new javax.swing.JTextField();
        btnGui = new javax.swing.JButton();
        btnFingerprint = new javax.swing.JButton();
        btnPhongBan = new javax.swing.JButton();
        btnDangXuat = new javax.swing.JButton();
        lblStatus = new javax.swing.JLabel();

        setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);
        setTitle("Trò chuyện - HR Messenger");

        jLabel1.setText("Người nhận:");

        btnXemLichSu.setText("Xem lịch sử");
        btnXemLichSu.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnXemLichSuActionPerformed(evt);
            }
        });

        txtLichSu.setEditable(false);
        txtLichSu.setLineWrap(true);
        txtLichSu.setWrapStyleWord(true);
        txtLichSu.setRows(16);
        txtLichSu.setColumns(40);
        jScrollPane1.setViewportView(txtLichSu);

        jLabel2.setText("Nội dung:");

        txtNoiDung.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnGuiActionPerformed(evt);
            }
        });

        btnGui.setText("Gửi");
        btnGui.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnGuiActionPerformed(evt);
            }
        });

        btnFingerprint.setText("Fingerprint");
        btnFingerprint.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnFingerprintActionPerformed(evt);
            }
        });

        btnPhongBan.setText("Phòng ban");
        btnPhongBan.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnPhongBanActionPerformed(evt);
            }
        });

        btnDangXuat.setText("Đăng xuất");
        btnDangXuat.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnDangXuatActionPerformed(evt);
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
                    .addComponent(jScrollPane1)
                    .addGroup(layout.createSequentialGroup()
                        .addComponent(jLabel1)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(txtNguoiNhan, javax.swing.GroupLayout.DEFAULT_SIZE, 160, Short.MAX_VALUE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnXemLichSu)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnFingerprint)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnPhongBan)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                        .addComponent(btnDangXuat))
                    .addGroup(layout.createSequentialGroup()
                        .addComponent(jLabel2)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(txtNoiDung)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnGui))
                    .addComponent(lblStatus, javax.swing.GroupLayout.DEFAULT_SIZE, 480, Short.MAX_VALUE))
                .addContainerGap())
        );
        layout.setVerticalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(jLabel1)
                    .addComponent(txtNguoiNhan, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(btnXemLichSu)
                    .addComponent(btnFingerprint)
                    .addComponent(btnPhongBan)
                    .addComponent(btnDangXuat))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(jScrollPane1, javax.swing.GroupLayout.DEFAULT_SIZE, 260, Short.MAX_VALUE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(jLabel2)
                    .addComponent(txtNoiDung, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(btnGui))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(lblStatus)
                .addContainerGap())
        );

        pack();
    }// </editor-fold>//GEN-END:initComponents

    private void btnXemLichSuActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnXemLichSuActionPerformed
        String nguoiNhan = txtNguoiNhan.getText().trim();
        if (nguoiNhan.isEmpty()) {
            lblStatus.setForeground(new java.awt.Color(178, 34, 34));
            lblStatus.setText("Nhập tên người cần xem lịch sử.");
            return;
        }
        btnXemLichSu.setEnabled(false);
        lblStatus.setForeground(new java.awt.Color(0, 0, 0));
        lblStatus.setText("Đang tải lịch sử...");
        new TaiLichSuWorker(nguoiNhan).execute();
    }//GEN-LAST:event_btnXemLichSuActionPerformed

    private void btnGuiActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnGuiActionPerformed
        String nguoiNhan = txtNguoiNhan.getText().trim();
        String noiDung = txtNoiDung.getText();
        if (nguoiNhan.isEmpty() || noiDung.isBlank()) {
            lblStatus.setForeground(new java.awt.Color(178, 34, 34));
            lblStatus.setText("Nhập người nhận và nội dung tin.");
            return;
        }
        btnGui.setEnabled(false);
        lblStatus.setForeground(new java.awt.Color(0, 0, 0));
        lblStatus.setText("Đang gửi...");
        new GuiTinWorker(nguoiNhan, noiDung).execute();
    }//GEN-LAST:event_btnGuiActionPerformed

    private void btnFingerprintActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnFingerprintActionPerformed
        String nguoiNhan = txtNguoiNhan.getText().trim();
        if (nguoiNhan.isEmpty()) {
            lblStatus.setForeground(new java.awt.Color(178, 34, 34));
            lblStatus.setText("Nhập tên người cần xem fingerprint.");
            return;
        }
        btnFingerprint.setEnabled(false);
        lblStatus.setForeground(new java.awt.Color(0, 0, 0));
        lblStatus.setText("Đang lấy fingerprint...");
        new FingerprintWorker(nguoiNhan).execute();
    }//GEN-LAST:event_btnFingerprintActionPerformed

    private void btnPhongBanActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnPhongBanActionPerformed
        onPhongBan.run();
    }//GEN-LAST:event_btnPhongBanActionPerformed

    private void btnDangXuatActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnDangXuatActionPerformed
        btnDangXuat.setEnabled(false);
        new DangXuatWorker().execute();
    }//GEN-LAST:event_btnDangXuatActionPerformed

    /** Tải lịch sử trò chuyện với một người trên luồng nền, tránh treo UI. */
    private class TaiLichSuWorker extends SwingWorker<List<ChatMessage>, Void> {
        private final String nguoiNhan;

        TaiLichSuWorker(String nguoiNhan) {
            this.nguoiNhan = nguoiNhan;
        }

        @Override
        protected List<ChatMessage> doInBackground() throws Exception {
            return session.getHistory(nguoiNhan);
        }

        @Override
        protected void done() {
            btnXemLichSu.setEnabled(true);
            try {
                List<ChatMessage> lichSu = get();
                txtLichSu.setText("");
                for (ChatMessage msg : lichSu) {
                    appendDong(msg);
                }
                lblStatus.setForeground(new java.awt.Color(0, 100, 0));
                lblStatus.setText("Đã tải " + lichSu.size() + " tin.");
            } catch (Exception e) {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                lblStatus.setForeground(new java.awt.Color(178, 34, 34));
                lblStatus.setText("Lỗi: " + cause.getMessage());
            }
        }
    }

    /** Mã hóa và gửi một tin trên luồng nền, tránh treo UI. */
    private class GuiTinWorker extends SwingWorker<Void, Void> {
        private final String nguoiNhan;
        private final String noiDung;

        GuiTinWorker(String nguoiNhan, String noiDung) {
            this.nguoiNhan = nguoiNhan;
            this.noiDung = noiDung;
        }

        @Override
        protected Void doInBackground() throws Exception {
            session.sendMessage(nguoiNhan, noiDung);
            return null;
        }

        @Override
        protected void done() {
            btnGui.setEnabled(true);
            try {
                get();
                appendDong(new ChatMessage(session.getUsername(), nguoiNhan, noiDung,
                        System.currentTimeMillis()));
                txtNoiDung.setText("");
                lblStatus.setForeground(new java.awt.Color(0, 100, 0));
                lblStatus.setText("Đã gửi.");
            } catch (Exception e) {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                lblStatus.setForeground(new java.awt.Color(178, 34, 34));
                lblStatus.setText("Lỗi: " + cause.getMessage());
            }
        }
    }

    /**
     * Lấy fingerprint khóa công khai của mình và của người đối thoại trên luồng nền (hỏi khóa
     * người kia qua mạng nếu chưa có trong cache), rồi hiển thị để hai bên đối chiếu, chống bị
     * thay khóa (man-in-the-middle).
     */
    private class FingerprintWorker extends SwingWorker<String[], Void> {
        private final String nguoiKia;

        FingerprintWorker(String nguoiKia) {
            this.nguoiKia = nguoiKia;
        }

        @Override
        protected String[] doInBackground() throws Exception {
            return new String[] {session.ownFingerprint(), session.peerFingerprint(nguoiKia)};
        }

        @Override
        protected void done() {
            btnFingerprint.setEnabled(true);
            try {
                String[] fp = get();
                lblStatus.setForeground(new java.awt.Color(0, 100, 0));
                lblStatus.setText("Đã lấy fingerprint.");
                JOptionPane.showMessageDialog(ChatFrame.this,
                        "Fingerprint của tôi (" + session.getUsername() + "):\n" + fp[0]
                                + "\n\nFingerprint của " + nguoiKia + ":\n" + fp[1]
                                + "\n\nĐối chiếu trực tiếp (gọi điện, gặp mặt...) với " + nguoiKia
                                + " để chắc chắn khớp.",
                        "Fingerprint khóa công khai", JOptionPane.INFORMATION_MESSAGE);
            } catch (Exception e) {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                lblStatus.setForeground(new java.awt.Color(178, 34, 34));
                lblStatus.setText("Lỗi: " + cause.getMessage());
            }
        }
    }

    /** Đăng xuất trên luồng nền rồi đóng màn hình, tránh treo UI. */
    private class DangXuatWorker extends SwingWorker<Void, Void> {
        @Override
        protected Void doInBackground() throws Exception {
            session.logout();
            return null;
        }

        @Override
        protected void done() {
            try {
                get();
            } catch (Exception e) {
                // dù đăng xuất lỗi (mất kết nối...) vẫn đóng màn hình chat phía client
            }
            dispose();
            if (onLogout != null) {
                onLogout.run();
            }
        }
    }
}
