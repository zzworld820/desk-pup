import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.time.LocalTime;
import java.util.*;
import java.util.List;
import static java.nio.file.StandardCopyOption.*;

public class Pup {
    static final int DOG_X=38,DOG_Y=38;
    static final int MAX_ENERGY=200;
    static final String VERSION=readVersion();
    static final Path home=Path.of(System.getProperty("desk.home",System.getProperty("user.home")+"/.desk-pup"));
    static FileChannel channel;
    static FileLock lock;
    Roaming roaming;
    private BallGame ballGame;
    private PlayMoments moments;
    private final DogDrag drag=new DogDrag();
    private final DayTransition dayTransition=new DayTransition();
    private SantaSleigh sleigh;
    private FestivalTheme festival=FestivalTheme.NONE;
    final Weather weather=new Weather();
    String title,uid; long touched=System.currentTimeMillis();
    final Properties data=new Properties();
    final List<Properties> packs=new ArrayList<>();
    Properties pack;
    Dog dog;
    JFrame frame;
    JPanel canvas;
    Services services;
    private LetterDesk letterDesk;
    private MailDirectory mailDirectory;
    private Boolean windowHasSpeech;
    private boolean opaqueDesktop;
    private boolean fixedDesktopRegion;
    int food=75,energy=MAX_ENERGY,mood=75,affection=0,minutes=0,ticks=0,look=0;
    long until, speechUntil, started=System.nanoTime();
    String action="值班", speech="",last="刚刚上班";
    final Random rng=new Random();
    private static String readVersion(){
        try(var resource=Pup.class.getResourceAsStream("/desk-pup-version.txt")){
            if(resource!=null)return new String(resource.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).strip();
        }catch(IOException error){System.err.println("读取应用版本失败："+error.getMessage());}
        return "开发版";
    }
    public static void main(String[] args)throws Exception {
        Files.createDirectories(home);
        if(PetUpdates.launchActive())return;
        channel=FileChannel.open(home.resolve("instance.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE);
        lock=Boolean.getBoolean("desk.wait.lock")?channel.lock():channel.tryLock();if(lock==null)return;
        SwingUtilities.invokeLater(()->{try{new Pup().open();}catch(Exception e){JOptionPane.showMessageDialog(null,e.toString());System.exit(1);}});
    }
    void open()throws Exception{
        Properties builtin=new Properties();
        try(var r=new InputStreamReader(Objects.requireNonNull(getClass().getResourceAsStream("/dog.properties")),java.nio.charset.StandardCharsets.UTF_8)){builtin.load(r);}
        packs.add(builtin);
        Path dir=Files.createDirectories(home.resolve("packs"));
        try(var files=Files.list(dir)){for(Path f:files.filter(p->p.toString().endsWith(".properties")).sorted().toList()){
            Properties p=new Properties();p.putAll(builtin);p.remove("art");
            try(var r=Files.newBufferedReader(f)){p.load(r);new Dog(p);if(packs.stream().noneMatch(k->k.getProperty("id").equals(p.getProperty("id"))))packs.add(p);}catch(Exception ignored){}
        }}
        Path save=home.resolve("life.properties");
        if(Files.exists(save)){try(var r=Files.newBufferedReader(save)){data.load(r);}
            data.remove("christmas");
            pack=packs.stream().filter(p->p.getProperty("id").equals(data.getProperty("id"))).findFirst().orElse(builtin);
            title=data.getProperty("name",pack.getProperty("name"));uid=data.getProperty("uuid",UUID.randomUUID().toString());food=num("food",75);energy=loadEnergy();mood=num("mood",75);affection=num("affection",0);minutes=num("minutes",0);data.putIfAbsent("lastMealMinute",""+minutes);if(Boolean.parseBoolean(data.getProperty("weatherEnabled")))weather.toggle();save();desktop();
        }else adopt();
    }
    String today(){return java.time.LocalDate.now().toString();}
    int meals(){return today().equals(data.getProperty("mealDay"))?num("mealCount",0):0;}
    boolean shouldForage(){return meals()==0 && minutes-num("lastMealMinute",0)>=1440 && !today().equals(data.getProperty("forageDay"));}
    void acceptFile(String name,long size){
        int count=meals()+1;
        data.setProperty("mealDay",today());data.setProperty("mealCount",""+count);
        data.setProperty("lastMealMinute",""+minutes);
        if(count>=8)act("歪头","够了够了，直接丢垃圾桶里吧！",8);
        else{
            food=Math.min(120,food+6+(int)(2*Math.log1p(size/1024.0)));
            var meal=Cuisine.from(name);data.setProperty("lastDish",meal.dish());
            act(meal.pose(),meal.dish()+"！"+meal.line(),6);
        }
        save();
    }
    int num(String key,int fallback){return Integer.parseInt(data.getProperty(key,""+fallback));}
    private int loadEnergy(){
        int savedMax=Math.max(1,num("energyMax",100));
        int savedEnergy=Math.max(0,Math.min(savedMax,num("energy",savedMax)));
        return (int)Math.round(savedEnergy*(double)MAX_ENERGY/savedMax);
    }
    boolean save(){
        for(var e:snapshot().entrySet())data.setProperty(e.getKey(),String.valueOf(e.getValue()));
        data.setProperty("id",pack.getProperty("id"));
        Path tmp=home.resolve("life.tmp");
        try{try(var w=Files.newBufferedWriter(tmp)){data.store(w,"Desk Pup");}Files.move(tmp,home.resolve("life.properties"),ATOMIC_MOVE,REPLACE_EXISTING);return true;}
        catch(IOException e){System.err.println(e);say("存档写入失败，请检查目录权限。");return false;}
    }
    Map<String,Object> snapshot(){var state=new java.util.LinkedHashMap<String,Object>(Map.of("name",title,"food",food,"energy",energy,"mood",mood,"affection",affection,"minutes",minutes,"action",action,"last",last,"speech",speech));state.put("energyMax",MAX_ENERGY);state.put("inputScope",roaming==null?"初始化中":roaming.owner.coverage);state.put("lastDish",data.getProperty("lastDish","暂无"));state.put("ownerActivity",roaming==null?"观察中":roaming.owner.busy?"忙碌":roaming.owner.idle?"空闲":"平常");state.put("mealsToday",meals());state.put("weatherEnabled",weather.enabled);state.put("uuid",uid);state.put("hunger",Math.max(0,100-food));state.put("localTime",java.time.LocalTime.now().withNano(0).toString());state.put("weather",weather.current()?weather.city+" "+weather.condition+" "+weather.temperature+"°C":"暂无");return state;}
    void adopt(){
        JFrame f=new JFrame("工位伙伴 · 领养");f.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        Adoption view=new Adoption(packs,(choice,nickname)->{
            title=nickname;uid=UUID.randomUUID().toString();pack=choice;save();f.dispose();desktop();
        });
        f.setContentPane(view);f.getRootPane().setDefaultButton(view.adopt);
        f.pack();f.setMinimumSize(f.getSize());f.setLocationRelativeTo(null);f.setVisible(true);view.name.requestFocusInWindow();
    }
    void writeLetter(){
        if(letterDesk==null || !letterDesk.isDisplayable()){
            letterDesk=new LetterDesk(this);
            letterDesk.setVisible(true);
        }else letterDesk.toFront();
    }
    void openMailDirectory(){
        if(services.mailbox==null){say("暂时打不开邮件目录。");return;}
        if(mailDirectory==null || !mailDirectory.isDisplayable()){
            mailDirectory=new MailDirectory(this);
            mailDirectory.setVisible(true);
        }else mailDirectory.toFront();
    }

    void say(String line){speech=line;speechUntil=System.currentTimeMillis()+5200;}
    void act(String pose,String line,int seconds){
        if(ballGame!=null)ballGame.cancel();
        if(moments!=null)moments.cancel();
        drag.cancel();
        setPose(pose,line,seconds);
    }
    void setPose(String pose,String line,int seconds){action=pose;last=pose;until=System.currentTimeMillis()+seconds*1000L;if(line!=null)say(line);}
    String line(String key){String[] lines=pack.getProperty(key).split("\\|");return lines[rng.nextInt(lines.length)];}
    void desktop(){
        festival=FestivalTheme.forDate(java.time.LocalDate.now());
        moments=new PlayMoments(this);
        dog=new Dog(pack);services=new Services(this);windowHasSpeech=null;
        fixedDesktopRegion="wayland".equalsIgnoreCase(System.getenv("XDG_SESSION_TYPE")) ||
                (System.getenv("WAYLAND_DISPLAY")!=null && !System.getenv("WAYLAND_DISPLAY").isBlank());
        opaqueDesktop=Boolean.getBoolean("desk.opaque");
        frame=new JFrame(){
            @Override public void paint(Graphics graphics){
                if(fixedDesktopRegion && !opaqueDesktop && getRootPane().getWidth()>0){
                    // Window.paint clears the native surface before painting its children.
                    // The desktop panel can replace it in a single ARGB blit.
                    getRootPane().paint(graphics);
                }else{
                    super.paint(graphics);
                }
            }
        };
        frame.setUndecorated(true);frame.setAlwaysOnTop(true);
        frame.setType(Window.Type.UTILITY);
        if(!frame.getGraphicsConfiguration().getDevice().isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT)){
            opaqueDesktop=true;
        }
        Color background=opaqueDesktop?Adoption.paper:new Color(0,0,0,0);
        frame.setBackground(background);
        canvas=new JPanel(){
            private BufferedImage surface;

            @Override protected void paintComponent(Graphics raw){
                if(opaqueDesktop){
                    super.paintComponent(raw);
                    paintPet((Graphics2D)raw);
                    return;
                }
                if(getWidth()<=0 || getHeight()<=0)return;
                AffineTransform transform=((Graphics2D)raw).getTransform();
                double scaleX=transform.getScaleX(), scaleY=transform.getScaleY();
                int width=(int)Math.ceil(getWidth()*scaleX), height=(int)Math.ceil(getHeight()*scaleY);
                if(surface==null || surface.getWidth()!=width || surface.getHeight()!=height){
                    surface=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB_PRE);
                }
                Graphics2D offscreen=surface.createGraphics();
                offscreen.setComposite(AlphaComposite.Clear);
                offscreen.fillRect(0,0,width,height);
                offscreen.setComposite(AlphaComposite.SrcOver);
                offscreen.scale(scaleX,scaleY);
                paintPet(offscreen);
                offscreen.dispose();

                Graphics2D output=(Graphics2D)raw.create();
                output.setComposite(AlphaComposite.Src);
                output.drawImage(surface,0,0,getWidth(),getHeight(),null);
                output.dispose();
            }
        };
        if(fixedDesktopRegion && !opaqueDesktop){
            // The ARGB image supplies its own buffer. Swing's final SrcOver copy
            // would leave the previous pixels in parts of the window now transparent.
            frame.getRootPane().setDoubleBuffered(false);
            canvas.setDoubleBuffered(false);
        }
        canvas.setTransferHandler(new FileMeal(this));canvas.setBackground(background);canvas.setOpaque(opaqueDesktop);frame.setContentPane(canvas);frame.setSize(244,193);
        Rectangle screen=GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();frame.setLocation(screen.x+screen.width-270,screen.y+screen.height-215);
        MouseAdapter mouse=new MouseAdapter(){
            Point press,origin;DogDrag.Grip grip;BallGame.Accessory accessory;boolean dragging;long stroked;double travel;int prevX;
            javax.swing.Timer pendingGesture;
            void cancelGesture(){
                if(pendingGesture!=null)pendingGesture.stop();
            }
            public void mousePressed(MouseEvent e){
                roaming.owner.press();
                touched=System.currentTimeMillis();
                roaming.target=null;
                if(e.isPopupTrigger()||SwingUtilities.isRightMouseButton(e)){
                    cancelGesture();
                    if(ballGame.active()||moments.active()||drag.active())act("值班",null,5);
                    press=null;
                    menu(e);
                    return;
                }
                if(!SwingUtilities.isLeftMouseButton(e)||upgrading)return;
                press=e.getLocationOnScreen();
                origin=frame.getLocation();
                int x=e.getX()-DOG_X-moments.hideOffset(),y=e.getY()-DOG_Y;
                accessory=ballGame.active()||moments.active()?null:dog.accessoryAt(x,y);
                grip=dog.gripAt(x,y);
                dragging=false;
            }

            public void mouseDragged(MouseEvent e){
                if(press==null||upgrading)return;
                Point pointer=e.getLocationOnScreen();
                long now=System.nanoTime();
                if(dragging){
                    if(ballGame.holding())ballGame.moveHeld(pointer);
                    else drag.move(pointer,now);
                    return;
                }
                if(pointer.distance(press)<=5)return;
                dragging=true;
                cancelGesture();
                if(accessory!=null&&ballGame.hold(accessory,festival,pointer)){
                    setPose("歪头",null,3);
                    return;
                }
                act("被抱起来",null,2);
                drag.start(grip,origin,pointer,press,now);
            }

            public void mouseReleased(MouseEvent e){
                if(!SwingUtilities.isLeftMouseButton(e))return;
                press=null;
                if(ballGame.holding()){
                    ballGame.throwHeld(e.getLocationOnScreen(),System.nanoTime());
                    return;
                }
                if(!drag.held())return;
                drag.release(System.nanoTime());
                setPose("站稳",null,2);
            }
            @Override public void mouseClicked(MouseEvent e){
                if(!SwingUtilities.isLeftMouseButton(e)||dragging||upgrading)return;
                int x=e.getX()-DOG_X,y=e.getY()-DOG_Y;
                if(e.getClickCount()==2){
                    cancelGesture();
                    if(dog.hitsHead(x,y))pet();
                    else if(dog.hitsBody(x,y))play();
                    return;
                }
                if(e.getClickCount()!=1||ballGame.active())return;
                if(moments.click(e.getX(),e.getY(),System.nanoTime()))return;
                if(moments.active())return;
                Runnable gesture=dog.hitsPaw(x,y)?moments::highFive:dog.hitsNose(x,y)?moments::blow:null;
                if(gesture==null)return;
                cancelGesture();
                Object interval=Toolkit.getDefaultToolkit().getDesktopProperty("awt.multiClickInterval");
                int delay=interval instanceof Integer millis?Math.max(1,millis):500;
                pendingGesture=new javax.swing.Timer(delay+20,event->{
                    if(!ballGame.active()&&!moments.active()&&!upgrading)gesture.run();
                });
                pendingGesture.setRepeats(false);
                pendingGesture.start();
            }
            @Override public void mouseMoved(MouseEvent e){
                if(ballGame.active()||moments.active()||drag.active())return;
                look=Integer.compare(e.getX(),122);
                int delta=Math.abs(e.getX()-prevX);
                prevX=e.getX();
                if(!dog.hitsHead(e.getX()-DOG_X,e.getY()-DOG_Y)){travel=0;return;}
                travel+=Math.min(24,delta);
                if(travel>80&&System.currentTimeMillis()-stroked>2200){
                    pet();stroked=System.currentTimeMillis();travel=0;
                }
            }
            public void mouseEntered(MouseEvent e){long now=System.currentTimeMillis();boolean greet=now-touched>15000;touched=now;if(greet&&!ballGame.active()&&!moments.active()&&!drag.active()){roaming.target=null;act("歪头",roaming.owner.busy?"忙累了吗？我陪你歇会儿。":affection>=16?"你来啦。今天累不累？":"找我呀？",4);}}
            public void mouseWheelMoved(MouseWheelEvent e){cancelGesture();act("蹦跶","收到！活动一下。",3);}
        };
        canvas.addMouseListener(mouse);canvas.addMouseMotionListener(mouse);canvas.addMouseWheelListener(mouse);
        int hour=java.time.LocalTime.now().getHour();say(title+"："+(hour<6?"夜班也要休息呀。":hour<11?"早班打卡！":hour<14?"午饭时间到。":hour<18?"下午继续陪你。":"晚上好，该收工啦。"));shape();frame.setVisible(true);
        roaming=new Roaming(this);
        ballGame=new BallGame(this);
        sleigh=new SantaSleigh(new Random());
        new javax.swing.Timer(40,e->{
            long now=System.nanoTime();
            if(drag.active()){
                Point destination=roaming.clamp(drag.destination());
                frame.setLocation(roaming.clamp(drag.step(now,destination)));
            }else if(ballGame.active())ballGame.step(now);
            else if(!moments.active())roaming.step();
            moments.step(now);
            sleigh.step(this,now,festival==FestivalTheme.CHRISTMAS,
                    action.equals("打盹")||action.equals("晒太阳"));
            shape();
            if(fixedDesktopRegion && !opaqueDesktop)frame.repaint();
            else canvas.repaint();
        }).start();
        dayTransition.update(LocalTime.now(),System.nanoTime());
        new javax.swing.Timer(1000,e->{
            dayTransition.update(LocalTime.now(),System.nanoTime());
            tick();
        }).start();
        if(services.network!=null){refreshStyle();services.network.start();}
        services.startDebug();
    }
    void refreshStyle(){
        var b=services.network.updates.get(PetUpdates.Kind.STYLE);
        if(b==null)return;
        try {
            Properties styled=new Properties();
            styled.putAll(packs.stream().filter(x->x.getProperty("id").equals(pack.getProperty("id"))).findFirst().orElseThrow());
            styled.putAll(PetUpdates.style(b.payload()));
            dog=new Dog(styled);pack=styled;services.network.updateAppearance();canvas.repaint();
        } catch(IOException invalid){say("这件新衣暂时穿不了。");}
    }
    boolean upgrading;
    long leavingAt;
    void applyUpdate(){
        var updates=services.network.updates;
        var b=updates.get(PetUpdates.Kind.APP);
        if(upgrading || b==null || b.version()<=updates.active || !save())return;
        upgrading=true;leavingAt=System.nanoTime();
        act("伸懒腰","我回家学个新本领，一会儿见！",4);
        javax.swing.Timer leave=new javax.swing.Timer(1700,e->{
            try {
                Path launcher=PetUpdates.launcher();
                updates.activate(b);
                frame.setVisible(false);
                // Keep the life lock until the replacement process has started.
                PetUpdates.launch(launcher,"-Ddesk.wait.lock=true");
                System.exit(0);
            } catch(Exception failed){updates.undoActivation(b.version());upgrading=false;frame.setVisible(true);say("升级稍后再试，我先陪你。");}
        });
        leave.setRepeats(false);leave.start();
    }
    PlayMoments moments(){return moments;}

    boolean previewMoment(String action){
        act("值班",null,1);
        long now=System.nanoTime();
        if(action.equals("躲猫猫"))return moments.beginHide(now);
        moments.beginDrift(now,action.equals("接雪花"));
        return true;
    }

    boolean previewAccessory(BallGame.Accessory accessory){
        if(accessory==BallGame.Accessory.HAT&&festival==FestivalTheme.NONE)return false;
        act("歪头",null,2);
        Point from=dog.accessoryPoint(accessory);
        from.translate(frame.getX()+DOG_X,frame.getY()+DOG_Y);
        if(!ballGame.hold(accessory,festival,from))return false;
        Point to=new Point(from.x-115,from.y-50);
        return ballGame.throwHeld(to,System.nanoTime());
    }

    boolean previewDrag(DogDrag.Part part,int dx,int dy){
        DogDrag.Grip grip=dog.previewGrip(part);
        if(grip==null)return false;
        act("被抱起来",null,2);
        Point frameAt=frame.getLocation();
        Point press=new Point(frameAt.x+DOG_X+grip.pivot().x,frameAt.y+DOG_Y+grip.pivot().y);
        drag.start(grip,frameAt,new Point(press.x+dx*38,press.y+dy*32),press,System.nanoTime());
        javax.swing.Timer release=new javax.swing.Timer(330,e->{
            if(drag.held()&&drag.pose(System.nanoTime()).grip()==grip){
                drag.release(System.nanoTime());
                setPose("站稳",null,2);
            }
        });
        release.setRepeats(false);
        release.start();
        return true;
    }

    private void paintPet(Graphics2D raw){
        Graphics2D g=(Graphics2D)raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        if(showSpeech()){
            g.setColor(new Color(246,252,244,250));
            g.fillRoundRect(3,3,238,35,20,20);
            g.setColor(Dog.ink);
            FontMetrics metrics=g.getFontMetrics();
            String message=speech;
            while(message.length()>1 && metrics.stringWidth(message)>222){
                message=message.substring(0,message.offsetByCodePoints(message.length(),-1));
            }
            g.drawString(message,(244-metrics.stringWidth(message))/2,25);
        }
        float opacity=1f;
        if(upgrading)opacity=(float)Math.max(0,Math.min(1,(1.7-(System.nanoTime()-leavingAt)/1e9)/.8));
        else if(Boolean.getBoolean("desk.wait.lock"))opacity=(float)Math.min(1,(System.nanoTime()-started)/8e8);
        g.setComposite(AlphaComposite.SrcOver.derive(opacity));
        long now=System.nanoTime();
        Graphics2D body=(Graphics2D)g.create();
        if(moments.hideOffset()!=0)body.clipRect(34,38,172,149);
        body.translate(DOG_X+moments.hideOffset(),DOG_Y);
        dog.draw(body,action,(now-started)/1e9,look,ballGame!=null&&ballGame.active()?ballGame.gazeTarget():moments.focus(),
                Ambience.forWeather(weather),festival,drag.pose(now),ballGame==null?null:ballGame.accessory());
        dayTransition.paint(body,now);
        body.dispose();
        moments.paint(g,now);
        g.dispose();
    }
    boolean showSpeech(){return System.currentTimeMillis()<speechUntil;}
    void shape(){
        boolean hasSpeech=!opaqueDesktop && (fixedDesktopRegion || showSpeech());
        if(windowHasSpeech!=null && windowHasSpeech==hasSpeech)return;
        if(!frame.getGraphicsConfiguration().getDevice().isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSPARENT))return;
        // Reapplying the same native region can invalidate a translucent window.
        Area region=opaqueDesktop
                ?new Area(new RoundRectangle2D.Double(0,0,frame.getWidth(),frame.getHeight(),24,24))
                :new Area(new RoundRectangle2D.Double(34,38,172,149,18,18));
        if(hasSpeech)region.add(new Area(new RoundRectangle2D.Double(3,3,238,35,20,20)));
        frame.setShape(region);
        windowHasSpeech=hasSpeech;
    }
    void pet(){touched=System.currentTimeMillis();affection=Math.min(100,affection+1);mood=Math.min(100,mood+2);act("蹭手",affection>15?"熟悉的手，续摸五分钟。":"嘿嘿，摸头算福利。",4);}
    void play(){
        touched=System.currentTimeMillis();
        if(!startFetch()&&!ballGame.active())say("这儿有点挤，找块空地再扔吧。");
    }
    boolean startFetch(){
        if(!ballGame.start())return false;
        drag.cancel();
        if(moments!=null)moments.cancel();
        energy=Math.max(0,energy-1);
        mood=Math.min(100,mood+5);
        return true;
    }
    void feed(){say("拖入一个文件喂我，它会进回收站。");}
    private void updateEnergy(){
        if(ticks%60==0 && minutes%5==0)energy=Math.max(0,energy-1);
        if(ticks%4==0 && (action.equals("打盹") || action.equals("晒太阳"))){
            energy=Math.min(MAX_ENERGY,energy+4);
        }
    }
    void tick(){festival=FestivalTheme.forDate(java.time.LocalDate.now());ticks++;roaming.second();if(ticks%1200==0)weather.refresh();
        boolean minuteElapsed=ticks%60==0;
        if(minuteElapsed)minutes++;
        updateEnergy();
        if(minuteElapsed){
            if(minutes%30==0)food=Math.max(0,food-1);
            int target=82-Math.max(0,40-food)-Math.max(0,food-90)-Math.max(0,30-energy)/2;
            mood+=Integer.compare(target,mood);
            save();
        }
        if(ballGame.active()||moments.active()||drag.active()||upgrading)return;
        boolean resting=roaming.owner.busy && System.currentTimeMillis()-touched>6000;
        if(resting && (roaming.target!=null || System.currentTimeMillis()>=until)){roaming.target=null;int hour=java.time.LocalTime.now().getHour();boolean sun=weather.current() && weather.condition.equals("晴") && hour>=7 && hour<18;act(sun?"晒太阳":"打盹",null,14);}
        else if(System.currentTimeMillis()>=until){
            if(shouldForage()){data.setProperty("forageDay",today());food=Math.min(120,food+8);save();act("翻找","去废纸篓翻翻……找到点心啦。",8);}
            else if(food<30 && meals()==0)act("讨饭","饭点到了吗？",12);
            else if(energy<35)act("打盹","申请闭眼休息。",18);
            else if(weather.current()&&ticks%5==0&&(weather.temperature<=8||weather.temperature>=28||weather.raining())){boolean cold=weather.temperature<=8;act(cold?"哆嗦":weather.temperature>=28?"出汗":"歪头",cold?"冷得爪爪都缩起来啦。":weather.temperature>=28?"好热，想吹风扇。":"听，外面在下雨。",8);}
            else if(!moments.maybeStart(System.nanoTime()) && !roaming.start() && ticks%3==0){String[] poses=roaming.owner.idle?new String[]{"游泳","健身","追球","调试","伸懒腰"}:new String[]{"值班","伸懒腰","打盹","歪头"};String pose=poses[rng.nextInt(poses.length)];if(pose.equals("追球")){if(!startFetch())act("值班",null,5);}else act(pose,rng.nextInt(3)==0?line("idle"):null,10);}
        }
        if(ticks%90==0&&!resting)services.think();
    }
    void menu(MouseEvent e){
        new PetMenu(this).show(canvas,e.getX(),e.getY());
    }
}
