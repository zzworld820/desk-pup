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
        JTextField query=new JTextField(22);
        JButton search=new JButton("查找");
        JPanel top=new JPanel(new BorderLayout(6,0));
        top.add(new JLabel("名字或完整 ID"),BorderLayout.NORTH);top.add(query);top.add(search,BorderLayout.EAST);
        body.add(top,BorderLayout.NORTH);
        DefaultListModel<PetNetwork.Profile> model=new DefaultListModel<>();
        JList<PetNetwork.Profile> list=new JList<>(model);
        list.setCellRenderer((rows,p,i,selected,focus)->{
            var style=new Properties();
            style.setProperty("coat",p.coat());style.setProperty("cream",p.cream());style.setProperty("art",p.art());
            var img=new BufferedImage(64,60,BufferedImage.TYPE_INT_ARGB);
            Graphics2D g=img.createGraphics();g.scale(.4,.4);new Dog(style).draw(g,"值班",0,0);g.dispose();
            JPanel row=new JPanel(new BorderLayout(8,0));
            row.add(new JLabel(new ImageIcon(img)),BorderLayout.WEST);
            var label=new JTextArea(p.name()+"\n"+p.id());label.setEditable(false);label.setOpaque(false);row.add(label);
            row.setBackground(Adoption.paper);return row;
        });
        body.add(new JScrollPane(list));
        JLabel status=new JLabel();JPanel footer=new JPanel(new BorderLayout(8,0));
        JButton copy=new JButton("复制我的 ID");
        copy.addActionListener(e->java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
            .setContents(new java.awt.datatransfer.StringSelection(pet.uid),null));
        footer.add(status);footer.add(copy,BorderLayout.EAST);body.add(footer,BorderLayout.SOUTH);
        Runnable refresh=()->{
            String term=query.getText().strip().toLowerCase(Locale.ROOT);
            model.clear();
            net.nearby.values().stream().filter(p->p.name().toLowerCase(Locale.ROOT).contains(term)||p.id().toString().equals(term))
                .sorted(Comparator.comparing(PetNetwork.Profile::name).thenComparing(PetNetwork.Profile::id)).forEach(model::addElement);
            status.setText(net.socketReady()?(model.isEmpty()?"暂未找到开启串门的宠物":"找到 "+model.size()+" 位伙伴"):net.status);
        };
        Runnable find=()->{net.find();refresh.run();};
        search.addActionListener(e->find.run());query.addActionListener(e->find.run());
        var timer=new javax.swing.Timer(1000,e->refresh.run());
        view.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        view.addWindowListener(new java.awt.event.WindowAdapter(){public void windowClosed(java.awt.event.WindowEvent e){timer.stop();}});
        view.setContentPane(body);view.setSize(430,330);view.setLocationRelativeTo(pet.frame);find.run();timer.start();view.setVisible(true);
    }
}
