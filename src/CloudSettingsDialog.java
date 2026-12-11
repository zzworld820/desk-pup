import java.awt.*;
import java.io.IOException;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/**
 * Minimalist Cabin-styled cloud connection dialog:
 * - One clear toggle button (Start / Stop) + color status indicator.
 * - Server address and connection test controls are intentionally hidden from end users.
 * - Only displays an update card below when a newer version is available.
 */
final class CloudSettingsDialog extends JDialog {
    private static final Color DOT_ONLINE = new Color(47, 133, 90);
    private static final Color DOT_CONNECTING = new Color(59, 116, 156);
    private static final Color DOT_ERROR = new Color(184, 59, 59);
    private static final Color DOT_OFF = new Color(152, 142, 130);

    private final Pup pet;
    private final CloudService cloud;
    private Color dotColor = DOT_OFF;
    private final JPanel statusDot = new JPanel() {
        @Override protected void paintComponent(Graphics raw) {
            Graphics2D g = (Graphics2D) raw.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(dotColor.getRed(), dotColor.getGreen(), dotColor.getBlue(), 45));
            g.fillOval(0, 0, 18, 18);
            g.setColor(dotColor);
            g.fillOval(4, 4, 10, 10);
            g.dispose();
        }
    };
    private final JLabel statePill = new JLabel();
    private final JTextArea stateDetail = new JTextArea();
    private final JButton toggleBtn = new JButton();
    private final JButton reclaimBtn = new JButton(I18n.t("重新接管云端联机"));
    private final JPanel updateCard = new JPanel(new BorderLayout(10, 10));
    private final JLabel updateTitle = new JLabel();
    private final JTextArea updateBody = new JTextArea();
    private final JButton installUpdateBtn = new JButton(I18n.t("同意并升级"));
    private final JButton dismissUpdateBtn = new JButton(I18n.t("暂不升级"));
    private final JLabel footerStatus = new JLabel();
    private final javax.swing.Timer pollTimer;
    private String lastLayoutSignature = "";

    CloudSettingsDialog(Pup pet) {
        super(pet.frame, I18n.t("云端联机"), false);
        this.pet = pet;
        this.cloud = pet.services.cloud;

        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setBackground(Cabin.paper());
        root.setBorder(new EmptyBorder(16, 18, 14, 18));

        JPanel stack = new JPanel();
        stack.setOpaque(false);
        stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
        stack.add(buildMainCard());
        stack.add(Box.createVerticalStrut(12));
        stack.add(buildUpdateCard());
        root.add(stack, BorderLayout.CENTER);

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

        setContentPane(Cabin.frame(I18n.t("云端联机"), root));
        styleButtonsAfterCabin();

        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(true);
        setMinimumSize(new Dimension(480, 260));

        refreshState();
        fitWindowSize();
        setLocationRelativeTo(pet.frame);

        pollTimer = new javax.swing.Timer(1000, e -> refreshState());
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent e) { pollTimer.stop(); }
        });
        pollTimer.start();
    }

    private JPanel buildMainCard() {
        JPanel card = new JPanel(new BorderLayout(12, 12)) {
            @Override protected void paintComponent(Graphics raw) {
                Graphics2D g = (Graphics2D) raw.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(Cabin.card());
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 16, 16);
                g.setColor(Cabin.rule());
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
                g.dispose();
            }
        };
        card.setOpaque(false);
        card.setAlignmentX(LEFT_ALIGNMENT);
        card.setBorder(new EmptyBorder(14, 16, 14, 16));

        JPanel topRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        topRow.setOpaque(false);
        statusDot.setOpaque(false);
        statusDot.setPreferredSize(new Dimension(18, 18));
        JLabel title = new JLabel(I18n.t("连接状态"));
        title.setFont(Cabin.font(Font.BOLD, 15f));
        statePill.setFont(Cabin.font(Font.BOLD, 12f));
        statePill.setOpaque(true);
        statePill.setBorder(new EmptyBorder(3, 10, 3, 10));
        topRow.add(statusDot);
        topRow.add(title);
        topRow.add(statePill);

        configureWrappedText(stateDetail, 12.5f, Cabin.MUTED);
        stateDetail.setBorder(new EmptyBorder(6, 2, 2, 2));

        JPanel info = new JPanel(new BorderLayout(0, 4));
        info.setOpaque(false);
        info.add(topRow, BorderLayout.NORTH);
        info.add(stateDetail, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        actions.setOpaque(false);
        Cabin.styleButton(toggleBtn);
        toggleBtn.setFont(Cabin.font(Font.BOLD, 13.5f));
        toggleBtn.addActionListener(e -> onToggleCloud());

        Cabin.styleButton(reclaimBtn);
        reclaimBtn.addActionListener(e -> {
            cloud.reclaimSession();
            footerStatus.setText(I18n.t("正在恢复本机云端联机…"));
            refreshState();
        });
        reclaimBtn.setVisible(false);

        actions.add(toggleBtn);
        actions.add(reclaimBtn);

        card.add(info, BorderLayout.CENTER);
        card.add(actions, BorderLayout.SOUTH);
        return card;
    }

    private JPanel buildUpdateCard() {
        updateCard.setOpaque(false);
        updateCard.setAlignmentX(LEFT_ALIGNMENT);
        updateCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Cabin.rule(), 1, true),
                new EmptyBorder(12, 14, 12, 14)));

        JPanel text = new JPanel(new BorderLayout(0, 6));
        text.setOpaque(false);
        updateTitle.setFont(Cabin.font(Font.BOLD, 14f));
        configureWrappedText(updateBody, 12.5f, Cabin.MUTED);
        JScrollPane bodyScroll = new JScrollPane(updateBody,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        bodyScroll.setBorder(null);
        bodyScroll.setOpaque(false);
        bodyScroll.getViewport().setOpaque(false);
        bodyScroll.setPreferredSize(new Dimension(430, 84));
        text.add(updateTitle, BorderLayout.NORTH);
        text.add(bodyScroll, BorderLayout.CENTER);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btns.setOpaque(false);
        Cabin.styleButton(dismissUpdateBtn);
        Cabin.styleButton(installUpdateBtn);
        installUpdateBtn.addActionListener(e -> triggerPushedUpdate());
        dismissUpdateBtn.addActionListener(e -> {
            CloudClient.UpdateNotice notice = cloud.pendingUpdate();
            if (notice != null) {
                cloud.dismissUpdate(notice.version());
                footerStatus.setText(I18n.t("已暂时忽略本次版本提醒。"));
                refreshState();
            }
        });
        btns.add(dismissUpdateBtn);
        btns.add(installUpdateBtn);

        updateCard.add(text, BorderLayout.CENTER);
        updateCard.add(btns, BorderLayout.SOUTH);
        updateCard.setVisible(false);
        return updateCard;
    }

    private void onToggleCloud() {
        boolean next = !cloud.enabled();
        String url = cloud.serverUrl();
        if (url == null || url.isBlank()) {
            url = CloudService.DEFAULT_SERVER_URL;
        }
        cloud.configure(next, url, true);
        footerStatus.setText(next ? I18n.t("正在连接云端伙伴…") : I18n.t("已关闭云端联机。"));
        refreshState();
    }

    private void triggerPushedUpdate() {
        CloudClient.UpdateNotice notice = cloud.pendingUpdate();
        if (notice == null) return;
        installUpdateBtn.setEnabled(false);
        footerStatus.setText(I18n.t("正在下载新版本 ") + notice.label() + " …");
        PetNetwork.background("pet-cloud-update-download", () -> {
            try {
                cloud.installPushedUpdate(notice);
                SwingUtilities.invokeLater(() -> footerStatus.setText(I18n.t("下载完成，正在准备升级…")));
            } catch (IOException error) {
                SwingUtilities.invokeLater(() -> {
                    installUpdateBtn.setEnabled(true);
                    footerStatus.setText(I18n.t("更新失败：") + error.getMessage());
                });
            }
        });
    }

    private static void configureWrappedText(JTextArea area, float fontSize, Color color) {
        area.setEditable(false);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(Cabin.font(Font.PLAIN, fontSize));
        area.setForeground(color);
        area.setColumns(34);
    }

    private void fitWindowSize() {
        pack();
        int targetW = Math.max(520, getWidth() + 12);
        int targetH = Math.max(updateCard.isVisible() ? 420 : 280, getHeight() + 18);
        setSize(targetW, Math.min(targetH, 620));
        revalidate();
    }

    private void styleButtonsAfterCabin() {
        statePill.setForeground(Color.WHITE);
        reclaimBtn.setBackground(Christmas.CRIMSON);
        reclaimBtn.setForeground(Color.WHITE);
        installUpdateBtn.setBackground(Cabin.accent());
        installUpdateBtn.setForeground(Color.WHITE);
    }

    void refreshState() {
        CloudClient.ConnectionState st = cloud.state();
        dotColor = switch (st) {
            case ONLINE -> DOT_ONLINE;
            case CONNECTING -> DOT_CONNECTING;
            case ERROR -> DOT_ERROR;
            case DISABLED -> DOT_OFF;
        };
        statusDot.repaint();
        statePill.setText(st.label);
        statePill.setBackground(dotColor);
        statePill.setForeground(Color.WHITE);
        String detailText = cloud.statusDetail();
        if (!detailText.equals(stateDetail.getText())) {
            stateDetail.setText(detailText);
        }

        if (cloud.enabled()) {
            toggleBtn.setText(I18n.t("关闭云端联机"));
            toggleBtn.setBackground(Cabin.paper());
            toggleBtn.setForeground(Cabin.INK);
        } else {
            toggleBtn.setText(I18n.t("开启云端联机"));
            toggleBtn.setBackground(DOT_ONLINE);
            toggleBtn.setForeground(Color.WHITE);
        }
        boolean showReclaim = cloud.enabled() && cloud.sessionReplaced();
        reclaimBtn.setVisible(showReclaim);

        CloudClient.UpdateNotice notice = cloud.pendingUpdate();
        boolean hasUpdate = notice != null;
        String updateLog = "";
        if (hasUpdate) {
            updateTitle.setText(I18n.t("发现新版本：") + notice.label());
            updateLog = notice.changelog() == null || notice.changelog().isBlank()
                    ? I18n.t("包含最新陪伴玩法与体验优化，点击即可升级。")
                    : notice.changelog();
            if (!updateLog.equals(updateBody.getText())) {
                updateBody.setText(updateLog);
                updateBody.setCaretPosition(0);
            }
            installUpdateBtn.setEnabled(true);
        }
        updateCard.setVisible(hasUpdate);
        String sig = hasUpdate + "|" + showReclaim + "|" + detailText.length() + "|" + updateLog.length();
        if (!sig.equals(lastLayoutSignature)) {
            lastLayoutSignature = sig;
            fitWindowSize();
        }
    }
}
