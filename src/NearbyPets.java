import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import javax.swing.*;

final class NearbyPets {
    static void open(Pup pet){
        PetNetwork net=pet.services.network;
        JDialog view=new JDialog(pet.frame,"附近的宠物",false);
        JPanel body=new JPanel(new BorderLayout(0,10));
        body.setBorder(BorderFactory.createEmptyBorder(14,14,14,14));
        LanDirectory social=net.social;
        if(social==null){pet.say("局域网名片暂时不可用");return;}
        JComboBox<String> tab=new JComboBox<>(new String[]{"附近小狗","我的好友","好友申请","已屏蔽"});
        JButton edit=new JButton("编辑签名");
        edit.addActionListener(e->{String value=JOptionPane.showInputDialog(view,"我的签名（最多 80 字）",pet.data.getProperty("signature",""));if(value!=null&&value.strip().length()<=80){pet.data.setProperty("signature",value.strip());pet.save();net.announce();}});
        JCheckBox hidden=new JCheckBox("对好友隐身",social.hidden());
        hidden.addActionListener(e->{pet.data.setProperty("friendHidden",String.valueOf(hidden.isSelected()));pet.save();net.announce();});
        JCheckBox strangers=new JCheckBox("接收陌生来信",Boolean.parseBoolean(pet.data.getProperty("strangerMail","true")));
        strangers.addActionListener(e->{pet.data.setProperty("strangerMail",String.valueOf(strangers.isSelected()));pet.save();});
        JPanel account=new JPanel(new FlowLayout(FlowLayout.LEFT));account.add(new JLabel(pet.title));account.add(edit);account.add(hidden);account.add(strangers);
        JTextField query=new JTextField(22);
        JButton search=new JButton("查找");
        JPanel top=new JPanel(new BorderLayout(6,0));
        top.add(new JLabel("名字或完整 ID"),BorderLayout.NORTH);top.add(query);top.add(search,BorderLayout.EAST);
        body.add(account,BorderLayout.NORTH);
        DefaultListModel<PetNetwork.Profile> model=new DefaultListModel<>();
        JList<PetNetwork.Profile> list=new JList<>(model);
        list.setCellRenderer((rows,p,i,selected,focus)->{
            var style=new Properties();
            style.setProperty("coat",p.coat());style.setProperty("cream",p.cream());style.setProperty("art",p.art());
            var img=new BufferedImage(64,60,BufferedImage.TYPE_INT_ARGB);
            Graphics2D g=img.createGraphics();g.scale(.4,.4);new Dog(style).draw(g,"值班",0,0);g.dispose();
            JPanel row=new JPanel(new BorderLayout(8,0));
            row.add(new JLabel(new ImageIcon(img)),BorderLayout.WEST);
            var label=new JTextArea(p.name()+(social.lookup(p.id())!=null&&social.lookup(p.id()).open()?" · 已单独开放":"")+"   "+(net.nearby.containsKey(p.id())?"在线":"离线")+"\n"+net.signatures.getOrDefault(p.id(),pet.data.getProperty("signature."+p.id(),"")));label.setEditable(false);label.setOpaque(false);label.setFont(new Font(Font.SERIF,Font.PLAIN,16));label.setForeground(Cabin.INK);row.add(label);
            row.setBorder(BorderFactory.createEmptyBorder(6,10,6,10));row.setBackground(selected?new Color(227,228,200):Cabin.PAPER);return row;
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
        body.add(new JScrollPane(list));
        JLabel status=new JLabel();JPanel footer=new JPanel(new BorderLayout(8,0));
        JButton copy=new JButton("复制我的 ID");
        copy.addActionListener(e->java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
            .setContents(new java.awt.datatransfer.StringSelection(pet.uid),null));
        JPanel lower=new JPanel(new GridLayout(0,1));lower.add(top);JPanel actions=new JPanel(new GridLayout(1,0));
        for(String label:new String[]{"切换单独开放","加好友 / 接受","忽略申请","屏蔽 / 解除","写信","IP 敲门"}){JButton button=new JButton(label);actions.add(button);button.addActionListener(e->{var card=list.getSelectedValue();if(label.equals("IP 敲门")){String ip=JOptionPane.showInputDialog(view,"对方的 IPv4 地址");if(ip!=null&&ip.matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}"))try{var address=java.net.InetAddress.getByName(ip);if(card!=null&&social.friend(card.id()))social.reconnect(card.id(),address);else social.connect(address);}catch(Exception err){status.setText("地址无效");}return;}if(card==null)return;switch(label){case "切换单独开放"->social.allow(card.id());case "加好友 / 接受"->social.request(card.id());case "忽略申请"->{var c=social.lookup(card.id());if(c!=null&&c.relation().equals("incoming"))social.change(c,"declined",false);}case "屏蔽 / 解除"->{if(social.blocked(card.id()))social.change(social.lookup(card.id()),"known",false);else social.block(card.id());}case "写信"->{pet.writeLetter();pet.letterDesk.address(card.id());}}});}lower.add(actions);lower.add(footer);footer.add(status);footer.add(copy,BorderLayout.EAST);body.add(lower,BorderLayout.SOUTH);
        Runnable refresh=()->{
            String term=query.getText().strip().toLowerCase(Locale.ROOT);
            var selected=list.getSelectedValue();model.clear();
            (switch(tab.getSelectedIndex()){case 0->net.nearby.values();case 1->social.contacts().values();default->social.book.values().stream().filter(c->c.relation().equals(tab.getSelectedIndex()==2?"incoming":"blocked")).map(LanDirectory.Contact::card).toList();}).stream().filter(p->p.name().toLowerCase(Locale.ROOT).contains(term)||p.id().toString().equals(term))
                .sorted(Comparator.comparing(PetNetwork.Profile::name).thenComparing(PetNetwork.Profile::id)).forEach(model::addElement);
            if(selected!=null)for(int i=0;i<model.size();i++)if(model.get(i).id().equals(selected.id()))list.setSelectedIndex(i);
            status.setText(net.socketReady()?(model.isEmpty()?"暂未找到开启串门的宠物":"找到 "+model.size()+" 位伙伴"):net.status);
        };
        Runnable find=()->{net.find();refresh.run();};
        search.addActionListener(e->find.run());query.addActionListener(e->find.run());
        var timer=new javax.swing.Timer(1000,e->refresh.run());
        view.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        view.addWindowListener(new java.awt.event.WindowAdapter(){public void windowClosed(java.awt.event.WindowEvent e){timer.stop();}});
        view.setContentPane(Cabin.frame("林间通讯录",body));
        Runnable section=()->{for(int i=0;i<sections.length;i++){boolean active=i==tab.getSelectedIndex();sections[i].setBackground(active?Cabin.MOSS:Cabin.LINEN);sections[i].setForeground(active?Color.WHITE:Cabin.INK);}refresh.run();};
        tab.addActionListener(e->section.run());section.run();view.setSize(850,655);view.setLocationRelativeTo(pet.frame);find.run();timer.start();view.setVisible(true);
    }
}
