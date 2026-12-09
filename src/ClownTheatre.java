import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import javax.swing.*;

final class ClownTheatre extends JPanel {
    private final Dog dog;
    private final long started=System.nanoTime();
    private double pull,amplitude,hit=-10,gripX;
    private boolean holding;
    private int taps;
    private String name;
    private final Timer clock=new Timer(25,e->repaint());
    private double seconds(){return (System.nanoTime()-started)/1e9;}

    ClownTheatre(Pup p){
        dog=new Dog(p.pack);name=p.data.getProperty("clownName","加班伯爵");
        setPreferredSize(new Dimension(520,255));
        var mouse=new MouseAdapter(){
            public void mousePressed(MouseEvent e){
                if(!SwingUtilities.isLeftMouseButton(e)||Math.abs(e.getX()-getWidth()*.57)>68||
                        e.getY()<getHeight()-205||e.getY()>getHeight()-20)return;
                holding=true;gripX=e.getX();pull=0;
            }
            public void mouseDragged(MouseEvent e){if(holding)pull=Math.max(-1,Math.min(1,(e.getX()-gripX)/80));}
            public void mouseReleased(MouseEvent e){
                if(!holding)return;holding=false;amplitude=Math.abs(pull)>.08?pull:.65;
                hit=seconds();pull=0;taps++;repaint();
            }
        };
        addMouseListener(mouse);addMouseMotionListener(mouse);
    }
    static void open(Pup p){
        JDialog d=new JDialog(p.frame,"木偶剧场",false);
        var stage=new ClownTheatre(p);
        var page=new JPanel(new BorderLayout());page.add(stage);
        var tools=new JPanel(new FlowLayout());tools.add(new JLabel("点点木偶敲一下，拖动松手看它摇摆"));
        JButton edit=new JButton("改艺名");tools.add(edit);page.add(tools,BorderLayout.SOUTH);
        edit.addActionListener(e->{
            String s=Cabin.prompt(d,"给木偶起艺名","艺名（最多 16 个字）",stage.name);
            if(s!=null&&!s.isBlank()&&s.strip().codePointCount(0,s.strip().length())<=16){
                stage.name=s.strip();p.data.setProperty("clownName",stage.name);p.save();stage.repaint();
            }
        });
        d.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);d.setContentPane(Cabin.frame("木屋解压剧场",page));
        d.pack();d.setLocationRelativeTo(p.frame);d.setVisible(true);
    }
    public void addNotify(){super.addNotify();clock.start();}
    public void removeNotify(){clock.stop();super.removeNotify();}
    protected void paintComponent(Graphics raw){
        super.paintComponent(raw);Graphics2D g=(Graphics2D)raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        int w=getWidth(),h=getHeight(),cx=(int)(w*.57),floor=h-26;
        g.setPaint(new GradientPaint(0,0,new Color(241,220,178),0,h,Cabin.PAPER));g.fillRect(0,0,w,h);
        g.setColor(new Color(133,85,52));g.fillRect(0,floor,w,26);
        g.setColor(Cabin.INK);g.setFont(Cabin.font(Font.BOLD,18));g.drawString(name,18,30);
        double age=seconds()-hit,kick=Math.exp(-3*age);
        double lean=holding?pull:amplitude*kick*Math.cos(age*15);
        Graphics2D doll=(Graphics2D)g.create();doll.translate(cx,floor);doll.rotate(lean*.65);
        doll.setColor(new Color(97,56,44));doll.fillOval(-46,-14,40,16);doll.fillOval(6,-14,40,16);
        doll.setColor(Cabin.MOSS);doll.fillRoundRect(-34,-99,68,91,30,35);
        doll.setColor(Cabin.LINEN);doll.fillRect(-18,-90,7,57);doll.fillRect(11,-90,7,57);
        doll.setColor(new Color(165,71,49));doll.fillOval(-45,-143,31,42);doll.fillOval(14,-143,31,42);
        doll.setColor(new Color(255,228,187));doll.fillOval(-29,-153,58,64);
        doll.setColor(Cabin.INK);doll.fillOval(-14,-131,6,8);doll.fillOval(9,-131,6,8);doll.drawArc(-14,-123,28,22,195,150);
        doll.setColor(new Color(200,58,42));doll.fillOval(-7,-123,15,14);
        int fly=(int)(45*kick*Math.abs(Math.sin(age*10)));
        doll.setColor(Cabin.INK);doll.fillRoundRect(-22,-172-fly,44,28,7,7);doll.fillOval(-32,-151-fly,64,10);
        doll.setColor(Cabin.PAPER);doll.fillRect(13,-79,75,37);doll.setColor(Cabin.INK);doll.setFont(Cabin.font(Font.PLAIN,14));doll.drawString("再改一版",20,-56);doll.dispose();
        if(age<.42){
            Graphics2D hammer=(Graphics2D)g.create();hammer.translate(cx+52,floor-175);hammer.rotate(-.6+age);
            hammer.setColor(Cabin.INK);hammer.fillRoundRect(0,0,8,65,7,7);hammer.setColor(new Color(197,92,59));hammer.fillRoundRect(-18,-10,45,23,10,10);hammer.dispose();
        }
        boolean chase=taps>0&&taps%3==0&&age<2;
        int x=chase?(int)(30+85*Math.sin(Math.PI*age/2)):30;
        Graphics2D pup=(Graphics2D)g.create();pup.translate(x,floor-91);pup.scale(.66,.66);
        dog.draw(pup,chase?Action.RUN:Action.GUARD,seconds(),1);pup.dispose();
        if(chase){g.setColor(Color.WHITE);g.fillRect(x+85,floor-52,24,18);}
        g.dispose();
    }
}
