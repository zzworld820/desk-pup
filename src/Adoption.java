import java.awt.*;
import java.util.List;
import java.util.Properties;
import java.util.function.BiConsumer;
import javax.swing.*;
import javax.swing.event.*;

class Adoption extends JPanel {
    static final Color paper=new Color(251,252,248), ink=new Color(40,63,55), green=new Color(48,112,88);
    final JButton adopt=new JButton("带它回家");
    final JTextField name=new JTextField();
    Dog dog;
    Adoption(List<Properties> packs,BiConsumer<Properties,String> submit){
        setBackground(paper);
        setLayout(new BorderLayout(0,18));
        setBorder(BorderFactory.createEmptyBorder(22,24,24,24));
        JComboBox<String> choices=new JComboBox<>(packs.stream().map(p->p.getProperty("name")+" · "+p.getProperty("role")).toArray(String[]::new));
        JPanel portrait=new JPanel(){
            protected void paintComponent(Graphics raw){
                super.paintComponent(raw);
                Graphics2D g=(Graphics2D)raw.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                int w=getWidth(),h=getHeight();
                g.setColor(new Color(229,241,226));g.fillRoundRect(0,0,w,h,30,30);
                g.clip(new java.awt.geom.RoundRectangle2D.Double(0,0,w,h,30,30));
                g.setColor(new Color(255,240,193));g.fillOval(w-97,16,48,48);
                g.setColor(new Color(206,227,202));g.fillOval(-55,h-47,w+80,100);
                g.setColor(new Color(181,211,184));g.fillOval(w/2,h-31,w,70);
                g.translate((w-Dog.DISPLAY_WIDTH)/2,h-Dog.DISPLAY_HEIGHT-9);
                dog.draw(g,"值班",System.nanoTime()/1e9,0);g.dispose();
            }
        };
        portrait.setOpaque(false);portrait.setPreferredSize(new Dimension(350,192));add(portrait,BorderLayout.NORTH);
        JPanel form=new JPanel(new GridBagLayout());form.setOpaque(false);add(form);
        GridBagConstraints c=new GridBagConstraints();c.gridx=0;c.weightx=1;c.fill=GridBagConstraints.HORIZONTAL;c.gridy=0;
        JLabel heading=new JLabel();heading.setForeground(ink);heading.setFont(heading.getFont().deriveFont(Font.BOLD,24f));
        form.add(heading,c);c.gridy++;
        JTextArea bio=new JTextArea(2,22);bio.setOpaque(false);bio.setEditable(false);bio.setFocusable(false);bio.setLineWrap(true);bio.setWrapStyleWord(true);bio.setForeground(new Color(81,101,92));bio.setFont(heading.getFont().deriveFont(Font.PLAIN,14f));
        c.insets=new Insets(6,0,0,0);form.add(bio,c);c.gridy++;
        if(packs.size()>1){form.add(choices,c);c.gridy++;}
        JLabel label=new JLabel("给它起个名字");label.setLabelFor(name);label.setForeground(ink);
        c.insets=new Insets(16,0,6,0);form.add(label,c);c.gridy++;
        name.setFont(name.getFont().deriveFont(16f));name.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(new Color(160,184,168),1,true),BorderFactory.createEmptyBorder(8,12,8,12)));
        c.insets=new Insets(0,0,0,0);form.add(name,c);c.gridy++;
        adopt.setUI(new javax.swing.plaf.basic.BasicButtonUI());adopt.setOpaque(false);adopt.setContentAreaFilled(false);
        adopt.setBackground(green);adopt.setForeground(Color.WHITE);adopt.setFont(label.getFont().deriveFont(Font.BOLD,15f));
        adopt.setBorder(BorderFactory.createEmptyBorder(12,0,12,0));
        JPanel buttonRow=new JPanel(new BorderLayout()){
            protected void paintComponent(Graphics raw){Graphics2D g=(Graphics2D)raw.create();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);g.setColor(adopt.isEnabled()?green:new Color(214,225,214));g.fillRoundRect(0,0,getWidth(),getHeight(),16,16);g.dispose();}
        };buttonRow.setOpaque(false);buttonRow.add(adopt);
        c.insets=new Insets(12,0,0,0);form.add(buttonRow,c);
        Runnable refresh=()->{Properties p=packs.get(choices.getSelectedIndex());dog=new Dog(p);heading.setText("认识一下，"+p.getProperty("name"));bio.setText(p.getProperty("description"));portrait.repaint();};
        refresh.run();choices.addActionListener(e->refresh.run());
        adopt.setEnabled(false);
        name.getDocument().addDocumentListener(new DocumentListener(){
            void update(){String s=name.getText().strip();adopt.setEnabled(!s.isEmpty()&&s.length()<=24);label.setText(s.length()>24?"名字最多 24 个字符":"给它起个名字");buttonRow.repaint();}
            public void insertUpdate(DocumentEvent e){update();}public void removeUpdate(DocumentEvent e){update();}public void changedUpdate(DocumentEvent e){update();}
        });
        adopt.addActionListener(e->submit.accept(packs.get(choices.getSelectedIndex()),name.getText().strip()));
        Timer animation=new Timer(90,e->portrait.repaint());
        addHierarchyListener(e->{if(isShowing())animation.start();else animation.stop();});
    }
}
