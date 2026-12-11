import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.function.BiConsumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.*;

class Adoption extends JPanel {
    // One palette across the app: the adoption screen shares the cabin's paper, ink and moss.
    static final Color paper=Cabin.PAPER, ink=Cabin.INK, green=Cabin.MOSS;
    final JButton adopt=new JButton(I18n.t("领养它"));
    final JTextField name=new JTextField();
    Dog dog;

    private final List<Properties> packs;
    private final Map<String, Icon> thumbCache = new HashMap<>();
    private final Map<String, JToggleButton> cardButtons = new LinkedHashMap<>();
    private Properties selectedPack;

    Adoption(List<Properties> packs,BiConsumer<Properties,String> submit){
        this(packs,"领养流浪宠物",0,submit);
    }

    Adoption(List<Properties> packs,String headingTitle,int initialIndex,BiConsumer<Properties,String> submit){
        this.packs = packs;
        this.selectedPack = packs.get(Math.max(0, Math.min(initialIndex, packs.size() - 1)));
        boolean christmas=Cabin.isChristmas();
        Color bgPaper=Cabin.paper(), accent=Cabin.accent();
        setBackground(bgPaper);
        setLayout(new BorderLayout(0,14));
        setBorder(christmas
                ?BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Christmas.CRIMSON_DARK,3),
                        BorderFactory.createEmptyBorder(18,20,18,20))
                :BorderFactory.createEmptyBorder(18,22,18,22));

        JLabel title=new JLabel(I18n.t(headingTitle));
        title.setForeground(christmas?Christmas.CRIMSON_DARK:ink);
        title.setFont(Cabin.font(Font.BOLD,22f));
        JComponent titleLeft=title;
        if(christmas){
            JPanel header=new JPanel(new FlowLayout(FlowLayout.LEFT,8,0));
            header.setOpaque(false);
            JComponent holly=new JComponent(){
                @Override protected void paintComponent(Graphics g){
                    Christmas.paintHolly((Graphics2D)g,13,getHeight()/2.0+1,0.95);
                }
            };
            holly.setPreferredSize(new Dimension(26,28));
            header.add(holly);
            header.add(title);
            titleLeft=header;
        }
        JComboBox<I18n.Lang> langBox=new JComboBox<>(I18n.Lang.values());
        langBox.setSelectedItem(I18n.language());
        langBox.setFont(Cabin.font(Font.PLAIN,12f));
        langBox.setBackground(Cabin.card());
        langBox.setForeground(ink);
        langBox.setFocusable(false);
        langBox.setToolTipText(I18n.t("语言"));
        JPanel titleRow=new JPanel(new BorderLayout(8,0));
        titleRow.setOpaque(false);
        titleRow.add(titleLeft,BorderLayout.WEST);
        titleRow.add(langBox,BorderLayout.EAST);

        JPanel portrait=new JPanel(){
            private BufferedImage frameBuf;

            protected void paintComponent(Graphics raw){
                int w=getWidth(),h=getHeight();
                if(w<=0||h<=0)return;
                java.awt.geom.AffineTransform tx=((Graphics2D)raw).getTransform();
                double sx=Math.max(1.0,tx.getScaleX()),sy=Math.max(1.0,tx.getScaleY());
                int bw=Math.max(1,(int)Math.ceil(w*sx)),bh=Math.max(1,(int)Math.ceil(h*sy));
                if(frameBuf==null||frameBuf.getWidth()!=bw||frameBuf.getHeight()!=bh){
                    frameBuf=new BufferedImage(bw,bh,BufferedImage.TYPE_INT_ARGB);
                }
                Graphics2D g=frameBuf.createGraphics();
                g.setComposite(AlphaComposite.Src);
                g.setColor(Cabin.paper());
                g.fillRect(0,0,bw,bh);
                g.setComposite(AlphaComposite.SrcOver);
                g.scale(sx,sy);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                double seconds=System.nanoTime()/1e9;
                if(Cabin.isChristmas()){
                    Christmas.paintAdoptionScene(g,w,h,seconds);
                }else{
                    g.setColor(new Color(244,232,203));g.fillRoundRect(0,0,w,h,26,26);
                    g.clip(new java.awt.geom.RoundRectangle2D.Double(0,0,w,h,26,26));
                    g.setColor(new Color(252,222,158));g.fillOval(w-97,14,44,44);
                    g.setColor(new Color(214,210,168));g.fillOval(-55,h-45,w+80,96);
                    g.setColor(new Color(186,190,140));g.fillOval(w/2,h-30,w,68);
                }
                g.translate((w-Dog.DISPLAY_WIDTH)/2,h-Dog.DISPLAY_HEIGHT-6);
                if(dog!=null)dog.draw(g,Action.GUARD,seconds,0,null,null,Cabin.theme());
                g.dispose();
                raw.drawImage(frameBuf,0,0,w,h,null);
            }
        };
        portrait.setOpaque(true);
        portrait.setBackground(Cabin.paper());
        portrait.setDoubleBuffered(true);
        portrait.setPreferredSize(new Dimension(410,164));

        JPanel preview=new JPanel(new BorderLayout(0,8));
        preview.setOpaque(false);
        preview.add(titleRow,BorderLayout.NORTH);
        preview.add(portrait,BorderLayout.CENTER);
        add(preview,BorderLayout.NORTH);

        JPanel form=new JPanel(new GridBagLayout());
        form.setOpaque(false);
        add(form,BorderLayout.CENTER);

        GridBagConstraints c=new GridBagConstraints();
        c.gridx=0;c.weightx=1;c.fill=GridBagConstraints.HORIZONTAL;c.gridy=0;

        JLabel heading=new JLabel();
        heading.setForeground(ink);
        heading.setFont(Cabin.font(Font.BOLD,19f));
        form.add(heading,c);c.gridy++;

        JTextArea bio=new JTextArea(2,24);
        bio.setOpaque(false);bio.setEditable(false);bio.setFocusable(false);
        bio.setLineWrap(true);bio.setWrapStyleWord(true);
        bio.setForeground(Cabin.MUTED);bio.setFont(Cabin.font(Font.PLAIN,13f));
        c.insets=new Insets(4,0,8,0);
        form.add(bio,c);c.gridy++;

        // Vertical categorized pet selector: Original Pets vs Imported (Petdex) Pets
        JPanel sectionsHost=new JPanel();
        sectionsHost.setOpaque(false);
        sectionsHost.setLayout(new BoxLayout(sectionsHost,BoxLayout.Y_AXIS));

        JScrollPane pickerScroll=new JScrollPane(sectionsHost,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        pickerScroll.setBorder(BorderFactory.createLineBorder(Cabin.rule(),1,true));
        pickerScroll.getViewport().setBackground(bgPaper);
        pickerScroll.getVerticalScrollBar().setUnitIncrement(16);
        pickerScroll.setPreferredSize(new Dimension(410,224));
        c.insets=new Insets(0,0,10,0);
        c.weighty=1;c.fill=GridBagConstraints.BOTH;
        form.add(pickerScroll,c);c.gridy++;
        c.weighty=0;c.fill=GridBagConstraints.HORIZONTAL;

        JLabel label=new JLabel(I18n.t("给它起个名字"));
        label.setLabelFor(name);label.setForeground(ink);label.setFont(Cabin.font(Font.BOLD,13f));
        c.insets=new Insets(2,0,5,0);
        form.add(label,c);c.gridy++;

        name.setFont(Cabin.font(Font.PLAIN,15f));
        name.setBackground(new Color(255,252,243));name.setForeground(ink);name.setCaretColor(ink);
        name.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Cabin.BORDER,1,true),
                BorderFactory.createEmptyBorder(7,11,7,11)));
        c.insets=new Insets(0,0,0,0);
        form.add(name,c);c.gridy++;

        adopt.setUI(new javax.swing.plaf.basic.BasicButtonUI(){
            @Override protected void paintText(Graphics g,AbstractButton button,Rectangle bounds,String text){
                if(button.isEnabled()){super.paintText(g,button,bounds,text);return;}
                g.setColor(Cabin.DISABLED_FG);
                g.drawString(text,bounds.x,bounds.y+g.getFontMetrics().getAscent());
            }
        });
        adopt.setOpaque(false);adopt.setContentAreaFilled(false);
        adopt.setBackground(accent);adopt.setForeground(Color.WHITE);adopt.setFont(Cabin.font(Font.BOLD,15f));
        adopt.setBorder(BorderFactory.createEmptyBorder(11,0,11,0));
        JPanel buttonRow=new JPanel(new BorderLayout()){
            protected void paintComponent(Graphics raw){
                Graphics2D g=(Graphics2D)raw.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(adopt.isEnabled()?accent:Cabin.DISABLED_BG);
                g.fillRoundRect(0,0,getWidth(),getHeight(),14,14);
                g.dispose();
            }
        };
        buttonRow.setOpaque(false);buttonRow.add(adopt);
        c.insets=new Insets(10,0,0,0);
        form.add(buttonRow,c);

        Runnable refreshSelection=()->{
            if(selectedPack==null && !packs.isEmpty()) selectedPack=packs.get(0);
            Properties p=selectedPack;
            if(p==null)return;
            dog=new Dog(p);
            String role=p.getProperty("role",isImportedPack(p)?"外部导入":"伙伴");
            heading.setText(I18n.t(p.getProperty("name"))+" · "+I18n.t(role));
            String desc=p.getProperty("description",p.getProperty("bio",""));
            bio.setText(I18n.t(desc));
            String selId=p.getProperty("id","");
            for(var entry:cardButtons.entrySet()){
                boolean isSel=entry.getKey().equals(selId);
                JToggleButton btn=entry.getValue();
                btn.setSelected(isSel);
                btn.setBackground(isSel?Cabin.selected():Cabin.card());
                btn.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(isSel?accent:Cabin.rule(),isSel?2:1,true),
                        new EmptyBorder(4,4,4,4)));
            }
            portrait.repaint();
        };

        Runnable[] rebuildGridRef=new Runnable[1];
        rebuildGridRef[0]=()->{
            sectionsHost.removeAll();
            cardButtons.clear();

            List<Properties> original=new ArrayList<>();
            List<Properties> imported=new ArrayList<>();
            for(Properties p:packs){
                if(isImportedPack(p)) imported.add(p);
                else original.add(p);
            }

            // Group 1: Original designed pets
            sectionsHost.add(buildSectionHeader(I18n.t("原创工位伙伴（全动作互动）"),null));
            sectionsHost.add(buildPetGrid(original,refreshSelection));
            sectionsHost.add(Box.createVerticalStrut(10));

            // Group 2: External imported (Petdex) pets + direct import button right in Adoption!
            JButton importBtn=new JButton(I18n.t("+ 导入 Petdex 宠物…"));
            Cabin.styleButton(importBtn);
            importBtn.setFont(Cabin.font(Font.PLAIN,11.5f));
            importBtn.addActionListener(ev->{
                Window ownerWin=SwingUtilities.getWindowAncestor(this);
                PetdexBrowserDialog browser=new PetdexBrowserDialog(ownerWin,packs,newPack->{
                    thumbCache.remove(newPack.getProperty("id"));
                    selectedPack=newPack;
                    rebuildGridRef[0].run();
                    refreshSelection.run();
                });
                browser.setVisible(true);
            });
            sectionsHost.add(buildSectionHeader(I18n.t("外部导入伙伴（Petdex 社区）"),importBtn));
            if(imported.isEmpty()){
                JLabel empty=new JLabel(I18n.t("暂未导入外部宠物，点右上角「+ 导入 Petdex 宠物…」可浏览 5,000+ 只社区宠物。"));
                empty.setFont(Cabin.font(Font.PLAIN,12f));
                empty.setForeground(Cabin.MUTED);
                empty.setBorder(new EmptyBorder(6,10,10,10));
                empty.setAlignmentX(LEFT_ALIGNMENT);
                sectionsHost.add(empty);
            }else{
                sectionsHost.add(buildPetGrid(imported,refreshSelection));
            }
            sectionsHost.add(Box.createVerticalStrut(6));
            sectionsHost.revalidate();
            sectionsHost.repaint();
            refreshSelection.run();
        };

        Runnable refreshLanguage=()->{
            title.setText(I18n.t(headingTitle));
            title.setFont(Cabin.font(Font.BOLD,22f));
            heading.setFont(Cabin.font(Font.BOLD,19f));
            bio.setFont(Cabin.font(Font.PLAIN,13f));
            adopt.setText(I18n.t("领养它"));
            adopt.setFont(Cabin.font(Font.BOLD,15f));
            String s=name.getText().strip();
            label.setText(s.length()>24?I18n.t("名字最多 24 个字符"):I18n.t("给它起个名字"));
            label.setFont(Cabin.font(Font.BOLD,13f));
            name.setFont(Cabin.font(Font.PLAIN,15f));
            langBox.setFont(Cabin.font(Font.PLAIN,12f));
            langBox.setToolTipText(I18n.t("语言"));
            rebuildGridRef[0].run();
            revalidate();
            repaint();
        };
        langBox.addActionListener(e->{
            I18n.Lang picked=(I18n.Lang)langBox.getSelectedItem();
            if(picked!=null&&picked!=I18n.language()){
                I18n.persistChoice(Pup.home,null,picked);
            }
        });
        I18n.addListener(refreshLanguage);
        rebuildGridRef[0].run();

        adopt.setEnabled(false);
        name.getDocument().addDocumentListener(new DocumentListener(){
            void update(){
                String s=name.getText().strip();
                adopt.setEnabled(!s.isEmpty()&&s.length()<=24);
                label.setText(s.length()>24?I18n.t("名字最多 24 个字符"):I18n.t("给它起个名字"));
                buttonRow.repaint();
            }
            public void insertUpdate(DocumentEvent e){update();}
            public void removeUpdate(DocumentEvent e){update();}
            public void changedUpdate(DocumentEvent e){update();}
        });
        adopt.addActionListener(e->{
            if(selectedPack!=null)submit.accept(selectedPack,name.getText().strip());
        });

        javax.swing.Timer animation=new javax.swing.Timer(90,e->portrait.repaint());
        addHierarchyListener(e->{
            if(isShowing())animation.start();
            else {
                animation.stop();
                I18n.removeListener(refreshLanguage);
            }
        });
    }

    private static boolean isImportedPack(Properties p){
        String id=p.getProperty("id","");
        return id.startsWith("petdex:");
    }

    private JPanel buildSectionHeader(String text, JButton rightAction){
        JPanel row=new JPanel(new BorderLayout(8,0));
        row.setOpaque(false);
        row.setBorder(new EmptyBorder(8,10,4,10));
        row.setAlignmentX(LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE,36));
        JLabel lbl=new JLabel(text);
        lbl.setFont(Cabin.font(Font.BOLD,12.5f));
        lbl.setForeground(Cabin.INK);
        row.add(lbl,BorderLayout.WEST);
        if(rightAction!=null) row.add(rightAction,BorderLayout.EAST);
        return row;
    }

    private JPanel buildPetGrid(List<Properties> list, Runnable refreshSelection){
        JPanel grid=new JPanel(new GridLayout(0,3,8,8));
        grid.setOpaque(false);
        grid.setBorder(new EmptyBorder(2,10,4,10));
        grid.setAlignmentX(LEFT_ALIGNMENT);
        for(Properties p:list){
            String id=p.getProperty("id","");
            Icon icon=thumbCache.computeIfAbsent(id,k->thumbnail(p));
            JToggleButton btn=new JToggleButton(I18n.t(p.getProperty("name")),icon);
            btn.setHorizontalAlignment(SwingConstants.CENTER);
            btn.setHorizontalTextPosition(SwingConstants.CENTER);
            btn.setVerticalTextPosition(SwingConstants.BOTTOM);
            btn.setIconTextGap(3);
            btn.setFocusPainted(false);
            btn.setOpaque(true);
            btn.setContentAreaFilled(true);
            btn.setFont(Cabin.font(Font.PLAIN,12f));
            btn.setForeground(ink);
            btn.setPreferredSize(new Dimension(118,88));
            btn.addActionListener(e->{
                selectedPack=p;
                refreshSelection.run();
            });
            cardButtons.put(id,btn);
            grid.add(btn);
        }
        // Keep row alignment clean if fewer than 3 items
        int rem=list.size()%3;
        if(rem!=0){
            for(int i=0;i<3-rem;i++){
                JPanel spacer=new JPanel();
                spacer.setOpaque(false);
                grid.add(spacer);
            }
        }
        return grid;
    }

    private static Icon thumbnail(Properties pack){
        BufferedImage image=new BufferedImage(62,56,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING,RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.scale(0.36,0.36);
        new Dog(pack).draw(g,Action.GUARD,0,0,null,null,Cabin.theme());
        g.dispose();
        return new ImageIcon(image);
    }
}
