import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.geom.*;
import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Properties;
import java.util.UUID;

final class LetterDesk extends JDialog {
    private static final Color DESK = new Color(231, 237, 226);
    private static final Color PAPER = new Color(255, 252, 241);
    private static final Color RULE = new Color(231, 225, 211);
    private static final Color MUTED = new Color(87, 106, 94);
    private static final Color WAX = new Color(166, 76, 62);
    private final Pup pet;
    private final Path mailbox = Pup.home.resolve("letters");
    private final JTextField to = new JTextField();
    private final JTextArea letter = new JTextArea() {
        @Override protected void paintComponent(Graphics graphics) {
            graphics.setColor(RULE);
            Rectangle clip = graphics.getClipBounds();
            int height = graphics.getFontMetrics(getFont()).getHeight();
            int firstLine = getInsets().top + height;
            int top = clip == null ? 0 : clip.y;
            int bottom = clip == null ? getHeight() : clip.y + clip.height;
            int start = firstLine + Math.max(0, (top - firstLine) / height) * height;
            for (int y = start; y < bottom; y += height) graphics.drawLine(0, y, getWidth(), y);
            super.paintComponent(graphics);
        }
    };
    private final JLabel status = new JLabel("草稿保存在本机");
    private final JButton seal = new JButton("封好信件");
    private final JButton done = new JButton("收好");
    private final CardLayout layout = new CardLayout();
    private final JPanel pages = new JPanel(layout);
    private final Stationery scene = new Stationery();
    private final Timer autosave = new Timer(500, e -> saveDraft());
    private final Timer animation = new Timer(33, e -> animate());
    private final String originalDate;
    private long lastStroke;
    private long sealedAt;
    private String recipient;
    private boolean dirty;

    LetterDesk(Pup pet) {
        super(pet.frame, "给朋友写信", false);
        this.pet = pet;
        var draft = readDraft();
        originalDate = draft.getProperty("date", LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy 年 M 月 d 日")));
        to.setText(draft.getProperty("to", ""));
        letter.setText(draft.getProperty("body", ""));
        autosave.setRepeats(false);

        JPanel desk = new JPanel(new BorderLayout(0, 10));
        desk.setBackground(DESK);
        desk.setBorder(new EmptyBorder(12, 24, 16, 24));
        scene.setPreferredSize(new Dimension(440, 126));
        desk.add(scene, BorderLayout.NORTH);
        pages.setOpaque(false);
        pages.add(paper(), "paper");
        pages.add(envelope(), "envelope");
        desk.add(pages);

        JPanel footer = new JPanel(new BorderLayout(8, 0));
        footer.setOpaque(false);
        status.setForeground(MUTED);
        footer.add(status);
        seal.setForeground(Color.WHITE);
        seal.setBackground(Adoption.green);
        seal.setOpaque(true);
        seal.addActionListener(e -> seal());
        done.addActionListener(e -> close());
        footer.add(seal, BorderLayout.EAST);
        desk.add(footer, BorderLayout.SOUTH);

        DocumentListener edits = new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { edit(); }
            public void removeUpdate(DocumentEvent e) { edit(); }
            public void changedUpdate(DocumentEvent e) { edit(); }
        };
        to.getDocument().addDocumentListener(edits);
        letter.getDocument().addDocumentListener(edits);
        updateSeal();
        setContentPane(desk);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosing(java.awt.event.WindowEvent e) { close(); }
            @Override public void windowClosed(java.awt.event.WindowEvent e) { animation.stop(); autosave.stop(); }
        });
        setMinimumSize(new Dimension(480, 465));
        setSize(530, 510);
        setLocationRelativeTo(pet.frame);
        animation.start();
        SwingUtilities.invokeLater(() -> {
            if (to.getText().isBlank()) to.requestFocusInWindow();
            else letter.requestFocusInWindow();
        });
    }

    private JPanel paper() {
        JPanel sheet = new JPanel(new BorderLayout(0, 12));
        sheet.setBackground(PAPER);
        sheet.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(RULE), new EmptyBorder(17, 24, 16, 24)));
        JPanel header = new JPanel(new BorderLayout(8, 10));
        header.setOpaque(false);
        JLabel title = new JLabel("给朋友的一封信");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 21f));
        title.setForeground(Adoption.ink);
        header.add(title);
        JLabel date = new JLabel(originalDate, SwingConstants.RIGHT);
        date.setForeground(MUTED);
        header.add(date, BorderLayout.EAST);
        JPanel address = new JPanel(new BorderLayout(10, 0));
        address.setOpaque(false);
        JLabel label = new JLabel("收信人");
        label.setLabelFor(to);
        to.setOpaque(false);
        to.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, RULE));
        address.add(label, BorderLayout.WEST);
        address.add(to);
        header.add(address, BorderLayout.SOUTH);
        sheet.add(header, BorderLayout.NORTH);

        letter.setOpaque(false);
        letter.setForeground(Adoption.ink);
        letter.setFont(letter.getFont().deriveFont(16f));
        letter.setLineWrap(true);
        letter.setWrapStyleWord(true);
        letter.setMargin(new Insets(5, 0, 5, 4));
        letter.getAccessibleContext().setAccessibleName("信纸正文");
        JScrollPane lines = new JScrollPane(letter);
        lines.setBorder(null);
        lines.getViewport().setBackground(PAPER);
        sheet.add(lines);

        JLabel signature = new JLabel("落款  " + pet.title, SwingConstants.RIGHT);
        signature.setForeground(Adoption.green);
        sheet.add(signature, BorderLayout.SOUTH);
        return sheet;
    }

    private JComponent envelope() {
        JPanel card = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics raw) {
                super.paintComponent(raw);
                Graphics2D g = (Graphics2D) raw.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int width = Math.min(330, getWidth() - 24);
                g.translate((getWidth() - width) / 2.0, (getHeight() - 150) / 2.0);
                double time = (System.nanoTime() - sealedAt) / 1e9;
                double slide = Math.min(1, time / .38);
                double fold = Math.max(0, Math.min(1, (time - .25) / .48));
                g.setColor(new Color(218, 206, 177));
                g.fillRoundRect(0, 15, width, 130, 16, 16);
                g.setColor(PAPER);
                g.fillRoundRect(24, (int) (-18 + 58 * slide), width - 48, 85, 8, 8);
                g.setColor(new Color(244, 229, 199));
                g.fillRoundRect(0, 55, width, 90, 16, 16);
                g.setColor(new Color(227, 210, 176));
                g.drawLine(7, 140, width / 2, 84);
                g.drawLine(width - 7, 140, width / 2, 84);
                g.setColor(new Color(237, 220, 186));
                g.fillPolygon(new int[]{0, width, width / 2}, new int[]{55, 55, (int)(4 + 96 * fold)}, 3);
                if (time >= .73) paw(g, width / 2, 95);
                g.dispose();
            }
        };
        card.setOpaque(false);
        return card;
    }

    private static void paw(Graphics2D g, int x, int y) {
        g.setColor(WAX);
        g.fillOval(x - 17, y - 17, 34, 34);
        g.setColor(new Color(255, 222, 196));
        g.fillOval(x - 6, y, 12, 8);
        for (int i = -1; i <= 1; i++) g.fillOval(x + i * 7 - 3, y - 8 + Math.abs(i) * 2, 6, 6);
    }

    private void edit() {
        lastStroke = System.nanoTime();
        dirty = true;
        updateSeal();
        status.setText("正在保存草稿…");
        autosave.restart();
    }

    private void updateSeal() {
        seal.setEnabled(!to.getText().isBlank() && !letter.getText().isBlank());
    }

    private Properties readDraft() {
        var draft = new Properties();
        try (var reader = Files.newBufferedReader(mailbox.resolve("draft.properties"))) {
            draft.load(reader);
        } catch (NoSuchFileException absent) {
            // Start with a blank sheet.
        } catch (IOException | IllegalArgumentException error) {
            status.setText("草稿读取失败");
        }
        return draft;
    }

    private void write(Path target) throws IOException {
        Files.createDirectories(mailbox);
        var message = new Properties();
        message.setProperty("to", to.getText().strip());
        message.setProperty("from", pet.title);
        message.setProperty("date", originalDate);
        message.setProperty("body", letter.getText());
        var bytes = new java.io.ByteArrayOutputStream();
        try (var writer = new java.io.OutputStreamWriter(bytes, java.nio.charset.StandardCharsets.UTF_8)) {
            message.store(writer, null);
        }
        PetUpdates.replace(target, bytes.toByteArray());
    }

    private boolean saveDraft() {
        if (!dirty) return true;
        try {
            Path target = mailbox.resolve("draft.properties");
            if (to.getText().isBlank() && letter.getText().isBlank()) Files.deleteIfExists(target);
            else write(target);
            dirty = false;
            status.setText("草稿已保存到本机");
            return true;
        } catch (IOException error) {
            status.setText("草稿保存失败，请检查存档目录");
            return false;
        }
    }

    private void seal() {
        if (!seal.isEnabled()) return;
        autosave.stop();
        Path target = mailbox.resolve("letter-" + UUID.randomUUID() + ".properties");
        Path draft = mailbox.resolve("draft.properties");
        try {
            write(draft);
            Files.move(draft, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException error) {
            status.setText("封信保存失败，请检查存档目录");
            return;
        }
        dirty = false;
        recipient = to.getText().strip();
        sealedAt = System.nanoTime();
        JPanel footer = (JPanel) seal.getParent();
        footer.remove(seal);
        footer.add(done, BorderLayout.EAST);
        footer.revalidate();footer.repaint();
        layout.show(pages, "envelope");
        status.setText("信已封好，存于本机");
        done.requestFocusInWindow();
        pet.say("盖了爪印，这封信收好啦。");
    }

    private void close() {
        if (saveDraft()) dispose();
    }

    private void animate() {
        scene.repaint();
        if (sealedAt != 0) pages.repaint();
    }

    private final class Stationery extends JPanel {
        Stationery() { setOpaque(false); }

        @Override protected void paintComponent(Graphics raw) {
            super.paintComponent(raw);
            Graphics2D g = (Graphics2D) raw.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int middle = getWidth() / 2;
            g.setColor(new Color(207, 216, 199));
            g.fillRoundRect(middle - 126, 97, 252, 21, 16, 16);
            double now = System.nanoTime() / 1e9;
            boolean writing = sealedAt == 0 && System.nanoTime() - lastStroke < 950_000_000L;
            Graphics2D dog = (Graphics2D) g.create();
            dog.translate(middle - 112, 0);
            dog.scale(.8, .8);
            pet.dog.draw(dog, sealedAt != 0 ? "蹭手" : writing ? "调试" : "值班", now, 1);
            dog.dispose();
            g.setColor(PAPER);
            g.fillRoundRect(middle + 15, 67, 92, 41, 7, 7);
            g.setColor(RULE);
            for (int i = 0; i < 4; i++) g.drawLine(middle + 26, 76 + 7*i, middle + 93, 76 + 7*i);
            if (sealedAt != 0) {
                paw(g, middle + 63, 81);
                g.setColor(Adoption.ink);
                String title = "给 " + recipient;
                g.clipRect(middle - 7, 28, getWidth() - middle, 26);
                g.drawString(title, middle + 18, 48);
            } else {
                g.translate(middle + 68 + (writing ? Math.sin(now * 20) * 12 : 0), 81);
                g.rotate(writing ? -.71 : -.28);
                g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(Adoption.green);
                g.draw(new Line2D.Double(0, 0, 34, 0));
                g.setColor(Adoption.ink);
                g.fillPolygon(new int[]{-6, 0, 0}, new int[]{0, -2, 2}, 3);
            }
            g.dispose();
        }
    }
}
