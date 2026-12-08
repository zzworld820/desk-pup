import java.awt.*;
import java.util.List;
import java.util.function.Predicate;
import javax.swing.*;

final class MailDirectory extends JDialog {
    private final Pup pet;
    private final Mailbox mailbox;
    private final JTabbedPane tabs=new JTabbedPane();
    private final JLabel status=new JLabel();
    private final JTextArea reading=new JTextArea();
    private final List<Folder> folders;
    private final javax.swing.Timer refresh=new javax.swing.Timer(800,e->update());
    private long revision=-1;

    MailDirectory(Pup pet) {
        super(pet.frame,"邮件目录",false);
        this.pet=pet;
        mailbox=pet.services.mailbox;
        folders=List.of(
            new Folder("发件箱",state->state==Mailbox.State.WAITING||state==Mailbox.State.DELIVERED),
            new Folder("收件箱",state->state==Mailbox.State.RECEIVED),
            new Folder("本地信件",state->state==Mailbox.State.LOCAL));
        folders.forEach(folder->tabs.addTab(folder.name,new JScrollPane(folder.list)));
        tabs.addChangeListener(e->showEntry());
        reading.setEditable(false);
        reading.setLineWrap(true);
        reading.setWrapStyleWord(true);
        reading.setMargin(new Insets(9,12,9,12));
        reading.setBackground(Adoption.paper);
        reading.setForeground(Adoption.ink);
        reading.getAccessibleContext().setAccessibleName("信件内容");
        var split=new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,tabs,new JScrollPane(reading));
        split.setResizeWeight(.48);
        JPanel panel=new JPanel(new BorderLayout(0,8));
        panel.setBorder(BorderFactory.createEmptyBorder(12,12,12,12));
        panel.setBackground(Adoption.paper);
        JPanel tools=new JPanel(new FlowLayout(FlowLayout.LEFT));JButton reply=new JButton("给这只小狗写信");
        reply.addActionListener(e->{var entry=folders.get(tabs.getSelectedIndex()).list.getSelectedValue();if(entry==null)return;
            var letter=entry.letter();var id=entry.state()==Mailbox.State.RECEIVED?letter.sender():letter.recipient();
            if(id!=null){pet.writeLetter();pet.letterDesk.address(id);}
        });tools.add(reply);panel.add(tools,BorderLayout.NORTH);panel.add(split,BorderLayout.CENTER);
        panel.add(status,BorderLayout.SOUTH);
        setContentPane(panel);
        setSize(720,460);
        setMinimumSize(new Dimension(420,350));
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
            status.setText("这个目录还没有信件。");
            return;
        }
        var letter=entry.letter();
        String body=letter.date()+"\n收信人  "+letter.to()+"\n落款  "+letter.from()+"\n\n"+letter.body();
        if(!reading.getText().equals(body)){reading.setText(body);reading.setCaretPosition(0);}
        var peer=entry.state()==Mailbox.State.RECEIVED?letter.sender():letter.recipient();
        var net=pet.services.network;
        String presence=peer!=null&&net!=null&&net.social!=null&&net.social.friend(peer)?(net.nearby.containsKey(peer)?" · 好友在线":" · 好友离线"):"";
        status.setText((entry.state()==Mailbox.State.WAITING?waitingLabel():entry.state().label)+presence);
    }

    private String waitingLabel(){
        PetNetwork network=pet.services.network;
        if(network==null||network.mail==null)return "未寄出 · 局域网邮件暂不可用";

        return "未寄出 · 等待双方在线并收到回执";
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
                var label=new DefaultListCellRenderer();
                String partner=entry.state()==Mailbox.State.RECEIVED?entry.letter().from():entry.letter().to();
                return label.getListCellRendererComponent(items,entry.state().label+"　"+partner+"　"+entry.letter().date(),
                        index,selected,focused);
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
