import java.awt.*;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/**
 * Visual Petdex gallery browser inside Desk Pup:
 * - Clickable link to https://petdex.dev right at the top.
 * - 4-column high-density visual preview grid (24 pets per batch).
 * - True infinite scroll: scrolling near the bottom automatically loads and appends the next batch!
 * - Browse modes: Popular, Newest, Random, and full-catalog ranked Search (by name, slug, or URL).
 */
final class PetdexBrowserDialog extends JDialog {
    private static final String PETDEX_HOME = "https://petdex.dev";
    private static final int BATCH_SIZE = 24;

    private final List<Properties> targetPacks;
    private final Consumer<Properties> onImported;
    private final JTextField searchField = new JTextField();
    private final JPanel gridPanel = new JPanel(new GridLayout(0, 4, 12, 12));
    private final JScrollPane scroll;
    private final JLabel statusLabel = new JLabel("正在加载 Petdex 宠物图鉴…");
    private final JButton loadMoreBtn = new JButton("加载更多");
    private final ExecutorService thumbPool = Executors.newFixedThreadPool(6, r -> {
        Thread t = new Thread(r, "petdex-thumb");
        t.setDaemon(true);
        return t;
    });

    private volatile int searchSeq = 0;
    private String browseMode = "popular"; // popular | newest | random | search
    private List<PetdexArt.CatalogEntry> searchAllResults = List.of();
    private int loadedCount = 0;
    private boolean loadingMore = false;
    private boolean hasMore = true;

    PetdexBrowserDialog(Window owner, Pup pet, Runnable onImported) {
        this(owner, pet.packs, p -> { if (onImported != null) onImported.run(); });
    }

    PetdexBrowserDialog(Window owner, List<Properties> targetPacks, Consumer<Properties> onImported) {
        super(owner, "导入 Petdex 宠物图鉴", ModalityType.MODELESS);
        this.targetPacks = targetPacks;
        this.onImported = onImported;

        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBackground(Cabin.paper());
        root.setBorder(new EmptyBorder(12, 14, 12, 14));

        // Top: website link banner + search bar + browse tabs & quick keywords
        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));

        JPanel linkBar = new JPanel(new BorderLayout(8, 0));
        linkBar.setBackground(Cabin.card());
        linkBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Cabin.rule(), 1, true),
                new EmptyBorder(8, 12, 8, 12)));
        linkBar.setAlignmentX(LEFT_ALIGNMENT);
        JLabel linkTip = new JLabel("<html>图鉴官网：<b>" + PETDEX_HOME + "</b> &nbsp;（支持直接往下滑无限浏览，或输入名字 / 唯一 ID / 链接精准查找）</html>");
        linkTip.setFont(Cabin.font(Font.PLAIN, 12.5f));
        linkTip.setForeground(Cabin.INK);
        JButton openSiteBtn = new JButton("打开官网图鉴");
        Cabin.styleButton(openSiteBtn);
        openSiteBtn.addActionListener(e -> openUrl(PETDEX_HOME));
        linkBar.add(linkTip, BorderLayout.CENTER);
        linkBar.add(openSiteBtn, BorderLayout.EAST);
        top.add(linkBar);
        top.add(Box.createVerticalStrut(10));

        JPanel searchRow = new JPanel(new BorderLayout(8, 0));
        searchRow.setOpaque(false);
        searchRow.setAlignmentX(LEFT_ALIGNMENT);
        searchField.setFont(Cabin.font(Font.PLAIN, 13.5f));
        searchField.setToolTipText("输入宠物名字、唯一 ID（如 eve / lulu-capybara-2）或粘贴 petdex.dev 链接");
        searchField.addActionListener(e -> startSearch(searchField.getText()));
        JButton searchBtn = new JButton("搜索宠物");
        searchBtn.setBackground(Cabin.accent());
        searchBtn.setForeground(Color.WHITE);
        Cabin.styleButton(searchBtn);
        searchBtn.addActionListener(e -> startSearch(searchField.getText()));
        searchRow.add(searchField, BorderLayout.CENTER);
        searchRow.add(searchBtn, BorderLayout.EAST);
        top.add(searchRow);
        top.add(Box.createVerticalStrut(8));

        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        chips.setOpaque(false);
        chips.setAlignmentX(LEFT_ALIGNMENT);

        JButton popBtn = new JButton("热门精选");
        JButton newBtn = new JButton("最新发布");
        JButton randBtn = new JButton("随机盲盒");
        for (JButton b : List.of(popBtn, newBtn, randBtn)) {
            Cabin.styleButton(b);
            b.setFont(Cabin.font(Font.BOLD, 12f));
        }
        popBtn.addActionListener(e -> resetBrowse("popular"));
        newBtn.addActionListener(e -> resetBrowse("newest"));
        randBtn.addActionListener(e -> resetBrowse("random"));
        chips.add(popBtn);
        chips.add(newBtn);
        chips.add(randBtn);
        chips.add(Box.createHorizontalStrut(8));

        for (String kw : List.of("eve", "capybara", "cat", "dog", "panda", "fox", "bot", "龙")) {
            JButton b = new JButton(kw);
            Cabin.styleButton(b);
            b.setFont(Cabin.font(Font.PLAIN, 11.5f));
            b.addActionListener(e -> {
                searchField.setText(kw);
                startSearch(kw);
            });
            chips.add(b);
        }
        top.add(chips);
        root.add(top, BorderLayout.NORTH);

        // Center: 4-col grid inside Scrollable viewport (strictly tracks viewport width so it is always exactly 4 clean columns!)
        JPanel gridHolder = new ScrollablePanel(new BorderLayout());
        gridHolder.setBackground(Cabin.paper());
        gridPanel.setOpaque(false);
        gridPanel.setBorder(new EmptyBorder(10, 10, 14, 10));
        gridHolder.add(gridPanel, BorderLayout.NORTH);

        scroll = new JScrollPane(gridHolder,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createLineBorder(Cabin.rule(), 1, true));
        scroll.getViewport().setBackground(Cabin.paper());
        scroll.getVerticalScrollBar().setUnitIncrement(22);
        scroll.getVerticalScrollBar().addAdjustmentListener(e -> {
            if (e.getValueIsAdjusting() || loadingMore || !hasMore) return;
            BoundedRangeModel m = scroll.getVerticalScrollBar().getModel();
            if (m.getMaximum() > m.getExtent() && m.getValue() + m.getExtent() >= m.getMaximum() - 280) {
                loadNextBatch();
            }
        });
        root.add(scroll, BorderLayout.CENTER);

        // Footer
        JPanel footer = new JPanel(new BorderLayout(8, 0));
        footer.setOpaque(false);
        statusLabel.setFont(Cabin.font(Font.PLAIN, 12f));
        statusLabel.setForeground(Cabin.MUTED);
        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        rightBtns.setOpaque(false);
        Cabin.styleButton(loadMoreBtn);
        loadMoreBtn.addActionListener(e -> loadNextBatch());
        JButton closeBtn = new JButton("关闭");
        Cabin.styleButton(closeBtn);
        closeBtn.addActionListener(e -> dispose());
        rightBtns.add(loadMoreBtn);
        rightBtns.add(closeBtn);
        footer.add(statusLabel, BorderLayout.CENTER);
        footer.add(rightBtns, BorderLayout.EAST);
        root.add(footer, BorderLayout.SOUTH);

        setContentPane(Cabin.frame("Petdex 社区宠物图鉴（向下滚动自动加载更多）", root));
        searchBtn.setBackground(Cabin.accent());
        searchBtn.setForeground(Color.WHITE);

        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent e) { thumbPool.shutdownNow(); }
        });
        setSize(940, 690);
        setMinimumSize(new Dimension(780, 560));
        setLocationRelativeTo(owner);

        resetBrowse("popular");
    }

    private void resetBrowse(String mode) {
        browseMode = mode;
        searchField.setText("");
        searchAllResults = List.of();
        loadedCount = 0;
        hasMore = true;
        loadingMore = false;
        searchSeq++;
        gridPanel.removeAll();
        gridPanel.revalidate();
        gridPanel.repaint();
        SwingUtilities.invokeLater(() -> scroll.getVerticalScrollBar().setValue(0));
        loadNextBatch();
    }

    private void startSearch(String raw) {
        String q = raw == null ? "" : raw.strip();
        if (q.isEmpty()) {
            resetBrowse("popular");
            return;
        }
        browseMode = "search";
        searchAllResults = List.of();
        loadedCount = 0;
        hasMore = true;
        loadingMore = true;
        int mySeq = ++searchSeq;
        gridPanel.removeAll();
        gridPanel.revalidate();
        gridPanel.repaint();
        statusLabel.setText("正在全库搜索「" + q + "」…");
        loadMoreBtn.setEnabled(false);

        PetNetwork.background("petdex-search", () -> {
            try {
                List<PetdexArt.CatalogEntry> allMatches = PetdexArt.searchCatalog(q);
                SwingUtilities.invokeLater(() -> {
                    if (mySeq != searchSeq) return;
                    searchAllResults = allMatches;
                    loadingMore = false;
                    if (allMatches.isEmpty()) {
                        hasMore = false;
                        statusLabel.setText("未找到匹配「" + q + "」的宠物，换个关键词试试吧。");
                        return;
                    }
                    loadNextBatch();
                });
            } catch (Exception err) {
                String friendly = PetdexArt.friendlyError(err);
                SwingUtilities.invokeLater(() -> {
                    if (mySeq != searchSeq) return;
                    loadingMore = false;
                    statusLabel.setText(friendly);
                    showOfflineBanner(friendly, () -> startSearch(q));
                });
            }
        });
    }

    private void loadNextBatch() {
        if (loadingMore || !hasMore) return;
        loadingMore = true;
        loadMoreBtn.setEnabled(false);
        int mySeq = searchSeq;
        int offset = loadedCount;
        String mode = browseMode;

        if ("search".equals(mode)) {
            int end = Math.min(searchAllResults.size(), offset + BATCH_SIZE);
            List<PetdexArt.CatalogEntry> slice = offset < end ? searchAllResults.subList(offset, end) : List.of();
            loadedCount = end;
            hasMore = end < searchAllResults.size();
            loadingMore = false;
            appendCards(slice, mySeq);
            loadMoreBtn.setEnabled(hasMore);
            statusLabel.setText("搜索共命中 " + searchAllResults.size() + " 只，已展示 " + loadedCount + " 只"
                    + (hasMore ? "（继续下滑自动加载更多）" : "（已全部展示）"));
            return;
        }

        statusLabel.setText("正在加载更多宠物（已加载 " + loadedCount + " 只）…");
        PetNetwork.background("petdex-batch-" + offset, () -> {
            try {
                List<PetdexArt.CatalogEntry> batch = switch (mode) {
                    case "newest" -> PetdexArt.newestCatalog(offset, BATCH_SIZE);
                    case "random" -> PetdexArt.randomCatalog(BATCH_SIZE);
                    default -> PetdexArt.popularCatalog(offset, BATCH_SIZE);
                };
                int total = PetdexArt.catalogTotal();
                SwingUtilities.invokeLater(() -> {
                    if (mySeq != searchSeq) return;
                    loadingMore = false;
                    if (batch.isEmpty()) {
                        hasMore = false;
                        loadMoreBtn.setEnabled(false);
                        statusLabel.setText("已展示全部 " + loadedCount + " 只宠物。");
                        return;
                    }
                    loadedCount += batch.size();
                    hasMore = "random".equals(mode) || batch.size() >= BATCH_SIZE;
                    loadMoreBtn.setEnabled(hasMore);
                    appendCards(batch, mySeq);
                    String label = switch (mode) {
                        case "newest" -> "最新发布";
                        case "random" -> "随机盲盒";
                        default -> "热门精选";
                    };
                    statusLabel.setText(label + " · 已加载 " + loadedCount + " / " + total + " 只（下滑到底自动继续加载）");
                });
            } catch (Exception err) {
                String friendly = PetdexArt.friendlyError(err);
                SwingUtilities.invokeLater(() -> {
                    if (mySeq != searchSeq) return;
                    loadingMore = false;
                    loadMoreBtn.setEnabled(true);
                    statusLabel.setText(friendly);
                    if (loadedCount == 0) showOfflineBanner(friendly, this::loadNextBatch);
                });
            }
        });
    }

    private void appendCards(List<PetdexArt.CatalogEntry> items, int seq) {
        if (!(gridPanel.getLayout() instanceof GridLayout gl) || gl.getColumns() != 4) {
            gridPanel.setLayout(new GridLayout(0, 4, 12, 12));
        }
        for (PetdexArt.CatalogEntry entry : items) {
            gridPanel.add(buildEntryCard(entry, seq));
        }
        gridPanel.revalidate();
        gridPanel.repaint();
    }

    private JPanel buildEntryCard(PetdexArt.CatalogEntry entry, int seq) {
        JPanel card = new JPanel(new BorderLayout(0, 6));
        card.setBackground(Cabin.card());
        card.setPreferredSize(new Dimension(180, 232));
        card.setMinimumSize(new Dimension(0, 224));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Cabin.rule(), 1, true),
                new EmptyBorder(10, 10, 10, 10)));

        JLabel preview = new JLabel("加载中…", SwingConstants.CENTER);
        preview.setPreferredSize(new Dimension(132, 128));
        preview.setOpaque(true);
        preview.setBackground(new Color(246, 241, 230));
        preview.setForeground(Cabin.MUTED);
        preview.setFont(Cabin.font(Font.PLAIN, 11.5f));
        preview.setBorder(BorderFactory.createLineBorder(Cabin.rule(), 1, true));
        card.add(preview, BorderLayout.NORTH);

        thumbPool.submit(() -> {
            if (seq != searchSeq) return;
            BufferedImage thumb = PetdexArt.loadThumbnail(entry);
            SwingUtilities.invokeLater(() -> {
                if (seq != searchSeq || !isDisplayable()) return;
                if (thumb != null) {
                    preview.setText(null);
                    preview.setIcon(new ImageIcon(thumb));
                } else {
                    preview.setText("暂无预览");
                }
            });
        });

        String name = (entry.displayName() == null || entry.displayName().isBlank()) ? entry.slug() : entry.displayName();
        String author = (entry.submittedBy() == null || entry.submittedBy().isBlank()) ? "" : " · " + entry.submittedBy();
        JPanel info = new JPanel(new GridLayout(0, 1, 0, 2));
        info.setOpaque(false);
        JLabel nameLbl = new JLabel(name, SwingConstants.CENTER);
        nameLbl.setToolTipText(name);
        nameLbl.setPreferredSize(new Dimension(140, 20));
        nameLbl.setMinimumSize(new Dimension(0, 20));
        nameLbl.setFont(Cabin.font(Font.BOLD, 13.5f));
        nameLbl.setForeground(Cabin.INK);
        JLabel subLbl = new JLabel("ID: " + entry.slug() + author, SwingConstants.CENTER);
        subLbl.setToolTipText("唯一 ID：" + entry.slug() + author);
        subLbl.setPreferredSize(new Dimension(140, 16));
        subLbl.setMinimumSize(new Dimension(0, 16));
        subLbl.setFont(Cabin.font(Font.PLAIN, 11f));
        subLbl.setForeground(Cabin.MUTED);
        info.add(nameLbl);
        info.add(subLbl);
        card.add(info, BorderLayout.CENTER);

        String packId = "petdex:" + entry.slug().replaceAll("[^a-zA-Z0-9._-]", "-");
        boolean alreadyInstalled = targetPacks.stream().anyMatch(p -> packId.equals(p.getProperty("id")));
        JButton importBtn = new JButton(alreadyInstalled ? "已导入 ✓" : "导入这只");
        Cabin.styleButton(importBtn);
        if (alreadyInstalled) {
            importBtn.setEnabled(false);
        } else {
            importBtn.setBackground(Cabin.accent());
            importBtn.setForeground(Color.WHITE);
            importBtn.addActionListener(e -> {
                importBtn.setEnabled(false);
                importBtn.setText("导入中…");
                statusLabel.setText("正在下载原画并导入「" + name + "」…");
                PetNetwork.background("petdex-import-card", () -> {
                    try {
                        Properties installed = PetdexArt.installFromCatalog(entry, targetPacks.get(0));
                        SwingUtilities.invokeLater(() -> {
                            targetPacks.removeIf(k -> k.getProperty("id").equals(installed.getProperty("id")));
                            targetPacks.add(installed);
                            importBtn.setText("已导入 ✓");
                            importBtn.setBackground(Christmas.PINE);
                            statusLabel.setText("已导入「" + name + "」！可直接去领养界面选中它。");
                            if (onImported != null) onImported.accept(installed);
                        });
                    } catch (Exception err) {
                        String friendly = PetdexArt.friendlyError(err);
                        SwingUtilities.invokeLater(() -> {
                            importBtn.setEnabled(true);
                            importBtn.setText("重试导入");
                            statusLabel.setText("导入失败：" + friendly);
                            Cabin.notice(this, "无法导入宠物", friendly);
                        });
                    }
                });
            });
        }
        card.add(importBtn, BorderLayout.SOUTH);
        return card;
    }

    private void showOfflineBanner(String reason, Runnable retryAction) {
        gridPanel.removeAll();
        gridPanel.setLayout(new GridLayout(1, 1));
        JPanel box = new JPanel();
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        box.setBackground(Cabin.card());
        box.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Cabin.rule(), 1, true),
                new EmptyBorder(24, 24, 24, 24)));
        JLabel title = new JLabel("网络未连接，暂时无法加载 Petdex 图鉴");
        title.setFont(Cabin.font(Font.BOLD, 15f));
        title.setForeground(Christmas.CRIMSON_DARK);
        title.setAlignmentX(CENTER_ALIGNMENT);
        JLabel detail = new JLabel("<html><center>" + reason + "</center></html>");
        detail.setFont(Cabin.font(Font.PLAIN, 13f));
        detail.setForeground(Cabin.MUTED);
        detail.setBorder(new EmptyBorder(8, 0, 14, 0));
        detail.setAlignmentX(CENTER_ALIGNMENT);
        JButton retry = new JButton("重新连接");
        retry.setBackground(Cabin.accent());
        retry.setForeground(Color.WHITE);
        Cabin.styleButton(retry);
        retry.setAlignmentX(CENTER_ALIGNMENT);
        retry.addActionListener(e -> {
            gridPanel.removeAll();
            gridPanel.revalidate();
            gridPanel.repaint();
            retryAction.run();
        });
        box.add(title);
        box.add(detail);
        box.add(retry);
        gridPanel.add(box);
        gridPanel.revalidate();
        gridPanel.repaint();
    }

    private void openUrl(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
                return;
            }
        } catch (Exception ignored) {}
        try {
            new ProcessBuilder("xdg-open", url).start();
        } catch (Exception e) {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(url), null);
            statusLabel.setText("已复制官网地址到剪贴板：" + url);
        }
    }

    /** Ensures the 4-column grid always matches the JScrollPane viewport width exactly (no horizontal clipping). */
    private static final class ScrollablePanel extends JPanel implements Scrollable {
        ScrollablePanel(LayoutManager layout) { super(layout); }
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 24; }
        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return 120; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }
}
