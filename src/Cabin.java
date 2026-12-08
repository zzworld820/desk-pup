import java.awt.*;
import javax.swing.*;
import javax.swing.border.*;

final class Cabin {
    static final Color PAPER=new Color(248,238,214), INK=new Color(67,48,32),
        MOSS=new Color(76,89,49), LINEN=new Color(228,214,184);
    private static final Image WINDOW=new ImageIcon(Cabin.class.getResource("/cabin-window.jpg")).getImage();

    static JPanel frame(String title,JComponent page){
        style(page);
        JPanel root=new JPanel(new BorderLayout());
        root.setBackground(LINEN);
        JPanel header=new JPanel(new BorderLayout()){
            @Override protected void paintComponent(Graphics graphics){
                super.paintComponent(graphics);
                graphics.drawImage(WINDOW,0,0,getWidth(),getHeight(),this);
            }
        };
        header.setPreferredSize(new Dimension(650,102));
        JPanel chapter=new JPanel(new FlowLayout(FlowLayout.LEFT,22,7));
        chapter.setBackground(PAPER);
        JLabel text=new JLabel(title);text.setForeground(INK);
        text.setFont(new Font(Font.SERIF,Font.BOLD,27));chapter.add(text);
        JPanel top=new JPanel(new BorderLayout());top.add(header);top.add(chapter,BorderLayout.SOUTH);
        root.add(top,BorderLayout.NORTH);root.add(page);
        root.setBorder(new LineBorder(new Color(111,78,48),3));
        return root;
    }
    static void style(Component c){
        c.setForeground(INK);
        if(c instanceof JPanel||c instanceof JList<?>||c instanceof JTextArea||c instanceof JViewport)c.setBackground(PAPER);
        if(c instanceof JButton b){
            b.setOpaque(true);b.setUI(new javax.swing.plaf.basic.BasicButtonUI());b.setContentAreaFilled(true);b.setBackground(LINEN);
            b.setBorder(new CompoundBorder(new LineBorder(new Color(172,151,111)),new EmptyBorder(5,9,5,9)));
        }
        if(c instanceof JCheckBox b)b.setOpaque(false);
        if(c instanceof Container group)for(Component child:group.getComponents())style(child);
    }
}
