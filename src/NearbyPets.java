import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import javax.swing.*;

final class NearbyPets {
    private static String action(LanDirectory social,UUID id){
        var c=social.lookup(id);
        if(social.blocked(id))return I18n.t("解除屏蔽");
        if(social.friend(id))return I18n.t("写信");
        if(c!=null&&c.relation().equals("incoming"))return I18n.t("接受申请");
        return c!=null&&c.relation().equals("outgoing")?I18n.t("已申请"):I18n.t("加好友");
    }
    static void open(Pup pet){
        PetNetwork net=pet.services.network;
        JDialog view=new JDialog(pet.frame,I18n.t("附近的宠物"),false);
        JPanel body=new JPanel(new BorderLayout(0,10));
        body.setBorder(BorderFactory.createEmptyBorder(14,14,14,14));
        LanDirectory social=net.social;
        if(social==null){pet.say(I18n.t("局域网名片暂时不可用"));return;}
        JComboBox<String> tab=new JComboBox<>(new String[]{I18n.t("附近小狗"),I18n.t("我的好友"),I18n.t("好友申请"),I18n.t("已屏蔽")});
        JButton editAccount=new JButton(I18n.t("账号昵称"));
        editAccount.addActionListener(e->{
            String value=Cabin.prompt(view,I18n.t("设置账号昵称"),I18n.t("你的账号名字（最多 16 字，写信与好友列表会显示「你的名字 的 宠物名」）"),pet.accountName());
            if(value!=null&&value.strip().codePointCount(0,value.strip().length())<=16){
                pet.data.setProperty("accountName",value.strip());
                pet.save();
                net.announce();
                if(pet.services.cloud!=null&&pet.services.cloud.enabled()){
                    PetNetwork.background("pet-cloud-sync-name",pet.services.cloud::syncOnce);
                }
            }
        });
        JButton edit=new JButton(I18n.t("编辑签名"));
        edit.addActionListener(e->{
            String value=Cabin.prompt(view,I18n.t("编辑签名"),I18n.t("我的签名（最多 80 字）"),pet.data.getProperty("signature",""));
            if(value!=null&&value.strip().length()<=80){
                pet.data.setProperty("signature",value.strip());
                pet.save();
                net.announce();
            }
        });
        JCheckBox hidden=new JCheckBox(I18n.t("对好友隐身"),social.hidden());
        hidden.addActionListener(e->{pet.data.setProperty("friendHidden",String.valueOf(hidden.isSelected()));pet.save();net.announce();});
        JCheckBox strangers=new JCheckBox(I18n.t("接收陌生来信"),Boolean.parseBoolean(pet.data.getProperty("strangerMail","true")));
        strangers.addActionListener(e->{pet.data.setProperty("strangerMail",String.valueOf(strangers.isSelected()));pet.save();});
        JPanel account=new JPanel(new BorderLayout(10,0));
        account.setOpaque(false);
        JLabel selfThumb=new JLabel();
        JLabel me=new JLabel();
        me.setFont(Cabin.font(Font.BOLD,14f));
        JLabel meMeta=new JLabel();
        meMeta.setFont(Cabin.font(Font.PLAIN,11.5f));
        meMeta.setForeground(Cabin.MUTED);
        JPanel meText=new JPanel(new GridLayout(2,1,0,1));
        meText.setOpaque(false);
        meText.add(me);meText.add(meMeta);
        JPanel meLeft=new JPanel(new FlowLayout(FlowLayout.LEFT,8,2));
        meLeft.setOpaque(false);
        meLeft.add(selfThumb);meLeft.add(meText);
        JButton switchPet=new JButton(I18n.t("换班/预览"));
        switchPet.addActionListener(e->pet.openRoster());
        JPanel meRight=new JPanel(new FlowLayout(FlowLayout.RIGHT,6,2));
        meRight.setOpaque(false);
        meRight.add(switchPet);meRight.add(editAccount);meRight.add(edit);meRight.add(hidden);meRight.add(strangers);
        account.add(meLeft,BorderLayout.WEST);
        account.add(meRight,BorderLayout.EAST);
        JTextField query=new JTextField(22);
        JButton search=new JButton(I18n.t("查找"));
        JPanel top=new JPanel(new BorderLayout(6,4));
        top.add(new JLabel(I18n.t("按名字或完整 ID 筛选")),BorderLayout.NORTH);top.add(query,BorderLayout.CENTER);top.add(search,BorderLayout.EAST);
        body.add(account,BorderLayout.NORTH);

        DefaultListModel<PetNetwork.Profile> model=new DefaultListModel<>();
        JList<PetNetwork.Profile> list=new JList<>(model);
        list.setFixedCellHeight(66);
        record Look(String art,String coat,String cream){}
        Map<Look,ImageIcon> portraits=new LinkedHashMap<>(32,.75f,true){
            protected boolean removeEldestEntry(Map.Entry<Look,ImageIcon> e){return size()>128;}
        };
        Set<String> fetchingSlugs=java.util.concurrent.ConcurrentHashMap.newKeySet();
        list.setCellRenderer((rows,p,i,selected,focus)->{
            Look cellLook=new Look(p.art(),p.coat(),p.cream());
            var icon=portraits.computeIfAbsent(cellLook,look->{
                if(look.art()!=null&&look.art().startsWith("petdex:")){
                    String slug=look.art().substring("petdex:".length());
                    BufferedImage cached=PetdexArt.peekCachedThumbnail(slug);
                    if(cached!=null)return fitAvatarIcon(cached,60,54);
                    if(fetchingSlugs.add(slug)){
                        PetNetwork.background("petdex-friend-avatar-"+slug,()->{
                            BufferedImage loaded=PetdexArt.loadThumbnailBySlug(slug);
                            SwingUtilities.invokeLater(()->{
                                if(loaded!=null){
                                    portraits.put(look,fitAvatarIcon(loaded,60,54));
                                    list.repaint();
                                }
                            });
                        });
                    }
                    // Soft placeholder while the friend's Petdex thumbnail downloads in background
                    var placeholder=new BufferedImage(60,54,BufferedImage.TYPE_INT_ARGB);
                    Graphics2D pg=placeholder.createGraphics();
                    pg.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                    pg.setColor(new Color(235,228,214));
                    pg.fillRoundRect(6,4,48,46,14,14);
                    pg.setColor(Cabin.MUTED);
                    pg.setFont(Cabin.font(Font.BOLD,14f));
                    pg.drawString("🐾",22,33);
                    pg.dispose();
                    return new ImageIcon(placeholder);
                }
                var style=new Properties();
                style.setProperty("coat",p.coat());style.setProperty("cream",p.cream());style.setProperty("art",p.art());
                var img=new BufferedImage(60,54,BufferedImage.TYPE_INT_ARGB);
                Graphics2D g=img.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.scale(.36,.36);new Dog(style).draw(g,Action.GUARD,0,0,null,null,Cabin.theme());g.dispose();
                return new ImageIcon(img);
            });
            JPanel row=new JPanel(new BorderLayout(10,0));
            row.add(new JLabel(icon),BorderLayout.WEST);
            var contact=social.lookup(p.id());
            boolean openAccess=contact!=null&&contact.open();
            CloudService cloud=pet.services.cloud;
            CloudClient.Channel channel=cloud!=null?cloud.channelFor(p.id())
                    :(net.nearby.containsKey(p.id())?CloudClient.Channel.LAN:CloudClient.Channel.NONE);
            String titleText=p.name()+(openAccess?I18n.t(" · 已单独开放"):"");
            String sig=net.signatures.getOrDefault(p.id(),pet.data.getProperty("signature."+p.id(),"")).strip();
            if(sig.isEmpty()&&cloud!=null){
                var cc=cloud.card(p.id());
                if(cc!=null&&cc.signature()!=null&&!cc.signature().isBlank())sig=cc.signature().strip();
            }
            if(sig.isEmpty())sig=I18n.t("暂无个性签名");
            JPanel textCol=new JPanel(new GridLayout(2,1,0,3));
            textCol.setOpaque(false);
            JPanel titleLine=new JPanel(new FlowLayout(FlowLayout.LEFT,6,0));
            titleLine.setOpaque(false);
            JLabel primary=new JLabel(titleText);
            primary.setFont(Cabin.font(Font.BOLD,14f));
            primary.setForeground(selected?Color.WHITE:Cabin.INK);
            JLabel channelBadge=new JLabel(channel.label);
            channelBadge.setFont(Cabin.font(Font.BOLD,10.5f));
            channelBadge.setOpaque(true);
            channelBadge.setBorder(BorderFactory.createEmptyBorder(1,6,1,6));
            channelBadge.setForeground(Color.WHITE);
            channelBadge.setBackground(switch(channel){
                case BOTH -> Christmas.PINE;
                case LAN -> new Color(142,102,64);
                case CLOUD -> new Color(56,114,158);
                case NONE -> new Color(156,146,134);
            });
            titleLine.add(primary);
            titleLine.add(channelBadge);
            JLabel secondary=new JLabel(sig);
            secondary.setFont(Cabin.font(Font.PLAIN,12f));
            secondary.setForeground(selected?Cabin.PAPER:Cabin.MUTED);
            textCol.add(titleLine);
            textCol.add(secondary);
            row.add(textCol,BorderLayout.CENTER);
            var buttons=new JPanel(new BorderLayout(4,0));buttons.setOpaque(false);
            var main=new JButton(action(social,p.id()));main.setEnabled(!main.getText().equals(I18n.t("已申请")));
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
        JButton inbox=new JButton(I18n.t("信箱"));inbox.addActionListener(e->pet.openMailDirectory());navigation.add(inbox);
        JPanel side=new JPanel(new BorderLayout());side.add(navigation,BorderLayout.NORTH);
        side.setBorder(BorderFactory.createEmptyBorder(0,0,0,12));body.add(side,BorderLayout.WEST);
        body.add(new JScrollPane(list),BorderLayout.CENTER);

        JLabel status=new JLabel();
        status.setForeground(Cabin.MUTED);
        JPanel footer=new JPanel(new BorderLayout(8,0));
        JButton copy=new JButton(I18n.t("复制账号 ID"));
        copy.addActionListener(e->{
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new java.awt.datatransfer.StringSelection(pet.uid),null);
            status.setText(I18n.t("已复制你的账号 ID 到剪贴板"));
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
                    menu.add(c!=null&&c.open()?I18n.t("取消单独开放"):I18n.t("让它看见我")).addActionListener(evt->social.allow(id));
                    if(c!=null&&c.relation().equals("incoming"))menu.add(I18n.t("忽略申请")).addActionListener(evt->social.change(c,"declined",false));
                    menu.add(I18n.t("屏蔽")).addActionListener(evt->social.block(id));
                }else menu.add(I18n.t("解除屏蔽")).addActionListener(evt->social.change(c,"known",false));
                menu.show(list,e.getX(),e.getY());
            }
        });
        list.registerKeyboardAction(e->{var card=list.getSelectedValue();if(card!=null)primary.accept(card);},
            KeyStroke.getKeyStroke("ENTER"),JComponent.WHEN_FOCUSED);
        JButton knockBtn=new JButton(I18n.t("IP 敲门"));
        knockBtn.addActionListener(e->{
            var card=list.getSelectedValue();
            String ip=Cabin.prompt(view,I18n.t("IP 敲门"),I18n.t("公司内网屏蔽组播时，输入同事的 IPv4 地址直接敲门："),"");
            if(ip!=null&&ip.strip().matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}"))try{
                var address=java.net.InetAddress.getByName(ip.strip());
                if(card!=null&&social.friend(card.id()))social.reconnect(card.id(),address);
                else social.connect(address);
                status.setText(I18n.t("已向 ")+ip.strip()+I18n.t(" 发出敲门请求"));
            }catch(Exception err){status.setText(I18n.t("地址无效"));}
        });

        JButton cloudAddBtn=new JButton(I18n.t("云端加好友"));
        cloudAddBtn.addActionListener(e->{
            CloudService cloud=pet.services.cloud;
            if(cloud==null||!cloud.enabled()){
                if(Cabin.confirm(view,I18n.t("未开启云端联机"),I18n.t("云端加好友需要先开启云端联机（默认关闭）。现在打开云端联机设置吗？"))){
                    pet.openCloudSettings();
                }
                return;
            }
            String input=Cabin.prompt(view,I18n.t("云端加好友"),I18n.t("输入对方的完整账号 ID 或宠物名字检索，通过云端发送好友申请："),"");
            if(input==null||input.isBlank())return;
            String clean=input.strip();
            UUID directUuid=null;
            try{directUuid=UUID.fromString(clean);}catch(IllegalArgumentException ignored){}
            if(directUuid!=null){
                UUID target=directUuid;
                PetNetwork.background("pet-cloud-add-friend",()->{
                    try{
                        var card=cloud.addFriendByCloud(target);
                        SwingUtilities.invokeLater(()->status.setText(I18n.t("已通过云端向「")+card.petName()+I18n.t("」发送好友申请")));
                    }catch(Exception err){
                        SwingUtilities.invokeLater(()->status.setText(I18n.t("云端加好友失败：")+err.getMessage()));
                    }
                });
            }else{
                status.setText(I18n.t("正在云端搜索「")+clean+"」…");
                PetNetwork.background("pet-cloud-search-friend",()->{
                    try{
                        var matches=cloud.searchCloud(clean);
                        SwingUtilities.invokeLater(()->{
                            if(matches.isEmpty()){
                                status.setText(I18n.t("云端未找到名字包含「")+clean+I18n.t("」的宠物"));
                                return;
                            }
                            CloudClient.AccountCard picked;
                            if(matches.size()==1){
                                var only=matches.get(0);
                                String shortId=only.accountId().toString().substring(0,8);
                                boolean ok=Cabin.confirm(view,I18n.t("找到云端伙伴"),
                                        only.petName()+"（ID: "+shortId+"）"+(only.online()?I18n.t(" · 在线"):I18n.t(" · 离线"))
                                        +"\n"+I18n.t("确定向它发送好友申请吗？"));
                                if(!ok)return;
                                picked=only;
                            }else{
                                String[] options=new String[matches.size()];
                                for(int i=0;i<matches.size();i++){
                                    var m=matches.get(i);
                                    String sid=m.accountId().toString().substring(0,8);
                                    String sig=(m.signature()==null||m.signature().isBlank())?"":" · "+m.signature();
                                    options[i]=m.petName()+" (ID:"+sid+") "+(m.online()?I18n.t("[在线]"):I18n.t("[离线]"))+sig;
                                }
                                Object choice=JOptionPane.showInputDialog(view,I18n.t("选择要添加的云端伙伴："),
                                        I18n.t("云端搜索结果"),JOptionPane.PLAIN_MESSAGE,null,options,options[0]);
                                if(choice==null)return;
                                int idx=Arrays.asList(options).indexOf(choice);
                                if(idx<0)return;
                                picked=matches.get(idx);
                            }
                            PetNetwork.background("pet-cloud-add-picked",()->{
                                try{
                                    var card=cloud.addFriendByCloud(picked.accountId());
                                    SwingUtilities.invokeLater(()->status.setText(I18n.t("已通过云端向「")+card.petName()+I18n.t("」发送好友申请")));
                                }catch(Exception err){
                                    SwingUtilities.invokeLater(()->status.setText(I18n.t("云端加好友失败：")+err.getMessage()));
                                }
                            });
                        });
                    }catch(Exception err){
                        SwingUtilities.invokeLater(()->status.setText(I18n.t("云端搜索失败：")+err.getMessage()));
                    }
                });
            }
        });

        JButton cloudBtn=new JButton(I18n.t("云端联机…"));
        cloudBtn.addActionListener(e->pet.openCloudSettings());

        JPanel actions=new JPanel(new FlowLayout(FlowLayout.LEFT,6,0));
        actions.add(knockBtn);
        actions.add(cloudAddBtn);
        actions.add(cloudBtn);
        JButton connection=new JButton(I18n.t("本机状态"));actions.add(connection);
        connection.addActionListener(e->{
            java.util.List<String> currentIps=localLanAddresses();
            long seen=net.lastPeerSeen;
            String last=seen==0?I18n.t("本次启动尚未发现"):new java.text.SimpleDateFormat("HH:mm:ss").format(new Date(seen));

            JPanel panel=new JPanel(new BorderLayout(0,10));
            panel.setOpaque(false);

            JPanel ipSection=new JPanel(new BorderLayout(0,6));
            ipSection.setOpaque(false);
            JLabel ipTitle=new JLabel(I18n.t("可用局域网 IP（点击即复制）"));
            ipTitle.setFont(Cabin.font(Font.BOLD,13f));
            ipTitle.setForeground(Cabin.INK);
            ipSection.add(ipTitle,BorderLayout.NORTH);

            JLabel copyFeedback=new JLabel(" ");
            copyFeedback.setFont(Cabin.font(Font.PLAIN,12f));
            copyFeedback.setForeground(Cabin.MOSS);

            JPanel ipChips=new JPanel(new GridLayout(0,2,8,6));
            ipChips.setOpaque(false);
            if(currentIps.isEmpty()){
                JLabel none=new JLabel(I18n.t("未检测到可用局域网 IPv4"));
                none.setFont(Cabin.font(Font.PLAIN,12.5f));
                none.setForeground(Cabin.MUTED);
                ipChips.add(none);
            }else{
                for(String ip:currentIps){
                    JButton chip=new JButton(ip+"  📋");
                    Cabin.styleButton(chip);
                    chip.setFont(Cabin.font(Font.BOLD,12.5f));
                    chip.setToolTipText(I18n.t("点击复制 ")+ip);
                    chip.addActionListener(ev->{
                        java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                                .setContents(new java.awt.datatransfer.StringSelection(ip),null);
                        copyFeedback.setText(I18n.t("已复制 ")+ip+I18n.t(" ✓（发给同事用「IP 敲门」直连）"));
                        status.setText(I18n.t("已复制本机 IP：")+ip);
                    });
                    ipChips.add(chip);
                }
            }
            ipSection.add(ipChips,BorderLayout.CENTER);
            ipSection.add(copyFeedback,BorderLayout.SOUTH);
            panel.add(ipSection,BorderLayout.NORTH);

            var info=new JTextArea(I18n.t("发现服务：")+net.status+I18n.t("\n公开串门：")+(net.visible?I18n.t("开启"):I18n.t("关闭"))+I18n.t("\n最近发现伙伴：")+last+
                I18n.t("\n附近伙伴：")+net.nearby.size()+I18n.t("\n待投递信件：")+(pet.services.mailbox==null?I18n.t("不可用"):pet.services.mailbox.pending().size())+
                I18n.t("\n\n提示：部分公司 Wi-Fi 会屏蔽组播发现，点上方任意 IP 复制发给同事，对方点「IP 敲门」即可直连。"));
            info.setLineWrap(true);info.setWrapStyleWord(true);
            info.setEditable(false);info.setOpaque(false);
            info.setFont(Cabin.font(Font.PLAIN,12.5f));
            info.setForeground(Cabin.INK);
            JScrollPane infoScroll=new JScrollPane(info,
                    ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                    ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
            infoScroll.setBorder(null);
            infoScroll.setOpaque(false);
            infoScroll.getViewport().setOpaque(false);
            panel.add(infoScroll,BorderLayout.CENTER);

            Cabin.showInfo(view,I18n.t("本机状态"),panel,520,490);
        });
        JPanel lower=new JPanel(new BorderLayout(0,8));
        lower.add(top,BorderLayout.NORTH);
        lower.add(actions,BorderLayout.CENTER);
        footer.add(status,BorderLayout.CENTER);
        footer.add(copy,BorderLayout.EAST);
        lower.add(footer,BorderLayout.SOUTH);
        body.add(lower,BorderLayout.SOUTH);

        record DisplayState(String name,Look look,String signature,CloudClient.Channel channel,boolean open,String action){}
        Map<UUID,DisplayState> previous=new HashMap<>();
        String[] lastSelfKey={null};
        Runnable refreshSelf=()->{
            String packId=pet.pack.getProperty("id","");
            String art=pet.pack.getProperty("art","classic"),coat=pet.pack.getProperty("coat","#E6A154"),cream=pet.pack.getProperty("cream","#FFF1D5");
            String curKey=packId+"|"+art+"|"+coat+"|"+cream;
            if(!curKey.equals(lastSelfKey[0])){
                lastSelfKey[0]=curKey;
                var img=new BufferedImage(46,42,BufferedImage.TYPE_INT_ARGB);
                Graphics2D g=img.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.setRenderingHint(RenderingHints.KEY_RENDERING,RenderingHints.VALUE_RENDER_QUALITY);
                g.scale(.28,.28);
                new Dog(pet.pack).draw(g,Action.GUARD,0,0,null,null,Cabin.theme());
                g.dispose();
                selfThumb.setIcon(new ImageIcon(img));
            }
            String accName=pet.accountName();
            me.setText((accName.isEmpty()?pet.title:accName+" · "+pet.title)+I18n.t("（当前值班）"));
            String mySig=pet.data.getProperty("signature","").strip();
            if(mySig.isEmpty())mySig=I18n.t("暂无签名");
            else if(mySig.length()>22)mySig=mySig.substring(0,22)+"…";
            String shortId=pet.uid!=null&&pet.uid.length()>8?pet.uid.substring(0,8):String.valueOf(pet.uid);
            String accLabel=accName.isEmpty()?I18n.t("账号 ")+shortId+I18n.t("（未设昵称）"):I18n.t("账号 ")+accName+" ("+shortId+")";
            meMeta.setText(accLabel+" · "+mySig);
            meMeta.setToolTipText(I18n.t("账号昵称：")+(accName.isEmpty()?I18n.t("未设置"):accName)+I18n.t("  账号 ID：")+pet.uid+I18n.t("  签名：")+pet.data.getProperty("signature",""));
        };
        Runnable refresh=()->{
            refreshSelf.run();
            CloudService cloud=pet.services.cloud;
            cloudBtn.setText(I18n.t("云端：")+(cloud==null?I18n.t("已关闭"):cloud.state().label));
            String term=query.getText().strip().toLowerCase(Locale.ROOT);
            var selected=list.getSelectedValue();
            Collection<PetNetwork.Profile> source;
            if(tab.getSelectedIndex()==0){
                // Nearby tab strictly shows true LAN-discovered nearby pets (cloud strangers are added via UUID or name search).
                source=net.nearby.values();
            }else if(tab.getSelectedIndex()==1){
                source=social.contacts().values();
            }else{
                source=social.book.values().stream().filter(c->c.relation().equals(tab.getSelectedIndex()==2?"incoming":"blocked")).map(LanDirectory.Contact::card).toList();
            }
            var ordered=source.stream().filter(p->p.name().toLowerCase(Locale.ROOT).contains(term)||p.id().toString().equals(term))
                .sorted(Comparator.comparing(PetNetwork.Profile::name).thenComparing(PetNetwork.Profile::id)).toList();
            boolean reorder=model.size()!=ordered.size();
            for(int i=0;!reorder&&i<ordered.size();i++)reorder=!model.get(i).id().equals(ordered.get(i).id());
            if(reorder){model.clear();previous.clear();}
            for(int i=0;i<ordered.size();i++){
                var card=ordered.get(i);var id=card.id();var c=social.lookup(id);
                CloudClient.Channel ch=cloud!=null?cloud.channelFor(id):(net.nearby.containsKey(id)?CloudClient.Channel.LAN:CloudClient.Channel.NONE);
                var state=new DisplayState(card.name(),new Look(card.art(),card.coat(),card.cream()),net.signatures.getOrDefault(id,pet.data.getProperty("signature."+id,"")),ch,c!=null&&c.open(),action(social,id));
                boolean changed=!state.equals(previous.put(id,state));
                if(reorder)model.addElement(card);else if(changed)model.set(i,card);
            }
            long pending=social.book.values().stream().filter(c->c.relation().equals("incoming")).count();
            sections[2].setText(pending==0?I18n.t("好友申请"):I18n.t("好友申请 (")+pending+")");
            if(reorder&&selected!=null)for(int i=0;i<model.size();i++)if(model.get(i).id().equals(selected.id()))list.setSelectedIndex(i);
            status.setText(net.socketReady()?(model.isEmpty()?I18n.t("暂未搜到附近小狗；若公司内网屏蔽组播，可用「IP 敲门」直连"):I18n.t("找到 ")+model.size()+I18n.t(" 位伙伴")):net.status);

        };

        Runnable find=()->{net.find();refresh.run();};
        search.addActionListener(e->find.run());query.addActionListener(e->find.run());
        var timer=new javax.swing.Timer(1000,e->refresh.run());
        view.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        view.addWindowListener(new java.awt.event.WindowAdapter(){public void windowClosed(java.awt.event.WindowEvent e){timer.stop();}});
        view.setContentPane(Cabin.frame(I18n.t("林间通讯录"),body));
        Runnable section=()->{for(int i=0;i<sections.length;i++){boolean active=i==tab.getSelectedIndex();sections[i].setBackground(active?Cabin.MOSS:Cabin.LINEN);sections[i].setForeground(active?Color.WHITE:Cabin.INK);}refresh.run();};
        tab.addActionListener(e->section.run());section.run();
        view.setMinimumSize(new Dimension(700,480));
        view.setSize(800,590);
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

    private static ImageIcon fitAvatarIcon(BufferedImage src,int w,int h){
        var img=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING,RenderingHints.VALUE_RENDER_QUALITY);
        double scale=Math.min((w-4)/(double)Math.max(1,src.getWidth()),(h-4)/(double)Math.max(1,src.getHeight()));
        int dw=Math.max(1,(int)Math.round(src.getWidth()*scale));
        int dh=Math.max(1,(int)Math.round(src.getHeight()*scale));
        g.drawImage(src,(w-dw)/2,(h-dh)/2,dw,dh,null);
        g.dispose();
        return new ImageIcon(img);
    }
}
