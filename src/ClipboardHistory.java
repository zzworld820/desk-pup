import java.awt.*;
import java.awt.datatransfer.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import javax.imageio.ImageIO;
import javax.swing.*;
import com.google.gson.Gson;

/** Local clipboard journal. Clipboard access and image encoding run off the event thread. */
final class ClipboardHistory {
    record Item(String kind,String value){
        @Override public String toString(){
            if(kind.equals("image"))return I18n.t("图片 · PNG");
            String preview=value.substring(0,Math.min(value.length(),110)).replaceAll("\\s+"," ");
            return kind.equals("files")?I18n.t("文件 · ")+preview:preview;
        }
    }
    private final Pup pet;
    private final Gson json=new Gson();
    private final Path path=Pup.home.resolve("clipboard-history.json");
    private final Path pictures=Pup.home.resolve("clipboard-images");
    private final List<Item> items=new ArrayList<>();
    private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"local-clipboard");t.setDaemon(true);return t;});
    private volatile boolean enabled;
    private volatile boolean memoryOnly;
    private volatile int limit;
    private Transferable previous;
    private Item last;
    private JDialog dialog;
    private Runnable refreshSearch=()->{};
    private final DefaultListModel<Item> model=new DefaultListModel<>();
    private final JLabel status=new JLabel();
    private final Clipboard board;
    ClipboardHistory(Pup pet){this(pet,Toolkit.getDefaultToolkit().getSystemClipboard());}
    ClipboardHistory(Pup pet,Clipboard board){
        this.board=board;
        this.pet=pet;
        limit=Math.max(1,Math.min(100,pet.num("clipboardLimit",10)));
        enabled=Boolean.parseBoolean(pet.data.getProperty("clipboardEnabled","true"));
        memoryOnly=Boolean.parseBoolean(pet.data.getProperty("clipboardMemoryOnly"));
        worker.execute(()->{
            if(!memoryOnly && Files.isRegularFile(path))try(var reader=Files.newBufferedReader(path)){
                boolean migrated=false;
                for(Item entry:json.fromJson(reader,Item[].class)){
                    if(entry.kind.equals("image")&&!imageFile(entry.value)){
                        entry=storeImage(Base64.getDecoder().decode(entry.value));migrated=true;
                    }
                    items.add(entry);
                }
                trim();if(migrated)save();else publish();
            }catch(Exception failure){notice(I18n.t("读取本机历史失败"));}
        });
        worker.scheduleWithFixedDelay(this::sample,0,800,TimeUnit.MILLISECONDS);
    }
    private void notice(String message){SwingUtilities.invokeLater(()->status.setText(message));}
    private void sample(){
        if(!enabled)return;
        try{
            Transferable data=board.getContents(null);
            if(data==null||data==previous)return;
            Item item=read(data);
            previous=data;
            if(item==null||item.equals(last)||!enabled)return;
            last=item;items.remove(item);items.add(0,item);trim();save();
        }catch(IllegalStateException busy){/* system clipboard temporarily locked */}
        catch(Exception failure){notice(I18n.t("暂时无法读取剪贴板"));}
    }
    private Item read(Transferable data)throws Exception{
        if(data.isDataFlavorSupported(DataFlavor.javaFileListFlavor)){
            var files=(List<?>)data.getTransferData(DataFlavor.javaFileListFlavor);
            return new Item("files",json.toJson(files.stream().map(Object::toString).toList()));
        }
        if(data.isDataFlavorSupported(DataFlavor.stringFlavor)){
            String s=(String)data.getTransferData(DataFlavor.stringFlavor);
            if(s.length()>1024*1024){notice(I18n.t("已跳过超过 1 MB 字符的文本"));return null;}
            return s.isEmpty()?null:new Item("text",s);
        }
        if(data.isDataFlavorSupported(DataFlavor.imageFlavor)){
            Image im=(Image)data.getTransferData(DataFlavor.imageFlavor);
            int w=im.getWidth(null),h=im.getHeight(null);
            if(w<=0||h<=0||(long)w*h>16000000){notice(I18n.t("已跳过尺寸过大的图片"));return null;}
            var bitmap=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);var g=bitmap.createGraphics();g.drawImage(im,0,0,null);g.dispose();
            var out=new ByteArrayOutputStream();ImageIO.write(bitmap,"png",out);
            if(out.size()>8*1024*1024){notice(I18n.t("已跳过超过 8 MB 的图片"));return null;}
            return storeImage(out.toByteArray());
        }
        return null;
    }
    private static boolean imageFile(String name){return name.matches("[a-f0-9]{64}[.]png");}
    private Item storeImage(byte[] bytes)throws Exception{
        if(memoryOnly)return new Item("image",Base64.getEncoder().encodeToString(bytes));
        String name=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes))+".png";
        Files.createDirectories(pictures);
        if(!Files.exists(pictures.resolve(name)))PetUpdates.replace(pictures.resolve(name),bytes);
        return new Item("image",name);
    }
    private BufferedImage loadImage(Item item)throws IOException{
        if(!imageFile(item.value))return ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(item.value)));
        return ImageIO.read(pictures.resolve(item.value).toFile());
    }
    private void trim(){
        long size=0;
        for(int i=0;i<items.size();i++){
            var item=items.get(i);size+=item.kind.equals("image")&&imageFile(item.value)?pictures.resolve(item.value).toFile().length():item.value.length();
            if(i>=limit||size>32*1024*1024){items.subList(i,items.size()).clear();break;}
        }
    }
    private void save(){
        if(memoryOnly){publish();return;}
        try{
            for(int i=0;i<items.size();i++){
                Item entry=items.get(i);
                if(entry.kind.equals("image")&&!imageFile(entry.value)){
                    try{items.set(i,storeImage(Base64.getDecoder().decode(entry.value)));}
                    catch(Exception ignored){}
                }
            }
            PetUpdates.replace(path,json.toJson(items).getBytes(StandardCharsets.UTF_8));
            if(Files.isDirectory(pictures))try(var files=Files.newDirectoryStream(pictures,"*.png")){
                var keep=new HashSet<String>();for(Item item:items)if(item.kind.equals("image"))keep.add(item.value);
                for(Path file:files){String name=file.getFileName().toString();if(imageFile(name)&&!keep.contains(name))Files.deleteIfExists(file);}
            }
        }
        catch(IOException failure){notice(I18n.t("本次历史未能保存到磁盘"));}
        publish();
    }
    private void wipeDisk(){
        try{
            Files.deleteIfExists(path);
            if(Files.isDirectory(pictures))try(var files=Files.newDirectoryStream(pictures,"*.png")){
                for(Path file:files)if(imageFile(file.getFileName().toString()))Files.deleteIfExists(file);
            }
        }catch(IOException failure){notice(I18n.t("清理磁盘历史失败"));}
    }
    private void publish(){
        var snapshot=List.copyOf(items);
        SwingUtilities.invokeLater(()->{model.clear();snapshot.forEach(model::addElement);refreshSearch.run();});
    }
    private void restore(Item item){
        if(item==null)return;
        worker.execute(()->{try{
            Transferable value;
            if(item.kind.equals("text"))value=new StringSelection(item.value);
            else{
                boolean image=item.kind.equals("image");
                var flavor=image?DataFlavor.imageFlavor:DataFlavor.javaFileListFlavor;
                Object payload=image?loadImage(item):
                    Arrays.stream(json.fromJson(item.value,String[].class)).map(File::new).toList();
                value=new Transferable(){
                    public DataFlavor[] getTransferDataFlavors(){return new DataFlavor[]{flavor};}
                    public boolean isDataFlavorSupported(DataFlavor f){return flavor.equals(f);}
                    public Object getTransferData(DataFlavor f)throws UnsupportedFlavorException{if(!isDataFlavorSupported(f))throw new UnsupportedFlavorException(f);return payload;}
                };
            }
            board.setContents(value,null);last=item;notice(I18n.t("已复制，可以粘贴"));
        }catch(Exception failure){notice(I18n.t("未能写入系统剪贴板"));}});
    }
    JMenu menu(){
        JMenu menu=new JMenu(I18n.t("剪贴板历史"));
        menu.setDelay(120);
        menu.addMenuListener(new javax.swing.event.MenuListener(){
            public void menuSelected(javax.swing.event.MenuEvent event){
                menu.removeAll();
                if(model.isEmpty()){
                    JMenuItem empty=new JMenuItem(enabled?I18n.t("暂无复制记录"):I18n.t("尚未开启记录"));
                    empty.setEnabled(false);menu.add(empty);
                }
                // Snapshot each item so new copies cannot change what a click restores.
                int shown=Math.min(10,model.size());
                for(int i=0;i<shown;i++){
                    Item entry=model.get(i);
                    String preview=entry.toString();
                    if(preview.length()>46)preview=preview.substring(0,46)+"…";
                    JMenuItem row=new JMenuItem((i+1)+"  "+preview);
                    row.addActionListener(e->restore(entry));menu.add(row);
                }
                menu.addSeparator();
                JMenuItem settings=new JMenuItem(model.size()>shown?I18n.t("全部历史与设置…"):I18n.t("历史与设置…"));
                settings.addActionListener(e->open());menu.add(settings);
            }
            public void menuDeselected(javax.swing.event.MenuEvent event){}
            public void menuCanceled(javax.swing.event.MenuEvent event){}
        });
        return menu;
    }
    void open(){
        if(dialog!=null&&dialog.isDisplayable()){dialog.toFront();return;}
        dialog=new JDialog(pet.frame,I18n.t("剪贴板历史"),false);
        var page=new JPanel(new BorderLayout(8,8));page.setBorder(BorderFactory.createEmptyBorder(10,14,12,14));
        var settings=new JPanel(new FlowLayout(FlowLayout.LEFT,8,2));
        var toggle=new JCheckBox(I18n.t("记录剪贴板"),enabled);settings.add(toggle);
        toggle.addActionListener(e->{enabled=toggle.isSelected();pet.data.setProperty("clipboardEnabled",""+enabled);pet.save();status.setText(enabled?(memoryOnly?I18n.t("仅内存记录中"):I18n.t("正在记录")):I18n.t("已暂停"));});
        var memoryToggle=new JCheckBox(I18n.t("仅内存保存（退出清空）"),memoryOnly);settings.add(memoryToggle);
        memoryToggle.addActionListener(e->{
            memoryOnly=memoryToggle.isSelected();
            pet.data.setProperty("clipboardMemoryOnly",""+memoryOnly);
            pet.save();
            if(memoryOnly){worker.execute(this::wipeDisk);status.setText(I18n.t("已切换为仅内存保存，退出后清空"));}
            else{worker.execute(this::save);status.setText(enabled?I18n.t("正在记录到本机"):I18n.t("已暂停"));}
        });
        settings.add(new JLabel(I18n.t("最多保留")));var count=new JSpinner(new SpinnerNumberModel(limit,1,100,1));settings.add(count);settings.add(new JLabel(I18n.t("条")));
        count.addChangeListener(e->{limit=(int)count.getValue();pet.data.setProperty("clipboardLimit",""+limit);pet.save();worker.execute(()->{trim();save();});});
        page.add(settings,BorderLayout.NORTH);

        var filtered=new DefaultListModel<Item>();
        var list=new JList<>(filtered);
        var search=new JTextField();
        refreshSearch=()->{
            String query=search.getText().strip().toLowerCase(Locale.ROOT);
            Item selected=list.getSelectedValue();filtered.clear();
            for(int i=0;i<model.size();i++){
                Item item=model.get(i);
                String value=item.kind.equals("image")?I18n.t("图片 PNG"):item.value;
                if(query.isEmpty()||value.toLowerCase(Locale.ROOT).contains(query))filtered.addElement(item);
            }
            if(selected!=null)list.setSelectedValue(selected,false);
        };
        search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener(){
            public void insertUpdate(javax.swing.event.DocumentEvent e){refreshSearch.run();}
            public void removeUpdate(javax.swing.event.DocumentEvent e){refreshSearch.run();}
            public void changedUpdate(javax.swing.event.DocumentEvent e){refreshSearch.run();}
        });
        refreshSearch.run();
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFixedCellHeight(36);
        list.setCellRenderer((rows,item,index,selected,focus)->{
            String badge=switch(item.kind()){case "image"->I18n.t("图片");case "files"->I18n.t("文件");default->I18n.t("文本");};
            String summary=item.kind().equals("image")?I18n.t("PNG 截图 / 图片"):item.value().replaceAll("\\s+"," ");
            if(summary.length()>44)summary=summary.substring(0,44)+"…";
            JPanel row=new JPanel(new BorderLayout(8,0));
            row.setBorder(BorderFactory.createEmptyBorder(6,10,6,10));
            row.setBackground(selected?Cabin.MOSS:Cabin.PAPER);
            JLabel tag=new JLabel(badge);
            tag.setFont(Cabin.font(Font.BOLD,11f));
            tag.setForeground(selected?Cabin.PAPER:Cabin.MOSS);
            JLabel text=new JLabel(summary);
            text.setFont(Cabin.font(Font.PLAIN,13f));
            text.setForeground(selected?Color.WHITE:Cabin.INK);
            row.add(tag,BorderLayout.WEST);
            row.add(text,BorderLayout.CENTER);
            return row;
        });

        CardLayout previewCards=new CardLayout();
        JPanel previewPane=new JPanel(previewCards);
        JTextArea textPreview=new JTextArea(I18n.t("选择左侧条目即可预览完整内容，双击可直接复制。"));
        textPreview.setEditable(false);
        textPreview.setLineWrap(true);
        textPreview.setWrapStyleWord(true);
        textPreview.setFont(Cabin.font(Font.PLAIN,13f));
        textPreview.setMargin(new Insets(10,12,10,12));
        final BufferedImage[] currentImage={null};
        JPanel imagePreview=new JPanel(){
            @Override protected void paintComponent(Graphics raw){
                super.paintComponent(raw);
                BufferedImage img=currentImage[0];
                if(img==null)return;
                Graphics2D g=(Graphics2D)raw.create();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                int pad=14;
                int aw=Math.max(1,getWidth()-pad*2),ah=Math.max(1,getHeight()-pad*2);
                double scale=Math.min(1.0,Math.min((double)aw/img.getWidth(),(double)ah/img.getHeight()));
                int dw=(int)Math.round(img.getWidth()*scale),dh=(int)Math.round(img.getHeight()*scale);
                int dx=(getWidth()-dw)/2,dy=(getHeight()-dh)/2;
                g.drawImage(img,dx,dy,dw,dh,null);
                g.setColor(Cabin.BORDER);
                g.drawRect(dx,dy,dw,dh);
                g.dispose();
            }
        };
        previewPane.add(new JScrollPane(textPreview),"text");
        previewPane.add(imagePreview,"image");

        var copy=new JButton(I18n.t("复制选中项"));
        var clear=new JButton(I18n.t("清空历史"));
        var pending=new java.util.concurrent.atomic.AtomicReference<SwingWorker<BufferedImage,Void>>();
        Runnable updatePreview=()->{
            var old=pending.getAndSet(null);if(old!=null)old.cancel(true);
            Item item=list.getSelectedValue();
            copy.setEnabled(item!=null);
            clear.setEnabled(!model.isEmpty());
            if(item==null){
                currentImage[0]=null;
                textPreview.setText(I18n.t("选择左侧条目即可预览完整内容，双击可直接复制。"));
                previewCards.show(previewPane,"text");
                return;
            }
            if(item.kind().equals("image")){
                textPreview.setText(I18n.t("正在载入图片…"));previewCards.show(previewPane,"text");
                int width=Math.max(240,previewPane.getWidth()),height=Math.max(200,previewPane.getHeight());
                var loader=new SwingWorker<BufferedImage,Void>(){
                    protected BufferedImage doInBackground()throws Exception{
                        var source=loadImage(item);
                        double scale=Math.min(1,Math.min((double)width/source.getWidth(),(double)height/source.getHeight()));
                        if(scale==1)return source;
                        var thumb=new BufferedImage(Math.max(1,(int)(source.getWidth()*scale)),Math.max(1,(int)(source.getHeight()*scale)),BufferedImage.TYPE_INT_ARGB);
                        var g=thumb.createGraphics();
                        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                        g.drawImage(source,0,0,thumb.getWidth(),thumb.getHeight(),null);g.dispose();return thumb;
                    }
                    protected void done(){
                        if(isCancelled()||pending.get()!=this||!list.isShowing())return;
                        try{currentImage[0]=get();previewCards.show(previewPane,"image");imagePreview.repaint();}
                        catch(Exception failure){textPreview.setText(I18n.t("图片解码失败"));}
                    }
                };pending.set(loader);loader.execute();
            }else if(item.kind().equals("files")){
                currentImage[0]=null;
                try{
                    String[] files=json.fromJson(item.value(),String[].class);
                    textPreview.setText(String.join("\n",files));
                }catch(Exception err){
                    textPreview.setText(item.value());
                }
                textPreview.setCaretPosition(0);
                previewCards.show(previewPane,"text");
            }else{
                currentImage[0]=null;
                textPreview.setText(item.value());
                textPreview.setCaretPosition(0);
                previewCards.show(previewPane,"text");
            }
        };
        list.addListSelectionListener(e->{if(!e.getValueIsAdjusting())updatePreview.run();});
        list.addMouseListener(new java.awt.event.MouseAdapter(){
            @Override public void mouseClicked(java.awt.event.MouseEvent e){
                if(!SwingUtilities.isLeftMouseButton(e)||e.getClickCount()!=2)return;
                int i=list.locationToIndex(e.getPoint());
                if(i>=0&&list.getCellBounds(i,i).contains(e.getPoint()))restore(filtered.get(i));
            }
        });

        JPanel history=new JPanel(new BorderLayout(4,4));
        JPanel filter=new JPanel(new BorderLayout(6,0));filter.add(new JLabel(I18n.t("搜索历史")),BorderLayout.WEST);filter.add(search);
        history.add(filter,BorderLayout.NORTH);history.add(new JScrollPane(list));
        JSplitPane split=new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,history,previewPane);
        split.setResizeWeight(0.45);
        split.setDividerLocation(290);
        split.setDividerSize(5);
        split.setBorder(BorderFactory.createLineBorder(Cabin.BORDER));
        page.add(split,BorderLayout.CENTER);

        var footer=new JPanel(new BorderLayout(8,0));
        var buttons=new JPanel(new FlowLayout(FlowLayout.LEFT,6,0));
        copy.addActionListener(e->restore(list.getSelectedValue()));buttons.add(copy);
        clear.addActionListener(e->{
            if(Cabin.confirm(dialog,I18n.t("清空历史"),I18n.t("确定清空本机保存的所有剪贴板历史吗？"))){
                worker.execute(()->{items.clear();save();SwingUtilities.invokeLater(updatePreview);});
            }
        });
        buttons.add(clear);
        status.setText(enabled?(memoryOnly?I18n.t("仅内存记录中"):I18n.t("正在记录")):I18n.t("开启后记录文本、图片和文件路径"));
        status.setForeground(Cabin.MUTED);
        footer.add(buttons,BorderLayout.WEST);
        footer.add(status,BorderLayout.CENTER);
        page.add(footer,BorderLayout.SOUTH);

        dialog.setContentPane(Cabin.frame(I18n.t("剪贴板历史"),page));
        copy.setBackground(Cabin.MOSS);copy.setForeground(Color.WHITE);
        updatePreview.run();
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.setMinimumSize(new Dimension(560,420));
        dialog.setSize(700,520);
        dialog.setLocationRelativeTo(pet.frame);
        dialog.setVisible(true);
    }
}
