import java.awt.*;
import java.util.List;
import java.util.function.Predicate;
import javax.swing.*;

final class MailDirectory extends JDialog {
    private static final Image PAPER=new ImageIcon(MailDirectory.class.getResource("/mail-paper.jpg")).getImage();
    private final Pup pet;
    private final Mailbox mailbox;
    private final JTabbedPane tabs=new JTabbedPane();
    private final JLabel status=new JLabel();
    private final JTextArea reading=new JTextArea();
    private final JButton reply=new JButton(I18n.t("给这只小狗写信"));
    private final JButton cancelSend=new JButton(I18n.t("删除未发信"));
    private final List<Folder> folders;
    private final javax.swing.Timer refresh=new javax.swing.Timer(800,e->update());
    private long revision=-1;

    MailDirectory(Pup pet) {
        super(pet.frame,I18n.t("邮件目录"),false);
        this.pet=pet;
        mailbox=pet.services.mailbox;
        folders=List.of(
            new Folder(I18n.t("发件箱"),state->state==Mailbox.State.WAITING||state==Mailbox.State.CLOUD_QUEUED||state==Mailbox.State.DELIVERED),
            new Folder(I18n.t("收件箱"),state->state==Mailbox.State.RECEIVED),
            new Folder(I18n.t("本地信件"),state->state==Mailbox.State.LOCAL));
        folders.forEach(folder->tabs.addTab(folder.name,new JScrollPane(folder.list)));
        tabs.addChangeListener(e->showEntry());
        reading.setEditable(false);
        reading.setLineWrap(true);
        reading.setWrapStyleWord(true);
        reading.setMargin(new Insets(9,12,9,12));
        reading.setBackground(Cabin.PAPER);
        reading.setForeground(Cabin.INK);
        reading.getAccessibleContext().setAccessibleName(I18n.t("信件内容"));
        var page=new JPanel(new BorderLayout()){
            @Override protected void paintComponent(Graphics g){
                super.paintComponent(g);
                Cabin.drawCover(g,PAPER,getWidth(),getHeight());
            }
            @Override public Insets getInsets(){return new Insets(16,18,20,18);}
        };
        var letterPane=new JScrollPane(reading);page.add(letterPane);
        var split=new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,tabs,page);
        split.setResizeWeight(.34);
        JPanel panel=new JPanel(new BorderLayout(0,8));
        panel.setBorder(BorderFactory.createEmptyBorder(12,12,12,12));
        panel.setBackground(Cabin.PAPER);
        JPanel tools=new JPanel(new FlowLayout(FlowLayout.LEFT,8,0));
        reply.addActionListener(e->{var entry=folders.get(tabs.getSelectedIndex()).list.getSelectedValue();if(entry==null)return;
            var letter=entry.letter();var id=entry.state()==Mailbox.State.RECEIVED?letter.sender():letter.recipient();
            if(id!=null){pet.writeLetter();pet.letterDesk.address(id);}
        });
        cancelSend.addActionListener(e->{
            var entry=folders.get(tabs.getSelectedIndex()).list.getSelectedValue();
            if(entry==null||!entry.state().cancellable())return;
            if(!Cabin.confirm(this,I18n.t("删除未发出的信"),I18n.t("确定删除这封尚未送达的信件吗？删除后将不再继续投递。")))return;
            try{
                boolean wasCloud=entry.state()==Mailbox.State.CLOUD_QUEUED;
                if(mailbox.cancelOutgoing(entry.letter().id())){
                    if(wasCloud&&pet.services.cloud!=null)pet.services.cloud.cancelCloudLetter(entry.letter().id());
                    update();
                    status.setText(I18n.t("已删除未发出的信件。"));
                }
            }catch(java.io.IOException err){
                status.setText(I18n.t("删除失败：")+err.getMessage());
            }
        });
        tools.add(reply);
        tools.add(cancelSend);
        panel.add(tools,BorderLayout.NORTH);
        panel.add(split,BorderLayout.CENTER);
        panel.add(status,BorderLayout.SOUTH);
        setContentPane(Cabin.frame(I18n.t("木屋信箱"),panel));
        tabs.setUI(new javax.swing.plaf.basic.BasicTabbedPaneUI(){
            @Override protected void paintTabBackground(Graphics g,int place,int index,int x,int y,int w,int h,boolean active){
                g.setColor(active?Cabin.MOSS:Cabin.LINEN);g.fillRoundRect(x,y,w,h+5,8,8);
            }
            @Override protected void paintTabBorder(Graphics g,int place,int index,int x,int y,int w,int h,boolean active){}
            @Override protected void paintContentBorder(Graphics g,int place,int index){}
        });
        Runnable tabColors=()->{for(int i=0;i<tabs.getTabCount();i++)tabs.setForegroundAt(i,i==tabs.getSelectedIndex()?Color.WHITE:Cabin.INK);};
        tabs.addChangeListener(e->tabColors.run());tabColors.run();
        tabs.setFont(Cabin.font(Font.BOLD,13f));
        tabs.setBackground(Cabin.LINEN);
        for(Folder folder:folders){
            folder.list.setBackground(new Color(241,228,198));
            var scroll=(JScrollPane)tabs.getComponentAt(folders.indexOf(folder));
            scroll.setBorder(BorderFactory.createEmptyBorder());
        }
        split.setBorder(BorderFactory.createLineBorder(new Color(144,116,78)));
        split.setDividerSize(5);split.setDividerLocation(260);
        ((javax.swing.plaf.basic.BasicSplitPaneUI)split.getUI()).getDivider().setBackground(Cabin.LINEN);
        letterPane.setOpaque(false);letterPane.getViewport().setOpaque(false);letterPane.setBorder(null);
        reading.setOpaque(false);reading.setFont(Cabin.font(Font.PLAIN,15f));
        status.setForeground(Cabin.MUTED);
        setSize(800,600);
        setMinimumSize(new Dimension(480,380));
        setLocationRelativeTo(pet.frame);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        addWindowListener(new java.awt.event.WindowAdapter(){
            @Override public void windowClosed(java.awt.event.WindowEvent e){refresh.stop();}
        });
        update();
        refresh.start();
    }

    private void update(){
        long current=mailbox.revision();
        if(current!=revision){
            revision=current;
            var entries=mailbox.entries();
            folders.forEach(folder->folder.load(entries));
        }
        showEntry();
    }

    private void showEntry(){
        int index=tabs.getSelectedIndex();
        var entry=index>=0?folders.get(index).list.getSelectedValue():null;
        if(entry==null){
            if(!reading.getText().isEmpty())reading.setText("");
            reply.setEnabled(false);
            cancelSend.setEnabled(false);
            status.setText(I18n.t("这个目录还没有信件。"));
            return;
        }
        var letter=entry.letter();
        long ts=letter.timestamp(entry.changedAt());
        String fullTime=PetMail.Letter.formatFull(ts);
        String timeLine=fullTime.isEmpty()?letter.date():letter.date()+"  （"+fullTime+"）";
        String body=timeLine+I18n.t("\n收信人  ")+letter.to()+I18n.t("\n落款  ")+letter.from()+"\n\n"+letter.body();
        if(!reading.getText().equals(body)){reading.setText(body);reading.setCaretPosition(0);}
        var peer=entry.state()==Mailbox.State.RECEIVED?letter.sender():letter.recipient();
        reply.setEnabled(peer!=null);
        cancelSend.setEnabled(entry.state().cancellable());
        var net=pet.services.network;
        var cloud=pet.services.cloud;
        String presence="";
        if(peer!=null&&net!=null&&net.social!=null&&net.social.friend(peer)){
            CloudClient.Channel ch=cloud!=null?cloud.channelFor(peer):(net.nearby.containsKey(peer)?CloudClient.Channel.LAN:CloudClient.Channel.NONE);
            presence=I18n.t(" · 通道：")+ch.label;
        }
        String stateText=switch(entry.state()){
            case WAITING -> waitingLabel();
            case CLOUD_QUEUED -> I18n.t("云端暂存 · 对方上线签收后服务器会自动删除密文");
            default -> entry.state().label;
        };
        status.setText(stateText+presence);
    }

    private String waitingLabel(){
        PetNetwork network=pet.services.network;
        CloudService cloud=pet.services.cloud;
        if(network==null||network.mail==null)return I18n.t("未寄出 · 邮件服务暂不可用");
        if(cloud!=null&&cloud.enabled())return I18n.t("未寄出 · 将按时间戳优先局域网、再走云端轮询投递");
        return I18n.t("未寄出 · 本地暂存，等待对方局域网在线后自动投递（可删除）");
    }

    private final class Folder {
        final String name;
        final Predicate<Mailbox.State> accepts;
        final DefaultListModel<Mailbox.Entry> rows=new DefaultListModel<>();
        final JList<Mailbox.Entry> list=new JList<>(rows);

        Folder(String name,Predicate<Mailbox.State> accepts){
            this.name=name;
            this.accepts=accepts;
            list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            list.setCellRenderer((items,entry,index,selected,focused)->{
                String partner=entry.state()==Mailbox.State.RECEIVED?entry.letter().from():entry.letter().to();
                JPanel card=new JPanel(new GridLayout(2,1,0,3));
                card.setBackground(selected?Cabin.MOSS:new Color(243,231,203));
                JLabel who=new JLabel(partner);who.setFont(Cabin.font(Font.BOLD,15f));
                String shortTime=PetMail.Letter.formatShort(entry.letter().timestamp(entry.changedAt()));
                String stamp=shortTime.isEmpty()?entry.letter().date():shortTime;
                JLabel date=new JLabel(entry.state().label+"   ·   "+stamp);
                date.setFont(Cabin.font(Font.PLAIN,12f));
                who.setForeground(selected?Color.WHITE:Cabin.INK);
                date.setForeground(selected?Cabin.PAPER:Cabin.MUTED);
                card.setBorder(BorderFactory.createEmptyBorder(8,12,8,10));card.add(who);card.add(date);return card;
            });
            list.addListSelectionListener(e->{if(!e.getValueIsAdjusting())showEntry();});
        }

        void load(List<Mailbox.Entry> entries){
            var selected=list.getSelectedValue();
            rows.clear();
            int selectedIndex=-1;
            for(var entry:entries){
                if(!accepts.test(entry.state()))continue;
                if(selected!=null&&selected.letter().id().equals(entry.letter().id()))selectedIndex=rows.size();
                rows.addElement(entry);
            }
            if(!rows.isEmpty())list.setSelectedIndex(Math.max(0,selectedIndex));
        }
    }
}
