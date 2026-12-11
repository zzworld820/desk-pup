import java.awt.*;
import java.io.IOException;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Cabin-styled configuration & update-push dialog for the optional central server (off by default). */
final class CloudSettingsDialog extends JDialog {
    private final Pup pet;
    private final CloudService cloud;
    private final JLabel statePill = new JLabel();
    private final JLabel stateDetail = new JLabel();
    private final JCheckBox enableBox = new JCheckBox(I18n.t("开启云端联机（默认关闭，开启后支持跨网加好友与离线寄信）"));
    private final JTextField urlField = new JTextField();
    private final JCheckBox pushBox = new JCheckBox(I18n.t("接收服务器主动推送的新版本提醒（是否升级完全由你决定）"));
    private final JPanel updateCard = new JPanel(new BorderLayout(10, 6));
    private final JLabel updateTitle = new JLabel();
    private final JLabel updateBody = new JLabel();
    private final JButton saveBtn = new JButton(I18n.t("保存并应用"));
    private final JButton reclaimBtn = new JButton(I18n.t("重新接管云端联机"));
    private final JButton installUpdateBtn = new JButton(I18n.t("同意并升级"));
    private final JButton dismissUpdateBtn = new JButton(I18n.t("暂不升级"));
    private final JLabel footerStatus = new JLabel(I18n.t("默认仅使用本机与局域网；开启云端后可随时关闭。"));
    private final javax.swing.Timer pollTimer;

    CloudSettingsDialog(Pup pet) {
        super(pet.frame, I18n.t("云端联机与推送设置"), false);
        this.pet = pet;
        this.cloud = pet.services.cloud;

        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(Cabin.paper());
        root.setBorder(new EmptyBorder(14, 16, 14, 16));

        root.add(buildStatusCard(), BorderLayout.NORTH);
        root.add(buildCenterPanel(), BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout(8, 0));
        footer.setOpaque(false);
        footerStatus.setForeground(Cabin.MUTED);
        footerStatus.setFont(Cabin.font(Font.PLAIN, 12f));
        JButton close = new JButton(I18n.t("关闭"));
        Cabin.styleButton(close);
        close.addActionListener(e -> dispose());
        footer.add(footerStatus, BorderLayout.CENTER);
        footer.add(close, BorderLayout.EAST);
        root.add(footer, BorderLayout.SOUTH);

        setContentPane(Cabin.frame(I18n.t("云端联机 · 中央服务器设置"), root));
        stylePillsAfterCabin();

        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(660, 570);
        setMinimumSize(new Dimension(600, 540));
        setLocationRelativeTo(pet.frame);

        loadFormFromService();
        refreshState();

        pollTimer = new javax.swing.Timer(1200, e -> refreshState());
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent e) { pollTimer.stop(); }
        });
        pollTimer.start();
    }

    private JPanel buildStatusCard() {
        JPanel card = new JPanel(new BorderLayout(10, 6)) {
            @Override protected void paintComponent(Graphics raw) {
                Graphics2D g = (Graphics2D) raw.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(Cabin.card());
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                g.setColor(Cabin.rule());
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g.dispose();
            }
        };
        card.setOpaque(false);
        card.setBorder(new EmptyBorder(10, 14, 10, 14));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        top.setOpaque(false);
        JLabel title = new JLabel(I18n.t("当前状态"));
        title.setFont(Cabin.font(Font.BOLD, 14f));
        statePill.setFont(Cabin.font(Font.BOLD, 11.5f));
        statePill.setOpaque(true);
        statePill.setBorder(new EmptyBorder(2, 9, 2, 9));
        top.add(title);
        top.add(statePill);

        stateDetail.setFont(Cabin.font(Font.PLAIN, 12.5f));
        JLabel privacy = new JLabel(I18n.t("隐私保护：信件全程端到端加密（服务器不可读正文），对方签收后服务器自动删除密文。"));
        privacy.setFont(Cabin.font(Font.PLAIN, 11.5f));
        privacy.setForeground(Cabin.MUTED);

        JPanel lines = new JPanel();
        lines.setOpaque(false);
        lines.setLayout(new BoxLayout(lines, BoxLayout.Y_AXIS));
        top.setAlignmentX(LEFT_ALIGNMENT);
        stateDetail.setAlignmentX(LEFT_ALIGNMENT);
        stateDetail.setBorder(new EmptyBorder(4, 0, 2, 0));
        privacy.setAlignmentX(LEFT_ALIGNMENT);
        lines.add(top);
        lines.add(stateDetail);
        lines.add(privacy);
        card.add(lines, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildCenterPanel() {
        JPanel center = new JPanel();
        center.setOpaque(false);
        center.setLayout(new BoxLayout(center, BoxLayout.Y_AXIS));

        JPanel form = new JPanel();
        form.setOpaque(false);
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setAlignmentX(LEFT_ALIGNMENT);

        enableBox.setOpaque(false);
        enableBox.setFont(Cabin.font(Font.BOLD, 13f));
        enableBox.setAlignmentX(LEFT_ALIGNMENT);
        enableBox.addActionListener(e -> updateFieldEnabled());

        JLabel urlLabel = new JLabel(I18n.t("中央服务器地址（支持 HTTP / HTTPS，留空时仅走局域网）"));
        urlLabel.setFont(Cabin.font(Font.PLAIN, 12f));
        urlLabel.setBorder(new EmptyBorder(10, 0, 4, 0));
        urlLabel.setAlignmentX(LEFT_ALIGNMENT);

        JPanel urlRow = new JPanel(new BorderLayout(8, 0));
        urlRow.setOpaque(false);
        urlRow.setAlignmentX(LEFT_ALIGNMENT);
        urlRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        urlField.setFont(Cabin.font(Font.PLAIN, 13f));
        urlField.setToolTipText(CloudService.DEFAULT_SERVER_URL);
        JButton testBtn = new JButton(I18n.t("测试连接"));
        Cabin.styleButton(testBtn);
        testBtn.addActionListener(e -> runPingTest(testBtn));
        urlRow.add(urlField, BorderLayout.CENTER);
        urlRow.add(testBtn, BorderLayout.EAST);

        pushBox.setOpaque(false);
        pushBox.setFont(Cabin.font(Font.PLAIN, 12.5f));
        pushBox.setBorder(new EmptyBorder(10, 0, 10, 0));
        pushBox.setAlignmentX(LEFT_ALIGNMENT);

        JPanel saveRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        saveRow.setOpaque(false);
        saveRow.setAlignmentX(LEFT_ALIGNMENT);
        saveBtn.setBackground(Cabin.accent());
        saveBtn.setForeground(Color.WHITE);
        Cabin.styleButton(saveBtn);
        saveBtn.addActionListener(e -> {
            String url = urlField.getText().strip();
            if (enableBox.isSelected() && url.isEmpty()) {
                Cabin.notice(this, I18n.t("需要服务器地址"), I18n.t("开启云端联机前，请先填写中央服务器地址。"));
                return;
            }
            cloud.configure(enableBox.isSelected(), url, pushBox.isSelected());
            footerStatus.setText(enableBox.isSelected() ? I18n.t("已开启云端联机并保存配置。") : I18n.t("已关闭云端联机，恢复仅本地/局域网模式。"));
            refreshState();
        });
        JButton syncBtn = new JButton(I18n.t("立即同步"));
        Cabin.styleButton(syncBtn);
        syncBtn.addActionListener(e -> {
            if (!cloud.enabled()) {
                footerStatus.setText(I18n.t("请先勾选开启云端联机并保存。"));
                return;
            }
            footerStatus.setText(I18n.t("正在向云端同步名片、离线邮件与版本推送…"));
            PetNetwork.background("pet-cloud-manual-sync", () -> {
                cloud.syncOnce();
                SwingUtilities.invokeLater(this::refreshState);
            });
        });
        saveRow.add(saveBtn);
        saveRow.add(syncBtn);
        reclaimBtn.setBackground(Christmas.CRIMSON);
        reclaimBtn.setForeground(Color.WHITE);
        Cabin.styleButton(reclaimBtn);
        reclaimBtn.addActionListener(e -> {
            cloud.reclaimSession();
            footerStatus.setText(I18n.t("已向服务器发起接管请求，正在恢复本机云端联机…"));
            refreshState();
        });
        reclaimBtn.setVisible(false);
        saveRow.add(reclaimBtn);

        form.add(enableBox);
        form.add(urlLabel);
        form.add(urlRow);
        form.add(pushBox);
        form.add(saveRow);

        // Server-pushed update section
        updateCard.setOpaque(false);
        updateCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Cabin.rule(), 1, true),
                new EmptyBorder(10, 12, 10, 12)));
        updateCard.setAlignmentX(LEFT_ALIGNMENT);
        updateCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, 120));

        JPanel updateText = new JPanel(new GridLayout(0, 1, 0, 3));
        updateText.setOpaque(false);
        updateTitle.setFont(Cabin.font(Font.BOLD, 13.5f));
        updateBody.setFont(Cabin.font(Font.PLAIN, 12f));
        updateBody.setForeground(Cabin.MUTED);
        updateText.add(updateTitle);
        updateText.add(updateBody);

        JPanel updateActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        updateActions.setOpaque(false);
        installUpdateBtn.setBackground(Cabin.accent());
        installUpdateBtn.setForeground(Color.WHITE);
        Cabin.styleButton(installUpdateBtn);
        Cabin.styleButton(dismissUpdateBtn);
        installUpdateBtn.addActionListener(e -> triggerPushedUpdate());
        dismissUpdateBtn.addActionListener(e -> {
            CloudClient.UpdateNotice notice = cloud.pendingUpdate();
            if (notice != null) {
                cloud.dismissUpdate(notice.version());
                footerStatus.setText(I18n.t("已忽略本次版本推送，稍后可随时手动升级。"));
                refreshState();
            }
        });
        updateActions.add(dismissUpdateBtn);
        updateActions.add(installUpdateBtn);
        updateCard.add(updateText, BorderLayout.CENTER);
        updateCard.add(updateActions, BorderLayout.SOUTH);

        center.add(form);
        center.add(Box.createVerticalStrut(14));
        center.add(updateCard);
        center.add(Box.createVerticalGlue());
        return center;
    }

    private void loadFormFromService() {
        enableBox.setSelected(cloud.enabled());
        String currentUrl = cloud.serverUrl();
        urlField.setText(currentUrl == null || currentUrl.isBlank() ? CloudService.DEFAULT_SERVER_URL : currentUrl);
        pushBox.setSelected(cloud.pushUpdatesEnabled());
        updateFieldEnabled();
    }

    private void updateFieldEnabled() {
        boolean on = enableBox.isSelected();
        if (on && urlField.getText().isBlank()) {
            urlField.setText(CloudService.DEFAULT_SERVER_URL);
        }
        urlField.setEnabled(on);
        pushBox.setEnabled(on);
    }

    private void runPingTest(JButton btn) {
        String url = urlField.getText().strip();
        if (url.isEmpty()) {
            footerStatus.setText(I18n.t("请先输入服务器地址再测试连接。"));
            return;
        }
        btn.setEnabled(false);
        footerStatus.setText(I18n.t("正在探测 ") + url + " …");
        PetNetwork.background("pet-cloud-ping", () -> {
            boolean ok = cloud.testConnection(url);
            SwingUtilities.invokeLater(() -> {
                btn.setEnabled(true);
                footerStatus.setText(ok ? I18n.t("连接成功！服务器健康检查通过。") : I18n.t("连接失败，请确认地址与中央服务已启动。"));
            });
        });
    }

    private void triggerPushedUpdate() {
        CloudClient.UpdateNotice notice = cloud.pendingUpdate();
        if (notice == null) return;
        installUpdateBtn.setEnabled(false);
        footerStatus.setText(I18n.t("正在下载并校验签名更新包 ") + notice.label() + " …");
        PetNetwork.background("pet-cloud-update-download", () -> {
            try {
                cloud.installPushedUpdate(notice);
                SwingUtilities.invokeLater(() -> footerStatus.setText(I18n.t("签名校验通过，正在准备升级…")));
            } catch (IOException error) {
                SwingUtilities.invokeLater(() -> {
                    installUpdateBtn.setEnabled(true);
                    footerStatus.setText(I18n.t("更新失败：") + error.getMessage());
                });
            }
        });
    }

    private void stylePillsAfterCabin() {
        statePill.setForeground(Color.WHITE);
        saveBtn.setBackground(Cabin.accent());
        saveBtn.setForeground(Color.WHITE);
        reclaimBtn.setBackground(Christmas.CRIMSON);
        reclaimBtn.setForeground(Color.WHITE);
        installUpdateBtn.setBackground(Cabin.accent());
        installUpdateBtn.setForeground(Color.WHITE);
    }

    void refreshState() {
        CloudClient.ConnectionState st = cloud.state();
        statePill.setText(st.label);
        statePill.setBackground(switch (st) {
            case ONLINE -> Christmas.PINE;
            case CONNECTING -> new Color(59, 116, 156);
            case ERROR -> Christmas.CRIMSON;
            case DISABLED -> new Color(152, 142, 130);
        });
        statePill.setForeground(Color.WHITE);
        stateDetail.setText(cloud.statusDetail());
        reclaimBtn.setVisible(cloud.enabled() && cloud.sessionReplaced());

        CloudClient.UpdateNotice notice = cloud.pendingUpdate();
        if (notice != null) {
            updateTitle.setText(I18n.t("收到服务器推送的新版本：") + notice.label() + I18n.t("（内部版本 ") + notice.version() + "）");
            String log = notice.changelog() == null || notice.changelog().isBlank() ? I18n.t("包含最新优化与修复，点击下方按钮即可校验签名并升级。") : notice.changelog();
            updateBody.setText(log);
            installUpdateBtn.setVisible(true);
            installUpdateBtn.setEnabled(true);
            dismissUpdateBtn.setVisible(true);
        } else {
            updateTitle.setText(I18n.t("服务器版本推送（当前版本 ") + Pup.VERSION + "）");
            updateBody.setText(cloud.enabled()
                    ? I18n.t("暂无待安装的新版本推送；有新版本时服务器会主动提醒，是否升级由你决定。")
                    : I18n.t("云端联机未开启；开启后可自动接收服务器推送的新版本提醒。"));
            installUpdateBtn.setVisible(false);
            dismissUpdateBtn.setVisible(false);
        }
    }
}
