import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.time.LocalDate;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicMenuItemUI;

final class PetMenu extends JPopupMenu {
    private static final Color LINE=Cabin.RULE;
    private static final Color STATUS_BG=Cabin.CARD;
    private static final Color MUTED=Cabin.MUTED;
    private static final Color HIGHLIGHT=Cabin.SELECTED;

    PetMenu(Pup pet){
        setBackground(Adoption.paper);
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINE),new EmptyBorder(6,6,6,6)));
        JPanel status=new JPanel(new BorderLayout(0,9));
        status.setBackground(STATUS_BG);
        status.setBorder(new EmptyBorder(11,11,12,11));

        JPanel header=new JPanel(new BorderLayout(12,0));
        header.setOpaque(false);
        JLabel title=new JLabel(pet.title);
        title.setForeground(Adoption.ink);
        title.setFont(Cabin.font(Font.BOLD,16f));
        header.add(title,BorderLayout.WEST);
        JLabel action=new JLabel("正在"+pet.action.label,SwingConstants.RIGHT);
        action.setForeground(MUTED);
        action.setFont(Cabin.font(Font.PLAIN,12f));
        header.add(action,BorderLayout.CENTER);
        JLabel companionship=new JLabel("陪伴第 "+pet.companionshipDay(LocalDate.now())+" 天  ·  "+WorkdayRhythm.countdownText(pet,java.time.LocalTime.now()));
        companionship.setForeground(MUTED);
        companionship.setFont(Cabin.font(Font.PLAIN,12f));
        companionship.setBorder(new EmptyBorder(3,0,0,0));
        header.add(companionship,BorderLayout.SOUTH);
        status.add(header,BorderLayout.NORTH);

        JPanel meters=new JPanel(new GridLayout(3,1,0,5));
        meters.setOpaque(false);
        meters.add(meter(Metric.FOOD,pet.food));
        meters.add(meter(Metric.MOOD,pet.mood));
        meters.add(meter(Metric.ENERGY,pet.energy));
        status.add(meters,BorderLayout.CENTER);
        boolean hasHome=Pup.HOME_ENABLED && pet.hasHome();
        if(Pup.HOME_ENABLED){
            JButton home=styledAction(hasHome?"打开小狗的家":"给小狗建个家");
            home.addActionListener(e->{
                MenuSelectionManager.defaultManager().clearSelectedPath();
                if(hasHome)pet.openHome();
                else pet.createHome();
            });
            JPanel homeActions=new JPanel(new GridLayout(1,0,5,0));
            homeActions.setOpaque(false);
            homeActions.add(home);
            if(pet.canGoHome()){
                JButton goHome=styledAction("回家");
                goHome.addActionListener(e->{
                    MenuSelectionManager.defaultManager().clearSelectedPath();
                    pet.goHome();
                });
                homeActions.add(goHome);
            }
            status.add(homeActions,BorderLayout.SOUTH);
        }
        add(status);

        add(Box.createVerticalStrut(5));
        PetNetwork net=pet.services.network;
        if(net!=null){
            int version=net.updates.version(PetUpdates.Kind.APP);
            if(version>net.updates.active)add(item("升级到版本 "+version,pet::applyUpdate));
        }
        // Letters, mailbox and neighbours live together so the top level stays short.
        JMenu games=new JMenu("娱乐");
        styleSubmenu(games);
        games.add(item("暴打老板 · 解压剧场",()->ClownTheatre.open(pet)));
        games.add(item("电子木鱼 · 赛博积德",()->ZenToys.openWoodFish(pet)));
        games.add(item("无限捏泡泡纸",()->ZenToys.openBubbleWrap(pet)));
        add(games);
        JMenu social=new JMenu("串门与信件");
        styleSubmenu(social);
        if(net!=null)social.add(item("附近的宠物",()->NearbyPets.open(pet)));
        social.add(item("写信",pet::writeLetter));
        social.add(item("邮件目录",pet::openMailDirectory));
        if(net!=null){
            social.add(divider());
            social.add(item(net.visible?"关闭局域网串门":"开启局域网串门",net::toggle));
        }
        add(social);
        JMenu clipMenu=pet.clipHistory.menu();
        styleSubmenu(clipMenu);
        add(clipMenu);
        add(item("互动指南",()->showGuide(pet)));
        JMenu settings=new JMenu("设置");
        styleSubmenu(settings);
        settings.add(item("工位作息提醒…",()->WorkdayRhythm.configure(pet)));
        settings.add(item(SoundEffects.enabled()?"关闭轻音效":"开启轻音效",()->{
            boolean next=!SoundEffects.enabled();
            SoundEffects.setEnabled(next);
            pet.data.setProperty("soundEnabled",String.valueOf(next));
            pet.save();
            if(next)SoundEffects.play(SoundEffects.Clip.CHIME);
        }));
        settings.add(item(pet.weather.enabled?"关闭定位与天气":"开启定位与天气（IP 估算城市）",()->{pet.weather.toggle();pet.save();}));
        if(AutoStart.supported())settings.add(autoStartItem(pet));
        settings.add(item("导出小狗迁移包",()->{pet.save();PetMigration.choose(pet.frame,false);}));
        if(hasHome)settings.add(item("修复小狗家的桌面快捷方式",pet::createHome));
        settings.add(divider());
        JMenuItem currentVersion=new JMenuItem("当前版本  "+Pup.VERSION);
        currentVersion.setEnabled(false);
        currentVersion.setFont(Cabin.font(Font.PLAIN,12f));
        currentVersion.setBackground(Adoption.paper);
        currentVersion.setBorder(new EmptyBorder(7,10,7,10));
        settings.add(currentVersion);
        add(settings);
        add(divider());
        JMenuItem exit=item("下班退出",()->{pet.save();System.exit(0);});
        exit.setForeground(MUTED);
        add(exit);
    }

    private static JComponent divider(){
        JPanel divider=new JPanel();
        divider.setBackground(LINE);
        divider.setPreferredSize(new Dimension(1,1));
        divider.setMaximumSize(new Dimension(Integer.MAX_VALUE,1));
        return divider;
    }

    private static JButton styledAction(String text){
        JButton b=new JButton(text);
        Cabin.styleButton(b);
        b.setBackground(Adoption.paper);
        b.setForeground(Adoption.ink);
        b.setFont(Cabin.font(Font.PLAIN,12f));
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(LINE,1,true),new EmptyBorder(4,8,4,8)));
        return b;
    }

    private static void styleSubmenu(JMenu menu){
        menu.setOpaque(true);
        menu.setBackground(Adoption.paper);
        menu.setForeground(Adoption.ink);
        menu.setFont(Cabin.font(Font.PLAIN,13f));
        menu.setBorder(new EmptyBorder(7,10,7,10));
        menu.getPopupMenu().setBackground(Adoption.paper);
        menu.getPopupMenu().setBorder(BorderFactory.createLineBorder(LINE));
    }

    private static void showGuide(Pup pet){
        String[][] rows={
                {"靠近 / 移动光标","歪头，视线跟随光标"},
                {"双击或来回抚摸头部","眯眼、摇尾巴，积累亲密度"},
                {"双击身体","抛球、追球并叼回来"},
                {"单击前爪","左爪、右爪或双爪击掌"},
                {"单击鼻尖","吹泡泡（可点破）"},
                {"滚动鼠标滚轮","原地蹦跶"},
                {"拖出帽子或围巾","小狗跑去捡起并重新戴好"},
                {"按住部位拖动","带着小狗移动，松开后站稳"},
                {"拖入文件或文件夹","投喂饱食度（文件会移入回收站）"}
        };
        JPanel list=new JPanel(new GridLayout(0,1,0,6));
        list.setOpaque(false);
        for(String[] r:rows){
            JPanel row=new JPanel(new BorderLayout(12,0));
            row.setOpaque(false);
            row.setBorder(BorderFactory.createMatteBorder(0,0,1,0,new Color(224,210,180)));
            JLabel left=new JLabel(r[0]);
            left.setFont(Cabin.font(Font.BOLD,13f));
            left.setForeground(Cabin.INK);
            JLabel right=new JLabel(r[1]);
            right.setFont(Cabin.font(Font.PLAIN,13f));
            right.setForeground(Cabin.MUTED);
            row.add(left,BorderLayout.WEST);
            row.add(right,BorderLayout.EAST);
            list.add(row);
        }
        JScrollPane scroll=new JScrollPane(list);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        Cabin.showInfo(pet.frame,"工位小狗互动指南",scroll,470,450);
    }

    private static JMenuItem autoStartItem(Pup pet){
        var choice=new JCheckBoxMenuItem("登录后自动启动");
        choice.setForeground(Adoption.ink);
        try{
            choice.setSelected(AutoStart.enabled());
        }catch(java.io.IOException|LinkageError failure){
            choice.setEnabled(false);
            choice.setToolTipText("暂时无法读取系统登录项");
        }
        choice.addActionListener(e->{
            boolean enable=choice.isSelected();
            try{
                AutoStart.setEnabled(enable);
                pet.say(enable?"下次登录我会自己来。":"好，下次你来开门。");
            }catch(java.io.IOException|LinkageError failure){
                choice.setSelected(!enable);
                pet.say("暂时没能更改自动启动。");
                System.err.println(failure.getMessage());
            }
        });
        return choice;
    }

    private enum Metric {
        FOOD("饱食度",new Color(164,107,65),"拖文件或文件夹给小狗，它就会吃饱。投喂的东西会进回收站。"),
        MOOD("心情",new Color(96,112,58),"摸摸头、陪小狗互动，它的心情会变好。"),
        ENERGY("精力",new Color(84,110,128),null);

        final String label;
        final Color color;
        final String hint;

        Metric(String label,Color color,String hint){
            this.label=label;
            this.color=color;
            this.hint=hint;
        }

        void paintIcon(Graphics2D g){
            g.setStroke(new BasicStroke(1.5f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            switch(this){
                case FOOD -> {
                    var bowl=new java.awt.geom.Path2D.Double();
                    bowl.moveTo(2,8);
                    bowl.lineTo(16,8);
                    bowl.quadTo(15,15,9,15);
                    bowl.quadTo(3,15,2,8);
                    g.draw(bowl);
                    g.drawLine(6,17,12,17);
                    g.drawLine(6,5,6,4);
                    g.drawLine(9,4,9,2);
                    g.drawLine(12,5,12,4);
                }
                case MOOD -> {
                    g.drawOval(2,2,14,14);
                    g.fillOval(6,6,2,2);
                    g.fillOval(10,6,2,2);
                    g.drawArc(6,8,6,5,190,160);
                }
                case ENERGY -> g.fillPolygon(
                        new int[]{10,3,8,7,15,10},new int[]{1,10,10,17,7,7},6);
            }
        }
    }

    private static JComponent meter(Metric metric,int value){
        // Food can exceed 100 (up to 120, when the pup is overfed), so the bar must use the real cap.
        int full=metric==Metric.ENERGY?Pup.MAX_ENERGY:metric==Metric.FOOD?120:100;
        double fraction=Math.max(0,Math.min(value,full))/(double)full;
        String readout=value+"/"+full;
        JComponent row=new JPanel(){
            @Override protected void paintComponent(Graphics graphics){
                Graphics2D g=(Graphics2D)graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setFont(Cabin.font(Font.PLAIN,11f));
                FontMetrics fm=g.getFontMetrics();
                int textWidth=fm.stringWidth("200/200");
                int trackX=26;
                int trackWidth=Math.max(0,getWidth()-trackX-textWidth-8);
                double trackY=(getHeight()-6)/2.0;
                g.setColor(LINE);
                g.fill(new RoundRectangle2D.Double(trackX,trackY,trackWidth,6,6,6));
                g.setColor(metric.color);
                g.fill(new RoundRectangle2D.Double(trackX,trackY,trackWidth*fraction,6,6,6));
                g.setColor(MUTED);
                g.drawString(readout,getWidth()-fm.stringWidth(readout),(getHeight()+fm.getAscent()-fm.getDescent())/2);
                g.translate(1,(getHeight()-18)/2.0);
                g.setColor(metric.color);
                metric.paintIcon(g);
                g.dispose();
            }
        };
        row.setOpaque(false);
        row.setPreferredSize(new Dimension(196,20));
        String description=metric.label+" "+value+"/"+full;
        row.setToolTipText(metric.hint==null?description:"<html>"+description+"<br>"+metric.hint+"</html>");
        row.getAccessibleContext().setAccessibleName(description);
        row.getAccessibleContext().setAccessibleDescription(metric.hint);
        return row;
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
        item.setFont(Cabin.font(Font.PLAIN,13f));
        item.setBorder(new EmptyBorder(7,10,7,10));
        item.addActionListener(e->action.run());
        return item;
    }
}
