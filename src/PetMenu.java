import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.time.LocalDate;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicMenuItemUI;

final class PetMenu extends JPopupMenu {
    private static final Color MUTED=Cabin.MUTED;

    PetMenu(Pup pet){
        boolean christmas=Cabin.isChristmas();
        Color paper=Cabin.paper(), line=Cabin.rule(), statusBg=Cabin.card();
        setBackground(paper);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(christmas?Christmas.CRIMSON_DARK:line,christmas?2:1),
                new EmptyBorder(6,6,6,6)));
        JPanel status=new JPanel(new BorderLayout(0,9)){
            @Override protected void paintComponent(Graphics graphics){
                super.paintComponent(graphics);
                if(christmas){
                    Christmas.paintFestiveTopBar((Graphics2D)graphics,getWidth());
                    Christmas.paintHolly((Graphics2D)graphics,getWidth()-16,16,0.72);
                }
            }
        };
        status.setBackground(statusBg);
        status.setBorder(new EmptyBorder(christmas?15:11,11,12,11));

        JPanel header=new JPanel(new BorderLayout(12,0));
        header.setOpaque(false);
        JLabel title=new JLabel(pet.title);
        title.setForeground(christmas?Christmas.CRIMSON_DARK:Adoption.ink);
        title.setFont(Cabin.font(Font.BOLD,16f));
        header.add(title,BorderLayout.WEST);
        JLabel action=new JLabel("正在"+pet.action.label,SwingConstants.RIGHT);
        action.setForeground(MUTED);
        action.setFont(Cabin.font(Font.PLAIN,12f));
        if(christmas)action.setBorder(new EmptyBorder(0,0,0,22));
        header.add(action,BorderLayout.CENTER);
        String seasonTag=christmas?"  ·  圣诞季":"";
        JLabel companionship=new JLabel("陪伴第 "+pet.companionshipDay(LocalDate.now())+" 天  ·  "+WorkdayRhythm.countdownText(pet,java.time.LocalTime.now())+seasonTag);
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
        if(DesktopRace.ENABLED)games.add(item("桌面飙车 · 漂移越野",()->DesktopRace.start(pet)));
        games.add(item("暴打老板 · 解压剧场",()->ClownTheatre.open(pet)));
        games.add(item("电子木鱼 · 赛博积德",()->ZenToys.openWoodFish(pet)));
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
        settings.add(item("弃养并重新领养…",pet::readopt));
        settings.add(item("导出小狗迁移包",()->{pet.save();PetMigration.choose(pet.frame,false);}));
        if(hasHome)settings.add(item("修复小狗家的桌面快捷方式",pet::createHome));
        settings.add(divider());
        JMenuItem currentVersion=new JMenuItem("当前版本  "+Pup.VERSION);
        currentVersion.setEnabled(false);
        currentVersion.setFont(Cabin.font(Font.PLAIN,12f));
        currentVersion.setBackground(Cabin.paper());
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
        divider.setBackground(Cabin.rule());
        divider.setPreferredSize(new Dimension(1,1));
        divider.setMaximumSize(new Dimension(Integer.MAX_VALUE,1));
        return divider;
    }

    private static JButton styledAction(String text){
        JButton b=new JButton(text);
        Cabin.styleButton(b);
        b.setBackground(Cabin.paper());
        b.setForeground(Adoption.ink);
        b.setFont(Cabin.font(Font.PLAIN,12f));
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Cabin.rule(),1,true),new EmptyBorder(4,8,4,8)));
        return b;
    }

    private static void styleSubmenu(JMenu menu){
        menu.setOpaque(true);
        menu.setBackground(Cabin.paper());
        menu.setForeground(Adoption.ink);
        menu.setFont(Cabin.font(Font.PLAIN,13f));
        menu.setBorder(new EmptyBorder(7,10,7,10));
        menu.getPopupMenu().setBackground(Cabin.paper());
        menu.getPopupMenu().setBorder(BorderFactory.createLineBorder(
                Cabin.isChristmas()?Christmas.CRIMSON_DARK:Cabin.rule()));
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
                g.setColor(Cabin.rule());
                g.fill(new RoundRectangle2D.Double(trackX,trackY,trackWidth,6,6,6));
                Color barColor=Cabin.isChristmas()?switch(metric){
                    case FOOD -> Christmas.CRIMSON;
                    case MOOD -> Christmas.PINE;
                    case ENERGY -> Christmas.GOLD;
                }:metric.color;
                g.setColor(barColor);
                g.fill(new RoundRectangle2D.Double(trackX,trackY,trackWidth*fraction,6,6,6));
                g.setColor(MUTED);
                g.drawString(readout,getWidth()-fm.stringWidth(readout),(getHeight()+fm.getAscent()-fm.getDescent())/2);
                g.translate(1,(getHeight()-18)/2.0);
                g.setColor(barColor);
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
                selectionBackground=Cabin.selected();
                selectionForeground=Adoption.ink;
            }
        });
        item.setOpaque(true);
        item.setBackground(Cabin.paper());
        item.setForeground(Adoption.ink);
        item.setFont(Cabin.font(Font.PLAIN,13f));
        item.setBorder(new EmptyBorder(7,10,7,10));
        item.addActionListener(e->action.run());
        return item;
    }
}
