import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Properties;
import java.util.function.BiConsumer;
import javax.swing.*;
import javax.swing.event.*;

class Adoption extends JPanel {
    // One palette across the app: the adoption screen shares the cabin's paper, ink and moss.
    static final Color paper=Cabin.PAPER, ink=Cabin.INK, green=Cabin.MOSS;
    final JButton adopt=new JButton(I18n.t("领养它"));
    final JTextField name=new JTextField();
    Dog dog;
    Adoption(List<Properties> packs,BiConsumer<Properties,String> submit){
        this(packs,"领养流浪宠物",0,submit);
    }
    Adoption(List<Properties> packs,String headingTitle,int initialIndex,BiConsumer<Properties,String> submit){
        boolean christmas=Cabin.isChristmas();
        Color bgPaper=Cabin.paper(), accent=Cabin.accent();
        setBackground(bgPaper);
        setLayout(new BorderLayout(0,18));
        setBorder(christmas
                ?BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Christmas.CRIMSON_DARK,3),
                        BorderFactory.createEmptyBorder(19,21,21,21))
                :BorderFactory.createEmptyBorder(22,24,24,24));
        DefaultListModel<String> choiceModel=new DefaultListModel<>();
        for(Properties p:packs)choiceModel.addElement(I18n.t(p.getProperty("name")));
        JList<String> choices=new JList<>(choiceModel);
        Icon[] thumbnails=packs.stream().map(Adoption::thumbnail).toArray(Icon[]::new);
        choices.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        choices.setLayoutOrientation(JList.HORIZONTAL_WRAP);
        choices.setVisibleRowCount(1);
        choices.setFixedCellWidth(114);
        choices.setFixedCellHeight(86);
        choices.setBackground(bgPaper);
        choices.getAccessibleContext().setAccessibleName(I18n.t(headingTitle));
        choices.setCellRenderer(new DefaultListCellRenderer(){
            @Override public Component getListCellRendererComponent(JList<?> list,Object value,int index,
                                                                    boolean selected,boolean focused){
                super.getListCellRendererComponent(list,value,index,selected,focused);
                setIcon(thumbnails[index]);
                setHorizontalAlignment(CENTER);
                setHorizontalTextPosition(CENTER);
                setVerticalTextPosition(BOTTOM);
                setIconTextGap(1);
                setFont(Cabin.font(Font.PLAIN,12f));
                setForeground(ink);
                setBackground(selected?Cabin.selected():bgPaper);
                setBorder(BorderFactory.createLineBorder(selected?accent:Cabin.rule(),1,true));
                return this;
            }
        });
        choices.setSelectedIndex(Math.max(0,Math.min(initialIndex,packs.size()-1)));
        JLabel title=new JLabel(I18n.t(headingTitle));
        title.setForeground(christmas?Christmas.CRIMSON_DARK:ink);
        title.setFont(Cabin.font(Font.BOLD,24f));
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
            private java.awt.image.BufferedImage frameBuf;

            protected void paintComponent(Graphics raw){
                int w=getWidth(),h=getHeight();
                if(w<=0||h<=0)return;
                java.awt.geom.AffineTransform tx=((Graphics2D)raw).getTransform();
                double sx=Math.max(1.0,tx.getScaleX()),sy=Math.max(1.0,tx.getScaleY());
                int bw=Math.max(1,(int)Math.ceil(w*sx)),bh=Math.max(1,(int)Math.ceil(h*sy));
                if(frameBuf==null||frameBuf.getWidth()!=bw||frameBuf.getHeight()!=bh){
                    frameBuf=new java.awt.image.BufferedImage(bw,bh,java.awt.image.BufferedImage.TYPE_INT_ARGB);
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
                    g.setColor(new Color(244,232,203));g.fillRoundRect(0,0,w,h,30,30);
                    g.clip(new java.awt.geom.RoundRectangle2D.Double(0,0,w,h,30,30));
                    g.setColor(new Color(252,222,158));g.fillOval(w-97,16,48,48);
                    g.setColor(new Color(214,210,168));g.fillOval(-55,h-47,w+80,100);
                    g.setColor(new Color(186,190,140));g.fillOval(w/2,h-31,w,70);
                }
                g.translate((w-Dog.DISPLAY_WIDTH)/2,h-Dog.DISPLAY_HEIGHT-9);
                dog.draw(g,Action.GUARD,seconds,0,null,null,Cabin.theme());g.dispose();
                raw.drawImage(frameBuf,0,0,w,h,null);
            }
        };
        portrait.setOpaque(true);
        portrait.setBackground(Cabin.paper());
        portrait.setDoubleBuffered(true);
        portrait.setPreferredSize(new Dimension(350,176));
        JPanel preview=new JPanel(new BorderLayout(0,10));
        preview.setOpaque(false);
        preview.add(titleRow,BorderLayout.NORTH);
        preview.add(portrait,BorderLayout.CENTER);
        add(preview,BorderLayout.NORTH);
        JPanel form=new JPanel(new GridBagLayout());form.setOpaque(false);add(form);
        GridBagConstraints c=new GridBagConstraints();c.gridx=0;c.weightx=1;c.fill=GridBagConstraints.HORIZONTAL;c.gridy=0;
        JLabel heading=new JLabel();heading.setForeground(ink);heading.setFont(Cabin.font(Font.BOLD,22f));
        form.add(heading,c);c.gridy++;
        JTextArea bio=new JTextArea(2,22);bio.setOpaque(false);bio.setEditable(false);bio.setFocusable(false);bio.setLineWrap(true);bio.setWrapStyleWord(true);bio.setForeground(Cabin.MUTED);bio.setFont(Cabin.font(Font.PLAIN,14f));
        c.insets=new Insets(6,0,0,0);form.add(bio,c);c.gridy++;
        if(packs.size()>1){
            JScrollPane picker=new JScrollPane(choices,ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER,
                    packs.size()>3?ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED:ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
            picker.setBorder(BorderFactory.createEmptyBorder());
            picker.setPreferredSize(new Dimension(350,packs.size()>3?103:86));
            form.add(picker,c);c.gridy++;
        }
        JLabel label=new JLabel(I18n.t("给它起个名字"));label.setLabelFor(name);label.setForeground(ink);label.setFont(Cabin.font(Font.BOLD,13f));
        c.insets=new Insets(16,0,6,0);form.add(label,c);c.gridy++;
        name.setFont(Cabin.font(Font.PLAIN,16f));name.setBackground(new Color(255,252,243));name.setForeground(ink);name.setCaretColor(ink);name.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Cabin.BORDER,1,true),BorderFactory.createEmptyBorder(8,12,8,12)));
        c.insets=new Insets(0,0,0,0);form.add(name,c);c.gridy++;
        adopt.setUI(new javax.swing.plaf.basic.BasicButtonUI(){
            @Override protected void paintText(Graphics g,AbstractButton button,Rectangle bounds,String text){
                if(button.isEnabled()){
                    super.paintText(g,button,bounds,text);
                    return;
                }
                g.setColor(Cabin.DISABLED_FG);
                g.drawString(text,bounds.x,bounds.y+g.getFontMetrics().getAscent());
            }
        });
        adopt.setOpaque(false);adopt.setContentAreaFilled(false);
        adopt.setBackground(accent);adopt.setForeground(Color.WHITE);adopt.setFont(Cabin.font(Font.BOLD,15f));
        adopt.setBorder(BorderFactory.createEmptyBorder(12,0,12,0));
        JPanel buttonRow=new JPanel(new BorderLayout()){
            protected void paintComponent(Graphics raw){Graphics2D g=(Graphics2D)raw.create();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);g.setColor(adopt.isEnabled()?accent:Cabin.DISABLED_BG);g.fillRoundRect(0,0,getWidth(),getHeight(),16,16);g.dispose();}
        };buttonRow.setOpaque(false);buttonRow.add(adopt);
        c.insets=new Insets(12,0,0,0);form.add(buttonRow,c);
        Runnable refresh=()->{
            int index=choices.getSelectedIndex();
            if(index<0){
                choices.setSelectedIndex(0);
                return;
            }
            Properties p=packs.get(index);
            dog=new Dog(p);
            heading.setText(I18n.t(p.getProperty("name"))+" · "+I18n.t(p.getProperty("role")));
            bio.setText(I18n.t(p.getProperty("description")));
            portrait.repaint();
        };
        Runnable refreshLanguage=()->{
            title.setText(I18n.t(headingTitle));
            title.setFont(Cabin.font(Font.BOLD,24f));
            heading.setFont(Cabin.font(Font.BOLD,22f));
            bio.setFont(Cabin.font(Font.PLAIN,14f));
            adopt.setText(I18n.t("领养它"));
            adopt.setFont(Cabin.font(Font.BOLD,15f));
            String s=name.getText().strip();
            label.setText(s.length()>24?I18n.t("名字最多 24 个字符"):I18n.t("给它起个名字"));
            label.setFont(Cabin.font(Font.BOLD,13f));
            name.setFont(Cabin.font(Font.PLAIN,16f));
            langBox.setFont(Cabin.font(Font.PLAIN,12f));
            langBox.setToolTipText(I18n.t("语言"));
            for(int i=0;i<packs.size();i++)choiceModel.set(i,I18n.t(packs.get(i).getProperty("name")));
            choices.getAccessibleContext().setAccessibleName(I18n.t(headingTitle));
            refresh.run();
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
        refresh.run();
        choices.addListSelectionListener(e->{if(!e.getValueIsAdjusting())refresh.run();});
        adopt.setEnabled(false);
        name.getDocument().addDocumentListener(new DocumentListener(){
            void update(){String s=name.getText().strip();adopt.setEnabled(!s.isEmpty()&&s.length()<=24);label.setText(s.length()>24?I18n.t("名字最多 24 个字符"):I18n.t("给它起个名字"));buttonRow.repaint();}
            public void insertUpdate(DocumentEvent e){update();}public void removeUpdate(DocumentEvent e){update();}public void changedUpdate(DocumentEvent e){update();}
        });
        adopt.addActionListener(e->{
            int index=choices.getSelectedIndex();
            if(index>=0)submit.accept(packs.get(index),name.getText().strip());
        });
        Timer animation=new Timer(90,e->portrait.repaint());
        addHierarchyListener(e->{
            if(isShowing())animation.start();
            else{
                animation.stop();
                if(!isDisplayable())I18n.removeListener(refreshLanguage);
            }
        });
    }

    private static Icon thumbnail(Properties pack){
        var image=new BufferedImage(66,62,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=image.createGraphics();
        g.scale(.4,.4);
        new Dog(pack).draw(g,Action.GUARD,1,0,null,null,Cabin.theme());
        g.dispose();
        return new ImageIcon(image);
    }
}
