import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicMenuItemUI;

final class PetMenu extends JPopupMenu {
    private static final Color LINE=new Color(223,234,225);
    private static final Color MUTED=new Color(81,101,92);
    private static final Color HIGHLIGHT=new Color(229,242,230);

    PetMenu(Pup pet){
        setBackground(Adoption.paper);
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINE),new EmptyBorder(6,6,6,6)));
        JPanel status=new JPanel(new BorderLayout(0,9));
        status.setBackground(Adoption.paper);
        status.setBorder(new EmptyBorder(9,9,10,9));

        JPanel header=new JPanel(new BorderLayout(12,0));
        header.setOpaque(false);
        JLabel title=new JLabel(pet.title);
        title.setForeground(Adoption.ink);
        title.setFont(title.getFont().deriveFont(Font.BOLD,16f));
        header.add(title,BorderLayout.WEST);
        JLabel action=new JLabel("正在"+pet.action,SwingConstants.RIGHT);
        action.setForeground(MUTED);
        header.add(action,BorderLayout.CENTER);
        status.add(header,BorderLayout.NORTH);

        JPanel meters=new JPanel(new GridLayout(1,3,10,0));
        meters.setOpaque(false);
        meters.add(meter("饱食",pet.food,100,new Color(164,107,65)));
        meters.add(meter("心情",pet.mood,100,new Color(63,126,104)));
        meters.add(meter("精力",pet.energy,100,new Color(69,113,144)));
        status.add(meters,BorderLayout.CENTER);
        add(status);

        add(item("陪它玩球",pet::play));
        add(item("让它午休",()->pet.act("打盹","到点午休。",25)));
        add(item("听心里话",()->{pet.say(pet.line("idle"));pet.services.think();}));
        add(item("喂食说明",pet::feed));
        add(item("写信",pet::writeLetter));
        addSeparator();
        JMenu settings=new JMenu("设置");
        settings.setForeground(Adoption.ink);
        settings.setBorder(new EmptyBorder(7,10,7,10));
        settings.getPopupMenu().setBackground(Adoption.paper);
        settings.add(item(pet.weather.enabled?"关闭定位与天气":"开启定位与天气（IP 估算城市）",()->{pet.weather.toggle();pet.save();}));
        JMenu christmas=new JMenu("圣诞氛围");
        ButtonGroup choices=new ButtonGroup();
        for(Christmas mode:Christmas.values()){
            JRadioButtonMenuItem choice=new JRadioButtonMenuItem(mode.label,pet.christmas()==mode);
            choice.addActionListener(e->pet.setChristmas(mode));
            choices.add(choice);
            christmas.add(choice);
        }
        settings.add(christmas);
        PetNetwork net=pet.services.network;
        if(net!=null){
            settings.add(item(net.visible?"关闭串门":"开启局域网串门",net::toggle));
            add(item("附近的宠物",()->NearbyPets.open(pet)));
            int version=net.updates.version(PetUpdates.Kind.APP);
            if(version>net.updates.active)add(item("升级到版本 "+version,pet::applyUpdate));
        }
        settings.add(item(pet.services.web==null?"打开调试网页":"关闭调试服务",pet.services::toggleWeb));
        add(settings);
        add(item("下班退出",()->{pet.save();System.exit(0);}));
    }

    private static JPanel meter(String label,int value,int full,Color color){
        JPanel meter=new JPanel(new BorderLayout(0,5));
        meter.setOpaque(false);
        JLabel caption=new JLabel(label+" "+value);
        caption.setForeground(MUTED);
        caption.setFont(caption.getFont().deriveFont(12f));
        meter.add(caption,BorderLayout.NORTH);
        JComponent track=new JComponent(){
            @Override protected void paintComponent(Graphics graphics){
                Graphics2D g=(Graphics2D)graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                int width=getWidth(),height=getHeight();
                g.setColor(LINE);
                g.fill(new RoundRectangle2D.Double(0,0,width,height,height,height));
                g.setColor(color);
                g.fill(new RoundRectangle2D.Double(0,0,width*Math.min(value,full)/(double)full,height,height,height));
                g.dispose();
            }
        };
        track.setPreferredSize(new Dimension(62,5));
        meter.add(track,BorderLayout.CENTER);
        return meter;
    }

    private static JMenuItem item(String label,Runnable action){
        JMenuItem item=new JMenuItem(label);
        item.setUI(new BasicMenuItemUI(){
            @Override protected void installDefaults(){
                super.installDefaults();
                selectionBackground=HIGHLIGHT;
                selectionForeground=Adoption.ink;
            }
        });
        item.setOpaque(true);
        item.setBackground(Adoption.paper);
        item.setForeground(Adoption.ink);
        item.setBorder(new EmptyBorder(7,10,7,10));
        item.addActionListener(e->action.run());
        return item;
    }
}
