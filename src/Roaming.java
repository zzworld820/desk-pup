import java.awt.*;
import java.awt.geom.Area;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.swing.*;
import javax.swing.filechooser.FileSystemView;

/** Ambient walking and read-only observation of the desktop directory. */
class Roaming {
    final Pup p;
    List<Rectangle> screens=new ArrayList<>();
    final List<DesktopEdges.Display> displays=new ArrayList<>();
    Area usable;
    Point target, pointer;
    long stillSince=System.currentTimeMillis(), nextWalk, nextScan;
    Set<String> known;
    String observation,arrival;
    Point icon, visitingIcon;
    boolean scanning, fenceTrip;
    private boolean readingDock;
    DesktopShell.Dock dock;
    final OwnerActivity owner=new OwnerActivity();
    double pointerTravel;
    Roaming(Pup p){this.p=p;layout();scan();readDock();}

    private void readDock(){
        if(!DesktopShell.MAC || readingDock)return;
        readingDock=true;
        new SwingWorker<DesktopShell.Dock,Void>(){
            @Override protected DesktopShell.Dock doInBackground(){return DesktopShell.dock();}
            @Override protected void done(){
                try{dock=get();}catch(Exception unavailable){dock=null;}
                finally{readingDock=false;}
            }
        }.execute();
    }

    Rectangle currentWork(){
        Rectangle bounds=p.frame.getBounds();
        return screens.stream().filter(work->work.contains(bounds)).findFirst().orElse(null);
    }

    boolean windowsCoordinatesMatch(){
        var transform=p.frame.getGraphicsConfiguration().getDefaultTransform();
        return displays.size()==1 && transform.getScaleX()==1 && transform.getScaleY()==1;
    }

    DesktopEdges.Edge rail(DesktopEdges.Display display){
        return DesktopShell.MAC?display.dockRail(dock==null?null:dock.bounds(),p.frame.getSize()):display.rail(false);
    }
    void layout(){
        screens.clear();displays.clear();usable=new Area();
        for(var d:GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()){
            var gc=d.getDefaultConfiguration();Rectangle r=gc.getBounds();Insets i=Toolkit.getDefaultToolkit().getScreenInsets(gc);
            var work=new Rectangle(r.x+i.left,r.y+i.top,r.width-i.left-i.right,r.height-i.top-i.bottom);
            if(work.width>=p.frame.getWidth()&&work.height>=p.frame.getHeight()){
                displays.add(new DesktopEdges.Display(r,work));
                screens.add(work);
                usable.add(new Area(work));
            }
        }
    }
    Point clamp(Point at){
        Point best=at;double min=Double.MAX_VALUE;
        for(var r:screens){var q=new Point(Math.max(r.x,Math.min(at.x,r.x+r.width-p.frame.getWidth())),Math.max(r.y,Math.min(at.y,r.y+r.height-p.frame.getHeight())));
            double dist=q.distanceSq(at);if(dist<min){best=q;min=dist;}}
        return best;
    }
    static Path directory()throws Exception{
        if(System.getProperty("os.name").equals("Linux")){
            try{var cmd=new ProcessBuilder("xdg-user-dir","DESKTOP").start();
                if(cmd.waitFor(2,TimeUnit.SECONDS)&&cmd.exitValue()==0){var path=Path.of(new String(cmd.getInputStream().readAllBytes()).strip());if(path.isAbsolute()&&!path.equals(Path.of(System.getProperty("user.home"))))return path;}
                cmd.destroyForcibly();
            }catch(java.io.IOException ignored){}
        }
        if(System.getProperty("os.name").startsWith("Windows"))return FileSystemView.getFileSystemView().getHomeDirectory().toPath();
        return Path.of(System.getProperty("user.home"),"Desktop");
    }
    static String shortName(String s){return s.codePointCount(0,s.length())<=7?s:s.substring(0,s.offsetByCodePoints(0,7))+"…";}
    static String compare(Set<String> before,Set<String> after){
        for(String s:after)if(!before.contains(s))return I18n.t("咦，多了个「")+shortName(s)+"」！";
        for(String s:before)if(!after.contains(s))return "「"+shortName(s)+I18n.t("」搬走啦？");
        if(after.isEmpty())return I18n.t("桌面空空的，好宽敞。");
        var s=after.stream().skip(java.util.concurrent.ThreadLocalRandom.current().nextInt(after.size())).findFirst().orElse("");
        return I18n.t("看看「")+shortName(s)+I18n.t("」，真好奇。");
    }
    static String query(String... args){
        try{var process=new ProcessBuilder(args).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            if(!process.waitFor(2,TimeUnit.SECONDS)){process.destroyForcibly();return "";}
            return new String(process.getInputStream().readAllBytes());
        }catch(Exception ignored){return "";}
    }
    static Point iconPosition(Path path){
        if(!System.getProperty("os.name").equals("Linux"))return null;
        var text=query("gio","info","-a","metadata::nautilus-icon-position",path.toString());
        var m=java.util.regex.Pattern.compile("nautilus-icon-position: +(\\d+),(\\d+)").matcher(text);
        return m.find()?new Point(Integer.parseInt(m.group(1)),Integer.parseInt(m.group(2))):null;
    }
    void scan(){
        if(scanning)return;scanning=true;
        boolean windowsCoordinatesMatch=windowsCoordinatesMatch();
        new SwingWorker<Set<String>,Void>(){
            Point spot;String remark;
            protected Set<String> doInBackground()throws Exception{

                Path desktop=directory();Set<String> names=new TreeSet<>();
                try(var entries=Files.newDirectoryStream(desktop)){for(Path entry:entries)if(!Files.isHidden(entry))names.add(entry.getFileName().toString());}
                if(known!=null){
                    remark=compare(known,names);
                    for(String name:names){
                        if(!remark.contains("「"+shortName(name)+"」"))continue;
                        spot=System.getProperty("os.name").equals("Linux")?iconPosition(desktop.resolve(name)):
                                DesktopIcons.position(name,windowsCoordinatesMatch);
                        break;
                    }
                }
                return names;
            }
            protected void done(){try{var now=get();if(now!=null){observation=remark;icon=spot;known=now;}else observation=null;}catch(Exception ignored){}finally{scanning=false;}}
        }.execute();
    }
    void second(){
        long now=System.currentTimeMillis();
        if(p.ticks%5==0){
            owner.sample();layout();readDock();
            if(!screens.isEmpty() && !p.moments().onBar() && !p.moments().visitingTrash() && !usable.contains(p.frame.getBounds()))
                p.frame.setLocation(clamp(p.frame.getLocation()));
        }
        if(owner.idle && now>=nextScan){nextScan=now+90000;scan();}
    }
    boolean start(){
        long now=System.currentTimeMillis();
        if(!owner.idle||p.food<40||now<nextWalk||screens.isEmpty()||MenuSelectionManager.defaultManager().getSelectedPath().length>0)return false;
        Point from=p.frame.getLocation();boolean inspect=observation!=null;
        Point dest=clamp(new Point(from.x+p.rng.nextInt(401)-200,from.y+p.rng.nextInt(241)-120));
        visitingIcon=null;
        if(inspect){
            Rectangle bounds=p.frame.getGraphicsConfiguration().getBounds();
            if(icon!=null && System.getProperty("os.name").equals("Linux")){
                dest=clamp(new Point(bounds.x+icon.x-30,bounds.y+icon.y-66));
            }else{
                Point beside=null;
                for(Rectangle work:screens){
                    if(icon!=null && work.contains(icon) && work.contains(p.frame.getBounds())){
                        beside=DesktopEdges.besideIcon(icon,work,p.frame.getSize());
                        break;
                    }
                }
                if(beside!=null)visitingIcon=icon;
                dest=beside!=null?beside:clamp(new Point(bounds.x+12,bounds.y+p.rng.nextInt(Math.max(1,bounds.height-p.frame.getHeight()))));
            }
        }
        fenceTrip=!inspect && owner.idle && p.rng.nextInt(4)==0;
        if(fenceTrip){Rectangle r=p.frame.getGraphicsConfiguration().getBounds();dest=clamp(new Point(from.x<r.getCenterX()?r.x:r.x+r.width,from.y));}
        nextWalk=now+25000+p.rng.nextInt(20000);target=dest;arrival=inspect?observation:fenceTrip?(p.affection>=16?I18n.t("想和你一起去墙外走走。"):I18n.t("墙那边会有什么呢？")):null;if(inspect)observation=null;
        p.act(owner.idle&&!inspect&&!fenceTrip&&p.rng.nextBoolean()?Action.RUN:Action.WALK,null,Math.max(4,(int)(from.distance(dest)/65)+5));return true;
    }
    boolean previewWalk(boolean run){
        Rectangle work=currentWork();
        if(work==null)return false;
        Point from=p.frame.getLocation();
        Point landing=BallGame.chooseLanding(from,work,p.frame.getSize(),p.rng);
        if(landing==null)return false;
        p.touched=System.currentTimeMillis();
        p.act(run?Action.RUN:Action.WALK,null,10);
        target=landing;
        arrival=null;
        visitingIcon=null;
        return true;
    }

    void step(){
        if(target==null)return;
        if(!p.action.isMoving()){target=null;arrival=null;return;}
        Point a=p.frame.getLocation();double len=a.distance(target);
        int speed=p.action==Action.RUN?5:3;
        if(len<=speed){
            p.frame.setLocation(target);
            target=null;
            if(visitingIcon!=null){
                petByIcon();
            }else p.act(arrival==null?Action.GUARD:Action.WATCH_AROUND,arrival,5);
            arrival=null;
            return;
        }
        Point b=new Point(a.x+(int)Math.round(speed*(target.x-a.x)/len),a.y+(int)Math.round(speed*(target.y-a.y)/len));
        if(!usable.contains(new Rectangle(b,p.frame.getSize()))){target=null;arrival=null;p.act(Action.TILT,null,2);return;}
        p.look=Integer.compare(b.x,a.x);p.frame.setLocation(b);
    }

    private void petByIcon(){
        int toward=visitingIcon.x<p.frame.getBounds().getCenterX()?-1:1;
        if(p.rng.nextInt(8)==0){
            p.look=-toward;
            if(p.dog==null || !p.dog.isPetdex()) p.act(Action.MARK_ICON,null,3);
            return;
        }
        p.look=toward;
        Action[] poses={Action.SNIFF_ICON,Action.LEAN_ICON,Action.NAP_ICON};
        p.act(poses[p.rng.nextInt(poses.length)],arrival,5);
    }
}
