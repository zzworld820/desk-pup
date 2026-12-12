import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.time.LocalDate;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicMenuItemUI;

final class PetMenu extends JPopupMenu {
    private static final Color MUTED=Cabin.MUTED;
    private static final int ROOF_HEIGHT=34;
    private static final int ROOF_BAND=ROOF_HEIGHT+7;
    private final boolean roofScene;
    private final Color menuPaper;
    private final Pup owner;
    private Timer roofTimer;
    private BufferedImage roofBuffer;

    private static boolean isLinux(){
        return System.getProperty("os.name","").toLowerCase(java.util.Locale.ROOT).contains("linux");
    }

    PetMenu(Pup pet){
        this.owner=pet;
        boolean christmas=Cabin.isChristmas();
        // On Linux X11/XWayland, heavyweight translucent JPopupMenu repaints flicker; use smooth double-buffered opaque menu instead.
        this.roofScene=christmas && !isLinux() && supportsTranslucency(pet);
        Color paper=Cabin.paper(), line=Cabin.rule(), statusBg=Cabin.card();
        this.menuPaper=paper;
        if(roofScene){
            setLightWeightPopupEnabled(false);
            setOpaque(false);
            setDoubleBuffered(false);
            setBackground(new Color(0,0,0,0));
            setBorder(new EmptyBorder(ROOF_HEIGHT+8,8,8,8));
            roofTimer=new Timer(50,e->repaint(0,0,getWidth(),ROOF_BAND));
            addHierarchyListener(e->{
                if(isShowing()){
                    makePopupTransparent();
                    roofTimer.start();
                }else{
                    roofTimer.stop();
                }
            });
            addPopupMenuListener(new javax.swing.event.PopupMenuListener(){
                @Override public void popupMenuWillBecomeVisible(javax.swing.event.PopupMenuEvent e){}
                @Override public void popupMenuWillBecomeInvisible(javax.swing.event.PopupMenuEvent e){roofTimer.stop();}
                @Override public void popupMenuCanceled(javax.swing.event.PopupMenuEvent e){roofTimer.stop();}
            });
        }else{
            setBackground(paper);
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(christmas?Christmas.CRIMSON_DARK:line,christmas?2:1),
                    new EmptyBorder(6,6,6,6)));
        }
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
        JLabel action=new JLabel(I18n.tf("正在%s",I18n.t(pet.action.label)),SwingConstants.RIGHT);
        action.setForeground(MUTED);
        action.setFont(Cabin.font(Font.PLAIN,12f));
        if(christmas)action.setBorder(new EmptyBorder(0,0,0,22));
        header.add(action,BorderLayout.CENTER);
        String seasonTag=christmas?"  ·  "+I18n.t("圣诞季"):"";
        JLabel companionship=new JLabel(I18n.tf("陪伴第 %d 天",pet.companionshipDay(LocalDate.now()))+"  ·  "+WorkdayRhythm.countdownText(pet,java.time.LocalTime.now())+seasonTag);
        companionship.setToolTipText(I18n.tf("%s 已累计陪伴 %s",pet.title,PetRoster.PetRecord.formatDuration(pet.minutes)));
        companionship.setForeground(MUTED);
        companionship.setFont(Cabin.font(Font.PLAIN,12f));
        companionship.setBorder(new EmptyBorder(3,0,0,0));
        header.add(companionship,BorderLayout.SOUTH);
        status.add(header,BorderLayout.NORTH);

        JPanel meters=new JPanel(new GridLayout(0,1,0,5));
        meters.setOpaque(false);
        meters.add(meter(Metric.FOOD,pet.food));
        meters.add(meter(Metric.MOOD,pet.mood));
        status.add(meters,BorderLayout.CENTER);
        boolean hasHome=Pup.HOME_ENABLED && pet.hasHome();
        if(Pup.HOME_ENABLED){
            JButton home=styledAction(hasHome?I18n.t("打开小狗的家"):I18n.t("给小狗建个家"));
            home.addActionListener(e->{
                MenuSelectionManager.defaultManager().clearSelectedPath();
                if(hasHome)pet.openHome();
                else pet.createHome();
            });
            JPanel homeActions=new JPanel(new GridLayout(1,0,5,0));
            homeActions.setOpaque(false);
            homeActions.add(home);
            if(pet.canGoHome()){
                JButton goHome=styledAction(I18n.t("回家"));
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
        int petCount=pet.ownedPets().size();
        add(item(I18n.tf("我的宠物 (%d/%d) · 换班与预览",petCount,PetRoster.MAX_PETS),pet::openRoster));
        PetNetwork net=pet.services.network;
        if(net!=null){
            int version=net.updates.version(PetUpdates.Kind.APP);
            if(version>net.updates.active)add(item(I18n.tf("升级到版本 %d",version),pet::applyUpdate));
        }
        CloudService cloud=pet.services.cloud;
        if(cloud!=null&&cloud.pendingUpdate()!=null){
            var pushed=cloud.pendingUpdate();
            add(item(I18n.tf("云端推送新版本 %s · 查看…",pushed.label()),pet::openCloudSettings));
        }
        // Cascading 3-level "我的好友 >" menu right above "娱乐 >"
        add(FriendHub.buildCascadingMenu(pet));
        // Letters, mailbox and neighbours live together so the top level stays short.
        JMenu games=new JMenu(I18n.t("娱乐"));
        styleSubmenu(games);
        if(DesktopRace.ENABLED)games.add(item(I18n.t("桌面飙车 · 漂移越野"),()->DesktopRace.start(pet)));
        games.add(item(I18n.t("暴打老板 · 解压剧场"),()->ClownTheatre.open(pet)));
        games.add(item(I18n.t("电子木鱼 · 赛博积德"),()->ZenToys.openWoodFish(pet)));
        JMenu walks=new JMenu(I18n.t("散步过场"));
        styleSubmenu(walks);
        walks.add(item(I18n.t("森林徒步"),()->pet.longActivity.startHiking(pet,LongActivities.HikeScene.SNOW_PEAK,java.time.LocalTime.now(),pet.weather)));
        walks.add(item(I18n.t("春日晚归 · 乡村"),()->pet.longActivity.startHiking(pet,LongActivities.HikeScene.VILLAGE,java.time.LocalTime.now(),pet.weather)));
        add(walks);
        add(games);
        JMenu social=new JMenu(I18n.t("串门与信件"));
        styleSubmenu(social);
        if(net!=null)social.add(item(I18n.t("附近的宠物"),()->NearbyPets.open(pet)));
        social.add(item(I18n.t("写信"),pet::writeLetter));
        social.add(item(I18n.t("邮件目录"),pet::openMailDirectory));
        if(net!=null){
            social.add(divider());
            social.add(item(net.visible?I18n.t("关闭局域网串门"):I18n.t("开启局域网串门"),net::toggle));
        }
        if(cloud!=null){
            social.add(item(I18n.tf("云端联机设置（%s）…",I18n.t(cloud.state().label)),pet::openCloudSettings));
        }
        add(social);
        JMenu clipMenu=pet.clipHistory.menu();
        styleSubmenu(clipMenu);
        add(clipMenu);
        JMenu settings=new JMenu(I18n.t("设置"));
        styleSubmenu(settings);
        JMenu langMenu=new JMenu(I18n.tf("语言（%s）",I18n.language().nativeName));
        styleSubmenu(langMenu);
        for(I18n.Lang lang:I18n.Lang.values()){
            String mark=lang==I18n.language()?"✓ ":"   ";
            langMenu.add(item(mark+lang.nativeName,()->{
                I18n.persistChoice(Pup.home,pet.data,lang);
                pet.save();
                pet.say(I18n.tf("已切换到 %s。",lang.nativeName));
            }));
        }
        settings.add(langMenu);
        settings.add(item(I18n.t("工位作息提醒…"),()->WorkdayRhythm.configure(pet)));
        settings.add(item(SoundEffects.enabled()?I18n.t("关闭轻音效"):I18n.t("开启轻音效"),()->{
            boolean next=!SoundEffects.enabled();
            SoundEffects.setEnabled(next);
            pet.data.setProperty("soundEnabled",String.valueOf(next));
            pet.save();
            if(next)SoundEffects.play(SoundEffects.Clip.CHIME);
        }));
        settings.add(item(pet.weather.enabled?I18n.t("关闭定位与天气"):I18n.t("开启定位与天气（IP 估算城市）"),()->{pet.weather.toggle();pet.save();}));
        if(AutoStart.supported())settings.add(autoStartItem(pet));
        settings.add(item(I18n.t("导出小狗迁移包"),()->{pet.save();PetMigration.choose(pet.frame,false);}));
        if(hasHome)settings.add(item(I18n.t("修复小狗家的桌面快捷方式"),pet::createHome));
        settings.add(item(I18n.t("吐槽与问题反馈…"),()->FeedbackDialog.open(pet)));
        settings.add(divider());
        JMenuItem currentVersion=new JMenuItem(I18n.tf("当前版本  %s",Pup.VERSION));
        currentVersion.setEnabled(false);
        currentVersion.setFont(Cabin.font(Font.PLAIN,12f));
        currentVersion.setBackground(Cabin.paper());
        currentVersion.setBorder(new EmptyBorder(7,10,7,10));
        settings.add(currentVersion);
        add(settings);
        add(divider());
        JMenuItem exit=item(I18n.t("下班退出"),()->{pet.save();System.exit(0);});
        exit.setForeground(MUTED);
        add(exit);
    }

    @Override public void setVisible(boolean visible){
        super.setVisible(visible);
        if(roofScene){
            if(visible){
                makePopupTransparent();
                if(roofTimer!=null)roofTimer.start();
            }else if(roofTimer!=null){
                roofTimer.stop();
            }
        }
    }

    private static boolean supportsTranslucency(Pup pet){
        try{
            GraphicsDevice dev=pet.frame!=null&&pet.frame.getGraphicsConfiguration()!=null
                    ?pet.frame.getGraphicsConfiguration().getDevice()
                    :GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
            return dev.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT);
        }catch(RuntimeException|Error unavailable){
            return false;
        }
    }

    private void makePopupTransparent(){
        Window w=SwingUtilities.getWindowAncestor(this);
        if(w==null||w==owner.frame)return;
        try{
            w.setBackground(new Color(0,0,0,0));
            if(w instanceof RootPaneContainer rpc){
                rpc.getRootPane().setOpaque(false);
                rpc.getRootPane().setDoubleBuffered(false);
                rpc.getRootPane().putClientProperty("Window.shadow",Boolean.FALSE);
                if(rpc.getContentPane() instanceof JComponent cp){
                    cp.setOpaque(false);
                    cp.setDoubleBuffered(false);
                }
            }
            if(getParent() instanceof JComponent p){
                p.setOpaque(false);
                p.setDoubleBuffered(false);
            }
            w.repaint();
        }catch(UnsupportedOperationException|IllegalComponentStateException ignored){}
    }

    @Override protected void paintComponent(Graphics graphics){
        if(!roofScene){
            super.paintComponent(graphics);
            return;
        }
        int w=getWidth(), h=getHeight();
        if(w<=0||h<=0)return;
        Rectangle clip=graphics.getClipBounds();
        // Paint the opaque menu body below the roof band when needed
        if(clip==null||clip.y+clip.height>ROOF_BAND){
            Graphics2D body=(Graphics2D)graphics.create();
            body.setColor(menuPaper);
            body.fillRect(0,ROOF_BAND,w,Math.max(0,h-ROOF_BAND));
            body.setColor(Christmas.CRIMSON_DARK);
            body.setStroke(new BasicStroke(2f));
            body.drawLine(1,ROOF_BAND,1,h-1);
            body.drawLine(w-1,ROOF_BAND,w-1,h-1);
            body.drawLine(1,h-1,w-1,h-1);
            body.dispose();
        }
        // Render the transparent roof band into an offscreen ARGB_PRE buffer and blit atomically with Src
        if(clip==null||clip.y<ROOF_BAND){
            AffineTransform tx=((Graphics2D)graphics).getTransform();
            double sx=Math.max(1.0,tx.getScaleX()), sy=Math.max(1.0,tx.getScaleY());
            int bw=Math.max(1,(int)Math.ceil(w*sx)), bh=Math.max(1,(int)Math.ceil(ROOF_BAND*sy));
            if(roofBuffer==null||roofBuffer.getWidth()!=bw||roofBuffer.getHeight()!=bh){
                roofBuffer=new BufferedImage(bw,bh,BufferedImage.TYPE_INT_ARGB_PRE);
            }
            Graphics2D off=roofBuffer.createGraphics();
            off.setComposite(AlphaComposite.Clear);
            off.fillRect(0,0,bw,bh);
            off.setComposite(AlphaComposite.SrcOver);
            off.scale(sx,sy);
            off.setColor(menuPaper);
            off.fillRect(0,ROOF_HEIGHT,w,ROOF_BAND-ROOF_HEIGHT);
            off.setColor(Christmas.CRIMSON_DARK);
            off.setStroke(new BasicStroke(2f));
            off.drawLine(1,ROOF_HEIGHT+1,w-1,ROOF_HEIGHT+1);
            off.drawLine(1,ROOF_HEIGHT+1,1,ROOF_BAND);
            off.drawLine(w-1,ROOF_HEIGHT+1,w-1,ROOF_BAND);
            Christmas.paintMenuRoofOverlay(off,w,ROOF_HEIGHT,System.nanoTime()/1e9);
            off.dispose();

            Graphics2D out=(Graphics2D)graphics.create();
            out.setComposite(AlphaComposite.Src);
            out.drawImage(roofBuffer,0,0,w,ROOF_BAND,null);
            out.dispose();
        }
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
        var choice=new JCheckBoxMenuItem(I18n.t("登录后自动启动"));
        choice.setForeground(Adoption.ink);
        try{
            choice.setSelected(AutoStart.enabled());
        }catch(java.io.IOException|LinkageError failure){
            choice.setEnabled(false);
            choice.setToolTipText(I18n.t("暂时无法读取系统登录项"));
        }
        choice.addActionListener(e->{
            boolean enable=choice.isSelected();
            try{
                AutoStart.setEnabled(enable);
                pet.say(enable?I18n.t("下次登录我会自己来。"):I18n.t("好，下次你来开门。"));
            }catch(java.io.IOException|LinkageError failure){
                choice.setSelected(!enable);
                pet.say(I18n.t("暂时没能更改自动启动。"));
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
        String description=I18n.t(metric.label)+" "+value+"/"+full;
        String hint=metric.hint==null?null:I18n.t(metric.hint);
        row.setToolTipText(hint==null?description:"<html>"+description+"<br>"+hint+"</html>");
        row.getAccessibleContext().setAccessibleName(description);
        row.getAccessibleContext().setAccessibleDescription(hint);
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
