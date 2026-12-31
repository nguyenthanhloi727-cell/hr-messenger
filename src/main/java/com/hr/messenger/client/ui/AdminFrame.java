package com.hr.messenger.client.ui;

import com.hr.messenger.client.ClientSession;
import com.hr.messenger.client.ClientSession.AuditRecord;
import com.hr.messenger.client.ClientSession.UserInfo;
import com.hr.messenger.common.Role;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;

/**
 * Màn hình quản trị (JFrame Form của NetBeans): danh sách user kèm trạng thái online/khóa,
 * khóa/mở khóa tài khoản, đổi vai trò, và nhật ký các thao tác quản trị (ai làm gì với ai, lúc nào).
 *
 * <p>Phần {@code initComponents} do NetBeans GUI builder sinh ra, không sửa tay. Logic chỉ gọi
 * {@link ClientSession} (đã kiểm quyền ở server qua {@code AccessControl}, màn hình này chỉ ẩn
 * nút cho tiện) — không đụng socket hay mã hóa ở lớp giao diện này. Mọi thao tác mạng chạy
 * trong {@link SwingWorker} để không treo UI.</p>
 */
public class AdminFrame extends javax.swing.JFrame {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").withZone(ZoneId.systemDefault());

    private final ClientSession session;
    private final Runnable onLogout;
    private final Runnable onPhongBan;

    /**
     * @param session  phiên đã đăng nhập với vai trò {@code HR_ADMIN} hoặc {@code HR_BOSS}.
     * @param onLogout gọi lại (trên Event Dispatch Thread) sau khi đăng xuất xong; có thể
     *                 {@code null} nếu không cần mở lại màn hình đăng nhập.
     * @param onPhongBan mở cửa sổ phòng ban khi bấm nút "Phòng ban".
     */
    public AdminFrame(ClientSession session, Runnable onLogout, Runnable onPhongBan) {
        this.session = session;
        this.onLogout = onLogout;
        this.onPhongBan = onPhongBan;
        initComponents();
        setTitle("Quản trị - " + session.getUsername());
        txtDanhSach.setTabSize(11); // đủ rộng để các cột thẳng hàng với tên/vai trò dài
        // Vai trò sếp không gán được cho ai (server cũng kiểm lại).
        cboVaiTro.setModel(new javax.swing.DefaultComboBoxModel<>(
                new Role[] {Role.HR_STAFF, Role.HR_MANAGER, Role.HR_ADMIN}));
        // Admin không có màn chat nên mở phòng ban từ đây; sếp đã có nút này ở màn chat.
        btnPhongBan.setVisible(session.getRole() == Role.HR_ADMIN);
        setLocationRelativeTo(null);
        session.onDisconnected(this::onMatKetNoi);
        session.onUsersChanged(() -> SwingUtilities.invokeLater(this::taiNgam));
        taiDanhSach();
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

    private void taiDanhSach() {
        btnTaiDanhSach.setEnabled(false);
        lblStatus.setForeground(new java.awt.Color(0, 0, 0));
        lblStatus.setText("Đang tải danh sách...");
        new TaiDanhSachWorker(true).execute();
    }

    /** Tải lại mà không đụng dòng trạng thái, để không che kết quả thao tác vừa làm. */
    private void taiNgam() {
        new TaiDanhSachWorker(false).execute();
    }

    // Variables declaration - do not modify//GEN-BEGIN:variables
    private javax.swing.JButton btnApDungKhoa;
    private javax.swing.JButton btnDangXuat;
    private javax.swing.JButton btnDoiVaiTro;
    private javax.swing.JButton btnPhongBan;
    private javax.swing.JButton btnTaiDanhSach;
    private javax.swing.JCheckBox chkKhoa;
    private javax.swing.JComboBox<Role> cboVaiTro;
    private javax.swing.JLabel jLabel1;
    private javax.swing.JLabel jLabel2;
    private javax.swing.JLabel lblStatus;
    private javax.swing.JScrollPane jScrollPane1;
    private javax.swing.JScrollPane jScrollPane2;
    private javax.swing.JTextArea txtDanhSach;
    private javax.swing.JTextArea txtNhatKy;
    private javax.swing.JTextField txtTenNguoiDung;
    // End of variables declaration//GEN-END:variables

    /**
     * Phần do NetBeans GUI builder sinh ra (nền xanh trong IDE) — không sửa tay, chỉ chỉnh
     * lại qua màn hình thiết kế (Design) của NetBeans.
     */
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {

        jScrollPane1 = new javax.swing.JScrollPane();
        txtDanhSach = new javax.swing.JTextArea();
        btnTaiDanhSach = new javax.swing.JButton();
        jLabel1 = new javax.swing.JLabel();
        txtTenNguoiDung = new javax.swing.JTextField();
        chkKhoa = new javax.swing.JCheckBox();
        btnApDungKhoa = new javax.swing.JButton();
        cboVaiTro = new javax.swing.JComboBox<>();
        btnDoiVaiTro = new javax.swing.JButton();
        btnPhongBan = new javax.swing.JButton();
        btnDangXuat = new javax.swing.JButton();
        jLabel2 = new javax.swing.JLabel();
        jScrollPane2 = new javax.swing.JScrollPane();
        txtNhatKy = new javax.swing.JTextArea();
        lblStatus = new javax.swing.JLabel();

        setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);
        setTitle("Quản trị - HR Messenger");

        txtDanhSach.setEditable(false);
        txtDanhSach.setRows(14);
        txtDanhSach.setColumns(50);
        jScrollPane1.setViewportView(txtDanhSach);

        btnTaiDanhSach.setText("Tải lại danh sách");
        btnTaiDanhSach.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnTaiDanhSachActionPerformed(evt);
            }
        });

        jLabel1.setText("Tên đăng nhập:");

        chkKhoa.setText("Khóa tài khoản");

        btnApDungKhoa.setText("Áp dụng khóa/mở khóa");
        btnApDungKhoa.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnApDungKhoaActionPerformed(evt);
            }
        });

        btnDoiVaiTro.setText("Đổi vai trò");
        btnDoiVaiTro.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnDoiVaiTroActionPerformed(evt);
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

        jLabel2.setText("Nhật ký quản trị (mới nhất trước):");

        txtNhatKy.setEditable(false);
        txtNhatKy.setColumns(50);
        txtNhatKy.setRows(8);
        jScrollPane2.setViewportView(txtNhatKy);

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
                        .addComponent(btnTaiDanhSach)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnPhongBan)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                        .addComponent(btnDangXuat))
                    .addGroup(layout.createSequentialGroup()
                        .addComponent(jLabel1)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(txtTenNguoiDung))
                    .addGroup(layout.createSequentialGroup()
                        .addComponent(chkKhoa)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnApDungKhoa))
                    .addGroup(layout.createSequentialGroup()
                        .addComponent(cboVaiTro, javax.swing.GroupLayout.PREFERRED_SIZE, 140, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnDoiVaiTro))
                    .addComponent(jLabel2)
                    .addComponent(jScrollPane2)
                    .addComponent(lblStatus, javax.swing.GroupLayout.DEFAULT_SIZE, 460, Short.MAX_VALUE))
                .addContainerGap())
        );
        layout.setVerticalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(layout.createSequentialGroup()
                .addContainerGap()
                .addComponent(jScrollPane1, javax.swing.GroupLayout.DEFAULT_SIZE, 240, Short.MAX_VALUE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(btnTaiDanhSach)
                    .addComponent(btnPhongBan)
                    .addComponent(btnDangXuat))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(jLabel1)
                    .addComponent(txtTenNguoiDung, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(chkKhoa)
                    .addComponent(btnApDungKhoa))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(cboVaiTro, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(btnDoiVaiTro))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addComponent(jLabel2)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(jScrollPane2, javax.swing.GroupLayout.DEFAULT_SIZE, 150, Short.MAX_VALUE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(lblStatus)
                .addContainerGap())
        );

        pack();
    }// </editor-fold>//GEN-END:initComponents

    private void btnTaiDanhSachActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnTaiDanhSachActionPerformed
        taiDanhSach();
    }//GEN-LAST:event_btnTaiDanhSachActionPerformed

    private void btnPhongBanActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnPhongBanActionPerformed
        onPhongBan.run();
    }//GEN-LAST:event_btnPhongBanActionPerformed

    private void btnApDungKhoaActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnApDungKhoaActionPerformed
        String tenNguoiDung = txtTenNguoiDung.getText().trim();
        if (tenNguoiDung.isEmpty()) {
            baoLoi("Nhập tên đăng nhập cần khóa/mở khóa.");
            return;
        }
        btnApDungKhoa.setEnabled(false);
        lblStatus.setForeground(new java.awt.Color(0, 0, 0));
        lblStatus.setText("Đang cập nhật...");
        new KhoaWorker(tenNguoiDung, chkKhoa.isSelected()).execute();
    }//GEN-LAST:event_btnApDungKhoaActionPerformed

    private void btnDoiVaiTroActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnDoiVaiTroActionPerformed
        String tenNguoiDung = txtTenNguoiDung.getText().trim();
        Role vaiTroMoi = (Role) cboVaiTro.getSelectedItem();
        if (tenNguoiDung.isEmpty() || vaiTroMoi == null) {
            baoLoi("Nhập tên đăng nhập và chọn vai trò.");
            return;
        }
        btnDoiVaiTro.setEnabled(false);
        lblStatus.setForeground(new java.awt.Color(0, 0, 0));
        lblStatus.setText("Đang cập nhật...");
        new DoiVaiTroWorker(tenNguoiDung, vaiTroMoi).execute();
    }//GEN-LAST:event_btnDoiVaiTroActionPerformed

    private void btnDangXuatActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnDangXuatActionPerformed
        btnDangXuat.setEnabled(false);
        new DangXuatWorker().execute();
    }//GEN-LAST:event_btnDangXuatActionPerformed

    private void baoLoi(String thongBao) {
        lblStatus.setForeground(new java.awt.Color(178, 34, 34));
        lblStatus.setText(thongBao);
    }

    private void hienThi(List<UserInfo> danhSach) {
        StringBuilder sb = new StringBuilder();
        for (UserInfo u : danhSach) {
            sb.append(u.username()).append('\t')
                    .append(u.role()).append('\t')
                    .append(u.online() ? "online" : "offline").append('\t')
                    .append(u.locked() ? "đã khóa" : "chưa khóa").append('\n');
        }
        txtDanhSach.setText(sb.toString());
    }

    private void hienNhatKy(List<AuditRecord> nhatKy) {
        StringBuilder sb = new StringBuilder();
        for (AuditRecord a : nhatKy) {
            sb.append(TIME_FORMAT.format(Instant.ofEpochMilli(a.timestamp()))).append("  ")
                    .append(a.actor()).append(": ").append(a.action()).append(" - ").append(a.target()).append('\n');
        }
        txtNhatKy.setText(sb.toString());
        txtNhatKy.setCaretPosition(0); // giữ dòng mới nhất trong tầm nhìn
    }

    /** Tải danh sách user (kèm vai trò, online, khóa) và nhật ký trên luồng nền, tránh treo UI. */
    private class TaiDanhSachWorker extends SwingWorker<List<UserInfo>, Void> {
        private final boolean hienTrangThai;
        private List<AuditRecord> nhatKy;

        TaiDanhSachWorker(boolean hienTrangThai) {
            this.hienTrangThai = hienTrangThai;
        }

        @Override
        protected List<UserInfo> doInBackground() throws Exception {
            nhatKy = session.auditLog();
            return session.listUsers();
        }

        @Override
        protected void done() {
            btnTaiDanhSach.setEnabled(true);
            if (!session.isLoggedIn()) {
                return; // vừa đăng xuất
            }
            try {
                hienThi(get());
                hienNhatKy(nhatKy);
                if (hienTrangThai) {
                    lblStatus.setForeground(new java.awt.Color(0, 100, 0));
                    lblStatus.setText("Đã tải danh sách.");
                }
            } catch (Exception e) {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                baoLoi("Lỗi: " + cause.getMessage());
            }
        }
    }

    /** Khóa/mở khóa một tài khoản trên luồng nền; khóa thì server kick ngay phiên đang mở. */
    private class KhoaWorker extends SwingWorker<Void, Void> {
        private final String tenNguoiDung;
        private final boolean khoa;

        KhoaWorker(String tenNguoiDung, boolean khoa) {
            this.tenNguoiDung = tenNguoiDung;
            this.khoa = khoa;
        }

        @Override
        protected Void doInBackground() throws Exception {
            session.setUserLocked(tenNguoiDung, khoa);
            return null;
        }

        @Override
        protected void done() {
            btnApDungKhoa.setEnabled(true);
            try {
                get();
                lblStatus.setForeground(new java.awt.Color(0, 100, 0));
                lblStatus.setText(khoa ? "Đã khóa " + tenNguoiDung : "Đã mở khóa " + tenNguoiDung);
                taiNgam();
            } catch (Exception e) {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                baoLoi("Lỗi: " + cause.getMessage());
            }
        }
    }

    /** Đổi vai trò một tài khoản trên luồng nền. */
    private class DoiVaiTroWorker extends SwingWorker<Void, Void> {
        private final String tenNguoiDung;
        private final Role vaiTroMoi;

        DoiVaiTroWorker(String tenNguoiDung, Role vaiTroMoi) {
            this.tenNguoiDung = tenNguoiDung;
            this.vaiTroMoi = vaiTroMoi;
        }

        @Override
        protected Void doInBackground() throws Exception {
            session.setUserRole(tenNguoiDung, vaiTroMoi);
            return null;
        }

        @Override
        protected void done() {
            btnDoiVaiTro.setEnabled(true);
            try {
                get();
                lblStatus.setForeground(new java.awt.Color(0, 100, 0));
                lblStatus.setText("Đã đổi vai trò " + tenNguoiDung + " thành " + vaiTroMoi);
                taiNgam();
            } catch (Exception e) {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                baoLoi("Lỗi: " + cause.getMessage());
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
                // dù đăng xuất lỗi (mất kết nối...) vẫn đóng màn hình quản trị phía client
            }
            dispose();
            if (onLogout != null) {
                onLogout.run();
            }
        }
    }
}
