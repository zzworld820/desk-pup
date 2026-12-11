import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.time.LocalDate;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.border.*;

/** Cabin-styled multi-pet roster, live preview, adoption (up to 3), and shift-change switcher. */
final class PetRosterDialog extends JDialog {
    private static final int ROOF_HEIGHT = 76;
    private static final int ROOF_OVERLAP = 7;
    private final Pup pet;
    private final JPanel slotsPanel = new JPanel(new GridLayout(1, PetRoster.MAX_PETS, 12, 0));
    private final JLabel accountCount = new JLabel();
    private final JLabel accountInfo = new JLabel();
    private final JLabel statusLabel = new JLabel(I18n.t("同一时间由 1 只宠物在桌面值班，点击「换它来值班」可触发换班动画。"));
    private final List<JPanel> portraits = new ArrayList<>();
    private final javax.swing.Timer animTimer;
    private JWindow roofWindow;
    private javax.swing.Timer roofTimer;

    PetRosterDialog(Pup pet) {
        super(pet.frame, I18n.t("我的宠物小窝 · 换班值守"), false);
        this.pet = pet;

        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setBackground(Cabin.paper());
        root.setBorder(new EmptyBorder(14, 16, 14, 16));

        root.add(buildAccountBar(), BorderLayout.NORTH);

        slotsPanel.setOpaque(false);
        root.add(slotsPanel, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout(10, 0));
        footer.setOpaque(false);
        statusLabel.setForeground(Cabin.MUTED);
        statusLabel.setFont(Cabin.font(Font.PLAIN, 12f));
        JPanel footerBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footerBtns.setOpaque(false);
        JButton importPetdexBtn = new JButton(I18n.t("导入 Petdex 宠物…"));
        Cabin.styleButton(importPetdexBtn);
        importPetdexBtn.addActionListener(e -> openPetdexImporter());
        JButton closeBtn = new JButton(I18n.t("关闭"));
        Cabin.styleButton(closeBtn);
        closeBtn.addActionListener(e -> dispose());
        footerBtns.add(importPetdexBtn);
        footerBtns.add(closeBtn);
        footer.add(statusLabel, BorderLayout.CENTER);
        footer.add(footerBtns, BorderLayout.EAST);
        root.add(footer, BorderLayout.SOUTH);

        setContentPane(Cabin.frame(I18n.t("宠物小窝 · 换班值守"), root));
        accountCount.setBackground(Cabin.accent());
        accountCount.setForeground(Color.WHITE);
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);

        animTimer = new javax.swing.Timer(90, e -> {
            for (JPanel p : portraits) p.repaint();
        });
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent e) {
                animTimer.stop();
                disposeRoofWindow();
            }
            @Override public void windowIconified(WindowEvent e) { hideRoofWindow(); }
            @Override public void windowDeiconified(WindowEvent e) { syncRoofWindow(); }
        });
        addComponentListener(new ComponentAdapter() {
            @Override public void componentMoved(ComponentEvent e) { syncRoofWindow(); }
            @Override public void componentResized(ComponentEvent e) { syncRoofWindow(); }
            @Override public void componentShown(ComponentEvent e) { syncRoofWindow(); }
            @Override public void componentHidden(ComponentEvent e) { hideRoofWindow(); }
        });

        refreshView();
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(820, 625);
        setMinimumSize(new Dimension(760, 585));
        setLocationRelativeTo(pet.frame);
        if (Cabin.isChristmas() && !System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("linux")) {
            ensureRoomForRoof();
            initRoofWindow();
        }
        animTimer.start();
    }

    private void ensureRoomForRoof() {
        try {
            GraphicsConfiguration gc = getGraphicsConfiguration();
            if (gc == null) return;
            Rectangle bounds = gc.getBounds();
            Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(gc);
            int minY = bounds.y + insets.top + ROOF_HEIGHT + 6;
            if (getY() < minY) {
                int maxY = bounds.y + bounds.height - insets.bottom - getHeight();
                setLocation(getX(), Math.min(minY, Math.max(bounds.y + insets.top, maxY)));
            }
        } catch (RuntimeException | Error ignored) {}
    }

    private void initRoofWindow() {
        try {
            GraphicsConfiguration gc = getGraphicsConfiguration();
            if (gc == null || !gc.getDevice().isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT)) {
                return;
            }
            JWindow win = new JWindow(this, gc);
            win.setFocusableWindowState(false);
            win.setAutoRequestFocus(false);
            win.setBackground(new Color(0, 0, 0, 0));
            win.getRootPane().setOpaque(false);
            win.getRootPane().setDoubleBuffered(false);
            win.getRootPane().putClientProperty("Window.shadow", Boolean.FALSE);
            JPanel canvas = new JPanel() {
                private BufferedImage buffer;

                @Override protected void paintComponent(Graphics raw) {
                    int w = getWidth(), h = getHeight();
                    if (w <= 0 || h <= 0) return;
                    AffineTransform tx = ((Graphics2D) raw).getTransform();
                    double sx = Math.max(1.0, tx.getScaleX()), sy = Math.max(1.0, tx.getScaleY());
                    int bw = Math.max(1, (int) Math.ceil(w * sx)), bh = Math.max(1, (int) Math.ceil(h * sy));
                    if (buffer == null || buffer.getWidth() != bw || buffer.getHeight() != bh) {
                        buffer = new BufferedImage(bw, bh, BufferedImage.TYPE_INT_ARGB_PRE);
                    }
                    Graphics2D off = buffer.createGraphics();
                    off.setComposite(AlphaComposite.Clear);
                    off.fillRect(0, 0, bw, bh);
                    off.setComposite(AlphaComposite.SrcOver);
                    off.scale(sx, sy);
                    Christmas.paintWindowSantaRoof(off, w, h, System.nanoTime() / 1e9);
                    off.dispose();

                    Graphics2D out = (Graphics2D) raw.create();
                    out.setComposite(AlphaComposite.Src);
                    out.drawImage(buffer, 0, 0, w, h, null);
                    out.dispose();
                }
            };
            canvas.setOpaque(false);
            canvas.setDoubleBuffered(false);
            win.setContentPane(canvas);
            roofWindow = win;
            roofTimer = new javax.swing.Timer(45, e -> {
                if (roofWindow != null && roofWindow.isVisible()) roofWindow.repaint();
            });
        } catch (RuntimeException | Error ignored) {
            roofWindow = null;
        }
    }

    private void syncRoofWindow() {
        if (roofWindow == null || !isShowing() || !Cabin.isChristmas()) return;
        int w = getWidth();
        if (w <= 0) return;
        int rx = getX();
        int ry = getY() - (ROOF_HEIGHT - ROOF_OVERLAP);
        try {
            GraphicsConfiguration gc = getGraphicsConfiguration();
            if (gc != null) {
                Rectangle bounds = gc.getBounds();
                Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(gc);
                if (ry + 18 < bounds.y + insets.top) {
                    hideRoofWindow();
                    return;
                }
            }
        } catch (RuntimeException | Error ignored) {}
        if (roofWindow.getWidth() != w || roofWindow.getHeight() != ROOF_HEIGHT) {
            roofWindow.setSize(w, ROOF_HEIGHT);
        }
        roofWindow.setLocation(rx, ry);
        if (!roofWindow.isVisible()) roofWindow.setVisible(true);
        if (roofTimer != null && !roofTimer.isRunning()) roofTimer.start();
    }

    private void hideRoofWindow() {
        if (roofTimer != null) roofTimer.stop();
        if (roofWindow != null && roofWindow.isVisible()) roofWindow.setVisible(false);
    }

    @Override public void dispose() {
        animTimer.stop();
        disposeRoofWindow();
        super.dispose();
    }

    private void openPetdexImporter() {
        PetdexBrowserDialog browser = new PetdexBrowserDialog(this, pet, this::refreshView);
        browser.setVisible(true);
    }

    private void disposeRoofWindow() {
        if (roofTimer != null) {
            roofTimer.stop();
            roofTimer = null;
        }
        if (roofWindow != null) {
            roofWindow.dispose();
            roofWindow = null;
        }
    }

    private JPanel buildAccountBar() {
        JPanel card = new JPanel(new BorderLayout(12, 0)) {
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

        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));

        JPanel topRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        topRow.setOpaque(false);
        topRow.setAlignmentX(LEFT_ALIGNMENT);
        JLabel heading = new JLabel(I18n.t("我的账号"));
        heading.setFont(Cabin.font(Font.BOLD, 14f));
        heading.setForeground(Cabin.isChristmas() ? Christmas.CRIMSON_DARK : Cabin.INK);
        accountCount.setFont(Cabin.font(Font.BOLD, 11.5f));
        accountCount.setForeground(Color.WHITE);
        accountCount.setOpaque(true);
        accountCount.setBackground(Cabin.accent());
        accountCount.setBorder(new EmptyBorder(2, 8, 2, 8));
        topRow.add(heading);
        topRow.add(accountCount);

        accountInfo.setFont(Cabin.font(Font.PLAIN, 12.5f));
        accountInfo.setForeground(Cabin.INK);
        accountInfo.setAlignmentX(LEFT_ALIGNMENT);
        accountInfo.setBorder(new EmptyBorder(4, 0, 2, 0));

        JLabel hint = new JLabel(I18n.t("账号 ID 与个性签名独立于宠物，换班或领养新伙伴不会影响好友关系和信件。"));
        hint.setFont(Cabin.font(Font.PLAIN, 11.5f));
        hint.setForeground(Cabin.MUTED);
        hint.setAlignmentX(LEFT_ALIGNMENT);

        left.add(topRow);
        left.add(accountInfo);
        left.add(hint);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        actions.setOpaque(false);
        JButton sigBtn = new JButton(I18n.t("编辑签名"));
        Cabin.styleButton(sigBtn);
        sigBtn.addActionListener(e -> {
            String current = pet.data.getProperty("signature", "");
            String next = Cabin.prompt(this, I18n.t("编辑账号签名"), I18n.t("账号个性签名（最多 80 字，附近宠物可见）"), current);
            if (next != null && next.strip().length() <= 80) {
                pet.data.setProperty("signature", next.strip());
                pet.save();
                if (pet.services != null && pet.services.network != null) pet.services.network.announce();
                statusLabel.setText(I18n.t("账号签名已更新，已通知附近伙伴。"));
                refreshAccountBar();
            }
        });
        JButton copyBtn = new JButton(I18n.t("复制账号 ID"));
        Cabin.styleButton(copyBtn);
        copyBtn.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new java.awt.datatransfer.StringSelection(pet.uid), null);
            statusLabel.setText(I18n.t("已复制账号 ID：") + pet.uid);
        });
        actions.add(sigBtn);
        actions.add(copyBtn);

        card.add(left, BorderLayout.CENTER);
        card.add(actions, BorderLayout.EAST);
        return card;
    }

    private void refreshAccountBar() {
        List<PetRoster.PetRecord> all = pet.ownedPets();
        accountCount.setText(I18n.t("已领养 ") + all.size() + " / " + PetRoster.MAX_PETS + I18n.t(" 只"));
        String shortUid = pet.uid != null && pet.uid.length() > 13 ? pet.uid.substring(0, 13) + "…" : String.valueOf(pet.uid);
        String sig = pet.data.getProperty("signature", "").strip();
        if (sig.isEmpty()) sig = I18n.t("暂未设置签名");
        else if (sig.length() > 26) sig = sig.substring(0, 26) + "…";
        accountInfo.setText(I18n.t("账号 ID：") + shortUid + I18n.t("    ·    签名：") + sig);
        accountInfo.setToolTipText(I18n.t("完整账号 ID：") + pet.uid);
    }

    void refreshView() {
        pet.syncActiveRecord();
        refreshAccountBar();
        slotsPanel.removeAll();
        portraits.clear();

        List<PetRoster.PetRecord> owned = pet.ownedPets();
        String activeId = pet.activePetId;
        LocalDate today = LocalDate.now();

        for (PetRoster.PetRecord rec : owned) {
            boolean active = rec.petId.equals(activeId);
            slotsPanel.add(buildPetCard(rec, active, today));
        }
        for (int i = owned.size(); i < PetRoster.MAX_PETS; i++) {
            slotsPanel.add(buildEmptySlotCard(owned.size()));
        }
        slotsPanel.revalidate();
        slotsPanel.repaint();
    }

    private JPanel buildPetCard(PetRoster.PetRecord rec, boolean active, LocalDate today) {
        Properties pack = pet.findPack(rec.packId);
        Dog previewDog = new Dog(pack);
        Color accent = Cabin.accent();

        JPanel card = new JPanel(new BorderLayout(0, 8)) {
            @Override protected void paintComponent(Graphics raw) {
                Graphics2D g = (Graphics2D) raw.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(active ? Cabin.selected() : Cabin.card());
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 16, 16);
                g.setColor(active ? accent : Cabin.rule());
                g.setStroke(new BasicStroke(active ? 2.2f : 1.1f));
                g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 16, 16);
                g.dispose();
            }
        };
        card.setOpaque(false);
        card.setBorder(new EmptyBorder(10, 11, 11, 11));

        // Top badge row: status pill + independent pet ID
        JPanel topRow = new JPanel(new BorderLayout(6, 0));
        topRow.setOpaque(false);
        JLabel badge = new JLabel(active ? I18n.t("当前值班中") : I18n.t("小窝休息中"));
        badge.setFont(Cabin.font(Font.BOLD, 11.5f));
        badge.setOpaque(true);
        badge.setBorder(new EmptyBorder(2, 8, 2, 8));
        if (active) {
            badge.setBackground(accent);
            badge.setForeground(Color.WHITE);
        } else {
            badge.setBackground(Cabin.linen());
            badge.setForeground(Cabin.MUTED);
        }
        JLabel idTag = new JLabel("ID:" + rec.shortId(), SwingConstants.RIGHT);
        idTag.setFont(Cabin.font(Font.PLAIN, 10.5f));
        idTag.setForeground(Cabin.MUTED);
        idTag.setToolTipText(I18n.t("宠物独立 ID：") + rec.petId);
        topRow.add(badge, BorderLayout.WEST);
        topRow.add(idTag, BorderLayout.EAST);
        card.add(topRow, BorderLayout.NORTH);

        // Center: animated preview (stretches cleanly) + name + independent stats below
        JPanel center = new JPanel(new BorderLayout(0, 6));
        center.setOpaque(false);

        JPanel portrait = new JPanel() {
            private BufferedImage frameBuf;

            @Override protected void paintComponent(Graphics raw) {
                int w = getWidth(), h = getHeight();
                if (w <= 0 || h <= 0) return;
                AffineTransform tx = ((Graphics2D) raw).getTransform();
                double sx = Math.max(1.0, tx.getScaleX()), sy = Math.max(1.0, tx.getScaleY());
                int bw = Math.max(1, (int) Math.ceil(w * sx)), bh = Math.max(1, (int) Math.ceil(h * sy));
                if (frameBuf == null || frameBuf.getWidth() != bw || frameBuf.getHeight() != bh) {
                    frameBuf = new BufferedImage(bw, bh, BufferedImage.TYPE_INT_ARGB);
                }
                Graphics2D g = frameBuf.createGraphics();
                g.setComposite(AlphaComposite.Src);
                g.setColor(Cabin.card());
                g.fillRect(0, 0, bw, bh);
                g.setComposite(AlphaComposite.SrcOver);
                g.scale(sx, sy);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                double seconds = System.nanoTime() / 1e9;
                if (Cabin.isChristmas()) {
                    Christmas.paintAdoptionScene(g, w, h, seconds);
                } else {
                    g.setColor(new Color(244, 232, 203));
                    g.fillRoundRect(0, 0, w, h, 18, 18);
                    g.clip(new RoundRectangle2D.Double(0, 0, w, h, 18, 18));
                    g.setColor(new Color(252, 222, 158));
                    g.fillOval(w - 56, 10, 32, 32);
                    g.setColor(new Color(214, 210, 168));
                    g.fillOval(-30, h - 32, w + 50, 66);
                    g.setColor(new Color(186, 190, 140));
                    g.fillOval(w / 2 - 10, h - 22, w, 48);
                }
                double scale = Math.min(0.76, Math.max(0.46, (h - 14) / (double) Dog.DISPLAY_HEIGHT));
                double dw = Dog.DISPLAY_WIDTH * scale;
                double dh = Dog.DISPLAY_HEIGHT * scale;
                g.translate((w - dw) / 2.0, h - dh - 4);
                g.scale(scale, scale);
                previewDog.draw(g, active ? Action.GUARD : Action.NAP, seconds, 0, null, null, Cabin.theme());
                g.dispose();

                raw.drawImage(frameBuf, 0, 0, w, h, null);
            }
        };
        portrait.setOpaque(true);
        portrait.setBackground(Cabin.card());
        portrait.setDoubleBuffered(true);
        portrait.setPreferredSize(new Dimension(210, 134));
        portrait.setMinimumSize(new Dimension(180, 120));
        portraits.add(portrait);

        JPanel meta = new JPanel();
        meta.setOpaque(false);
        meta.setLayout(new BoxLayout(meta, BoxLayout.Y_AXIS));

        JLabel nameLabel = new JLabel(rec.name + " · " + pack.getProperty("role", pack.getProperty("name", I18n.t("伙伴"))));
        nameLabel.setFont(Cabin.font(Font.BOLD, 14.5f));
        nameLabel.setForeground(active && Cabin.isChristmas() ? Christmas.CRIMSON_DARK : Cabin.INK);
        nameLabel.setBorder(new EmptyBorder(4, 2, 2, 2));
        nameLabel.setAlignmentX(LEFT_ALIGNMENT);

        long days = rec.companionshipDays(today);
        JLabel daysLabel = new JLabel(I18n.t("陪伴第 ") + days + I18n.t(" 天（始于 ") + rec.companionshipStart + "）");
        daysLabel.setFont(Cabin.font(Font.PLAIN, 12f));
        daysLabel.setForeground(Cabin.INK);
        daysLabel.setBorder(new EmptyBorder(2, 2, 1, 2));
        daysLabel.setAlignmentX(LEFT_ALIGNMENT);

        JLabel durationLabel = new JLabel(I18n.t("累计陪伴：") + PetRoster.PetRecord.formatDuration(rec.minutes));
        durationLabel.setFont(Cabin.font(Font.BOLD, 12f));
        durationLabel.setForeground(Cabin.secondaryAccent());
        durationLabel.setBorder(new EmptyBorder(1, 2, 4, 2));
        durationLabel.setAlignmentX(LEFT_ALIGNMENT);

        JLabel statsLabel = new JLabel(I18n.t("饱食 ") + rec.food + I18n.t("  ·  心情 ") + rec.mood + I18n.t("  ·  精力 ") + rec.energy);
        statsLabel.setFont(Cabin.font(Font.PLAIN, 11.5f));
        statsLabel.setForeground(Cabin.MUTED);
        statsLabel.setBorder(new EmptyBorder(1, 2, 2, 2));
        statsLabel.setAlignmentX(LEFT_ALIGNMENT);

        meta.add(nameLabel);
        meta.add(daysLabel);
        meta.add(durationLabel);
        meta.add(statsLabel);

        center.add(portrait, BorderLayout.CENTER);
        center.add(meta, BorderLayout.SOUTH);
        card.add(center, BorderLayout.CENTER);

        // Bottom actions
        JPanel buttons = new JPanel(new BorderLayout(6, 0));
        buttons.setOpaque(false);
        JButton switchBtn = new JButton(active ? I18n.t("正在陪你") : I18n.t("换它来值班"));
        if (!active) {
            switchBtn.setBackground(accent);
            switchBtn.setForeground(Color.WHITE);
        }
        Cabin.styleButton(switchBtn);
        switchBtn.setEnabled(!active);
        switchBtn.addActionListener(e -> {
            if (!pet.canSwitchPet()) return;
            try {
                pet.switchToPet(rec.petId, true);
                statusLabel.setText(I18n.t("已触发换班动画，现在由「") + rec.name + I18n.t("」值班陪你！"));
                refreshView();
            } catch (IOException err) {
                Cabin.notice(this, I18n.t("换班失败"), I18n.t("无法保存宠物切换状态，请检查存档目录权限。"));
            }
        });

        JButton renameBtn = new JButton(I18n.t("改名"));
        Cabin.styleButton(renameBtn);
        renameBtn.addActionListener(e -> {
            String next = Cabin.prompt(this, I18n.t("给宠物改名"), I18n.t("输入新名字（1～24 个字符）"), rec.name);
            if (next == null) return;
            String clean = next.strip();
            if (clean.isEmpty() || clean.length() > 24) {
                Cabin.notice(this, I18n.t("名字无效"), I18n.t("宠物名字需要 1 到 24 个字符。"));
                return;
            }
            if (pet.renamePet(rec.petId, clean)) {
                statusLabel.setText(I18n.t("已将宠物改名为「") + clean + "」。");
                refreshView();
            }
        });

        JButton deleteBtn = new JButton(I18n.t("弃养"));
        Cabin.styleButton(deleteBtn);
        deleteBtn.setForeground(Christmas.CRIMSON);
        deleteBtn.addActionListener(e -> {
            List<PetRoster.PetRecord> ownedNow = pet.ownedPets();
            if (ownedNow.size() <= 1) {
                Cabin.notice(this, I18n.t("无法弃养最后一只宠物"),
                        I18n.t("小窝里至少要保留 1 只小伙伴陪你哦～可以先领养一只新的再弃养这只。"));
                return;
            }
            boolean confirmed = Cabin.confirm(this, I18n.t("确认弃养宠物"),
                    I18n.t("确定要弃养「") + rec.name + I18n.t("」吗？\n它的独立陪伴记录将被移除，不会影响其他宠物和你的好友信件。"));
            if (!confirmed) return;
            try {
                if (active) {
                    PetRoster.PetRecord fallback = ownedNow.stream()
                            .filter(r -> !r.petId.equals(rec.petId)).findFirst().orElse(null);
                    if (fallback != null) {
                        pet.switchToPet(fallback.petId, false);
                    }
                }
                synchronized (pet.data) {
                    PetRoster.remove(pet.data, rec.petId);
                }
                pet.save();
                statusLabel.setText(I18n.t("已弃养「") + rec.name + I18n.t("」，现在有空位可以领养新伙伴了。"));
                refreshView();
            } catch (IOException err) {
                Cabin.notice(this, I18n.t("弃养失败"), err.getMessage());
            }
        });

        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        rightBtns.setOpaque(false);
        rightBtns.add(renameBtn);
        rightBtns.add(deleteBtn);

        buttons.add(switchBtn, BorderLayout.CENTER);
        buttons.add(rightBtns, BorderLayout.EAST);
        card.add(buttons, BorderLayout.SOUTH);
        return card;
    }

    private JPanel buildEmptySlotCard(int currentCount) {
        JPanel card = new JPanel(new BorderLayout(0, 10)) {
            @Override protected void paintComponent(Graphics raw) {
                Graphics2D g = (Graphics2D) raw.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new Color(Cabin.card().getRed(), Cabin.card().getGreen(), Cabin.card().getBlue(), 155));
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 16, 16);
                g.setColor(Cabin.border());
                g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 0,
                        new float[]{6f, 5f}, 0));
                g.drawRoundRect(2, 2, getWidth() - 5, getHeight() - 5, 16, 16);
                g.dispose();
            }
        };
        card.setOpaque(false);
        card.setBorder(new EmptyBorder(18, 14, 14, 14));

        JPanel middle = new JPanel();
        middle.setOpaque(false);
        middle.setLayout(new BoxLayout(middle, BoxLayout.Y_AXIS));

        JComponent paw = new JComponent() {
            @Override protected void paintComponent(Graphics raw) {
                Graphics2D g = (Graphics2D) raw.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int cx = getWidth() / 2, cy = getHeight() / 2 + 4;
                g.setColor(new Color(Cabin.border().getRed(), Cabin.border().getGreen(), Cabin.border().getBlue(), 150));
                g.fill(new Ellipse2D.Double(cx - 16, cy - 8, 32, 24));
                g.fill(new Ellipse2D.Double(cx - 22, cy - 22, 11, 13));
                g.fill(new Ellipse2D.Double(cx - 8, cy - 28, 11, 14));
                g.fill(new Ellipse2D.Double(cx + 6, cy - 26, 11, 14));
                g.fill(new Ellipse2D.Double(cx + 15, cy - 16, 10, 12));
                g.dispose();
            }
        };
        paw.setPreferredSize(new Dimension(80, 74));
        paw.setMaximumSize(new Dimension(Integer.MAX_VALUE, 74));
        paw.setAlignmentX(CENTER_ALIGNMENT);

        JLabel title = new JLabel(I18n.t("空位小窝"));
        title.setFont(Cabin.font(Font.BOLD, 15f));
        title.setForeground(Cabin.INK);
        title.setAlignmentX(CENTER_ALIGNMENT);

        JLabel desc = new JLabel(I18n.t("<html><center>最多可养 ") + PetRoster.MAX_PETS
                + I18n.t(" 只伙伴<br>还剩 ") + (PetRoster.MAX_PETS - currentCount) + I18n.t(" 个空位<br>每只独立记录名字与陪伴时长</center></html>"));
        desc.setFont(Cabin.font(Font.PLAIN, 12f));
        desc.setForeground(Cabin.MUTED);
        desc.setAlignmentX(CENTER_ALIGNMENT);
        desc.setBorder(new EmptyBorder(8, 4, 8, 4));

        middle.add(Box.createVerticalGlue());
        middle.add(paw);
        middle.add(Box.createVerticalStrut(6));
        middle.add(title);
        middle.add(desc);
        middle.add(Box.createVerticalGlue());
        card.add(middle, BorderLayout.CENTER);

        JButton addBtn = new JButton(I18n.t("+ 领养新伙伴"));
        addBtn.setBackground(Cabin.accent());
        addBtn.setForeground(Color.WHITE);
        Cabin.styleButton(addBtn);
        addBtn.addActionListener(e -> openAdoptAdditional());
        card.add(addBtn, BorderLayout.SOUTH);
        return card;
    }

    private void openAdoptAdditional() {
        if (!pet.canSwitchPet()) return;
        if (pet.ownedPets().size() >= PetRoster.MAX_PETS) {
            Cabin.notice(this, I18n.t("小窝已满"), I18n.t("目前最多可以养 ") + PetRoster.MAX_PETS + I18n.t(" 只宠物，已经全部领养满啦。"));
            return;
        }
        // Prefer pre-selecting the first breed the user hasn't adopted yet
        Set<String> ownedPackIds = new HashSet<>();
        for (PetRoster.PetRecord r : pet.ownedPets()) ownedPackIds.add(r.packId);
        int defaultIdx = 0;
        for (int i = 0; i < pet.packs.size(); i++) {
            if (!ownedPackIds.contains(pet.packs.get(i).getProperty("id"))) {
                defaultIdx = i;
                break;
            }
        }

        JDialog dialog = new JDialog(this, I18n.t("领养新伙伴"), Dialog.ModalityType.APPLICATION_MODAL);
        Adoption view = new Adoption(pet.packs, I18n.t("领养新伙伴"), defaultIdx, (choice, nickname) -> {
            if (!pet.canSwitchPet()) return;
            try {
                PetRoster.PetRecord newcomer = pet.adoptAdditionalPet(choice, nickname, true);
                dialog.dispose();
                statusLabel.setText(I18n.t("欢迎新伙伴「") + newcomer.name + I18n.t("」加入！已换班上岗陪你。"));
                refreshView();
            } catch (IOException err) {
                Cabin.notice(dialog, I18n.t("领养失败"), I18n.t("无法保存新宠物，请检查存档目录权限。"));
            } catch (IllegalStateException full) {
                Cabin.notice(dialog, I18n.t("小窝已满"), full.getMessage());
            }
        });
        JButton cancel = new JButton(I18n.t("暂不领养"));
        Cabin.styleButton(cancel);
        cancel.addActionListener(e -> dialog.dispose());
        JPanel panel = new JPanel(new BorderLayout());
        panel.add(view, BorderLayout.CENTER);
        panel.add(cancel, BorderLayout.SOUTH);
        dialog.setContentPane(panel);
        dialog.getRootPane().setDefaultButton(view.adopt);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.pack();
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }
}
