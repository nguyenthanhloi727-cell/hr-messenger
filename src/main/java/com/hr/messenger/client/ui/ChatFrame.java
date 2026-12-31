package com.hr.messenger.client.ui;

import com.hr.messenger.client.ClientSession;
import com.hr.messenger.client.ClientSession.ChatMessage;
import com.hr.messenger.client.ClientSession.UserInfo;
import com.hr.messenger.common.Role;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;

/**
 * Màn hình chat chính (JFrame Form của NetBeans): bấm chọn một người trong danh sách (có trạng thái online)
 * để xem lịch sử và gửi/nhận tin với họ.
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
    /** Những người vừa nhắn mà mình chưa mở cuộc trò chuyện (chỉ dùng trên Event Dispatch Thread). */
    private final Set<String> coTinMoi = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    /** Đang nạp lại danh sách bằng code: bỏ qua sự kiện chọn dòng do việc nạp gây ra. */
    private boolean dangNapDanhSach;
    /** Lần tải lịch sử mới nhất; kết quả của lần cũ hơn (đã bấm sang người khác) bị bỏ. */
    private TaiLichSuWorker lanTaiMoiNhat;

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
        setMinimumSize(getSize()); // nhỏ hơn thì ô "Người nhận" bị co mất, dễ gửi nhầm người
        setLocationRelativeTo(null);
        lstNguoiDung.setCellRenderer(new NguoiDungRenderer());
        session.onIncomingMessage(this::onIncomingMessage);
        session.onDisconnected(this::onMatKetNoi);
        session.onUsersChanged(() -> SwingUtilities.invokeLater(this::taiDanhSachNguoiDung));
        taiDanhSachNguoiDung();
    }

    private void taiDanhSachNguoiDung() {
        new TaiNguoiDungWorker().execute();
    }

    /** Đưa danh sách lên màn hình (trừ admin, vì admin không nhắn tin): online trước, rồi theo tên; giữ người đang chọn. */
    private void hienDanhSach(List<UserInfo> tatCa) {
        UserInfo[] nguoiKhac = tatCa.stream()
                .filter(u -> !u.username().equalsIgnoreCase(session.getUsername()) && u.role() != Role.HR_ADMIN)
                .sorted(Comparator.comparing(UserInfo::online).reversed()
                        .thenComparing(UserInfo::username, String.CASE_INSENSITIVE_ORDER))
                .toArray(UserInfo[]::new);
        dangNapDanhSach = true;
        lstNguoiDung.setListData(nguoiKhac);
        dangNapDanhSach = false;
        chonTrongDanhSach(txtNguoiNhan.getText());
    }

    private void chonTrongDanhSach(String ten) {
        dangNapDanhSach = true;
        for (int i = 0; i < lstNguoiDung.getModel().getSize(); i++) {
            if (lstNguoiDung.getModel().getElementAt(i).username().equalsIgnoreCase(ten)) {
                lstNguoiDung.setSelectedIndex(i);
            }
        }
        dangNapDanhSach = false;
    }

    /** Mở cuộc trò chuyện với {@code ten} và tải lịch sử. */
    private void moCuocTroChuyen(String ten) {
        txtNguoiNhan.setText(ten);
        coTinMoi.remove(ten);
        lstNguoiDung.repaint();
        txtLichSu.setText("");
        taiLichSu();
    }

    private void taiLichSu() {
        lblStatus.setForeground(new java.awt.Color(0, 0, 0));
        lblStatus.setText("Đang tải lịch sử...");
        lanTaiMoiNhat = new TaiLichSuWorker(txtNguoiNhan.getText());
        lanTaiMoiNhat.execute();
    }

    /** Thêm một tin vào cuộc đang mở; nếu lịch sử đang tải dở thì tải lại để kết quả không ghi đè mất tin này. */
    private void themTin(ChatMessage msg) {
        appendDong(msg);
        if (lanTaiMoiNhat != null) {
            taiLichSu();
        }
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
                moCuocTroChuyen(msg.from()); // lịch sử tải về đã gồm tin này
                chonTrongDanhSach(msg.from());
                return;
            }
            if (currentPeer.equalsIgnoreCase(msg.from()) || currentPeer.equalsIgnoreCase(msg.to())) {
                themTin(msg);
            } else if (!msg.from().equalsIgnoreCase(session.getUsername())) {
                // Không phải cuộc trò chuyện đang mở (thường là tin gửi bù lúc mình offline) — báo để bấm tên người gửi.
                coTinMoi.add(msg.from());
                lstNguoiDung.repaint();
                lblStatus.setForeground(new java.awt.Color(0, 0, 150));
                lblStatus.setText("Có tin mới từ " + msg.from() + " — bấm tên người đó để xem.");
            }
        });
    }

    /** Có tin phòng ban trong lúc cửa sổ phòng ban đang đóng: đổi màu nút và báo ở dòng trạng thái. */
    void baoTinPhongBan(String nguoiGui) {
        java.awt.Color xanh = new java.awt.Color(0, 0, 150);
        btnPhongBan.setForeground(xanh);
        btnPhongBan.setText("Phòng ban ●");
        lblStatus.setForeground(xanh);
        lblStatus.setText("Có tin phòng ban mới từ " + nguoiGui + " — bấm \"Phòng ban\" để xem.");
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
    private javax.swing.JScrollPane jScrollPane2;
    private javax.swing.JList<UserInfo> lstNguoiDung;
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

        jScrollPane2 = new javax.swing.JScrollPane();
        lstNguoiDung = new javax.swing.JList<>();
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

        lstNguoiDung.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        lstNguoiDung.addListSelectionListener(new javax.swing.event.ListSelectionListener() {
            public void valueChanged(javax.swing.event.ListSelectionEvent evt) {
                lstNguoiDungValueChanged(evt);
            }
        });
        jScrollPane2.setViewportView(lstNguoiDung);

        jLabel1.setText("Người nhận:");

        txtNguoiNhan.setEditable(false);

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
                .addComponent(jScrollPane2, javax.swing.GroupLayout.PREFERRED_SIZE, 210, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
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
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addComponent(jScrollPane2)
                    .addGroup(layout.createSequentialGroup()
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
                        .addComponent(lblStatus)))
                .addContainerGap())
        );

        pack();
    }// </editor-fold>//GEN-END:initComponents

    private void lstNguoiDungValueChanged(javax.swing.event.ListSelectionEvent evt) {//GEN-FIRST:event_lstNguoiDungValueChanged
        UserInfo chon = lstNguoiDung.getSelectedValue();
        if (dangNapDanhSach || evt.getValueIsAdjusting() || chon == null) {
            return;
        }
        moCuocTroChuyen(chon.username());
    }//GEN-LAST:event_lstNguoiDungValueChanged

    private void btnXemLichSuActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnXemLichSuActionPerformed
        String nguoiNhan = txtNguoiNhan.getText().trim();
        if (nguoiNhan.isEmpty()) {
            lblStatus.setForeground(new java.awt.Color(178, 34, 34));
            lblStatus.setText("Chọn một người trong danh sách để xem lịch sử.");
            return;
        }
        taiLichSu();
    }//GEN-LAST:event_btnXemLichSuActionPerformed

    private void btnGuiActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnGuiActionPerformed
        String nguoiNhan = txtNguoiNhan.getText().trim();
        String noiDung = txtNoiDung.getText();
        if (nguoiNhan.isEmpty() || noiDung.isBlank()) {
            lblStatus.setForeground(new java.awt.Color(178, 34, 34));
            lblStatus.setText("Chọn người nhận trong danh sách và nhập nội dung tin.");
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
            lblStatus.setText("Chọn một người trong danh sách để xem fingerprint.");
            return;
        }
        btnFingerprint.setEnabled(false);
        lblStatus.setForeground(new java.awt.Color(0, 0, 0));
        lblStatus.setText("Đang lấy fingerprint...");
        new FingerprintWorker(nguoiNhan).execute();
    }//GEN-LAST:event_btnFingerprintActionPerformed

    private void btnPhongBanActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnPhongBanActionPerformed
        btnPhongBan.setForeground(null); // đã mở xem: bỏ dấu tin mới
        btnPhongBan.setText("Phòng ban");
        onPhongBan.run();
    }//GEN-LAST:event_btnPhongBanActionPerformed

    private void btnDangXuatActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnDangXuatActionPerformed
        btnDangXuat.setEnabled(false);
        new DangXuatWorker().execute();
    }//GEN-LAST:event_btnDangXuatActionPerformed

    /** Một dòng trong danh sách: chấm xanh = online, xám = offline, in đậm = có tin chưa xem. */
    private class NguoiDungRenderer extends DefaultListCellRenderer {
        @Override
        public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list, Object value, int index,
                boolean selected, boolean focus) {
            UserInfo u = (UserInfo) value;
            boolean tinMoi = coTinMoi.contains(u.username());
            String vaiTro = switch (u.role()) {
                case HR_BOSS -> " (sếp)";
                case HR_ADMIN -> " (admin)";
                case HR_MANAGER -> " (quản lí)";
                case HR_STAFF -> "";
            };
            super.getListCellRendererComponent(list, u.username() + vaiTro
                    + (u.locked() ? " - đã khóa" : "") + (tinMoi ? " - tin mới" : ""), index, selected, focus);
            // Chấm vẽ bằng icon để dòng đang chọn vẫn thấy được online hay không.
            setIcon(new ChamTrangThai(u.online() ? new java.awt.Color(0, 150, 0) : java.awt.Color.GRAY));
            if (!selected && !u.online()) {
                setForeground(java.awt.Color.GRAY);
            }
            setFont(list.getFont().deriveFont(tinMoi ? java.awt.Font.BOLD : java.awt.Font.PLAIN));
            setToolTipText(u.online() ? "Đang online" : "Offline");
            return this;
        }
    }

    private record ChamTrangThai(java.awt.Color mau) implements javax.swing.Icon {
        @Override
        public int getIconWidth() {
            return 10;
        }

        @Override
        public int getIconHeight() {
            return 10;
        }

        @Override
        public void paintIcon(java.awt.Component c, java.awt.Graphics g, int x, int y) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(mau);
            g2.fillOval(x, y, 10, 10);
            g2.dispose();
        }
    }

    /** Tải danh sách người dùng trên luồng nền, tránh treo UI. */
    private class TaiNguoiDungWorker extends SwingWorker<List<UserInfo>, Void> {
        @Override
        protected List<UserInfo> doInBackground() throws Exception {
            return session.listUsers();
        }

        @Override
        protected void done() {
            if (!session.isLoggedIn()) {
                return; // vừa đăng xuất
            }
            try {
                hienDanhSach(get());
            } catch (Exception e) {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                lblStatus.setForeground(new java.awt.Color(178, 34, 34));
                lblStatus.setText("Lỗi tải danh sách người dùng: " + cause.getMessage());
            }
        }
    }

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
            if (lanTaiMoiNhat != this) {
                return; // đã bấm sang người khác hoặc đã tải lại
            }
            lanTaiMoiNhat = null;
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
                if (txtNguoiNhan.getText().equalsIgnoreCase(nguoiNhan)) { // chưa bấm sang người khác lúc đang gửi
                    themTin(new ChatMessage(session.getUsername(), nguoiNhan, noiDung,
                            System.currentTimeMillis()));
                }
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
