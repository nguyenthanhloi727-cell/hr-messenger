package com.hr.messenger.client.ui;

import com.hr.messenger.client.ClientSession;
import com.hr.messenger.client.ClientSession.DepartmentInfo;
import com.hr.messenger.client.ClientSession.DepartmentMember;
import com.hr.messenger.client.ClientSession.DepartmentMessage;
import com.hr.messenger.client.ClientSession.DepartmentSendResult;
import com.hr.messenger.common.Role;

import java.awt.Color;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javax.swing.DefaultListCellRenderer;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;

/**
 * Màn hình phòng ban (JFrame Form của NetBeans): một người nhắn, cả phòng thấy. Trưởng phòng, sếp và admin có
 * thêm hàng thêm/xóa nhân viên; sếp và admin có hàng tạo phòng và đổi trưởng phòng. Admin không có hàng nhắn tin.
 *
 * <p>Phần {@code initComponents} theo khuôn NetBeans GUI builder. Quyền do server kiểm, màn hình này chỉ ẩn
 * nút cho tiện. Mọi thao tác mạng chạy trong {@link SwingWorker}.</p>
 */
public class DepartmentFrame extends javax.swing.JFrame {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private final transient ClientSession session;
    private final transient Consumer<DepartmentMessage> khiDangDong;
    /** Tin của phòng đang mở, theo id: tin đẩy tới và lịch sử tải về có thể trùng nhau, gộp theo id là hết trùng. */
    private final transient Map<Long, DepartmentMessage> tinNhan = new TreeMap<>();
    private transient DepartmentInfo phongDangMo;
    private boolean dangNapPhong;
    private boolean daKetThuc;

    /** @param khiDangDong gọi trên Event Dispatch Thread khi có tin phòng ban mà cửa sổ này chưa mở. */
    public DepartmentFrame(ClientSession session, Consumer<DepartmentMessage> khiDangDong) {
        this.session = session;
        this.khiDangDong = khiDangDong;
        initComponents();
        setTitle("Phòng ban - " + session.getUsername());
        cboPhong.setRenderer(new DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list, Object value, int index,
                    boolean selected, boolean focus) {
                String ten = value instanceof DepartmentInfo d ? d.name() : "(chưa thuộc phòng ban nào)";
                return super.getListCellRendererComponent(list, ten, index, selected, focus);
            }
        });
        hienTheoPhong();
        setLocationRelativeTo(null);
        session.onDepartmentsChanged(() -> SwingUtilities.invokeLater(this::taiPhong));
        session.onDepartmentMessage(m -> SwingUtilities.invokeLater(() -> nhanTin(m)));
        taiPhong();
    }

    /** Mở cửa sổ khi người dùng bấm nút "Phòng ban" (kể cả đang thu nhỏ hoặc nằm dưới cửa sổ khác). */
    void hien() {
        setVisible(true);
        setExtendedState(getExtendedState() & ~ICONIFIED);
        toFront();
    }

    /** Đóng hẳn khi đăng xuất: kết quả mạng và tin tới muộn bị bỏ qua. */
    void ketThuc() {
        daKetThuc = true;
        dispose();
    }

    private void nhanTin(DepartmentMessage m) {
        if (daKetThuc) {
            return;
        }
        if (!isVisible()) {
            khiDangDong.accept(m); // không tự bật cửa sổ, chỉ báo bên màn chat
        }
        if (phongDangMo != null && phongDangMo.id() == m.departmentId()) {
            tinNhan.put(m.id(), m);
            veTin();
            return;
        }
        for (int i = 0; i < cboPhong.getItemCount(); i++) {
            DepartmentInfo d = cboPhong.getItemAt(i);
            if (d.id() == m.departmentId()) {
                bao(new Color(0, 0, 150), "Có tin mới từ " + m.from() + " ở phòng " + d.name() + ".");
            }
        }
    }

    private void taiPhong() {
        chay(null, session::listDepartments, this::napPhong);
    }

    private void napPhong(List<DepartmentInfo> ds) {
        long idCu = phongDangMo == null ? -1 : phongDangMo.id();
        DepartmentInfo chon = null;
        dangNapPhong = true;
        cboPhong.removeAllItems();
        for (DepartmentInfo d : ds) {
            cboPhong.addItem(d);
            if (d.id() == idCu) {
                chon = d;
            }
        }
        if (chon == null && !ds.isEmpty()) {
            chon = ds.get(0);
        }
        cboPhong.setSelectedItem(chon);
        dangNapPhong = false;
        moPhong(chon);
    }

    private void moPhong(DepartmentInfo d) {
        if (d == null || phongDangMo == null || d.id() != phongDangMo.id()) {
            tinNhan.clear();
        }
        phongDangMo = d;
        hienTheoPhong();
        veTin();
        if (d == null) {
            txtThanhVien.setText("");
            return;
        }
        chay(null, () -> session.departmentMembers(d.id()), tv -> {
            if (dangMo(d)) {
                veThanhVien(d, tv);
            }
        });
        if (d.member()) {
            chay(null, () -> session.getDepartmentHistory(d.id()), ls -> {
                if (dangMo(d)) {
                    ls.forEach(m -> tinNhan.put(m.id(), m));
                    veTin();
                }
            });
        }
    }

    private boolean dangMo(DepartmentInfo d) {
        return phongDangMo != null && phongDangMo.id() == d.id();
    }

    /** Ẩn/hiện các hàng quản lí theo quyền ở phòng đang mở. */
    private void hienTheoPhong() {
        boolean laAdmin = session.getRole() == Role.HR_ADMIN;
        jLabel2.setVisible(!laAdmin);
        txtNoiDung.setVisible(!laAdmin);
        btnGui.setVisible(!laAdmin);
        boolean thanhVien = phongDangMo != null && phongDangMo.member();
        txtNoiDung.setEnabled(thanhVien);
        btnGui.setEnabled(thanhVien);

        boolean quanLi = phongDangMo != null && phongDangMo.manageable();
        lblNhanVien.setVisible(quanLi);
        txtNhanVien.setVisible(quanLi);
        btnThem.setVisible(quanLi);
        btnXoa.setVisible(quanLi);

        boolean toanQuyen = laAdmin || session.getRole() == Role.HR_BOSS;
        lblTenPhong.setVisible(toanQuyen);
        txtTenPhong.setVisible(toanQuyen);
        lblTruongPhong.setVisible(toanQuyen);
        txtTruongPhong.setVisible(toanQuyen);
        btnTaoPhong.setVisible(toanQuyen);
        btnDoiTruong.setVisible(toanQuyen);
        btnDoiTruong.setEnabled(quanLi);
    }

    private void veTin() {
        if (phongDangMo != null && !phongDangMo.member()) {
            txtTinNhan.setText(session.getRole() == Role.HR_ADMIN
                    ? "Tài khoản quản trị quản lí phòng ban, không nhắn và không xem được tin nhắn."
                    : "Bạn quản lí phòng này nhưng không phải thành viên, nên không xem được tin nhắn.");
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (DepartmentMessage m : tinNhan.values()) {
            String ten = m.from().equals(session.getUsername()) ? "Tôi" : m.from();
            sb.append('[').append(TIME_FORMAT.format(Instant.ofEpochMilli(m.timestamp()))).append("] ")
                    .append(ten).append(": ").append(m.text()).append('\n');
        }
        txtTinNhan.setText(sb.toString());
        txtTinNhan.setCaretPosition(txtTinNhan.getDocument().getLength());
    }

    private void veThanhVien(DepartmentInfo d, List<DepartmentMember> ds) {
        StringBuilder sb = new StringBuilder();
        for (DepartmentMember m : ds) {
            String chucVu = switch (m.role()) {
                case HR_BOSS -> " (sếp)";
                case HR_MANAGER -> d.bossRoom() ? " (quản lí)" : " (trưởng phòng)";
                default -> "";
            };
            sb.append(m.username()).append(chucVu).append(m.online() ? " - online" : "")
                    .append(m.hasKey() ? "" : " - chưa kích hoạt").append('\n');
        }
        txtThanhVien.setText(sb.toString());
        txtThanhVien.setCaretPosition(0);
    }

    private void bao(Color mau, String thongBao) {
        lblStatus.setForeground(mau);
        lblStatus.setText(thongBao);
    }

    /** Chạy việc mạng trên luồng nền rồi đưa kết quả về giao diện; {@code nut} bị khóa trong lúc chờ. */
    private <T> void chay(javax.swing.JButton nut, Callable<T> viec, Consumer<T> xong) {
        if (nut != null) {
            nut.setEnabled(false);
        }
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return viec.call();
            }

            @Override
            protected void done() {
                if (daKetThuc) {
                    return;
                }
                if (nut != null) {
                    nut.setEnabled(true);
                }
                try {
                    xong.accept(get());
                } catch (Exception e) {
                    Throwable cause = e.getCause() != null ? e.getCause() : e;
                    bao(new Color(178, 34, 34), "Lỗi: " + cause.getMessage());
                }
            }
        }.execute();
    }

    /** Thao tác quản lí: xong thì báo; danh sách tự tải lại nhờ gói DEPT_CHANGED của server. */
    private void quanLi(javax.swing.JButton nut, String thanhCong, Callable<?> viec) {
        chay(nut, viec, kq -> bao(new Color(0, 100, 0), thanhCong));
    }

    // Variables declaration - do not modify//GEN-BEGIN:variables
    private javax.swing.JButton btnDoiTruong;
    private javax.swing.JButton btnGui;
    private javax.swing.JButton btnTaiLai;
    private javax.swing.JButton btnTaoPhong;
    private javax.swing.JButton btnThem;
    private javax.swing.JButton btnThoat;
    private javax.swing.JButton btnXoa;
    private javax.swing.JComboBox<DepartmentInfo> cboPhong;
    private javax.swing.JLabel jLabel1;
    private javax.swing.JLabel jLabel2;
    private javax.swing.JScrollPane jScrollPane1;
    private javax.swing.JScrollPane jScrollPane2;
    private javax.swing.JLabel lblNhanVien;
    private javax.swing.JLabel lblStatus;
    private javax.swing.JLabel lblTenPhong;
    private javax.swing.JLabel lblTruongPhong;
    private javax.swing.JTextField txtNhanVien;
    private javax.swing.JTextField txtNoiDung;
    private javax.swing.JTextField txtTenPhong;
    private javax.swing.JTextArea txtThanhVien;
    private javax.swing.JTextArea txtTinNhan;
    private javax.swing.JTextField txtTruongPhong;
    // End of variables declaration//GEN-END:variables

    /**
     * Phần do NetBeans GUI builder sinh ra (nền xanh trong IDE) — không sửa tay, chỉ chỉnh
     * lại qua màn hình thiết kế (Design) của NetBeans.
     */
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {

        jLabel1 = new javax.swing.JLabel();
        cboPhong = new javax.swing.JComboBox<>();
        btnTaiLai = new javax.swing.JButton();
        btnThoat = new javax.swing.JButton();
        jScrollPane1 = new javax.swing.JScrollPane();
        txtTinNhan = new javax.swing.JTextArea();
        jScrollPane2 = new javax.swing.JScrollPane();
        txtThanhVien = new javax.swing.JTextArea();
        jLabel2 = new javax.swing.JLabel();
        txtNoiDung = new javax.swing.JTextField();
        btnGui = new javax.swing.JButton();
        lblNhanVien = new javax.swing.JLabel();
        txtNhanVien = new javax.swing.JTextField();
        btnThem = new javax.swing.JButton();
        btnXoa = new javax.swing.JButton();
        lblTenPhong = new javax.swing.JLabel();
        txtTenPhong = new javax.swing.JTextField();
        lblTruongPhong = new javax.swing.JLabel();
        txtTruongPhong = new javax.swing.JTextField();
        btnTaoPhong = new javax.swing.JButton();
        btnDoiTruong = new javax.swing.JButton();
        lblStatus = new javax.swing.JLabel();

        setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);
        setTitle("Phòng ban - HR Messenger");

        jLabel1.setText("Phòng ban:");

        cboPhong.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                cboPhongActionPerformed(evt);
            }
        });

        btnTaiLai.setText("Tải lại");
        btnTaiLai.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnTaiLaiActionPerformed(evt);
            }
        });

        btnThoat.setText("Thoát");
        btnThoat.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnThoatActionPerformed(evt);
            }
        });

        txtTinNhan.setColumns(40);
        txtTinNhan.setEditable(false);
        txtTinNhan.setLineWrap(true);
        txtTinNhan.setRows(16);
        txtTinNhan.setWrapStyleWord(true);
        jScrollPane1.setViewportView(txtTinNhan);

        txtThanhVien.setColumns(20);
        txtThanhVien.setEditable(false);
        txtThanhVien.setRows(16);
        jScrollPane2.setViewportView(txtThanhVien);

        jLabel2.setText("Nội dung:");

        txtNoiDung.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnGuiActionPerformed(evt);
            }
        });

        btnGui.setText("Gửi cả phòng");
        btnGui.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnGuiActionPerformed(evt);
            }
        });

        lblNhanVien.setText("Nhân viên:");

        btnThem.setText("Thêm vào phòng");
        btnThem.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnThemActionPerformed(evt);
            }
        });

        btnXoa.setText("Xóa khỏi phòng");
        btnXoa.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnXoaActionPerformed(evt);
            }
        });

        lblTenPhong.setText("Tên phòng mới:");

        lblTruongPhong.setText("Trưởng phòng:");

        btnTaoPhong.setText("Tạo phòng");
        btnTaoPhong.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnTaoPhongActionPerformed(evt);
            }
        });

        btnDoiTruong.setText("Đổi trưởng phòng đang mở");
        btnDoiTruong.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnDoiTruongActionPerformed(evt);
            }
        });

        lblStatus.setText(" ");

        javax.swing.GroupLayout layout = new javax.swing.GroupLayout(getContentPane());
        getContentPane().setLayout(layout);
        layout.setHorizontalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(layout.createSequentialGroup()
                        .addComponent(jLabel1)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(cboPhong, 0, 360, Short.MAX_VALUE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnTaiLai)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnThoat))
                    .addGroup(layout.createSequentialGroup()
                        .addComponent(jScrollPane1, javax.swing.GroupLayout.DEFAULT_SIZE, 420, Short.MAX_VALUE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(jScrollPane2, javax.swing.GroupLayout.PREFERRED_SIZE, 240, javax.swing.GroupLayout.PREFERRED_SIZE))
                    .addGroup(layout.createSequentialGroup()
                        .addComponent(jLabel2)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(txtNoiDung, javax.swing.GroupLayout.DEFAULT_SIZE, 360, Short.MAX_VALUE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnGui))
                    .addGroup(layout.createSequentialGroup()
                        .addComponent(lblNhanVien)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(txtNhanVien, javax.swing.GroupLayout.DEFAULT_SIZE, 200, Short.MAX_VALUE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnThem)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnXoa))
                    .addGroup(layout.createSequentialGroup()
                        .addComponent(lblTenPhong)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(txtTenPhong, javax.swing.GroupLayout.DEFAULT_SIZE, 300, Short.MAX_VALUE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnTaoPhong))
                    .addGroup(layout.createSequentialGroup()
                        .addComponent(lblTruongPhong)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(txtTruongPhong, javax.swing.GroupLayout.DEFAULT_SIZE, 300, Short.MAX_VALUE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(btnDoiTruong))
                    .addComponent(lblStatus, javax.swing.GroupLayout.DEFAULT_SIZE, 660, Short.MAX_VALUE))
                .addContainerGap())
        );
        layout.setVerticalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(jLabel1)
                    .addComponent(cboPhong, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(btnTaiLai)
                    .addComponent(btnThoat))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addComponent(jScrollPane1, javax.swing.GroupLayout.DEFAULT_SIZE, 260, Short.MAX_VALUE)
                    .addComponent(jScrollPane2, javax.swing.GroupLayout.DEFAULT_SIZE, 260, Short.MAX_VALUE))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(jLabel2)
                    .addComponent(txtNoiDung, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(btnGui))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(lblNhanVien)
                    .addComponent(txtNhanVien, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(btnThem)
                    .addComponent(btnXoa))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(lblTruongPhong)
                    .addComponent(txtTruongPhong, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(btnDoiTruong))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(lblTenPhong)
                    .addComponent(txtTenPhong, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(btnTaoPhong))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(lblStatus)
                .addContainerGap())
        );

        pack();
    }// </editor-fold>//GEN-END:initComponents

    private void cboPhongActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_cboPhongActionPerformed
        if (!dangNapPhong) {
            moPhong((DepartmentInfo) cboPhong.getSelectedItem());
        }
    }//GEN-LAST:event_cboPhongActionPerformed

    private void btnTaiLaiActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnTaiLaiActionPerformed
        taiPhong();
    }//GEN-LAST:event_btnTaiLaiActionPerformed

    private void btnThoatActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnThoatActionPerformed
        dispose(); // chỉ đóng cửa sổ phòng ban, vẫn đăng nhập; bấm "Phòng ban" ở màn chat để mở lại
    }//GEN-LAST:event_btnThoatActionPerformed

    private void btnGuiActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnGuiActionPerformed
        DepartmentInfo d = phongDangMo;
        String noiDung = txtNoiDung.getText();
        if (d == null || !btnGui.isEnabled()) {
            return; // Enter liên tiếp trong lúc đang gửi: không gửi trùng
        }
        if (noiDung.isBlank()) {
            bao(new Color(178, 34, 34), "Nhập nội dung tin.");
            return;
        }
        bao(Color.BLACK, "Đang gửi...");
        chay(btnGui, () -> session.sendDepartmentMessage(d.id(), noiDung), (DepartmentSendResult kq) -> {
            txtNoiDung.setText("");
            if (dangMo(d)) {
                tinNhan.put(kq.message().id(), kq.message());
                veTin();
            }
            bao(new Color(0, 100, 0), kq.unreachable().isEmpty() ? "Đã gửi cả phòng."
                    : "Đã gửi. Chưa đăng nhập lần nào nên không nhận được: " + String.join(", ", kq.unreachable()));
            hienTheoPhong();
        });
    }//GEN-LAST:event_btnGuiActionPerformed

    private void btnThemActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnThemActionPerformed
        DepartmentInfo d = phongDangMo;
        String ten = txtNhanVien.getText().trim();
        if (d == null || ten.isEmpty()) {
            bao(new Color(178, 34, 34), "Nhập tên đăng nhập của nhân viên.");
            return;
        }
        quanLi(btnThem, "Đã thêm " + ten + " vào " + d.name() + ".", () -> {
            session.addDepartmentMember(d.id(), ten);
            return null;
        });
    }//GEN-LAST:event_btnThemActionPerformed

    private void btnXoaActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnXoaActionPerformed
        DepartmentInfo d = phongDangMo;
        String ten = txtNhanVien.getText().trim();
        if (d == null || ten.isEmpty()) {
            bao(new Color(178, 34, 34), "Nhập tên đăng nhập của nhân viên.");
            return;
        }
        quanLi(btnXoa, "Đã xóa " + ten + " khỏi " + d.name() + ".", () -> {
            session.removeDepartmentMember(d.id(), ten);
            return null;
        });
    }//GEN-LAST:event_btnXoaActionPerformed

    private void btnTaoPhongActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnTaoPhongActionPerformed
        String ten = txtTenPhong.getText().trim();
        String truong = txtTruongPhong.getText().trim();
        if (ten.isEmpty() || truong.isEmpty()) {
            bao(new Color(178, 34, 34), "Nhập tên phòng mới và tên đăng nhập của trưởng phòng.");
            return;
        }
        quanLi(btnTaoPhong, "Đã tạo phòng " + ten + ", trưởng phòng: " + truong + ".",
                () -> session.createDepartment(ten, truong));
    }//GEN-LAST:event_btnTaoPhongActionPerformed

    private void btnDoiTruongActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnDoiTruongActionPerformed
        DepartmentInfo d = phongDangMo;
        String truong = txtTruongPhong.getText().trim();
        if (d == null || truong.isEmpty()) {
            bao(new Color(178, 34, 34), "Nhập tên đăng nhập của trưởng phòng mới.");
            return;
        }
        quanLi(btnDoiTruong, truong + " đã là trưởng phòng " + d.name() + ".", () -> {
            session.setDepartmentHead(d.id(), truong);
            return null;
        });
    }//GEN-LAST:event_btnDoiTruongActionPerformed
}
