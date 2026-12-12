import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/**
 * Dedicated Friend Status & Interaction Hub:
 * 1. Embeds a live "My Friends" status + quick knock-greet block directly inside the main right-click status card.
 * 2. Provides a standalone Friend Hub window with pixel avatars, live LAN/Cloud presence, and an extensible multi-button
 *    action bar reserved for upcoming friend interactions (snacks, fetch, co-op hike, wood fish, etc.).
 */
final class FriendHub {
    private static JDialog activeDialog;

    record FriendItem(
            UUID id,
            String name,
            String art,
            String coat,
            String cream,
            String signature,
            boolean online,
            boolean lanOnline,
            boolean cloudOnline,
            long lastSeen
    ) {
        String channelLabel() {
            if (lanOnline && cloudOnline) return I18n.t("局域网 · 云端在线");
            if (lanOnline) return I18n.t("局域网在线");
            if (cloudOnline) return I18n.t("云端在线");
            return I18n.t("离线");
        }
    }

    /**
     * Extensible friend interaction button specification.
     * Future friend interactions (feed snack, toss ball, co-op hike, etc.) only need a new entry in ACTIONS.
     */
    record ActionSlot(
            String id,
            Function<FriendItem, String> labelFn,
            Function<FriendItem, String> tooltipFn,
            boolean primary,
            Predicate<FriendItem> enabledWhen,
            BiConsumer<Pup, FriendItem> action
    ) {}

    static final List<ActionSlot> ACTIONS = List.of(
            new ActionSlot(
                    "knock",
                    f -> {
                        int cd = FriendVisit.cooldownSeconds(f.id());
                        return cd > 0 ? I18n.tf("敲门 (%ds)", cd) : I18n.t("敲门打招呼");
                    },
                    f -> !f.online()
                            ? I18n.t("好友当前离线，上线后即可派宠物上门敲门打招呼")
                            : I18n.t("派你的宠物跑去好友桌面上敲门打招呼"),
                    true,
                    f -> f.online() && FriendVisit.cooldownSeconds(f.id()) == 0,
                    (pet, f) -> FriendVisit.sendKnock(pet, f.id(), f.name(), f.online())
            ),
            new ActionSlot(
                    "letter",
                    f -> I18n.t("写信"),
                    f -> I18n.t("给这位好友写一封端到端加密信件（离线也可送达）"),
                    false,
                    f -> true,
                    (pet, f) -> {
                        pet.writeLetter();
                        if (pet.letterDesk != null) pet.letterDesk.address(f.id());
                    }
            )
    );

    static int incomingRequestCount(Pup pet) {
        if (pet == null || pet.services == null || pet.services.network == null || pet.services.network.social == null) {
            return 0;
        }
        int count = 0;
        for (LanDirectory.Contact c : pet.services.network.social.book.values()) {
            if (c != null && "incoming".equals(c.relation())) count++;
        }
        return count;
    }

    static List<FriendItem> listFriends(Pup pet) {
        if (pet == null || pet.services == null || pet.services.network == null || pet.services.network.social == null) {
            return List.of();
        }
        PetNetwork net = pet.services.network;
        LanDirectory social = net.social;
        CloudService cloud = pet.services.cloud;
        long now = System.currentTimeMillis();

        List<FriendItem> items = new ArrayList<>();
        for (LanDirectory.Contact c : social.book.values()) {
            if (c == null || c.id() == null || !social.friend(c.id()) || social.blocked(c.id())) continue;
            UUID id = c.id();

            PetNetwork.Profile nearbyCard = net.nearby.get(id);
            LanDirectory.Contact visitor = social.visitors.get(id);
            PetNetwork.Profile visitorCard = visitor == null ? null : visitor.card();
            boolean lanOnline = (nearbyCard != null && now - nearbyCard.seen() <= PetNetwork.EXPIRY)
                    || (visitorCard != null && now - visitorCard.seen() <= PetNetwork.EXPIRY);

            CloudClient.AccountCard cloudCard = (cloud != null && cloud.enabled()) ? cloud.card(id) : null;
            boolean cloudOnline = cloudCard != null && (cloudCard.online() || (now - cloudCard.lastSeen()) <= 55_000L);

            PetNetwork.Profile base = nearbyCard != null ? nearbyCard : (visitorCard != null ? visitorCard : c.card());
            String name = cloudCard != null && cloudCard.petName() != null && !cloudCard.petName().isBlank()
                    ? cloudCard.petName()
                    : (base != null && base.name() != null && !base.name().isBlank() ? base.name() : id.toString().substring(0, 8));
            String art = cloudCard != null && cloudCard.art() != null && !cloudCard.art().isBlank()
                    ? cloudCard.art()
                    : (base != null && base.art() != null ? base.art() : "terrier");
            String coat = cloudCard != null && cloudCard.coat() != null && !cloudCard.coat().isBlank()
                    ? cloudCard.coat()
                    : (base != null && base.coat() != null ? base.coat() : "#E6A154");
            String cream = cloudCard != null && cloudCard.cream() != null && !cloudCard.cream().isBlank()
                    ? cloudCard.cream()
                    : (base != null && base.cream() != null ? base.cream() : "#FFF1D5");
            String sig = net.signatures.getOrDefault(id, pet.data.getProperty("signature." + id, ""));
            if ((sig == null || sig.isBlank()) && cloudCard != null && cloudCard.signature() != null) {
                sig = cloudCard.signature();
            }

            long lastSeen = 0L;
            if (base != null) lastSeen = Math.max(lastSeen, base.seen());
            if (cloudCard != null) lastSeen = Math.max(lastSeen, cloudCard.lastSeen());

            items.add(new FriendItem(id, name, art, coat, cream, sig == null ? "" : sig,
                    lanOnline || cloudOnline, lanOnline, cloudOnline, lastSeen));
        }

        items.sort((a, b) -> {
            if (a.online() != b.online()) return a.online() ? -1 : 1;
            int bySeen = Long.compare(b.lastSeen(), a.lastSeen());
            if (bySeen != 0) return bySeen;
            return a.name().compareToIgnoreCase(b.name());
        });
        return items;
    }

    /** Builds the compact "My Friends" status & quick-knock block embedded directly inside PetMenu's main status card. */
    static JComponent buildMenuSection(Pup pet) {
        List<FriendItem> friends = listFriends(pet);
        int onlineCount = (int) friends.stream().filter(FriendItem::online).count();
        int incomingCount = incomingRequestCount(pet);

        JPanel box = new JPanel(new BorderLayout(0, 6));
        box.setOpaque(false);
        box.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Cabin.rule()),
                new EmptyBorder(8, 0, 0, 0)));

        JPanel topRow = new JPanel(new BorderLayout(8, 0));
        topRow.setOpaque(false);
        String headerText = friends.isEmpty()
                ? I18n.t("我的好友")
                : I18n.tf("我的好友 · 在线 %d/%d", onlineCount, friends.size());
        if (incomingCount > 0) {
            headerText += "  (" + I18n.tf("+%d 申请", incomingCount) + ")";
        }
        JLabel hdrLabel = new JLabel(headerText);
        hdrLabel.setFont(Cabin.font(Font.BOLD, 12f));
        hdrLabel.setForeground(Adoption.ink);
        topRow.add(hdrLabel, BorderLayout.WEST);

        JButton openBtn = miniButton(friends.isEmpty() ? I18n.t("去加好友") : I18n.t("互动面板 ▸"), false);
        openBtn.addActionListener(e -> {
            MenuSelectionManager.defaultManager().clearSelectedPath();
            if (friends.isEmpty() && incomingCount == 0) {
                NearbyPets.open(pet);
            } else {
                open(pet);
            }
        });
        topRow.add(openBtn, BorderLayout.EAST);
        box.add(topRow, BorderLayout.NORTH);

        if (friends.isEmpty()) {
            JLabel empty = new JLabel(incomingCount > 0
                    ? I18n.t("收到新的好友申请，点右侧查看并同意")
                    : I18n.t("加好友后即可随时看在线状态、派宠物上门敲门打招呼"));
            empty.setFont(Cabin.font(Font.PLAIN, 11.5f));
            empty.setForeground(Cabin.MUTED);
            box.add(empty, BorderLayout.CENTER);
            return box;
        }

        int limit = Math.min(4, friends.size());
        JPanel rows = new JPanel(new GridLayout(limit, 1, 0, 4));
        rows.setOpaque(false);
        for (int i = 0; i < limit; i++) {
            FriendItem f = friends.get(i);
            JPanel row = new JPanel(new BorderLayout(6, 0));
            row.setOpaque(true);
            row.setBackground(Cabin.paper());
            row.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(Cabin.rule(), 1, true),
                    new EmptyBorder(4, 7, 4, 6)));

            JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
            left.setOpaque(false);
            left.add(statusDot(f.online()));
            String displayName = f.name().length() > 10 ? f.name().substring(0, 10) + "…" : f.name();
            JLabel nameLabel = new JLabel(displayName);
            nameLabel.setFont(Cabin.font(Font.BOLD, 12f));
            nameLabel.setForeground(f.online() ? Adoption.ink : Cabin.MUTED);
            nameLabel.setToolTipText(f.name() + " · " + f.channelLabel()
                    + (f.signature().isBlank() ? "" : " — " + f.signature()));
            left.add(nameLabel);
            row.add(left, BorderLayout.CENTER);

            // Compact quick action bar right inside main menu (Knock + Letter)
            JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
            actions.setOpaque(false);
            int cd = FriendVisit.cooldownSeconds(f.id());
            JButton knockBtn = miniButton(cd > 0 ? cd + "s" : I18n.t("敲门"), f.online() && cd == 0);
            knockBtn.setEnabled(f.online() && cd == 0);
            knockBtn.setToolTipText(!f.online()
                    ? I18n.t("好友当前离线")
                    : I18n.t("派你的宠物跑去对方桌面敲门打招呼"));
            knockBtn.addActionListener(e -> {
                MenuSelectionManager.defaultManager().clearSelectedPath();
                FriendVisit.sendKnock(pet, f.id(), f.name(), f.online());
            });
            actions.add(knockBtn);

            JButton mailBtn = miniButton(I18n.t("信"), false);
            mailBtn.setToolTipText(I18n.t("给好友写信"));
            mailBtn.addActionListener(e -> {
                MenuSelectionManager.defaultManager().clearSelectedPath();
                pet.writeLetter();
                if (pet.letterDesk != null) pet.letterDesk.address(f.id());
            });
            actions.add(mailBtn);

            row.add(actions, BorderLayout.EAST);
            rows.add(row);
        }
        box.add(rows, BorderLayout.CENTER);

        if (friends.size() > limit) {
            JLabel more = new JLabel(I18n.tf("还有 %d 位好友，点右上角「互动面板」查看全部", friends.size() - limit));
            more.setFont(Cabin.font(Font.PLAIN, 11f));
            more.setForeground(Cabin.MUTED);
            box.add(more, BorderLayout.SOUTH);
        }
        return box;
    }

    /** Opens the full Friend Hub window with live presence, pixel avatars, and the extensible multi-slot interaction bar. */
    static void open(Pup pet) {
        if (activeDialog != null && activeDialog.isDisplayable()) {
            activeDialog.toFront();
            return;
        }
        JDialog dialog = new JDialog(pet.frame, I18n.t("我的好友 · 串门与互动"), false);
        activeDialog = dialog;

        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBorder(new EmptyBorder(12, 14, 14, 14));

        // Top summary & quick navigation bar
        JPanel topBar = new JPanel(new BorderLayout(10, 0));
        topBar.setOpaque(false);
        JLabel summary = new JLabel();
        summary.setFont(Cabin.font(Font.BOLD, 13.5f));
        summary.setForeground(Adoption.ink);
        topBar.add(summary, BorderLayout.WEST);

        JPanel topActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        topActions.setOpaque(false);
        JButton addFriendBtn = new JButton(I18n.t("添加 / 管理好友…"));
        Cabin.styleButton(addFriendBtn);
        addFriendBtn.addActionListener(e -> NearbyPets.open(pet));
        topActions.add(addFriendBtn);
        if (pet.services != null && pet.services.cloud != null && !pet.services.cloud.enabled()) {
            JButton cloudBtn = new JButton(I18n.t("开启云端跨网串门…"));
            Cabin.styleButton(cloudBtn);
            cloudBtn.addActionListener(e -> pet.openCloudSettings());
            topActions.add(cloudBtn);
        }
        topBar.add(topActions, BorderLayout.EAST);
        root.add(topBar, BorderLayout.NORTH);

        // Scrollable friend cards list
        JPanel listContainer = new JPanel();
        listContainer.setLayout(new BoxLayout(listContainer, BoxLayout.Y_AXIS));
        listContainer.setBackground(Cabin.paper());
        JScrollPane scroll = new JScrollPane(listContainer);
        scroll.setBorder(BorderFactory.createLineBorder(Cabin.border(), 1, true));
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        root.add(scroll, BorderLayout.CENTER);

        Map<String, ImageIcon> avatarCache = new ConcurrentHashMap<>();
        Set<String> fetchingSlugs = ConcurrentHashMap.newKeySet();

        Runnable[] rebuildRef = new Runnable[1];
        rebuildRef[0] = () -> {
            List<FriendItem> friends = listFriends(pet);
            int onlineCount = (int) friends.stream().filter(FriendItem::online).count();
            int incoming = incomingRequestCount(pet);
            String sumText = I18n.tf("共 %d 位好友 · 当前在线 %d 位", friends.size(), onlineCount);
            if (incoming > 0) sumText += "   ·   " + I18n.tf("收到 %d 条好友申请（点击右上角处理）", incoming);
            summary.setText(sumText);

            listContainer.removeAll();
            if (friends.isEmpty()) {
                JPanel emptyPanel = new JPanel(new GridBagLayout());
                emptyPanel.setBackground(Cabin.paper());
                emptyPanel.setBorder(new EmptyBorder(42, 20, 42, 20));
                JLabel msg = new JLabel("<html><center>"
                        + I18n.t("还没有已确认的好友哦～") + "<br><span style='color:#766048;font-size:11px'>"
                        + I18n.t("点击右上角「添加 / 管理好友…」，在局域网或云端添加好友后，就能派宠物上门敲门打招呼啦！")
                        + "</span></center></html>");
                msg.setFont(Cabin.font(Font.PLAIN, 13.5f));
                emptyPanel.add(msg);
                listContainer.add(emptyPanel);
            } else {
                for (FriendItem f : friends) {
                    listContainer.add(buildFriendCard(pet, f, avatarCache, fetchingSlugs, rebuildRef[0]));
                    listContainer.add(Box.createVerticalStrut(8));
                }
            }
            listContainer.revalidate();
            listContainer.repaint();
        };

        rebuildRef[0].run();

        javax.swing.Timer refreshTimer = new javax.swing.Timer(2000, e -> {
            if (dialog.isDisplayable() && dialog.isVisible()) {
                rebuildRef[0].run();
            }
        });
        refreshTimer.start();

        dialog.setContentPane(Cabin.frame(I18n.t("我的好友 · 邻里串门"), root));
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent e) {
                refreshTimer.stop();
                if (activeDialog == dialog) activeDialog = null;
            }
        });
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.setSize(610, 450);
        dialog.setMinimumSize(new Dimension(540, 360));
        dialog.setLocationRelativeTo(pet.frame);
        dialog.setVisible(true);
    }

    private static JComponent buildFriendCard(
            Pup pet,
            FriendItem f,
            Map<String, ImageIcon> avatarCache,
            Set<String> fetchingSlugs,
            Runnable onRefresh
    ) {
        JPanel card = new JPanel(new BorderLayout(12, 8));
        card.setBackground(Cabin.card());
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(f.online() ? Cabin.accent() : Cabin.rule(), 1, true),
                new EmptyBorder(10, 12, 10, 12)));
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 120));

        // Left: Pet pixel avatar
        JLabel avatar = new JLabel(resolveAvatar(f, avatarCache, fetchingSlugs, onRefresh));
        avatar.setPreferredSize(new Dimension(56, 52));
        card.add(avatar, BorderLayout.WEST);

        // Center: Name + online status badge + signature + Extensible Action Bar
        JPanel center = new JPanel(new BorderLayout(0, 6));
        center.setOpaque(false);

        JPanel infoTop = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        infoTop.setOpaque(false);
        infoTop.add(statusDot(f.online()));
        JLabel nameLabel = new JLabel(f.name());
        nameLabel.setFont(Cabin.font(Font.BOLD, 14.5f));
        nameLabel.setForeground(Adoption.ink);
        infoTop.add(nameLabel);

        JLabel badge = new JLabel(f.channelLabel());
        badge.setFont(Cabin.font(Font.BOLD, 11f));
        badge.setOpaque(true);
        badge.setBackground(f.online() ? new Color(224, 239, 226) : Cabin.linen());
        badge.setForeground(f.online() ? new Color(39, 104, 68) : Cabin.MUTED);
        badge.setBorder(new EmptyBorder(2, 8, 2, 8));
        infoTop.add(badge);

        if (!f.signature().isBlank()) {
            JLabel sigLabel = new JLabel("·  " + f.signature());
            sigLabel.setFont(Cabin.font(Font.PLAIN, 12f));
            sigLabel.setForeground(Cabin.MUTED);
            infoTop.add(sigLabel);
        }
        center.add(infoTop, BorderLayout.NORTH);

        // Bottom of card: Extensible multi-slot friend interaction bar (reserved space for upcoming features!)
        JPanel actionBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actionBar.setOpaque(false);
        for (ActionSlot slot : ACTIONS) {
            JButton btn = new JButton(slot.labelFn().apply(f));
            boolean enabled = slot.enabledWhen().test(f);
            if (slot.primary() && enabled) {
                btn.setBackground(Cabin.accent());
                btn.setForeground(Color.WHITE);
            }
            Cabin.styleButton(btn);
            btn.setEnabled(enabled);
            btn.setToolTipText(slot.tooltipFn().apply(f));
            btn.addActionListener(e -> {
                slot.action().accept(pet, f);
                onRefresh.run();
            });
            actionBar.add(btn);
        }

        // Reserved visual expansion slot for upcoming friend interactions
        JLabel reservedSlot = new JLabel(I18n.t("＋ 更多互动即将上线"));
        reservedSlot.setFont(Cabin.font(Font.PLAIN, 11.5f));
        reservedSlot.setForeground(Cabin.DISABLED_FG);
        reservedSlot.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createDashedBorder(Cabin.rule(), 1.1f, 4f, 3f, true),
                new EmptyBorder(4, 10, 4, 10)));
        reservedSlot.setToolTipText(I18n.t("预留互动槽位：后续将支持投喂零食、丢球互动、结伴徒步等更多好友玩法"));
        actionBar.add(reservedSlot);

        center.add(actionBar, BorderLayout.SOUTH);
        card.add(center, BorderLayout.CENTER);
        return card;
    }

    private static ImageIcon resolveAvatar(
            FriendItem f,
            Map<String, ImageIcon> cache,
            Set<String> fetchingSlugs,
            Runnable onLoaded
    ) {
        String key = f.art() + "|" + f.coat() + "|" + f.cream();
        ImageIcon existing = cache.get(key);
        if (existing != null) return existing;

        if (f.art() != null && f.art().startsWith("petdex:")) {
            String slug = f.art().substring("petdex:".length());
            BufferedImage cached = PetdexArt.peekCachedThumbnail(slug);
            if (cached != null) {
                ImageIcon ic = scaleAvatar(cached, 54, 50);
                cache.put(key, ic);
                return ic;
            }
            if (fetchingSlugs.add(slug)) {
                PetNetwork.background("friend-hub-avatar-" + slug, () -> {
                    BufferedImage loaded = PetdexArt.loadThumbnailBySlug(slug);
                    if (loaded != null) {
                        cache.put(key, scaleAvatar(loaded, 54, 50));
                        SwingUtilities.invokeLater(onLoaded);
                    }
                });
            }
        }

        BufferedImage img = new BufferedImage(56, 52, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        try {
            Properties style = new Properties();
            style.setProperty("art", f.art() != null && !f.art().startsWith("petdex:") ? f.art() : "terrier");
            style.setProperty("coat", f.coat() != null && f.coat().matches("#[a-fA-F0-9]{6}") ? f.coat() : "#E6A154");
            style.setProperty("cream", f.cream() != null && f.cream().matches("#[a-fA-F0-9]{6}") ? f.cream() : "#FFF1D5");
            g.scale(0.34, 0.34);
            new Dog(style).draw(g, f.online() ? Action.GUARD : Action.NAP, 0, 0, null, null, Cabin.theme());
        } catch (RuntimeException ignored) {}
        g.dispose();
        ImageIcon icon = new ImageIcon(img);
        if (f.art() == null || !f.art().startsWith("petdex:")) {
            cache.put(key, icon);
        }
        return icon;
    }

    private static ImageIcon scaleAvatar(BufferedImage src, int maxW, int maxH) {
        double s = Math.min(maxW / (double) Math.max(1, src.getWidth()), maxH / (double) Math.max(1, src.getHeight()));
        int w = Math.max(1, (int) Math.round(src.getWidth() * s));
        int h = Math.max(1, (int) Math.round(src.getHeight() * s));
        BufferedImage out = new BufferedImage(maxW, maxH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, (maxW - w) / 2, (maxH - h) / 2, w, h, null);
        g.dispose();
        return new ImageIcon(out);
    }

    private static JComponent statusDot(boolean online) {
        JComponent dot = new JComponent() {
            @Override protected void paintComponent(Graphics raw) {
                Graphics2D g = (Graphics2D) raw.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                if (online) {
                    g.setColor(new Color(56, 152, 98, 55));
                    g.fill(new Ellipse2D.Double(0, 0, 11, 11));
                    g.setColor(new Color(46, 142, 88));
                    g.fill(new Ellipse2D.Double(2, 2, 7, 7));
                } else {
                    g.setColor(new Color(164, 152, 136));
                    g.fill(new Ellipse2D.Double(2, 2, 7, 7));
                }
                g.dispose();
            }
        };
        dot.setPreferredSize(new Dimension(11, 11));
        return dot;
    }

    private static JButton miniButton(String text, boolean highlight) {
        JButton b = new JButton(text);
        if (highlight) {
            b.setBackground(Cabin.accent());
            b.setForeground(Color.WHITE);
        } else {
            b.setBackground(Cabin.card());
            b.setForeground(Adoption.ink);
        }
        Cabin.styleButton(b);
        b.setFont(Cabin.font(highlight ? Font.BOLD : Font.PLAIN, 11.5f));
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(highlight ? Cabin.accent() : Cabin.border(), 1, true),
                new EmptyBorder(2, 7, 2, 7)));
        return b;
    }
}
