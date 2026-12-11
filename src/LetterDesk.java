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
    private final Dog stationeryDog;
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
    private final JLabel status = new JLabel(I18n.t("草稿保存在本机"));
    private final JLabel help = new JLabel(I18n.t("点右侧选择好友或附近小狗即可寄信；只写名字时，信留在本机。"));
    private final JButton seal = new JButton(I18n.t("封好信件"));
    private final JButton done = new JButton(I18n.t("收好"));
    private final CardLayout layout = new CardLayout();
    private final JPanel pages = new JPanel(layout);
    private final Stationery scene = new Stationery();
    private final Timer autosave = new Timer(500, e -> saveDraft());
    private final Timer animation = new Timer(33, e -> animate());
    private final String originalDate;
    private final UUID messageId;
    private UUID selectedRecipientId;
    private boolean updatingRecipient;
    private long lastStroke;
    private long sealedAt;
    private String recipient;
    private boolean dirty;

    LetterDesk(Pup pet) {
        super(pet.frame, I18n.t("给朋友写信"), false);
        this.pet = pet;
        stationeryDog=new Dog(pet.pack);
        var draft = readDraft();
        UUID storedId=parseId(draft.getProperty("messageId",""));
        if(storedId!=null && pet.services.mailbox!=null && pet.services.mailbox.containsOutgoing(storedId)){
            draft=new Properties();
            storedId=null;
        }
        messageId=storedId==null?UUID.randomUUID():storedId;
        originalDate = draft.getProperty("date", LocalDate.now().format(DateTimeFormatter.ofPattern(I18n.t("yyyy 年 M 月 d 日"))));
        UUID draftRecipient = parseId(draft.getProperty("recipientId", ""));
        String draftTo = draft.getProperty("to", "");
        if (draftRecipient != null) {
            selectedRecipientId = draftRecipient;
            to.setText(draftTo.isBlank() ? displayNameOf(draftRecipient) : draftTo);
        } else {
            UUID legacyId = parseId(draftTo);
            if (legacyId != null) {
                selectedRecipientId = legacyId;
                to.setText(displayNameOf(legacyId));
            } else {
                to.setText(draftTo);
            }
        }
        letter.setText(draft.getProperty("body", ""));
        autosave.setRepeats(false);

        JPanel desk = new JPanel(new BorderLayout(0, 10));
        desk.setBackground(DESK);
        desk.setBorder(new EmptyBorder(12, 24, 16, 24));
        scene.setPreferredSize(new Dimension(440, 108));
        desk.add(scene, BorderLayout.NORTH);
        pages.setOpaque(false);
        pages.add(paper(), "paper");
        pages.add(envelope(), "envelope");
        desk.add(pages);

        JPanel footer = new JPanel(new BorderLayout(8, 0));
        footer.setOpaque(false);
        status.setForeground(MUTED);
        footer.add(status);
        seal.addActionListener(e -> seal());
        done.addActionListener(e -> close());
        footer.add(seal, BorderLayout.EAST);
        desk.add(footer, BorderLayout.SOUTH);

        DocumentListener toEdits = new DocumentListener() {
            void changed() {
                if (!updatingRecipient) selectedRecipientId = null;
                edit();
            }
            public void insertUpdate(DocumentEvent e) { changed(); }
            public void removeUpdate(DocumentEvent e) { changed(); }
            public void changedUpdate(DocumentEvent e) { changed(); }
        };
        DocumentListener bodyEdits = new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { edit(); }
            public void removeUpdate(DocumentEvent e) { edit(); }
            public void changedUpdate(DocumentEvent e) { edit(); }
        };
        to.getDocument().addDocumentListener(toEdits);
        letter.getDocument().addDocumentListener(bodyEdits);
        updateSeal();
        setContentPane(Cabin.frame(I18n.t("木屋写字台"),desk));
        seal.setBackground(Cabin.MOSS);
        seal.setForeground(Color.WHITE);
        done.setBackground(Cabin.MOSS);
        done.setForeground(Color.WHITE);
        int shortcut=Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        getRootPane().registerKeyboardAction(e->{if(seal.isEnabled()&&sealedAt==0)seal.doClick();},KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ENTER,shortcut),JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().registerKeyboardAction(e->close(),KeyStroke.getKeyStroke("ESCAPE"),JComponent.WHEN_IN_FOCUSED_WINDOW);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosing(java.awt.event.WindowEvent e) { close(); }
            @Override public void windowClosed(java.awt.event.WindowEvent e) { animation.stop(); autosave.stop(); }
        });
        setMinimumSize(new Dimension(480, 540));
        setSize(610, 660);
        setLocationRelativeTo(pet.frame);
        animation.start();
        SwingUtilities.invokeLater(() -> {
            if (to.getText().isBlank()) to.requestFocusInWindow();
            else letter.requestFocusInWindow();
        });
    }

    private JPanel paper() {
        JPanel sheet = new JPanel(new BorderLayout(0, 10)){
            final Image texture=new ImageIcon(LetterDesk.class.getResource("/mail-paper.jpg")).getImage();
            @Override protected void paintComponent(Graphics g){
                super.paintComponent(g);Cabin.drawCover(g,texture,getWidth(),getHeight());
            }
        };
        sheet.setBackground(PAPER);
        sheet.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(RULE), new EmptyBorder(16, 22, 24, 22)));
        JPanel header = new JPanel(new BorderLayout(8, 10));
        header.setOpaque(false);
        JLabel title = new JLabel(I18n.t("给朋友的一封信"));
        title.setFont(title.getFont().deriveFont(Font.BOLD, 21f));
        title.setForeground(Adoption.ink);
        header.add(title);
        JLabel date = new JLabel(originalDate, SwingConstants.RIGHT);
        date.setForeground(MUTED);
        header.add(date, BorderLayout.EAST);
        JPanel address = new JPanel(new BorderLayout(10, 0));
        address.setOpaque(false);
        JLabel label = new JLabel(I18n.t("收信人"));
        label.setLabelFor(to);
        to.setOpaque(false);
        to.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, RULE));
        address.add(label, BorderLayout.WEST);
        address.add(to);
        to.setToolTipText(I18n.t("点击右侧按钮选择好友或附近小狗寄信，也可以只写名字并存于本机"));
        JButton choose=new JButton(I18n.t("选择好友或附近小狗"));
        choose.addActionListener(e->chooseRecipient());
        address.add(choose,BorderLayout.EAST);
        JPanel recipientRow=new JPanel(new BorderLayout(0,4));
        recipientRow.setOpaque(false);
        recipientRow.add(address);
        help.setForeground(MUTED);
        recipientRow.add(help,BorderLayout.SOUTH);
        header.add(recipientRow, BorderLayout.SOUTH);
        sheet.add(header, BorderLayout.NORTH);

        letter.setOpaque(false);
        letter.setForeground(Adoption.ink);
        letter.setFont(letter.getFont().deriveFont(16f));
        letter.setLineWrap(true);
        letter.setWrapStyleWord(true);
        letter.setMargin(new Insets(5, 0, 5, 4));
        letter.getAccessibleContext().setAccessibleName(I18n.t("信纸正文"));
        JScrollPane lines = new JScrollPane(letter);
        lines.setBorder(null);
        lines.setOpaque(false);lines.getViewport().setOpaque(false);
        sheet.add(lines);

        JLabel signature = new JLabel(I18n.t("落款  ") + pet.title, SwingConstants.LEFT);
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
        animation.setDelay(33);animation.setInitialDelay(0);animation.restart();
        dirty = true;
        updateSeal();
        status.setText(I18n.t("正在保存草稿…"));
        autosave.restart();
    }

    private record Choice(PetNetwork.Profile profile, String signature) {
        @Override public String toString(){
            String sig=signature==null||signature.isBlank()?I18n.t("暂无签名"):signature.strip();
            if(sig.length()>24)sig=sig.substring(0,24)+"…";
            return profile.name()+"  ·  "+sig;
        }
    }

    private PetNetwork.Profile profileOf(UUID id){
        var net=pet.services==null?null:pet.services.network;
        if(net==null||id==null)return null;
        var p=net.nearby.get(id);
        if(p==null&&net.social!=null){
            var c=net.social.lookup(id);
            if(c!=null)p=c.card();
        }
        return p;
    }

    private String signatureOf(UUID id){
        var net=pet.services==null?null:pet.services.network;
        if(id==null)return "";
        String sig=net!=null?net.signatures.getOrDefault(id,pet.data.getProperty("signature."+id,""))
                :pet.data.getProperty("signature."+id,"");
        return sig==null?"":sig.strip();
    }

    private String displayNameOf(UUID id){
        var p=profileOf(id);
        if(p!=null&&p.name()!=null&&!p.name().isBlank())return p.name();
        return id.toString();
    }

    private UUID currentRecipientId(){
        if(selectedRecipientId!=null)return selectedRecipientId;
        return parseId(to.getText());
    }

    void address(UUID id){
        if(id==null)return;
        selectedRecipientId=id;
        updatingRecipient=true;
        try{
            to.setText(displayNameOf(id));
        }finally{
            updatingRecipient=false;
        }
        edit();
    }

    private void chooseRecipient(){
        var net=pet.services.network;
        if(net==null){
            status.setText(I18n.t("找不到附近的宠物，可以稍后再试。"));
            return;
        }
        net.find();
        var cards=new java.util.HashMap<>(net.nearby);if(net.social!=null)cards.putAll(net.social.contacts());
        var choices=cards.values().stream().sorted(java.util.Comparator.comparing(PetNetwork.Profile::name))
                .map(p->new Choice(p,signatureOf(p.id()))).toArray(Choice[]::new);
        if(choices.length==0){
            status.setText(I18n.t("正在找附近伙伴，稍后重试。"));
            return;
        }
        var choice=Cabin.pick(this,I18n.t("附近的宠物"),I18n.t("请选择收信宠物"),choices);
        if(choice!=null)address(choice.profile().id());
    }

    private static UUID parseId(String text){
        try{
            UUID id=UUID.fromString(text.strip());
            return id.toString().equalsIgnoreCase(text.strip())?id:null;
        }catch(IllegalArgumentException invalid){return null;}
    }

    private void updateSeal() {
        UUID recipientId=currentRecipientId();
        boolean mailable=recipientId!=null;
        if(mailable){
            String name=displayNameOf(recipientId);
            String sig=signatureOf(recipientId);
            if(sig.length()>28)sig=sig.substring(0,28)+"…";
            help.setText(I18n.t("将寄给：")+name+(sig.isEmpty()?"":"  ·  "+sig));
            help.setForeground(Cabin.secondaryAccent());
        }else{
            help.setText(I18n.t("点右侧选择好友或附近小狗即可寄信；只写名字时，信留在本机。"));
            help.setForeground(MUTED);
        }
        seal.setText(mailable?I18n.t("封好并寄出"):I18n.t("封好信件"));
        seal.setEnabled(!to.getText().isBlank() && !letter.getText().isBlank()
                && (!mailable || (!recipientId.toString().equals(pet.uid)
                        && letter.getText().length()<=PetMail.BODY_LIMIT)));
        seal.setToolTipText(mailable?I18n.t("可寄给其他宠物，正文最多 ")+PetMail.BODY_LIMIT+I18n.t(" 字"):null);
    }

    private Properties readDraft() {
        var draft = new Properties();
        try (var reader = Files.newBufferedReader(mailbox.resolve("draft.properties"))) {
            draft.load(reader);
        } catch (NoSuchFileException absent) {
            // Start with a blank sheet.
        } catch (IOException | IllegalArgumentException error) {
            status.setText(I18n.t("草稿读取失败"));
        }
        return draft;
    }

    private void write(Path target) throws IOException {
        Files.createDirectories(mailbox);
        var message = new Properties();
        message.setProperty("messageId",messageId.toString());
        message.setProperty("to", to.getText().strip());
        UUID currentId=currentRecipientId();
        if(currentId!=null)message.setProperty("recipientId",currentId.toString());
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
            status.setText(I18n.t("草稿已保存到本机"));
            return true;
        } catch (IOException error) {
            status.setText(I18n.t("草稿保存失败，请检查存档目录"));
            return false;
        }
    }

    private void seal() {
        if (!seal.isEnabled()) return;
        autosave.stop();
        UUID recipientId=currentRecipientId();
        String recipientName=to.getText().strip();
        if(recipientId!=null){
            var profile=profileOf(recipientId);
            if(profile!=null&&profile.name()!=null&&!profile.name().isBlank())recipientName=profile.name();
        }
        var box=pet.services.mailbox;
        var message=new PetMail.Letter(messageId,UUID.fromString(pet.uid),recipientId,
                pet.networkDisplayName(),recipientName,originalDate,letter.getText());
        Path draft=mailbox.resolve("draft.properties");
        try {
            if(recipientId==null){
                write(draft);
                Files.move(draft,mailbox.resolve("letter-"+messageId+".properties"),StandardCopyOption.ATOMIC_MOVE);
                if(box!=null)box.addLocal(message);
            }else{
                if(box==null)throw new IOException(I18n.t("信箱暂不可用"));
                box.queue(message);
                try{Files.deleteIfExists(draft);}catch(IOException keepDraft){
                    System.err.println("无法清理已入发件箱的草稿 "+keepDraft.getMessage());
                }
            }
        } catch (IOException error) {
            status.setText(I18n.t("封信保存失败，请检查存档目录。"));
            return;
        }
        dirty = false;
        recipient=recipientName;
        sealedAt = System.nanoTime();
        SoundEffects.play(SoundEffects.Clip.STAMP);
        animation.setDelay(33);animation.setInitialDelay(0);animation.restart();
        JPanel footer = (JPanel) seal.getParent();
        footer.remove(seal);
        footer.add(done, BorderLayout.EAST);
        footer.revalidate();footer.repaint();
        layout.show(pages, "envelope");
        status.setText(recipientId==null?I18n.t("信已封好，存于本机"):I18n.t("已放入发件箱，等待投递回执"));
        done.requestFocusInWindow();
        pet.say(recipientId==null?I18n.t("盖了爪印，这封信收好啦。"):I18n.t("盖好爪印啦，我等它来收信。"));
    }

    private void close() {
        if (saveDraft()) dispose();
    }

    private void animate() {
        long now=System.nanoTime();
        boolean folding=sealedAt!=0&&now-sealedAt<1_300_000_000L;
        animation.setDelay(isFocused()&&(folding||now-lastStroke<1_000_000_000L)?33:350);
        if(isShowing())scene.repaint();
        if(folding)pages.repaint();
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
            stationeryDog.draw(dog, sealedAt != 0 ? Action.NUZZLE : writing ? Action.DEBUG : Action.GUARD, now, 1);
            dog.dispose();
            g.setColor(PAPER);
            g.fillRoundRect(middle + 15, 67, 92, 41, 7, 7);
            g.setColor(RULE);
            for (int i = 0; i < 4; i++) g.drawLine(middle + 26, 76 + 7*i, middle + 93, 76 + 7*i);
            if (sealedAt != 0) {
                paw(g, middle + 63, 81);
                g.setColor(Adoption.ink);
                String title = I18n.t("给 ") + recipient;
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
