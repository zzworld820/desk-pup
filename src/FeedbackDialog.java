import java.awt.*;
import java.io.IOException;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/** Cabin-styled feedback / 吐槽 dialog inside Settings that posts directly to the admin console. */
final class FeedbackDialog extends JDialog {
    private static FeedbackDialog active;
    private static final int MAX_LEN = 2000;

    private final Pup pet;
    private final JTextField urlField = new JTextField();
    private final JComboBox<String> categoryBox = new JComboBox<>(new String[]{
            I18n.t("体验吐槽"), I18n.t("Bug 报错"), I18n.t("功能许愿"), I18n.t("其他建议")
    });
    private final JTextArea contentArea = new JTextArea(7, 36);
    private final JTextField contactField = new JTextField();
    private final JLabel countLabel = new JLabel("0 / " + MAX_LEN);
    private final JLabel statusLabel = new JLabel(I18n.t("仅上传宠物名、版本与系统信息及下方吐槽内容，绝不附带信件或本地文件。"));
    private final JButton sendBtn = new JButton(I18n.t("发送吐槽给管理员"));

    static void open(Pup pet) {
        if (active != null && active.isDisplayable()) {
            active.toFront();
            active.requestFocus();
            return;
        }
        active = new FeedbackDialog(pet);
        active.setVisible(true);
    }

    private FeedbackDialog(Pup pet) {
        super(pet.frame, I18n.t("吐槽与问题反馈"), false);
        this.pet = pet;

        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBackground(Cabin.paper());
        root.setBorder(new EmptyBorder(14, 16, 14, 16));

        JLabel intro = new JLabel(I18n.t("<html>遇到卡顿、Bug，或者想给小狗加什么新玩法？尽管在这里吐槽，管理员后台会第一时间看见！</html>"));
        intro.setFont(Cabin.font(Font.PLAIN, 13f));
        intro.setForeground(Cabin.MUTED);
        root.add(intro, BorderLayout.NORTH);

        JPanel form = new JPanel();
        form.setOpaque(false);
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));

        String initialUrl = resolveDefaultUrl(pet);
        urlField.setText(initialUrl);
        urlField.setFont(Cabin.font(Font.PLAIN, 13f));
        urlField.setToolTipText(CloudService.DEFAULT_SERVER_URL);

        JPanel topGrid = new JPanel(new GridLayout(1, 2, 10, 0));
        topGrid.setOpaque(false);
        topGrid.setAlignmentX(LEFT_ALIGNMENT);
        topGrid.setMaximumSize(new Dimension(Integer.MAX_VALUE, 58));

        JPanel urlCol = new JPanel(new BorderLayout(0, 4));
        urlCol.setOpaque(false);
        JLabel urlLbl = new JLabel(I18n.t("反馈服务器地址（自动读取云端设置）"));
        urlLbl.setFont(Cabin.font(Font.BOLD, 12f));
        urlCol.add(urlLbl, BorderLayout.NORTH);
        urlCol.add(urlField, BorderLayout.CENTER);

        JPanel catCol = new JPanel(new BorderLayout(0, 4));
        catCol.setOpaque(false);
        JLabel catLbl = new JLabel(I18n.t("反馈分类"));
        catLbl.setFont(Cabin.font(Font.BOLD, 12f));
        categoryBox.setFont(Cabin.font(Font.PLAIN, 13f));
        catCol.add(catLbl, BorderLayout.NORTH);
        catCol.add(categoryBox, BorderLayout.CENTER);

        topGrid.add(urlCol);
        topGrid.add(catCol);
        form.add(topGrid);
        form.add(Box.createVerticalStrut(10));

        JPanel bodyHead = new JPanel(new BorderLayout());
        bodyHead.setOpaque(false);
        bodyHead.setAlignmentX(LEFT_ALIGNMENT);
        JLabel bodyLbl = new JLabel(I18n.t("想吐槽什么？（支持多行描述复现步骤或想法）"));
        bodyLbl.setFont(Cabin.font(Font.BOLD, 12f));
        countLabel.setFont(Cabin.font(Font.PLAIN, 11.5f));
        countLabel.setForeground(Cabin.MUTED);
        bodyHead.add(bodyLbl, BorderLayout.WEST);
        bodyHead.add(countLabel, BorderLayout.EAST);
        form.add(bodyHead);
        form.add(Box.createVerticalStrut(4));

        contentArea.setLineWrap(true);
        contentArea.setWrapStyleWord(true);
        contentArea.setFont(Cabin.font(Font.PLAIN, 13.5f));
        contentArea.setMargin(new Insets(8, 10, 8, 10));
        contentArea.getDocument().addDocumentListener(new DocumentListener() {
            private void update() {
                int len = contentArea.getText().length();
                countLabel.setText(len + " / " + MAX_LEN);
                countLabel.setForeground(len > MAX_LEN ? Christmas.CRIMSON : Cabin.MUTED);
            }
            @Override public void insertUpdate(DocumentEvent e) { update(); }
            @Override public void removeUpdate(DocumentEvent e) { update(); }
            @Override public void changedUpdate(DocumentEvent e) { update(); }
        });
        JScrollPane scroll = new JScrollPane(contentArea);
        scroll.setAlignmentX(LEFT_ALIGNMENT);
        scroll.setBorder(BorderFactory.createLineBorder(Cabin.rule(), 1, true));
        form.add(scroll);
        form.add(Box.createVerticalStrut(10));

        JLabel contactLbl = new JLabel(I18n.t("联系方式或称呼（选填，方便开发者回复你）"));
        contactLbl.setFont(Cabin.font(Font.BOLD, 12f));
        contactLbl.setAlignmentX(LEFT_ALIGNMENT);
        contactField.setFont(Cabin.font(Font.PLAIN, 13f));
        contactField.setAlignmentX(LEFT_ALIGNMENT);
        contactField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        form.add(contactLbl);
        form.add(Box.createVerticalStrut(4));
        form.add(contactField);

        root.add(form, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout(8, 8));
        footer.setOpaque(false);
        statusLabel.setFont(Cabin.font(Font.PLAIN, 11.5f));
        statusLabel.setForeground(Cabin.MUTED);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        JButton closeBtn = new JButton(I18n.t("关闭"));
        Cabin.styleButton(closeBtn);
        closeBtn.addActionListener(e -> dispose());
        sendBtn.setBackground(Cabin.accent());
        sendBtn.setForeground(Color.WHITE);
        Cabin.styleButton(sendBtn);
        sendBtn.addActionListener(e -> submit());
        buttons.add(closeBtn);
        buttons.add(sendBtn);

        footer.add(statusLabel, BorderLayout.CENTER);
        footer.add(buttons, BorderLayout.SOUTH);
        root.add(footer, BorderLayout.SOUTH);

        setContentPane(Cabin.frame(I18n.t("设置 · 吐槽与问题反馈"), root));
        sendBtn.setBackground(Cabin.accent());
        sendBtn.setForeground(Color.WHITE);

        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(580, 460);
        setMinimumSize(new Dimension(520, 420));
        setLocationRelativeTo(pet.frame);
    }

    private static String resolveDefaultUrl(Pup pet) {
        if (pet.services != null && pet.services.cloud != null) {
            String cloudUrl = pet.services.cloud.serverUrl();
            if (cloudUrl != null && !cloudUrl.isBlank()) return cloudUrl;
        }
        String saved = pet.data.getProperty("feedbackUrl", "").strip();
        return saved.isEmpty() ? CloudService.DEFAULT_SERVER_URL : saved;
    }

    private void submit() {
        String url = urlField.getText().strip();
        String text = contentArea.getText().strip();
        String category = String.valueOf(categoryBox.getSelectedItem());
        String contact = contactField.getText().strip();

        if (url.isEmpty()) {
            statusLabel.setForeground(Christmas.CRIMSON);
            statusLabel.setText(I18n.t("请先填写反馈服务器地址（与云端服务器地址相同）。"));
            urlField.requestFocusInWindow();
            return;
        }
        if (text.isEmpty()) {
            statusLabel.setForeground(Christmas.CRIMSON);
            statusLabel.setText(I18n.t("写点吐槽内容再发送吧～"));
            contentArea.requestFocusInWindow();
            return;
        }
        if (text.length() > MAX_LEN) {
            statusLabel.setForeground(Christmas.CRIMSON);
            statusLabel.setText(I18n.t("内容超过 ") + MAX_LEN + I18n.t(" 字上限，请稍微精简一下。"));
            return;
        }

        pet.data.setProperty("feedbackUrl", url);
        pet.save();

        sendBtn.setEnabled(false);
        statusLabel.setForeground(Cabin.MUTED);
        statusLabel.setText(I18n.t("正在把吐槽投递给管理员…"));

        String osName = System.getProperty("os.name", "unknown") + " (" + System.getProperty("os.arch", "") + ")";
        String appVer = Pup.VERSION + " (#" + (pet.services != null && pet.services.network != null
                ? pet.services.network.updates.active : PetUpdates.BASE_VERSION) + ")";

        PetNetwork.background("pet-feedback-submit", () -> {
            try {
                String reply = CloudClient.submitFeedback(
                        url, pet.uid, pet.title, appVer, osName, category, text, contact);
                SwingUtilities.invokeLater(() -> {
                    sendBtn.setEnabled(true);
                    contentArea.setText("");
                    statusLabel.setForeground(Christmas.PINE);
                    statusLabel.setText(reply);
                    pet.say(I18n.t("吐槽已投递给管理员啦，谢谢你的反馈～"));
                });
            } catch (IOException err) {
                SwingUtilities.invokeLater(() -> {
                    sendBtn.setEnabled(true);
                    statusLabel.setForeground(Christmas.CRIMSON);
                    statusLabel.setText(I18n.t("投递失败：") + err.getMessage());
                });
            }
        });
    }
}
