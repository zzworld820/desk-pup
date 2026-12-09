import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import javax.swing.*;

final class NearbyPets {
    private static String action(LanDirectory social,UUID id){
        var c=social.lookup(id);
        if(social.blocked(id))return "解除屏蔽";
        if(social.friend(id))return "写信";
        if(c!=null&&c.relation().equals("incoming"))return "接受申请";
        return c!=null&&c.relation().equals("outgoing")?"已申请":"加好友";
    }
    static void open(Pup pet){
        PetNetwork net=pet.services.network;
        JDialog view=new JDialog(pet.frame,"附近的宠物",false);
        JPanel body=new JPanel(new BorderLayout(0,10));
        body.setBorder(BorderFactory.createEmptyBorder(14,14,14,14));
        LanDirectory social=net.social;
        if(social==null){pet.say("局域网名片暂时不可用");return;}
        JComboBox<String> tab=new JComboBox<>(new String[]{"附近小狗","我的好友","好友申请","已屏蔽"});
        JButton edit=new JButton("编辑签名");
        edit.addActionListener(e->{
            String value=Cabin.prompt(view,"编辑签名","我的签名（最多 80 字）",pet.data.getProperty("signature",""));
            if(value!=null&&value.strip().length()<=80){
                pet.data.setProperty("signature",value.strip());
                pet.save();
                net.announce();
            }
        });
        JCheckBox hidden=new JCheckBox("对好友隐身",social.hidden());
        hidden.addActionListener(e->{pet.data.setProperty("friendHidden",String.valueOf(hidden.isSelected()));pet.save();net.announce();});
        JCheckBox strangers=new JCheckBox("接收陌生来信",Boolean.parseBoolean(pet.data.getProperty("strangerMail","true")));
        strangers.addActionListener(e->{pet.data.setProperty("strangerMail",String.valueOf(strangers.isSelected()));pet.save();});
        JPanel account=new JPanel(new FlowLayout(FlowLayout.LEFT,8,2));
        JLabel me=new JLabel(pet.title);
        me.setFont(Cabin.font(Font.BOLD,14f));
        account.add(me);account.add(edit);account.add(hidden);account.add(strangers);
        JTextField query=new JTextField(22);
        JButton search=new JButton("查找");
        JPanel top=new JPanel(new BorderLayout(6,4));
        top.add(new JLabel("按名字或完整 ID 筛选"),BorderLayout.NORTH);top.add(query,BorderLayout.CENTER);top.add(search,BorderLayout.EAST);
        body.add(account,BorderLayout.NORTH);

        DefaultListModel<PetNetwork.Profile> model=new DefaultListModel<>();
        JList<PetNetwork.Profile> list=new JList<>(model);
        list.setFixedCellHeight(66);
        record Look(String art,String coat,String cream){}
        Map<Look,ImageIcon> portraits=new LinkedHashMap<>(32,.75f,true){
            protected boolean removeEldestEntry(Map.Entry<Look,ImageIcon> e){return size()>128;}
        };
        list.setCellRenderer((rows,p,i,selected,focus)->{
            var icon=portraits.computeIfAbsent(new Look(p.art(),p.coat(),p.cream()),look->{
            var style=new Properties();
            style.setProperty("coat",p.coat());style.setProperty("cream",p.cream());style.setProperty("art",p.art());
            var img=new BufferedImage(60,54,BufferedImage.TYPE_INT_ARGB);
            Graphics2D g=img.createGraphics();g.scale(.36,.36);new Dog(style).draw(g,Action.GUARD,0,0);g.dispose();
            return new ImageIcon(img);});
            JPanel row=new JPanel(new BorderLayout(10,0));
            row.add(new JLabel(icon),BorderLayout.WEST);
            var contact=social.lookup(p.id());
            boolean openAccess=contact!=null&&contact.open();
            boolean online=net.nearby.containsKey(p.id());
            String titleText=p.name()+(openAccess?" · 已单独开放":"")+"   ·   "+(online?"在线":"离线");
            String sig=net.signatures.getOrDefault(p.id(),pet.data.getProperty("signature."+p.id(),"")).strip();
            if(sig.isEmpty())sig="暂无个性签名";
            JPanel textCol=new JPanel(new GridLayout(2,1,0,3));
            textCol.setOpaque(false);
            JLabel primary=new JLabel(titleText);
            primary.setFont(Cabin.font(Font.BOLD,14f));
            primary.setForeground(selected?Color.WHITE:Cabin.INK);
            JLabel secondary=new JLabel(sig);
            secondary.setFont(Cabin.font(Font.PLAIN,12f));
            secondary.setForeground(selected?Cabin.PAPER:Cabin.MUTED);
            textCol.add(primary);
            textCol.add(secondary);
            row.add(textCol,BorderLayout.CENTER);
            var buttons=new JPanel(new BorderLayout(4,0));buttons.setOpaque(false);
            var main=new JButton(action(social,p.id()));main.setEnabled(!main.getText().equals("已申请"));
            buttons.add(main);var more=new JButton("⋯");more.setPreferredSize(new Dimension(40,30));buttons.add(more,BorderLayout.EAST);
            buttons.setPreferredSize(new Dimension(146,32));row.add(buttons,BorderLayout.EAST);
            row.setBorder(BorderFactory.createEmptyBorder(6,10,6,10));
            row.setBackground(selected?Cabin.MOSS:Cabin.PAPER);
            return row;
        });

        JPanel navigation=new JPanel(new GridLayout(0,1,0,7));
        JButton[] sections=new JButton[tab.getItemCount()];
        for(int i=0;i<sections.length;i++){
            int index=i;sections[i]=new JButton(tab.getItemAt(i));
            sections[i].addActionListener(e->tab.setSelectedIndex(index));navigation.add(sections[i]);
        }
        JButton inbox=new JButton("信箱");inbox.addActionListener(e->pet.openMailDirectory());navigation.add(inbox);
        JPanel side=new JPanel(new BorderLayout());side.add(navigation,BorderLayout.NORTH);
        side.setBorder(BorderFactory.createEmptyBorder(0,0,0,12));body.add(side,BorderLayout.WEST);
        body.add(new JScrollPane(list),BorderLayout.CENTER);

        JLabel status=new JLabel();
        status.setForeground(Cabin.MUTED);
        JPanel footer=new JPanel(new BorderLayout(8,0));
        JButton copy=new JButton("复制我的 ID");
        copy.addActionListener(e->{
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new java.awt.datatransfer.StringSelection(pet.uid),null);
            status.setText("已复制你的宠物 ID 到剪贴板");
        });

        java.util.function.Consumer<PetNetwork.Profile> primary=card->{
            UUID id=card.id();
            switch(action(social,id)){
                case "解除屏蔽" -> social.change(social.lookup(id),"known",false);
                case "写信" -> {pet.writeLetter();pet.letterDesk.address(id);}
                case "已申请" -> {}
                default -> social.request(id);
            }
        };
        list.addMouseListener(new java.awt.event.MouseAdapter(){
            public void mouseClicked(java.awt.event.MouseEvent e){
                if(!SwingUtilities.isLeftMouseButton(e)||e.getClickCount()!=1)return;
                int i=list.locationToIndex(e.getPoint());if(i<0)return;
                Rectangle bounds=list.getCellBounds(i,i);if(!bounds.contains(e.getPoint()))return;
                var card=model.get(i);int right=bounds.x+bounds.width-10-e.getX();
                if(right<0||right>=146)return;
                if(right>=44){primary.accept(card);return;}
                UUID id=card.id();var c=social.lookup(id);
                var menu=new JPopupMenu();
                if(!social.blocked(id)){
                    menu.add(c!=null&&c.open()?"取消单独开放":"让它看见我").addActionListener(evt->social.allow(id));
                    if(c!=null&&c.relation().equals("incoming"))menu.add("忽略申请").addActionListener(evt->social.change(c,"declined",false));
                    menu.add("屏蔽").addActionListener(evt->social.block(id));
                }else menu.add("解除屏蔽").addActionListener(evt->social.change(c,"known",false));
                menu.show(list,e.getX(),e.getY());
            }
        });
        list.registerKeyboardAction(e->{var card=list.getSelectedValue();if(card!=null)primary.accept(card);},
            KeyStroke.getKeyStroke("ENTER"),JComponent.WHEN_FOCUSED);
        JButton knockBtn=new JButton("IP 敲门");
        knockBtn.addActionListener(e->{
            var card=list.getSelectedValue();
            String ip=Cabin.prompt(view,"IP 敲门","公司内网屏蔽组播时，输入同事的 IPv4 地址直接敲门：","");
            if(ip!=null&&ip.strip().matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}"))try{
                var address=java.net.InetAddress.getByName(ip.strip());
                if(card!=null&&social.friend(card.id()))social.reconnect(card.id(),address);
                else social.connect(address);
                status.setText("已向 "+ip.strip()+" 发出敲门请求");
            }catch(Exception err){status.setText("地址无效");}
        });

        java.util.List<String> localIps=localLanAddresses();
        JButton copyIp=new JButton(localIps.isEmpty()?"本机 IP 不可用":"复制本机 IP ("+localIps.get(0)+")");
        copyIp.setEnabled(!localIps.isEmpty());
        copyIp.addActionListener(e->{
            String value=String.join(", ",localIps);
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new java.awt.datatransfer.StringSelection(localIps.get(0)),null);
            status.setText("已复制本机 IP："+value+"（发给同事用「IP 敲门」连接）");
        });

        JPanel actions=new JPanel(new FlowLayout(FlowLayout.LEFT,6,0));
        actions.add(knockBtn);
        actions.add(copyIp);
        JButton connection=new JButton("本机连接状态");actions.add(connection);
        connection.addActionListener(e->{
            long seen=net.lastPeerSeen;
            String last=seen==0?"本次启动尚未发现":new java.text.SimpleDateFormat("HH:mm:ss").format(new Date(seen));
            String ipText=localIps.isEmpty()?"未检测到可用局域网 IPv4":String.join(" / ",localIps);
            var info=new JTextArea("本机局域网 IP："+ipText+"\n发现服务："+net.status+"\n公开串门："+(net.visible?"开启":"关闭")+"\n最近发现伙伴："+last+
                "\n附近小狗："+net.nearby.size()+"\n待投递信件："+(pet.services.mailbox==null?"不可用":pet.services.mailbox.pending().size())+
                "\n\n提示：部分公司 Wi-Fi 会屏蔽组播发现，此时可复制本机 IP 发给同事，对方点「IP 敲门」即可直连。");
            info.setLineWrap(true);info.setWrapStyleWord(true);
            info.setEditable(false);Cabin.showInfo(view,"本机连接状态",info,410,270);
        });
        JPanel lower=new JPanel(new BorderLayout(0,8));
        lower.add(top,BorderLayout.NORTH);
        lower.add(actions,BorderLayout.CENTER);
        footer.add(status,BorderLayout.CENTER);
        footer.add(copy,BorderLayout.EAST);
        lower.add(footer,BorderLayout.SOUTH);
        body.add(lower,BorderLayout.SOUTH);

        record DisplayState(String name,Look look,String signature,boolean online,boolean open,String action){}
        Map<UUID,DisplayState> previous=new HashMap<>();
        Runnable refresh=()->{
            String term=query.getText().strip().toLowerCase(Locale.ROOT);
            var selected=list.getSelectedValue();
            var ordered=
            (switch(tab.getSelectedIndex()){case 0->net.nearby.values();case 1->social.contacts().values();default->social.book.values().stream().filter(c->c.relation().equals(tab.getSelectedIndex()==2?"incoming":"blocked")).map(LanDirectory.Contact::card).toList();}).stream().filter(p->p.name().toLowerCase(Locale.ROOT).contains(term)||p.id().toString().equals(term))
                .sorted(Comparator.comparing(PetNetwork.Profile::name).thenComparing(PetNetwork.Profile::id)).toList();
            boolean reorder=model.size()!=ordered.size();
            for(int i=0;!reorder&&i<ordered.size();i++)reorder=!model.get(i).id().equals(ordered.get(i).id());
            if(reorder){model.clear();previous.clear();}
            for(int i=0;i<ordered.size();i++){
                var card=ordered.get(i);var id=card.id();var c=social.lookup(id);
                var state=new DisplayState(card.name(),new Look(card.art(),card.coat(),card.cream()),net.signatures.getOrDefault(id,pet.data.getProperty("signature."+id,"")),net.nearby.containsKey(id),c!=null&&c.open(),action(social,id));
                boolean changed=!state.equals(previous.put(id,state));
                if(reorder)model.addElement(card);else if(changed)model.set(i,card);
            }
            long pending=social.book.values().stream().filter(c->c.relation().equals("incoming")).count();
            sections[2].setText(pending==0?"好友申请":"好友申请 ("+pending+")");
            if(reorder&&selected!=null)for(int i=0;i<model.size();i++)if(model.get(i).id().equals(selected.id()))list.setSelectedIndex(i);
            status.setText(net.socketReady()?(model.isEmpty()?"暂未搜到附近小狗；若公司内网屏蔽组播，可用「IP 敲门」直连":"找到 "+model.size()+" 位伙伴"):net.status);

        };

        Runnable find=()->{net.find();refresh.run();};
        search.addActionListener(e->find.run());query.addActionListener(e->find.run());
        var timer=new javax.swing.Timer(1000,e->refresh.run());
        view.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        view.addWindowListener(new java.awt.event.WindowAdapter(){public void windowClosed(java.awt.event.WindowEvent e){timer.stop();}});
        view.setContentPane(Cabin.frame("林间通讯录",body));
        Runnable section=()->{for(int i=0;i<sections.length;i++){boolean active=i==tab.getSelectedIndex();sections[i].setBackground(active?Cabin.MOSS:Cabin.LINEN);sections[i].setForeground(active?Color.WHITE:Cabin.INK);}refresh.run();};
        tab.addActionListener(e->section.run());section.run();
        view.setMinimumSize(new Dimension(620,480));
        view.setSize(760,590);
        view.setLocationRelativeTo(pet.frame);
        find.run();timer.start();view.setVisible(true);
    }

    private static java.util.List<String> localLanAddresses(){
        var result=new ArrayList<String>();
        try{
            for(var nic:Collections.list(java.net.NetworkInterface.getNetworkInterfaces())){
                if(!nic.isUp()||nic.isLoopback())continue;
                for(var addr:Collections.list(nic.getInetAddresses())){
                    if(addr instanceof java.net.Inet4Address&&!addr.isLoopbackAddress()&&!addr.isLinkLocalAddress()){
                        result.add(addr.getHostAddress());
                    }
                }
            }
        }catch(java.net.SocketException ignored){}
        return result;
    }
}
