import java.awt.*;
import java.awt.event.*;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.plaf.basic.BasicButtonUI;

final class Cabin {
    static final Color PAPER = new Color(248, 238, 214),
            INK = new Color(67, 48, 32),
            MUTED = new Color(118, 96, 72),
            MOSS = new Color(76, 89, 49),
            LINEN = new Color(228, 214, 184),
            HOVER = new Color(216, 199, 165),
            PRESSED = new Color(204, 185, 148),
            BORDER = new Color(172, 151, 111),
            DISABLED_BG = new Color(236, 228, 208),
            DISABLED_FG = new Color(158, 142, 120),
            RULE = new Color(224, 210, 180),
            CARD = new Color(241, 229, 201),
            SELECTED = new Color(236, 222, 192);
    private static final Image WINDOW = new ImageIcon(Cabin.class.getResource("/cabin-window.jpg")).getImage();
    private static final java.util.Set<String> INSTALLED_FONTS = installedFonts();
    private static final java.util.Map<I18n.Lang, String> FONT_CACHE = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile FestivalTheme activeTheme = FestivalTheme.forDate(java.time.LocalDate.now());

    static FestivalTheme theme() { return activeTheme; }

    static void theme(FestivalTheme festival) {
        activeTheme = festival == null ? FestivalTheme.NONE : festival;
    }

    static boolean isChristmas() { return activeTheme == FestivalTheme.CHRISTMAS; }

    static Color paper() { return isChristmas() ? Christmas.SNOW_PAPER : PAPER; }
    static Color accent() { return isChristmas() ? Christmas.CRIMSON : MOSS; }
    static Color secondaryAccent() { return isChristmas() ? Christmas.PINE : MOSS; }
    static Color card() { return isChristmas() ? Christmas.SNOW_CARD : CARD; }
    static Color linen() { return isChristmas() ? Christmas.SNOW_LINEN : LINEN; }
    static Color selected() { return isChristmas() ? Christmas.SNOW_SELECTED : SELECTED; }
    static Color rule() { return isChristmas() ? Christmas.SNOW_RULE : RULE; }
    static Color border() { return isChristmas() ? new Color(178, 126, 118) : BORDER; }

    private static java.util.Set<String> installedFonts() {
        try {
            return new java.util.HashSet<>(java.util.Arrays.asList(
                    GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        } catch (RuntimeException | Error unavailable) {
            return java.util.Set.of();
        }
    }

    /** Prefer each platform's native UI face for the active language so text never falls back to a serif. */
    private static String familyFor(I18n.Lang lang) {
        String os = System.getProperty("os.name", "");
        String[] wanted;
        if (lang == I18n.Lang.JA) {
            wanted = os.startsWith("Mac") ? new String[]{"Hiragino Sans", "Hiragino Kaku Gothic ProN", "PingFang SC"}
                    : os.startsWith("Windows") ? new String[]{"Yu Gothic UI", "Meiryo UI", "Microsoft YaHei UI"}
                    : new String[]{"Noto Sans CJK JP", "Noto Sans CJK SC", "Source Han Sans JP"};
        } else if (lang == I18n.Lang.KO) {
            wanted = os.startsWith("Mac") ? new String[]{"Apple SD Gothic Neo", "PingFang SC"}
                    : os.startsWith("Windows") ? new String[]{"Malgun Gothic", "Microsoft YaHei UI"}
                    : new String[]{"Noto Sans CJK KR", "Noto Sans CJK SC", "UnDotum"};
        } else if (lang == I18n.Lang.ZH_TW) {
            wanted = os.startsWith("Mac") ? new String[]{"PingFang TC", "PingFang SC"}
                    : os.startsWith("Windows") ? new String[]{"Microsoft JhengHei UI", "Microsoft YaHei UI"}
                    : new String[]{"Noto Sans CJK TC", "Noto Sans CJK SC", "WenQuanYi Micro Hei"};
        } else if (lang == I18n.Lang.ZH_CN) {
            wanted = os.startsWith("Mac") ? new String[]{"PingFang SC", "Hiragino Sans GB"}
                    : os.startsWith("Windows") ? new String[]{"Microsoft YaHei UI", "Microsoft YaHei"}
                    : new String[]{"Noto Sans CJK SC", "Source Han Sans SC", "WenQuanYi Micro Hei"};
        } else {
            wanted = os.startsWith("Mac") ? new String[]{"SF Pro Text", "Helvetica Neue", "PingFang SC"}
                    : os.startsWith("Windows") ? new String[]{"Segoe UI", "Microsoft YaHei UI"}
                    : new String[]{"Noto Sans", "DejaVu Sans", "Noto Sans CJK SC"};
        }
        for (String name : wanted) if (INSTALLED_FONTS.contains(name)) return name;
        return Font.SANS_SERIF;
    }

    static Font font(int style, float size) {
        String family = FONT_CACHE.computeIfAbsent(I18n.language(), Cabin::familyFor);
        return new Font(family, style, 1).deriveFont(style, size);
    }

    static void drawCover(Graphics g, Image img, int w, int h) {
        if (img == null || w <= 0 || h <= 0) return;
        int iw = img.getWidth(null), ih = img.getHeight(null);
        if (iw <= 0 || ih <= 0) {
            g.drawImage(img, 0, 0, w, h, null);
            return;
        }
        double scale = Math.max((double) w / iw, (double) h / ih);
        int dw = (int) Math.ceil(iw * scale);
        int dh = (int) Math.ceil(ih * scale);
        int dx = (w - dw) / 2;
        int dy = (h - dh) / 2;
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2.drawImage(img, dx, dy, dw, dh, null);
        g2.dispose();
    }

    static JPanel frame(String title, JComponent page) {
        style(page);
        boolean christmas = isChristmas();
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(linen());
        JPanel header = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                drawCover(graphics, WINDOW, getWidth(), getHeight());
                if (isChristmas()) {
                    Christmas.paintHeaderOverlay((Graphics2D) graphics, getWidth(), getHeight(), System.nanoTime() / 1e9);
                }
            }
        };
        header.setPreferredSize(new Dimension(650, 88));
        Timer snowTimer = new Timer(90, e -> { if (isChristmas()) header.repaint(); });
        header.addHierarchyListener(e -> {
            if (header.isShowing() && isChristmas()) snowTimer.start();
            else snowTimer.stop();
        });
        JPanel chapter = new JPanel(new FlowLayout(FlowLayout.LEFT, 16, 7)) {
            @Override protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                if (isChristmas()) {
                    Graphics2D g = (Graphics2D) graphics.create();
                    g.setColor(Christmas.GOLD);
                    g.fillRect(0, getHeight() - 2, getWidth(), 2);
                    g.dispose();
                }
            }
        };
        chapter.setBackground(paper());
        chapter.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0,
                christmas ? Christmas.CRIMSON : new Color(216, 201, 169)));
        if (christmas) {
            JComponent holly = new JComponent() {
                @Override protected void paintComponent(Graphics g) {
                    Christmas.paintHolly((Graphics2D) g, 12, getHeight() / 2.0 + 1, 0.85);
                }
            };
            holly.setPreferredSize(new Dimension(24, 24));
            chapter.add(holly);
        }
        JLabel text = new JLabel(I18n.t(title));
        text.setForeground(christmas ? Christmas.CRIMSON_DARK : INK);
        text.setFont(font(Font.BOLD, 22f));
        chapter.add(text);
        JPanel top = new JPanel(new BorderLayout());
        top.add(header, BorderLayout.CENTER);
        top.add(chapter, BorderLayout.SOUTH);
        root.add(top, BorderLayout.NORTH);
        root.add(page, BorderLayout.CENTER);
        root.setBorder(new LineBorder(christmas ? Christmas.CRIMSON_DARK : new Color(111, 78, 48), 3));
        return root;
    }

    static void styleButton(JButton b) {
        b.setOpaque(true);
        b.setContentAreaFilled(false);
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        if (b.getBackground() == null || b.getBackground() instanceof javax.swing.plaf.UIResource) {
            b.setBackground(linen());
        }
        if (b.getForeground() == null || b.getForeground() instanceof javax.swing.plaf.UIResource) {
            b.setForeground(INK);
        }
        b.setFont(font(Font.PLAIN, 13f));
        b.setBorder(new CompoundBorder(new LineBorder(border(), 1, true), new EmptyBorder(5, 11, 5, 11)));
        b.setUI(new BasicButtonUI() {
            @Override public void paint(Graphics raw, JComponent c) {
                AbstractButton btn = (AbstractButton) c;
                ButtonModel model = btn.getModel();
                Graphics2D g = (Graphics2D) raw.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color base = btn.getBackground();
                boolean primary = base.equals(MOSS) || base.equals(Christmas.CRIMSON) || base.equals(Christmas.PINE);
                Color activePrimary = isChristmas() ? Christmas.CRIMSON : MOSS;
                Color bg;
                if (!btn.isEnabled()) {
                    bg = DISABLED_BG;
                } else if (model.isPressed()) {
                    bg = primary ? (isChristmas() ? Christmas.CRIMSON_DARK : MOSS.darker()) : PRESSED;
                } else if (model.isRollover()) {
                    bg = primary ? (isChristmas() ? new Color(196, 62, 72) : new Color(92, 107, 61))
                            : (isChristmas() ? Christmas.SNOW_SELECTED : HOVER);
                } else {
                    bg = primary ? activePrimary : base;
                }
                g.setColor(bg);
                g.fillRoundRect(0, 0, c.getWidth() - 1, c.getHeight() - 1, 6, 6);
                g.dispose();
                super.paint(raw, c);
            }

            @Override protected void paintText(Graphics g, AbstractButton btn, Rectangle textRect, String text) {
                if (!btn.isEnabled()) {
                    g.setColor(DISABLED_FG);
                    FontMetrics fm = g.getFontMetrics();
                    g.drawString(text, textRect.x, textRect.y + fm.getAscent());
                    return;
                }
                super.paintText(g, btn, textRect, text);
            }
        });
        b.setRolloverEnabled(true);
    }

    static void style(Component c) {
        c.setForeground(INK);
        if (c instanceof JPanel || c instanceof JList<?> || c instanceof JTextArea || c instanceof JViewport) {
            c.setBackground(paper());
        }
        if (c instanceof JLabel label) {
            if (label.getFont() == null || label.getFont() instanceof javax.swing.plaf.UIResource) {
                label.setFont(font(Font.PLAIN, 13f));
            }
        }
        if (c instanceof JButton b) {
            styleButton(b);
        }
        if (c instanceof JCheckBox b) {
            b.setOpaque(false);
            b.setFocusPainted(false);
            b.setFont(font(Font.PLAIN, 13f));
        }
        if (c instanceof JTextField tf) {
            tf.setFont(font(Font.PLAIN, 13f));
            tf.setBackground(Color.WHITE);
            tf.setForeground(INK);
            if (tf.getBorder() instanceof javax.swing.plaf.UIResource) {
                tf.setBorder(new CompoundBorder(new LineBorder(border(), 1, true), new EmptyBorder(5, 8, 5, 8)));
            }
        }
        if (c instanceof JScrollPane sp) {
            sp.getViewport().setBackground(paper());
            if (sp.getBorder() instanceof javax.swing.plaf.UIResource) {
                sp.setBorder(new LineBorder(border(), 1, true));
            }
        }
        if (c instanceof Container group) {
            for (Component child : group.getComponents()) {
                style(child);
            }
        }
    }

    static String prompt(Component parent, String title, String message, String initialValue) {
        Window owner = parent instanceof Window w ? w : SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, I18n.t(title), Dialog.ModalityType.APPLICATION_MODAL);
        JPanel body = new JPanel(new BorderLayout(0, 10));
        body.setBorder(new EmptyBorder(14, 16, 14, 16));
        JLabel label = new JLabel(I18n.t(message));
        label.setFont(font(Font.PLAIN, 13f));
        JTextField input = new JTextField(initialValue == null ? "" : initialValue, 26);
        JPanel center = new JPanel(new BorderLayout(0, 8));
        center.add(label, BorderLayout.NORTH);
        center.add(input, BorderLayout.CENTER);
        body.add(center, BorderLayout.CENTER);

        final String[] result = {null};
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton cancel = new JButton(I18n.t("取消"));
        JButton ok = new JButton(I18n.t("确定"));
        cancel.addActionListener(e -> dialog.dispose());
        ok.addActionListener(e -> {
            result[0] = input.getText();
            dialog.dispose();
        });
        input.addActionListener(e -> ok.doClick());
        actions.add(cancel);
        actions.add(ok);
        body.add(actions, BorderLayout.SOUTH);

        JPanel wrapped = frame(title, body);
        ok.setBackground(MOSS);
        ok.setForeground(Color.WHITE);
        dialog.setContentPane(wrapped);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();
        dialog.setMinimumSize(new Dimension(360, dialog.getHeight()));
        dialog.setLocationRelativeTo(owner);
        SwingUtilities.invokeLater(() -> {
            input.requestFocusInWindow();
            input.selectAll();
        });
        dialog.setVisible(true);
        return result[0];
    }

    static boolean confirm(Component parent, String title, String message) {
        Window owner = parent instanceof Window w ? w : SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, I18n.t(title), Dialog.ModalityType.APPLICATION_MODAL);
        JPanel body = new JPanel(new BorderLayout(0, 14));
        body.setBorder(new EmptyBorder(16, 18, 14, 18));
        JLabel label = new JLabel("<html><body style='width:280px'>" + I18n.t(message) + "</body></html>");
        label.setFont(font(Font.PLAIN, 14f));
        body.add(label, BorderLayout.CENTER);

        final boolean[] confirmed = {false};
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton cancel = new JButton(I18n.t("取消"));
        JButton ok = new JButton(I18n.t("确认"));
        cancel.addActionListener(e -> dialog.dispose());
        ok.addActionListener(e -> {
            confirmed[0] = true;
            dialog.dispose();
        });
        actions.add(cancel);
        actions.add(ok);
        body.add(actions, BorderLayout.SOUTH);

        JPanel wrapped = frame(title, body);
        ok.setBackground(MOSS);
        ok.setForeground(Color.WHITE);
        dialog.setContentPane(wrapped);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        return confirmed[0];
    }

    static <T> T pick(Component parent, String title, String message, T[] choices) {
        if (choices == null || choices.length == 0) return null;
        Window owner = parent instanceof Window w ? w : SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, I18n.t(title), Dialog.ModalityType.APPLICATION_MODAL);
        JPanel body = new JPanel(new BorderLayout(0, 10));
        body.setBorder(new EmptyBorder(14, 16, 14, 16));
        JLabel label = new JLabel(I18n.t(message));
        label.setFont(font(Font.PLAIN, 13f));
        body.add(label, BorderLayout.NORTH);

        JList<T> list = new JList<>(choices);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setSelectedIndex(0);
        list.setFont(font(Font.PLAIN, 13f));
        list.setFixedCellHeight(30);
        list.setSelectionBackground(MOSS);
        list.setSelectionForeground(Color.WHITE);
        JScrollPane scroll = new JScrollPane(list);
        scroll.setPreferredSize(new Dimension(360, Math.min(220, Math.max(90, choices.length * 32 + 8))));
        body.add(scroll, BorderLayout.CENTER);

        @SuppressWarnings("unchecked")
        final T[] result = (T[]) new Object[1];
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton cancel = new JButton(I18n.t("取消"));
        JButton ok = new JButton(I18n.t("选择"));
        cancel.addActionListener(e -> dialog.dispose());
        ok.addActionListener(e -> {
            result[0] = list.getSelectedValue();
            dialog.dispose();
        });
        list.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && list.getSelectedValue() != null) ok.doClick();
            }
        });
        actions.add(cancel);
        actions.add(ok);
        body.add(actions, BorderLayout.SOUTH);

        JPanel wrapped = frame(title, body);
        ok.setBackground(MOSS);
        ok.setForeground(Color.WHITE);
        dialog.setContentPane(wrapped);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        return result[0];
    }

    /** Modal password entry in the cabin style. Returns null when cancelled; callers must clear the array. */
    static char[] password(Component parent, String title, String message) {
        Window owner = parent instanceof Window w ? w : parent == null ? null : SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, I18n.t(title), Dialog.ModalityType.APPLICATION_MODAL);
        JPanel body = new JPanel(new BorderLayout(0, 10));
        body.setBorder(new EmptyBorder(14, 16, 14, 16));
        JLabel label = new JLabel(I18n.t(message));
        JPasswordField input = new JPasswordField(26);
        input.setFont(font(Font.PLAIN, 13f));
        input.setBorder(new CompoundBorder(new LineBorder(BORDER, 1, true), new EmptyBorder(5, 8, 5, 8)));
        label.setLabelFor(input);
        JPanel center = new JPanel(new BorderLayout(0, 8));
        center.add(label, BorderLayout.NORTH);
        center.add(input, BorderLayout.CENTER);
        body.add(center, BorderLayout.CENTER);

        final char[][] result = {null};
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton cancel = new JButton(I18n.t("取消"));
        JButton ok = new JButton(I18n.t("确定"));
        cancel.addActionListener(e -> dialog.dispose());
        ok.addActionListener(e -> {
            result[0] = input.getPassword();
            dialog.dispose();
        });
        input.addActionListener(e -> ok.doClick());
        actions.add(cancel);
        actions.add(ok);
        body.add(actions, BorderLayout.SOUTH);

        JPanel wrapped = frame(title, body);
        ok.setBackground(MOSS);
        ok.setForeground(Color.WHITE);
        dialog.setContentPane(wrapped);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();
        dialog.setMinimumSize(new Dimension(360, dialog.getHeight()));
        dialog.setLocationRelativeTo(owner);
        SwingUtilities.invokeLater(input::requestFocusInWindow);
        dialog.setVisible(true);
        input.setText("");
        return result[0];
    }

    /** Modal one-button message in the cabin style. */
    static void notice(Component parent, String title, String message) {
        Window owner = parent instanceof Window w ? w : parent == null ? null : SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, I18n.t(title), Dialog.ModalityType.APPLICATION_MODAL);
        JPanel body = new JPanel(new BorderLayout(0, 14));
        body.setBorder(new EmptyBorder(16, 18, 14, 18));
        JLabel label = new JLabel("<html><body style='width:280px'>" + I18n.t(message) + "</body></html>");
        label.setFont(font(Font.PLAIN, 14f));
        body.add(label, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        JButton ok = new JButton(I18n.t("知道了"));
        ok.addActionListener(e -> dialog.dispose());
        actions.add(ok);
        body.add(actions, BorderLayout.SOUTH);
        JPanel wrapped = frame(title, body);
        ok.setBackground(MOSS);
        ok.setForeground(Color.WHITE);
        dialog.setContentPane(wrapped);
        dialog.getRootPane().setDefaultButton(ok);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }

    static void showInfo(Component parent, String title, JComponent content, int width, int height) {
        Window owner = parent instanceof Window w ? w : SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, I18n.t(title), Dialog.ModalityType.MODELESS);
        JPanel body = new JPanel(new BorderLayout(0, 10));
        body.setBorder(new EmptyBorder(12, 16, 14, 16));
        body.add(content, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        JButton close = new JButton(I18n.t("知道了"));
        close.addActionListener(e -> dialog.dispose());
        actions.add(close);
        body.add(actions, BorderLayout.SOUTH);

        JPanel wrapped = frame(title, body);
        close.setBackground(MOSS);
        close.setForeground(Color.WHITE);
        dialog.setContentPane(wrapped);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.setSize(width, height);
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }
}
