import java.awt.*;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * Simple, clutter-free feedback (吐槽) dialog:
 * - Just write whatever you want to say and click send.
 * - Shows your past feedback and any replies from the developer right below.
 */
final class FeedbackDialog extends JDialog {
    private static FeedbackDialog active;
    private static final int MAX_LEN = 2000;
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private final Pup pet;
    private final JTextArea contentArea = new JTextArea(4, 34);
    private final JLabel countLabel = new JLabel("0 / " + MAX_LEN);
    private final JLabel statusLabel = new JLabel(I18n.t("有什么想吐槽的、用着不顺手的地方，随便写～"));
    private final JButton sendBtn = new JButton(I18n.t("发出去"));
    private final JPanel historyBox = new JPanel();

    static void open(Pup pet) {
        if (active != null && active.isDisplayable()) {
            active.toFront();
            active.requestFocus();
            active.loadHistory();
            return;
        }
        active = new FeedbackDialog(pet);
        active.setVisible(true);
    }

    private FeedbackDialog(Pup pet) {
        super(pet.frame, I18n.t("吐槽"), false);
        this.pet = pet;

        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(Cabin.paper());
        root.setBorder(new EmptyBorder(14, 16, 14, 16));

        // Top: simple compose card
        JPanel compose = new JPanel(new BorderLayout(0, 8));
        compose.setOpaque(false);

        JPanel headRow = new JPanel(new BorderLayout());
        headRow.setOpaque(false);
        JLabel titleLbl = new JLabel(I18n.t("尽管吐槽！哪里不爽、想要什么新功能都可以说"));
        titleLbl.setFont(Cabin.font(Font.BOLD, 13.5f));
        countLabel.setFont(Cabin.font(Font.PLAIN, 11.5f));
        countLabel.setForeground(Cabin.MUTED);
        headRow.add(titleLbl, BorderLayout.WEST);
        headRow.add(countLabel, BorderLayout.EAST);
        compose.add(headRow, BorderLayout.NORTH);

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
        JScrollPane inputScroll = new JScrollPane(contentArea);
        inputScroll.setBorder(BorderFactory.createLineBorder(Cabin.rule(), 1, true));
        compose.add(inputScroll, BorderLayout.CENTER);

        JPanel sendRow = new JPanel(new BorderLayout(8, 0));
        sendRow.setOpaque(false);
        statusLabel.setFont(Cabin.font(Font.PLAIN, 12f));
        statusLabel.setForeground(Cabin.MUTED);
        Cabin.styleButton(sendBtn);
        sendBtn.addActionListener(e -> submit());
        sendRow.add(statusLabel, BorderLayout.CENTER);
        sendRow.add(sendBtn, BorderLayout.EAST);
        compose.add(sendRow, BorderLayout.SOUTH);

        root.add(compose, BorderLayout.NORTH);

        // Center: my feedback & developer replies
        JPanel historySection = new JPanel(new BorderLayout(0, 6));
        historySection.setOpaque(false);

        JPanel histHead = new JPanel(new BorderLayout());
        histHead.setOpaque(false);
        JLabel histLbl = new JLabel(I18n.t("我的吐槽与回复"));
        histLbl.setFont(Cabin.font(Font.BOLD, 13f));
        JButton refreshBtn = new JButton(I18n.t("刷新回复"));
        Cabin.styleButton(refreshBtn);
        refreshBtn.setFont(Cabin.font(Font.PLAIN, 11.5f));
        refreshBtn.addActionListener(e -> loadHistory());
        histHead.add(histLbl, BorderLayout.WEST);
        histHead.add(refreshBtn, BorderLayout.EAST);
        historySection.add(histHead, BorderLayout.NORTH);

        historyBox.setOpaque(false);
        historyBox.setLayout(new BoxLayout(historyBox, BoxLayout.Y_AXIS));
        JScrollPane histScroll = new JScrollPane(historyBox);
        histScroll.setBorder(BorderFactory.createLineBorder(Cabin.rule(), 1, true));
        histScroll.getViewport().setBackground(Cabin.paper());
        histScroll.getVerticalScrollBar().setUnitIncrement(14);
        historySection.add(histScroll, BorderLayout.CENTER);

        root.add(historySection, BorderLayout.CENTER);

        // Footer: close
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        footer.setOpaque(false);
        JButton closeBtn = new JButton(I18n.t("关闭"));
        Cabin.styleButton(closeBtn);
        closeBtn.addActionListener(e -> dispose());
        footer.add(closeBtn);
        root.add(footer, BorderLayout.SOUTH);

        setContentPane(Cabin.frame(I18n.t("吐槽箱"), root));
        sendBtn.setBackground(Cabin.accent());
        sendBtn.setForeground(Color.WHITE);

        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(520, 520);
        setMinimumSize(new Dimension(460, 440));
        setLocationRelativeTo(pet.frame);

        loadHistory();
    }

    private String serverUrl() {
        if (pet.services != null && pet.services.cloud != null) {
            String url = pet.services.cloud.serverUrl();
            if (url != null && !url.isBlank()) return url;
        }
        return CloudService.DEFAULT_SERVER_URL;
    }

    private void submit() {
        String text = contentArea.getText().strip();
        if (text.isEmpty()) {
            statusLabel.setForeground(Christmas.CRIMSON);
            statusLabel.setText(I18n.t("先写点什么再发吧～"));
            contentArea.requestFocusInWindow();
            return;
        }
        if (text.length() > MAX_LEN) {
            statusLabel.setForeground(Christmas.CRIMSON);
            statusLabel.setText(I18n.t("字数超过 2000 啦，稍微精简一点点～"));
            return;
        }

        sendBtn.setEnabled(false);
        statusLabel.setForeground(Cabin.MUTED);
        statusLabel.setText(I18n.t("正在发送…"));

        String osName = System.getProperty("os.name", "");
        String appVer = Pup.VERSION;
        String url = serverUrl();

        PetNetwork.background("pet-feedback-submit", () -> {
            try {
                CloudClient.submitFeedback(url, pet.uid, pet.title, appVer, osName, "吐槽", text, "");
                SwingUtilities.invokeLater(() -> {
                    sendBtn.setEnabled(true);
                    contentArea.setText("");
                    statusLabel.setForeground(Christmas.PINE);
                    statusLabel.setText(I18n.t("已收到你的吐槽！回复后会显示在下方。"));
                    pet.say(I18n.t("吐槽已经帮你送出去啦～"));
                    loadHistory();
                });
            } catch (IOException err) {
                SwingUtilities.invokeLater(() -> {
                    sendBtn.setEnabled(true);
                    statusLabel.setForeground(Christmas.CRIMSON);
                    statusLabel.setText(I18n.t("暂时没发出去：") + err.getMessage());
                });
            }
        });
    }

    private void loadHistory() {
        historyBox.removeAll();
        JLabel loading = new JLabel(I18n.t("正在看看有没有新回复…"));
        loading.setFont(Cabin.font(Font.PLAIN, 12f));
        loading.setForeground(Cabin.MUTED);
        loading.setBorder(new EmptyBorder(12, 12, 12, 12));
        historyBox.add(loading);
        historyBox.revalidate();
        historyBox.repaint();

        String url = serverUrl();
        PetNetwork.background("pet-feedback-history", () -> {
            try {
                List<CloudClient.FeedbackItem> list = CloudClient.fetchMyFeedback(url, pet.uid);
                SwingUtilities.invokeLater(() -> renderHistory(list));
            } catch (IOException err) {
                SwingUtilities.invokeLater(() -> {
                    historyBox.removeAll();
                    JLabel fail = new JLabel(I18n.t("暂时连不上服务器，稍后再刷新看看吧。"));
                    fail.setFont(Cabin.font(Font.PLAIN, 12f));
                    fail.setForeground(Cabin.MUTED);
                    fail.setBorder(new EmptyBorder(12, 12, 12, 12));
                    historyBox.add(fail);
                    historyBox.revalidate();
                    historyBox.repaint();
                });
            }
        });
    }

    private void renderHistory(List<CloudClient.FeedbackItem> items) {
        historyBox.removeAll();
        if (items == null || items.isEmpty()) {
            JLabel empty = new JLabel(I18n.t("还没有发过吐槽，写一条试试看吧～"));
            empty.setFont(Cabin.font(Font.PLAIN, 12.5f));
            empty.setForeground(Cabin.MUTED);
            empty.setBorder(new EmptyBorder(14, 14, 14, 14));
            historyBox.add(empty);
        } else {
            for (CloudClient.FeedbackItem item : items) {
                historyBox.add(buildHistoryCard(item));
                historyBox.add(Box.createVerticalStrut(8));
            }
        }
        historyBox.revalidate();
        historyBox.repaint();
    }

    private JPanel buildHistoryCard(CloudClient.FeedbackItem item) {
        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(Cabin.card());
        card.setBorder(BorderFactory.createCompoundBorder(
                new EmptyBorder(6, 8, 0, 8),
                BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(Cabin.rule(), 1, true),
                        new EmptyBorder(8, 10, 8, 10))));
        card.setAlignmentX(LEFT_ALIGNMENT);

        JPanel meta = new JPanel(new BorderLayout());
        meta.setOpaque(false);
        meta.setAlignmentX(LEFT_ALIGNMENT);
        String timeText = item.createdAt() > 0 ? TIME_FMT.format(Instant.ofEpochMilli(item.createdAt())) : "";
        JLabel timeLbl = new JLabel(timeText);
        timeLbl.setFont(Cabin.font(Font.PLAIN, 11f));
        timeLbl.setForeground(Cabin.MUTED);

        String stText = switch (item.status() == null ? "OPEN" : item.status()) {
            case "RESOLVED" -> I18n.t("已解决");
            case "REVIEWED" -> I18n.t("已看到");
            default -> I18n.t("已收到");
        };
        JLabel stLbl = new JLabel(stText);
        stLbl.setFont(Cabin.font(Font.BOLD, 11f));
        stLbl.setForeground("RESOLVED".equals(item.status()) ? Christmas.PINE : Cabin.accent());
        meta.add(timeLbl, BorderLayout.WEST);
        meta.add(stLbl, BorderLayout.EAST);
        card.add(meta);

        JLabel msg = new JLabel("<html><body style='width:390px'>" + escapeHtml(item.content()) + "</body></html>");
        msg.setFont(Cabin.font(Font.PLAIN, 13f));
        msg.setForeground(Cabin.INK);
        msg.setBorder(new EmptyBorder(4, 0, 2, 0));
        msg.setAlignmentX(LEFT_ALIGNMENT);
        card.add(msg);

        if (item.adminNote() != null && !item.adminNote().isBlank()) {
            JPanel replyBox = new JPanel(new BorderLayout());
            replyBox.setBackground(new Color(230, 244, 236));
            replyBox.setBorder(new EmptyBorder(6, 8, 6, 8));
            replyBox.setAlignmentX(LEFT_ALIGNMENT);
            JLabel replyLbl = new JLabel("<html><body style='width:374px'><b>" + escapeHtml(I18n.t("回复：")) + "</b>"
                    + escapeHtml(item.adminNote()) + "</body></html>");
            replyLbl.setFont(Cabin.font(Font.PLAIN, 12.5f));
            replyLbl.setForeground(Christmas.PINE);
            replyBox.add(replyLbl, BorderLayout.CENTER);
            card.add(Box.createVerticalStrut(5));
            card.add(replyBox);
        }
        return card;
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>");
    }
}
