import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.io.IOException;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicMenuItemUI;

/**
 * Cascading 3-level "My Friends" menu & per-friend correspondence viewer:
 * Level 1 (PetMenu):  我的好友 (在线 X/Y) ▸
 * Level 2 (Friends):  ● 好友A (在线) ▸ / ○ 好友B (离线) ▸ / 添加与管理好友…
 * Level 3 (Actions):  敲门打招呼 / 写信… / 书信来往 (N 封)… / [extensible future actions]
 */
final class FriendHub {
    private static final Image MAIL_PAPER = new ImageIcon(FriendHub.class.getResource("/mail-paper.jpg")).getImage();
    private static final Map<UUID, JDialog> OPEN_CORRESPONDENCE = new ConcurrentHashMap<>();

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
     * Extensible friend interaction menu action specification.
     * Future friend interactions (feed snack, toss ball, co-op hike, wood fish, etc.)
     * only need a new ActionSlot added to ACTIONS and will appear in every friend's Level-3 menu.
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
                        if (!f.online()) return I18n.t("敲门打招呼（对方离线）");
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

    /** Returns all letters exchanged (incoming or outgoing) with a specific friend UUID, newest first. */
    static List<Mailbox.Entry> lettersWith(Pup pet, UUID friendId) {
        if (pet == null || friendId == null || pet.services == null || pet.services.mailbox == null) {
            return List.of();
        }
        List<Mailbox.Entry> result = new ArrayList<>();
        for (Mailbox.Entry e : pet.services.mailbox.entries()) {
            if (e == null || e.letter() == null) continue;
            PetMail.Letter l = e.letter();
            boolean fromFriend = e.state() == Mailbox.State.RECEIVED && friendId.equals(l.sender());
            boolean toFriend = e.state() != Mailbox.State.RECEIVED && e.state() != Mailbox.State.LOCAL
                    && friendId.equals(l.recipient());
            if (fromFriend || toFriend) {
                result.add(e);
            }
        }
        result.sort(Comparator.comparingLong((Mailbox.Entry e) -> e.letter().timestamp(e.changedAt())).reversed());
        return result;
    }

    /**
     * Builds the top-level cascading "我的好友 >" JMenu (same visual style as "娱乐 >"):
     * Hovering flows out the Level-2 friend list; hovering a friend flows out their Level-3 actions.
     */
    static JMenu buildCascadingMenu(Pup pet) {
        List<FriendItem> friends = listFriends(pet);
        int onlineCount = (int) friends.stream().filter(FriendItem::online).count();
        int incoming = incomingRequestCount(pet);

        String topLabel = friends.isEmpty()
                ? I18n.t("我的好友")
                : I18n.tf("我的好友 (%d/%d 在线)", onlineCount, friends.size());
        if (incoming > 0) {
            topLabel += " · " + I18n.tf("+%d 申请", incoming);
        }

        JMenu rootMenu = new JMenu(topLabel);
        styleMenu(rootMenu);

        if (friends.isEmpty()) {
            JMenuItem hint = disabledNote(I18n.t("还没有已确认的好友哦～"));
            rootMenu.add(hint);
        } else {
            for (FriendItem f : friends) {
                rootMenu.add(buildSingleFriendSubmenu(pet, f));
            }
        }

        rootMenu.add(menuDivider());
        if (incoming > 0) {
            rootMenu.add(styledMenuItem(
                    I18n.tf("处理 %d 条好友申请…", incoming),
                    null,
                    true,
                    () -> NearbyPets.open(pet)));
        }
        rootMenu.add(styledMenuItem(I18n.t("添加 / 管理好友…"), null, true, () -> NearbyPets.open(pet)));
        return rootMenu;
    }

    private static JMenu buildSingleFriendSubmenu(Pup pet, FriendItem f) {
        String stateShort = f.online() ? I18n.t("在线") : I18n.t("离线");
        JMenu friendMenu = new JMenu(f.name() + "  ·  " + stateShort);
        styleMenu(friendMenu);
        friendMenu.setIcon(statusDotIcon(f.online()));
        friendMenu.setForeground(f.online() ? Adoption.ink : Cabin.MUTED);

        // Level-3 top info line: online channel + personal signature
        String meta = f.channelLabel() + (f.signature().isBlank() ? "" : "  ·  " + truncate(f.signature(), 22));
        friendMenu.add(disabledNote(meta));
        friendMenu.add(menuDivider());

        // Extensible action items (Knock & Greet, Write Letter, future slots...)
        for (ActionSlot slot : ACTIONS) {
            boolean enabled = slot.enabledWhen().test(f);
            JMenuItem actionItem = styledMenuItem(
                    slot.labelFn().apply(f),
                    slot.tooltipFn().apply(f),
                    enabled,
                    () -> slot.action().accept(pet, f));
            friendMenu.add(actionItem);
        }

        // Correspondence history with this friend
        int letterCount = lettersWith(pet, f.id()).size();
        String historyLabel = letterCount > 0
                ? I18n.tf("书信来往（%d 封）…", letterCount)
                : I18n.t("书信来往…");
        friendMenu.add(styledMenuItem(
                historyLabel,
                I18n.t("查看你与这位好友之间的全部来往信件"),
                true,
                () -> openCorrespondence(pet, f.id(), f.name())));

        return friendMenu;
    }

    /** Opens a dedicated 1-on-1 correspondence history window showing all letters exchanged with this friend. */
    static void openCorrespondence(Pup pet, UUID friendId, String friendName) {
        if (pet == null || friendId == null) return;
        JDialog existing = OPEN_CORRESPONDENCE.get(friendId);
        if (existing != null && existing.isDisplayable()) {
            existing.toFront();
            return;
        }

        String displayFriend = (friendName == null || friendName.isBlank()) ? friendId.toString().substring(0, 8) : friendName;
        JDialog dialog = new JDialog(pet.frame, I18n.tf("与 %s 的书信来往", displayFriend), false);
        OPEN_CORRESPONDENCE.put(friendId, dialog);

        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBorder(new EmptyBorder(12, 12, 12, 12));
        panel.setBackground(Cabin.paper());

        // Top action toolbar: Knock & Greet + Write / Reply + Cancel unsent + live friend status
        JPanel toolbar = new JPanel(new BorderLayout(8, 0));
        toolbar.setOpaque(false);
        JPanel leftBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        leftBtns.setOpaque(false);

        JButton knockBtn = new JButton(I18n.t("敲门打招呼"));
        JButton writeBtn = new JButton(I18n.t("写信"));
        JButton cancelBtn = new JButton(I18n.t("删除未发信"));
        writeBtn.setBackground(Cabin.accent());
        writeBtn.setForeground(Color.WHITE);
        Cabin.styleButton(knockBtn);
        Cabin.styleButton(writeBtn);
        Cabin.styleButton(cancelBtn);
        cancelBtn.setEnabled(false);

        leftBtns.add(knockBtn);
        leftBtns.add(writeBtn);
        leftBtns.add(cancelBtn);

        JLabel friendPresenceLabel = new JLabel();
        friendPresenceLabel.setFont(Cabin.font(Font.PLAIN, 12f));
        friendPresenceLabel.setForeground(Cabin.MUTED);

        toolbar.add(leftBtns, BorderLayout.WEST);
        toolbar.add(friendPresenceLabel, BorderLayout.EAST);
        panel.add(toolbar, BorderLayout.NORTH);

        // Left list: chronological letters exchanged with this friend
        DefaultListModel<Mailbox.Entry> listModel = new DefaultListModel<>();
        JList<Mailbox.Entry> letterList = new JList<>(listModel);
        letterList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        letterList.setBackground(new Color(241, 228, 198));
        letterList.setCellRenderer((items, entry, index, selected, focused) -> {
            boolean incoming = entry.state() == Mailbox.State.RECEIVED;
            String direction = incoming ? I18n.t("收到来信") : I18n.t("我寄出的");
            String shortTime = PetMail.Letter.formatShort(entry.letter().timestamp(entry.changedAt()));
            String stamp = shortTime.isEmpty() ? entry.letter().date() : shortTime;
            String snippet = entry.letter().body() == null ? "" : entry.letter().body().replace('\n', ' ').strip();
            snippet = truncate(snippet, 18);

            JPanel cell = new JPanel(new GridLayout(2, 1, 0, 3));
            cell.setBackground(selected ? Cabin.MOSS : new Color(243, 231, 203));
            cell.setBorder(new EmptyBorder(8, 12, 8, 10));

            JLabel row1 = new JLabel(direction + "  ·  " + stamp);
            row1.setFont(Cabin.font(Font.BOLD, 13.5f));
            row1.setForeground(selected ? Color.WHITE : Cabin.INK);

            JLabel row2 = new JLabel(I18n.t(entry.state().label) + (snippet.isEmpty() ? "" : "  —  " + snippet));
            row2.setFont(Cabin.font(Font.PLAIN, 12f));
            row2.setForeground(selected ? Cabin.PAPER : Cabin.MUTED);

            cell.add(row1);
            cell.add(row2);
            return cell;
        });

        JScrollPane listScroll = new JScrollPane(letterList);
        listScroll.setBorder(BorderFactory.createEmptyBorder());
        listScroll.setPreferredSize(new Dimension(250, 360));

        // Right pane: textured letter paper reader
        JTextArea reading = new JTextArea();
        reading.setEditable(false);
        reading.setLineWrap(true);
        reading.setWrapStyleWord(true);
        reading.setOpaque(false);
        reading.setFont(Cabin.font(Font.PLAIN, 15f));
        reading.setForeground(Cabin.INK);
        reading.setMargin(new Insets(9, 12, 9, 12));

        JPanel paperPane = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Cabin.drawCover(g, MAIL_PAPER, getWidth(), getHeight());
            }
            @Override public Insets getInsets() { return new Insets(16, 18, 20, 18); }
        };
        JScrollPane readingScroll = new JScrollPane(reading);
        readingScroll.setOpaque(false);
        readingScroll.getViewport().setOpaque(false);
        readingScroll.setBorder(null);
        paperPane.add(readingScroll, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, listScroll, paperPane);
        split.setResizeWeight(0.35);
        split.setDividerSize(5);
        split.setDividerLocation(260);
        split.setBorder(BorderFactory.createLineBorder(new Color(144, 116, 78)));
        ((javax.swing.plaf.basic.BasicSplitPaneUI) split.getUI()).getDivider().setBackground(Cabin.LINEN);
        panel.add(split, BorderLayout.CENTER);

        JLabel statusFooter = new JLabel(" ");
        statusFooter.setFont(Cabin.font(Font.PLAIN, 12.5f));
        statusFooter.setForeground(Cabin.MUTED);
        panel.add(statusFooter, BorderLayout.SOUTH);

        Runnable showSelected = () -> {
            Mailbox.Entry entry = letterList.getSelectedValue();
            if (entry == null) {
                reading.setText(listModel.isEmpty()
                        ? I18n.tf("还没有与 %s 的来往信件，点击上方「写信」寄出第一封信吧～", displayFriend)
                        : "");
                cancelBtn.setEnabled(false);
                statusFooter.setText(I18n.tf("共 %d 封来往信件", listModel.size()));
                return;
            }
            PetMail.Letter l = entry.letter();
            long ts = l.timestamp(entry.changedAt());
            String fullTime = PetMail.Letter.formatFull(ts);
            String timeLine = fullTime.isEmpty() ? l.date() : l.date() + "  （" + fullTime + "）";
            String body = timeLine + I18n.t("\n收信人  ") + l.to() + I18n.t("\n落款  ") + l.from() + "\n\n" + l.body();
            if (!reading.getText().equals(body)) {
                reading.setText(body);
                reading.setCaretPosition(0);
            }
            cancelBtn.setEnabled(entry.state().cancellable());
            statusFooter.setText(I18n.tf("共 %d 封来往信件", listModel.size()) + "  ·  " + I18n.t(entry.state().label));
        };

        letterList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) showSelected.run();
        });

        final long[] lastRev = {-1L};
        Runnable refresh = () -> {
            // Update friend live presence & knock button
            FriendItem currentFriend = listFriends(pet).stream()
                    .filter(item -> friendId.equals(item.id()))
                    .findFirst()
                    .orElse(null);
            boolean online = currentFriend != null && currentFriend.online();
            int cd = FriendVisit.cooldownSeconds(friendId);
            knockBtn.setEnabled(online && cd == 0);
            knockBtn.setText(cd > 0 ? I18n.tf("敲门 (%ds)", cd) : I18n.t("敲门打招呼"));
            friendPresenceLabel.setText(currentFriend != null
                    ? (displayFriend + " · " + currentFriend.channelLabel())
                    : displayFriend);

            Mailbox mb = pet.services == null ? null : pet.services.mailbox;
            if (mb == null) return;
            long rev = mb.revision();
            if (rev != lastRev[0]) {
                lastRev[0] = rev;
                Mailbox.Entry prevSelected = letterList.getSelectedValue();
                UUID prevId = prevSelected == null ? null : prevSelected.letter().id();
                List<Mailbox.Entry> all = lettersWith(pet, friendId);
                listModel.clear();
                int selIdx = 0;
                for (int i = 0; i < all.size(); i++) {
                    listModel.addElement(all.get(i));
                    if (prevId != null && prevId.equals(all.get(i).letter().id())) {
                        selIdx = i;
                    }
                }
                if (!listModel.isEmpty()) {
                    letterList.setSelectedIndex(selIdx);
                }
                showSelected.run();
            }
        };

        knockBtn.addActionListener(e -> {
            FriendItem currentFriend = listFriends(pet).stream()
                    .filter(item -> friendId.equals(item.id()))
                    .findFirst()
                    .orElse(null);
            boolean online = currentFriend != null && currentFriend.online();
            FriendVisit.sendKnock(pet, friendId, displayFriend, online);
            refresh.run();
        });

        writeBtn.addActionListener(e -> {
            pet.writeLetter();
            if (pet.letterDesk != null) pet.letterDesk.address(friendId);
        });

        cancelBtn.addActionListener(e -> {
            Mailbox.Entry entry = letterList.getSelectedValue();
            if (entry == null || !entry.state().cancellable() || pet.services.mailbox == null) return;
            if (!Cabin.confirm(dialog, I18n.t("删除未发出的信"), I18n.t("确定删除这封尚未送达的信件吗？删除后将不再继续投递。"))) {
                return;
            }
            try {
                boolean wasCloud = entry.state() == Mailbox.State.CLOUD_QUEUED;
                if (pet.services.mailbox.cancelOutgoing(entry.letter().id())) {
                    if (wasCloud && pet.services.cloud != null) {
                        pet.services.cloud.cancelCloudLetter(entry.letter().id());
                    }
                    lastRev[0] = -1L;
                    refresh.run();
                    statusFooter.setText(I18n.t("已删除未发出的信件。"));
                }
            } catch (IOException err) {
                statusFooter.setText(I18n.t("删除失败：") + err.getMessage());
            }
        });

        refresh.run();
        javax.swing.Timer timer = new javax.swing.Timer(1000, e -> {
            if (dialog.isDisplayable() && dialog.isVisible()) refresh.run();
        });
        timer.start();

        dialog.setContentPane(Cabin.frame(I18n.tf("与 %s 的书信来往", displayFriend), panel));
        dialog.setSize(760, 540);
        dialog.setMinimumSize(new Dimension(520, 380));
        dialog.setLocationRelativeTo(pet.frame);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent e) {
                timer.stop();
                OPEN_CORRESPONDENCE.remove(friendId, dialog);
            }
        });
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.setVisible(true);
    }

    private static void styleMenu(JMenu menu) {
        menu.setOpaque(true);
        menu.setBackground(Cabin.paper());
        menu.setForeground(Adoption.ink);
        menu.setFont(Cabin.font(Font.PLAIN, 13f));
        menu.setBorder(new EmptyBorder(7, 10, 7, 10));
        menu.getPopupMenu().setBackground(Cabin.paper());
        menu.getPopupMenu().setBorder(BorderFactory.createLineBorder(
                Cabin.isChristmas() ? Christmas.CRIMSON_DARK : Cabin.rule()));
    }

    private static JMenuItem styledMenuItem(String label, String tooltip, boolean enabled, Runnable action) {
        JMenuItem item = new JMenuItem(label);
        item.setUI(new BasicMenuItemUI() {
            @Override protected void installDefaults() {
                super.installDefaults();
                selectionBackground = Cabin.selected();
                selectionForeground = Adoption.ink;
            }
        });
        item.setOpaque(true);
        item.setBackground(Cabin.paper());
        item.setForeground(enabled ? Adoption.ink : Cabin.DISABLED_FG);
        item.setFont(Cabin.font(Font.PLAIN, 13f));
        item.setBorder(new EmptyBorder(7, 10, 7, 10));
        item.setEnabled(enabled);
        if (tooltip != null && !tooltip.isBlank()) item.setToolTipText(tooltip);
        if (enabled && action != null) item.addActionListener(e -> action.run());
        return item;
    }

    private static JMenuItem disabledNote(String text) {
        JMenuItem note = new JMenuItem(text);
        note.setEnabled(false);
        note.setOpaque(true);
        note.setBackground(Cabin.card());
        note.setForeground(Cabin.MUTED);
        note.setFont(Cabin.font(Font.PLAIN, 11.5f));
        note.setBorder(new EmptyBorder(5, 10, 5, 10));
        return note;
    }

    private static JComponent menuDivider() {
        JPanel d = new JPanel();
        d.setBackground(Cabin.rule());
        d.setPreferredSize(new Dimension(1, 1));
        d.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        return d;
    }

    private static Icon statusDotIcon(boolean online) {
        return new Icon() {
            @Override public int getIconWidth() { return 11; }
            @Override public int getIconHeight() { return 11; }
            @Override public void paintIcon(Component c, Graphics raw, int x, int y) {
                Graphics2D g = (Graphics2D) raw.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                if (online) {
                    g.setColor(new Color(56, 152, 98, 58));
                    g.fill(new Ellipse2D.Double(x, y, 11, 11));
                    g.setColor(new Color(46, 142, 88));
                    g.fill(new Ellipse2D.Double(x + 2, y + 2, 7, 7));
                } else {
                    g.setColor(new Color(164, 152, 136));
                    g.fill(new Ellipse2D.Double(x + 2, y + 2, 7, 7));
                }
                g.dispose();
            }
        };
    }

    private static String truncate(String s, int maxChars) {
        if (s == null) return "";
        if (s.length() <= maxChars) return s;
        return s.substring(0, maxChars) + "…";
    }
}
