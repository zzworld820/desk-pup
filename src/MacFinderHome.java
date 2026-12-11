import com.sun.jna.Library;
import com.sun.jna.Native;
import java.awt.Color;
import java.awt.Desktop;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsDevice;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.desktop.AppReopenedListener;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JWindow;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;

final class MacFinderHome {
    static final int WIDTH=104, HEIGHT=116;
    private static final int ROOM_WIDTH=624, ROOM_HEIGHT=416, TOOLBAR_HEIGHT=52;
    private static final long WALK_IN=TimeUnit.MILLISECONDS.toNanos(1050);
    private static final long POLL_INTERVAL=TimeUnit.MILLISECONDS.toNanos(450);
    private static final long RETRY_INTERVAL=TimeUnit.SECONDS.toNanos(3);
    private static final double SCALE=.63;

    private enum State { PREPARING, LEAVING, INSIDE }
    private final Pup pet;
    private final Path directory;
    private State state;
    private JWindow sprite;
    private Point desktopPosition, doorPosition;
    private long departure, nextProbe, roomSince;
    private SwingWorker<FinderBounds,Void> probe;
    private FinderBounds measured;
    private Rectangle floor;
    private boolean mouseWasDown;
    private double fromX=.18, fromY=.62, toX=.18, toY=.62;
    private double x=.18,y=.62;
    private int direction=1;
    private long walkFrom, walkUntil, restUntil;
    private MouseState mouseState;

    MacFinderHome(Pup pet,Path directory){
        this.pet=pet;
        this.directory=directory;
    }

    static boolean supported(){return System.getProperty("os.name").startsWith("Mac");}
    boolean active(){return state!=null;}

    void registerDock(){
        if(!Desktop.isDesktopSupported())return;
        Desktop desktop=Desktop.getDesktop();
        if(desktop.isSupported(Desktop.Action.APP_EVENT_REOPENED))
            desktop.addAppEventListener((AppReopenedListener)e->SwingUtilities.invokeLater(this::comeOut));
    }

    void goHome(){
        if(active() || pet.upgrading)return;
        if(!pet.hasHome()){
            pet.say(I18n.t("先给我建个家吧。"));
            return;
        }
        if(!pet.frame.getGraphicsConfiguration().getDevice()
                .isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT)){
            pet.say(I18n.t("当前屏幕暂时显示不了小屋动作。"));
            return;
        }
        state=State.PREPARING;
        pet.roaming.target=null;
        pet.act(Action.TILT,I18n.t("我去开小屋的门。"),3);
        var enter=new SwingWorker<FinderBounds,Void>(){
            @Override protected FinderBounds doInBackground()throws Exception{
                Path artwork=installArtwork(directory);
                FinderBounds room=readFinder("enter",artwork,45);
                if(room!=null && room.decorApplied()){
                    try{removeLegacyArtwork(directory,artwork);}
                    catch(IOException failure){System.err.println("清理旧小屋背景："+failure);}
                }
                return room;
            }
            @Override protected void done(){
                if(state!=State.PREPARING || probe!=this)return;
                probe=null;
                try{
                    measured=get();
                    if(measured==null)throw new IOException(I18n.t("访达小屋没有打开"));
                    desktopPosition=pet.frame.getLocation();
                    Point desired=new Point(desktopPosition.x+65,desktopPosition.y);
                    doorPosition=pet.roaming.clamp(desired);
                    if(doorPosition.distance(desktopPosition)<24)
                        doorPosition=pet.roaming.clamp(new Point(desktopPosition.x-65,desktopPosition.y));
                    pet.look=Integer.compare(doorPosition.x,desktopPosition.x);
                    pet.act(Action.WALK,measured.decorApplied()?I18n.t("我先回家啦。"):I18n.t("访达没确认小屋背景。"),3);
                    departure=System.nanoTime();
                    state=State.LEAVING;
                }catch(InterruptedException interrupted){
                    Thread.currentThread().interrupt();
                    state=null;
                }catch(ExecutionException | IOException failure){
                    Throwable cause=failure instanceof ExecutionException && failure.getCause()!=null
                            ?failure.getCause():failure;
                    System.err.println("打开访达小屋："+cause);
                    state=null;
                    pet.say(cause.getMessage()!=null && cause.getMessage().contains("-1743")
                            ?I18n.t("请允许小狗操作访达。"):I18n.t("小屋暂时打不开，我在桌面等你。"));
                }
            }
        };
        probe=enter;
        enter.execute();
    }

    void comeOut(){
        if(state==null || pet.upgrading)return;
        if(probe!=null){probe.cancel(true);probe=null;}
        if(sprite!=null){sprite.dispose();sprite=null;}
        state=null;
        measured=null;
        floor=null;
        mouseWasDown=false;
        if(desktopPosition!=null)pet.frame.setLocation(pet.roaming.clamp(desktopPosition));
        desktopPosition=null;
        pet.touched=System.currentTimeMillis();
        pet.act(Action.STRETCH,I18n.t("我出来啦。"),3);
        pet.frame.setVisible(true);
        pet.frame.repaint();
    }

    float desktopOpacity(long now){
        if(state!=State.LEAVING)return 1;
        double progress=(now-departure)/(double)WALK_IN;
        return (float)Math.max(0,Math.min(1,(1-progress)*2.2));
    }

    boolean step(long now,FestivalTheme festival){
        if(state==State.LEAVING){
            double progress=Math.min(1,(now-departure)/(double)WALK_IN);
            pet.frame.setLocation((int)Math.round(desktopPosition.x+progress*(doorPosition.x-desktopPosition.x)),
                    (int)Math.round(desktopPosition.y+progress*(doorPosition.y-desktopPosition.y)));
            if(progress<1)return false;
            pet.frame.setVisible(false);
            pet.setPose(Action.NAP,null,0);
            measured=null;
            roomSince=now;
            nextProbe=now;
            x=.18;
            y=.62;
            restUntil=now+TimeUnit.SECONDS.toNanos(1);
            walkUntil=0;
            state=State.INSIDE;
        }
        if(state!=State.INSIDE)return false;
        paintRoomPet(now,festival);
        return true;
    }

    private void paintRoomPet(long now,FestivalTheme festival){
        if(mouseState==null)mouseState=loadMouseState();
        boolean mouseDown=mouseState!=null && mouseState.CGEventSourceButtonState(0,0)!=0;
        if(mouseDown && !pointerOnSprite()){
            // Remove the overlay while Finder may be moving, resizing, or dragging an item.
            hideSprite();
            measured=null;
            mouseWasDown=true;
            return;
        }
        if(mouseWasDown){
            mouseWasDown=false;
            measured=null;
            floor=null;
            nextProbe=now;
        }
        if(now>=nextProbe && probe==null)queryBounds(now);
        if(floor==null || measured==null){hideSprite();return;}
        walk(now);
        if(sprite==null)createSprite();
        Point spot=position(floor,x,y);
        sprite.setLocation(spot);
        JComponent painter=(JComponent)sprite.getContentPane();
        painter.putClientProperty("festival",festival);
        if(!sprite.isVisible())sprite.setVisible(true);
        painter.repaint();
    }

    private boolean pointerOnSprite(){
        if(sprite==null || !sprite.isVisible())return false;
        var pointer=MouseInfo.getPointerInfo();
        return pointer!=null && sprite.getBounds().contains(pointer.getLocation());
    }

    private void queryBounds(long now){
        nextProbe=now+POLL_INTERVAL;
        var refresh=new SwingWorker<FinderBounds,Void>(){
            @Override protected FinderBounds doInBackground()throws Exception{
                return readFinder("poll",null,3);
            }
            @Override protected void done(){
                if(state!=State.INSIDE || probe!=this)return;
                probe=null;
                try{
                    FinderBounds current=get();
                    // One consistent follow-up sample keeps the pet hidden during live resize.
                    floor=current!=null && current.equals(measured)
                            ?walkingArea(current.frame(),current.sidebar(),pet.roaming.screens):null;
                    measured=current;
                    if(current==null)nextProbe=System.nanoTime()+TimeUnit.SECONDS.toNanos(1);
                }catch(InterruptedException interrupted){
                    Thread.currentThread().interrupt();
                    measured=null;
                    floor=null;
                }catch(ExecutionException failure){
                    measured=null;
                    floor=null;
                    nextProbe=System.nanoTime()+RETRY_INTERVAL;
                }
                if(floor==null)hideSprite();
            }
        };
        probe=refresh;
        refresh.execute();
    }

    private void walk(long now){
        if(now<walkUntil){
            double t=(now-walkFrom)/(double)(walkUntil-walkFrom);
            double ease=t*t*(3-2*t);
            x=fromX+(toX-fromX)*ease;
            y=fromY+(toY-fromY)*ease;
        }else if(now>=restUntil){
            if(walkUntil!=0){x=toX;y=toY;}
            fromX=x;
            fromY=y;
            toX=x<.5?.72+pet.rng.nextDouble()*.18:.10+pet.rng.nextDouble()*.19;
            toY=.42+pet.rng.nextDouble()*.45;
            direction=Double.compare(toX,x);
            walkFrom=now;
            walkUntil=now+TimeUnit.MILLISECONDS.toNanos(2400);
            restUntil=walkUntil+TimeUnit.SECONDS.toNanos(5);
        }else if(walkUntil!=0){
            x=toX;
            y=toY;
        }
    }

    private void hideSprite(){if(sprite!=null && sprite.isVisible())sprite.setVisible(false);}

    private void createSprite(){
        sprite=new JWindow();
        sprite.setBackground(new Color(0,0,0,0));
        sprite.setFocusableWindowState(false);
        sprite.setAutoRequestFocus(false);
        sprite.setAlwaysOnTop(true);
        JComponent painter=new JComponent(){
            @Override protected void paintComponent(Graphics raw){
                var g=(Graphics2D)raw.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                var animal=(Graphics2D)g.create();
                animal.scale(SCALE,SCALE);
                long now=System.nanoTime();
                pet.dog.draw(animal,now<walkUntil?Action.WALK:Action.NAP,
                        (now-roomSince)/1e9,direction,null,null,(FestivalTheme)getClientProperty("festival"));
                animal.dispose();
                g.dispose();
            }
        };
        painter.setLayout(null);
        JButton exit=new JButton(I18n.t("出来"));
        exit.setFont(new Font(Font.DIALOG,Font.PLAIN,12));
        exit.setFocusable(false);
        exit.setToolTipText(I18n.t("叫小狗出来"));
        exit.addActionListener(event->comeOut());
        exit.setBounds(17,91,70,24);
        painter.add(exit);
        sprite.setContentPane(painter);
        sprite.setSize(WIDTH,HEIGHT);
    }

    private static void copyResource(String resource,Path destination)throws IOException{
        try(var in=MacFinderHome.class.getResourceAsStream(resource)){
            if(in==null)throw new IOException(I18n.t("找不到小屋素材 ")+resource);
            byte[] bytes=in.readAllBytes();
            if(!Files.isRegularFile(destination) || Files.size(destination)!=bytes.length ||
                    !java.util.Arrays.equals(bytes,Files.readAllBytes(destination)))
                PetUpdates.replace(destination,bytes);
        }
    }

    static Path installArtwork(Path directory)throws IOException{
        Path decorations=Files.createDirectories(directory.toAbsolutePath().getParent().resolve("home-artwork"));
        if(!Files.isDirectory(decorations,java.nio.file.LinkOption.NOFOLLOW_LINKS))
            throw new IOException(I18n.t("小屋背景目录无效"));
        Path artwork=decorations.resolve("finder-home.jpg");
        copyResource("/finder-home.jpg",artwork);
        return artwork;
    }

    static void removeLegacyArtwork(Path directory,Path artwork)throws IOException{
        Path legacy=directory.resolve(".desk-pup-room");
        if(!Files.isDirectory(legacy,java.nio.file.LinkOption.NOFOLLOW_LINKS))return;
        Path picture=legacy.resolve("finder-home.jpg");
        if(Files.isRegularFile(picture,java.nio.file.LinkOption.NOFOLLOW_LINKS) && Files.mismatch(picture,artwork)==-1)
            Files.deleteIfExists(picture);
        try{Files.deleteIfExists(legacy);}
        catch(java.nio.file.DirectoryNotEmptyException occupied){/* Keep any other files in the old folder. */}
    }

    private FinderBounds readFinder(String request,Path artwork,int timeout)throws IOException,InterruptedException{
        var builder=new ProcessBuilder("/usr/bin/osascript","-",directory.toString(),request,
                Integer.toString(ROOM_WIDTH),Integer.toString(ROOM_HEIGHT),Integer.toString(TOOLBAR_HEIGHT));
        if(artwork!=null)builder.command().add(artwork.toString());
        var process=builder.redirectErrorStream(true).start();
        try{
            try(var source=MacFinderHome.class.getResourceAsStream("/finder-home.applescript");
                var stdin=process.getOutputStream()){
                if(source==null)throw new IOException(I18n.t("找不到小屋的访达脚本"));
                source.transferTo(stdin);
            }
            if(!process.waitFor(timeout,TimeUnit.SECONDS))throw new IOException(I18n.t("等待访达响应超时"));
            String result=new String(process.getInputStream().readNBytes(2048),StandardCharsets.UTF_8).strip();
            if(process.exitValue()!=0)throw new IOException(result);
            return FinderBounds.parse(result);
        }finally{
            if(process.isAlive())process.destroyForcibly();
        }
    }

    record FinderBounds(Rectangle frame,int sidebar,boolean decorApplied){
        static FinderBounds parse(String text)throws IOException{
            if(text.isEmpty())return null;
            String[] coordinates=text.split(",");
            try{
                if(coordinates.length!=6)throw new IllegalArgumentException();
                int left=Integer.parseInt(coordinates[0]),top=Integer.parseInt(coordinates[1]);
                int right=Integer.parseInt(coordinates[2]),bottom=Integer.parseInt(coordinates[3]);
                int sidebar=Integer.parseInt(coordinates[4]);
                if(right<=left || bottom<=top || sidebar<0)throw new IllegalArgumentException();
                boolean decorApplied=switch(coordinates[5]){
                    case "applied" -> true;
                    case "unconfirmed","not-checked" -> false;
                    default -> throw new IllegalArgumentException();
                };
                return new FinderBounds(new Rectangle(left,top,right-left,bottom-top),sidebar,decorApplied);
            }catch(IllegalArgumentException invalid){throw new IOException(I18n.t("访达返回了无效的小屋边界"),invalid);}
        }
    }

    static Rectangle walkingArea(Rectangle frame,int sidebar,List<Rectangle> screens){
        int left=Math.min(sidebar,frame.width)+10;
        int width=Math.min(ROOM_WIDTH,frame.width-Math.min(sidebar,frame.width));
        int height=Math.min(ROOM_HEIGHT,frame.height-TOOLBAR_HEIGHT);
        int top=TOOLBAR_HEIGHT+Math.max(0,height/3);
        var room=new Rectangle(frame.x+left,frame.y+top,width-22,TOOLBAR_HEIGHT+height-top-28);
        Rectangle best=null;
        for(Rectangle screen:screens){
            Rectangle visible=room.intersection(screen);
            if(visible.width>=WIDTH && visible.height>=HEIGHT &&
                    (best==null || (long)visible.width*visible.height>(long)best.width*best.height))
                best=visible;
        }
        return best;
    }

    static Point position(Rectangle floor,double x,double y){
        return new Point(floor.x+(int)Math.round((floor.width-WIDTH)*Math.max(0,Math.min(1,x))),
                floor.y+(int)Math.round((floor.height-HEIGHT)*Math.max(0,Math.min(1,y))));
    }

    public interface MouseState extends Library {
        byte CGEventSourceButtonState(int state,int button);
    }
    private static MouseState loadMouseState(){
        try{return Native.load("/System/Library/Frameworks/CoreGraphics.framework/CoreGraphics",MouseState.class);}
        catch(LinkageError unavailable){return (state,button)->0;}
    }
}
