import java.awt.*;
import java.awt.geom.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.swing.MenuSelectionManager;
import javax.swing.SwingWorker;

/** Short interactions painted inside the pet's existing window. */
final class PlayMoments {
    private enum Scene {
        NONE, BUBBLES, WALK_TO_EDGE, PEEK, COME_OUT, DRIFT, CAUGHT,
        WALK_TO_RAIL, RAIL_PEEK, RAIL_VAULT, RAIL_HOP, HANG, HANG_DROP,
        TRASH_QUERY, WALK_TO_TRASH, TRASH_LOOK, TRASH_EAT
    }
    private static final boolean MAC=DesktopShell.MAC, WINDOWS=DesktopShell.WINDOWS;
    private record Bubble(double x,double y,double radius) {
        boolean contains(int px,int py){return Point2D.distance(x,y,px,py)<=radius+3;}
    }
    private record Pop(double x,double y,long at) {}

    private final Pup pet;
    private final List<Bubble> bubbles=new ArrayList<>(3);
    private final List<Pop> pops=new ArrayList<>(3);
    private final boolean[] popped=new boolean[3];
    private Scene scene=Scene.NONE;
    private long since,next;
    private Point origin,edge,bubbleOrigin;
    private int edgeSide,lastHighFive=-1;
    private boolean snow,selfPop;
    private DriftingProp prop;
    private SwingWorker<DesktopShell.Trash,Void> trashProbe;
    private DesktopShell.Trash trash;
    private Point trashDestination;
    private boolean previewForage;
    private long nextForageCheck;
    private DesktopEdges.Edge bar;
    private double barOffset,vaultStart;
    private boolean hopAtRail;
    private int hopDirection;

    PlayMoments(Pup pet){
        this.pet=pet;
        schedule(System.nanoTime());
    }

    private void schedule(long now){
        next=now+TimeUnit.MINUTES.toNanos(2+pet.rng.nextInt(4));
    }

    boolean active(){return scene!=Scene.NONE;}
    DesktopEdges.Side barSide(){return scene==Scene.PEEK || scene==Scene.COME_OUT ? (edgeSide<0?DesktopEdges.Side.LEFT:DesktopEdges.Side.RIGHT) : bar==null?null:bar.side();}

    boolean onBar(){return bar!=null;}

    void positionBody(Graphics2D g,long now){
        g.translate(Pup.DOG_X,Pup.DOG_Y);
        if(scene==Scene.PEEK || scene==Scene.COME_OUT)g.translate(peekOffset(now),0);
        if(bar==null)return;
        var side=bar.side();
        g.translate(side.x*barOffset,side.y*barOffset);
        double time=(now-since)/1e9;
        if(scene==Scene.HANG)g.rotate(.15*Math.sin(time*3.5)*Math.min(1,time/.3),46,22);
        else if(scene==Scene.RAIL_VAULT){
            int tilt=side.x==0?(pet.look<0?-1:1):-side.x;
            g.rotate(tilt*.34*Math.sin(Math.PI*Math.min(1,time/.76)),80,84);
        }
    }

    boolean visitingTrash(){return scene==Scene.WALK_TO_TRASH || scene==Scene.TRASH_LOOK || scene==Scene.TRASH_EAT;}

    void cancel(){
        if(visitingTrash())pet.frame.setLocation(pet.roaming.clamp(pet.frame.getLocation()));
        scene=Scene.NONE;
        closeProp();
        if(trashProbe!=null){trashProbe.cancel(true);trashProbe=null;}
        trash=null;
        trashDestination=null;
        bar=null;
        barOffset=0;
        bubbles.clear();
        pops.clear();
    }

    void highFive(){
        cancel();
        pet.roaming.target=null;
        Action[] poses={Action.HIGH_FIVE_LEFT,Action.HIGH_FIVE_RIGHT,Action.HIGH_FIVE_BOTH};
        lastHighFive=lastHighFive<0?pet.rng.nextInt(poses.length):(lastHighFive+1+pet.rng.nextInt(2))%poses.length;
        pet.act(poses[lastHighFive],I18n.t("击掌！"),2);
        SoundEffects.play(SoundEffects.Clip.CLAP);
    }

    void blow(){
        cancel();
        pet.roaming.target=null;
        bubbleOrigin=pet.dog.nose();
        bubbleOrigin.translate(Pup.DOG_X,Pup.DOG_Y);
        java.util.Arrays.fill(popped,false);
        selfPop=pet.rng.nextBoolean();
        start(Scene.BUBBLES,System.nanoTime());
        pet.setPose(Action.BLOW_BUBBLE,I18n.t("呼，还吹得挺圆。"),5);
    }

    boolean click(int x,int y,long now){
        if(scene==Scene.RAIL_PEEK || scene==Scene.HANG)return interact(now);
        if(scene==Scene.PEEK && peekHit(x,y)){
            reveal(now,true);
            return true;
        }
        if(scene==Scene.BUBBLES){
            for(int i=bubbles.size()-1;i>=0;i--){
                Bubble bubble=bubbles.get(i);
                if(!popped[i] && bubble.contains(x,y)){
                    pop(i,bubble,now);
                    pet.setPose(Action.TILT,I18n.t("噗！"),3);
                    return true;
                }
            }
        }
        return false;
    }

    boolean interact(long now){
        if(scene==Scene.RAIL_PEEK){
            vault(now,true);
            return true;
        }
        if(scene==Scene.HANG){
            dropFromBar(now);
            return true;
        }
        if(scene==Scene.PEEK){
            reveal(now,true);
            return true;
        }
        if(scene==Scene.DRIFT){
            catchDrift(now,true);
            return true;
        }
        Point target=focus();
        return target!=null&&click(target.x+Pup.DOG_X,target.y+Pup.DOG_Y,now);
    }

    private int peekOffset(long now){
        double age=(now-since)/1e9;
        double fraction=scene==Scene.PEEK?Math.min(1,age/.65):Math.max(0,1-age/.65);
        return (int)Math.round(edgeSide*151*fraction);
    }

    private boolean peekHit(int x,int y){
        return pet.dog.hitsHead(x-Pup.DOG_X-peekOffset(System.nanoTime()),y-Pup.DOG_Y)
                || pet.dog.hitsBody(x-Pup.DOG_X-peekOffset(System.nanoTime()),y-Pup.DOG_Y);
    }

    boolean maybeStart(long now){
        if(active()||now<next||!pet.roaming.owner.idle||pet.roaming.owner.busy
                ||pet.roaming.target!=null||pet.food<40||pet.energy<35||pet.upgrading
                ||MenuSelectionManager.defaultManager().getSelectedPath().length>0)return false;
        schedule(now);
        boolean weatherSnow=pet.weather.current() && pet.weather.snowing();
        if(pet.rng.nextBoolean() && (beginRail(now,pet.rng.nextInt(3)==0) || beginHide(now)))return true;
        return beginDrift(now,weatherSnow);
    }

    boolean beginDrift(long now,boolean weatherSnow){
        Rectangle work=pet.roaming.currentWork();
        if(work==null || !pet.frame.getGraphicsConfiguration().getDevice().isWindowTranslucencySupported(
                GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT))return false;
        cancel();
        pet.roaming.target=null;
        Rectangle petBounds=pet.frame.getBounds();
        Point center=new Point((int)petBounds.getCenterX(),petBounds.y+93);
        int direction=center.x<work.getCenterX()?1:-1;
        var path=new DriftingProp.Path(work,new Point(center.x+direction*76,center.y),
                direction,pet.weather.windPush(),weatherSnow);
        snow=weatherSnow;
        start(Scene.DRIFT,now);
        prop=new DriftingProp(pet.frame,path,()->{
            if(scene==Scene.DRIFT)catchDrift(System.nanoTime(),true);
        });
        pet.look=direction;
        pet.setPose(snow?Action.WATCH_SNOW:Action.WATCH_LEAF,null,1);
        return true;
    }

    boolean beginHide(long now){
        Rectangle bounds=pet.frame.getBounds();
        Rectangle screen=pet.roaming.screens.stream().filter(r->r.contains(bounds)).findFirst().orElse(null);
        if(screen==null)return false;
        origin=bounds.getLocation();
        int left=screen.x,right=screen.x+screen.width-bounds.width;
        edgeSide=origin.x-left<=right-origin.x?-1:1;
        edge=new Point(edgeSide<0?left:right,origin.y);
        pet.look=edgeSide;
        start(Scene.WALK_TO_EDGE,now);
        pet.setPose(Action.WALK,null,8);
        return true;
    }

    boolean beginRail(long now,boolean hop){
        if(!MAC && !WINDOWS || Boolean.getBoolean("desk.opaque")
                || !pet.frame.getGraphicsConfiguration().getDevice().isWindowTranslucencySupported(
                    GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT))return false;
        Rectangle bounds=pet.frame.getBounds();
        DesktopEdges.Display display=pet.roaming.displays.stream()
                .filter(option->option.work().contains(bounds)).findFirst().orElse(null);
        if(display==null)return false;
        var rail=pet.roaming.rail(display);
        if(rail==null)return false;
        cancel();
        pet.roaming.target=null;
        bar=rail;
        hopAtRail=hop;
        origin=bounds.getLocation();
        edge=bar.park(origin,bounds.getSize());
        pet.look=bar.side().x;
        pet.setPose(Action.WALK,null,8);
        start(Scene.WALK_TO_RAIL,now);
        return true;
    }

    boolean hangFromMenu(Point pointer,long now){
        if(!MAC)return false;
        DesktopEdges.Edge menu=null;
        for(var display:pet.roaming.displays){
            menu=display.menuBar(pointer);
            if(menu!=null)break;
        }
        if(menu==null)return false;
        if(pet.dog!=null && pet.dog.isPetdex()) return false;
        pet.act(Action.HANG,null,8);
        pet.look=-1;
        pet.roaming.target=null;
        bar=menu;
        pet.frame.setLocation(bar.park(new Point(pointer.x-84,pointer.y),pet.frame.getSize()));
        barOffset=60;
        start(Scene.HANG,now);
        return true;
    }

    private double hideDepth(){
        return switch(bar.side()){
            case BOTTOM -> 121;
            case TOP -> 48;
            case LEFT,RIGHT -> 100;
        };
    }

    private void stepBar(long now,double age){
        boolean hanging=scene==Scene.HANG || scene==Scene.HANG_DROP;
        boolean stillPresent=pet.roaming.displays.stream().anyMatch(display->
                bar.equals(hanging?display.menuBar(new Point(bar.work().x,bar.work().y)):pet.roaming.rail(display)));
        if(!stillPresent){
            cancel();
            pet.frame.setLocation(pet.roaming.clamp(pet.frame.getLocation()));
            pet.setPose(Action.STAND,null,2);
            return;
        }
        switch(scene){
            case WALK_TO_RAIL -> {
                double t=Math.min(1,age/Math.max(.3,origin.distance(edge)/185.0));
                pet.frame.setLocation((int)Math.round(origin.x+(edge.x-origin.x)*t),
                        (int)Math.round(origin.y+(edge.y-origin.y)*t));
                if(t==1){
                    if(hopAtRail){
                        hopDirection=bar.shift(edge,0,110,pet.frame.getSize()).distance(edge)>=55?1:-1;
                        pet.look=bar.side().y*hopDirection;
                        pet.setPose(Action.HOP,null,4);
                        start(Scene.RAIL_HOP,now);
                    }else{
                        pet.look=-bar.side().x;
                        pet.setPose(Action.PEEK,null,8);
                        start(Scene.RAIL_PEEK,now);
                    }
                }
            }
            case RAIL_PEEK -> {
                barOffset=hideDepth()*Math.min(1,age/.63)-3*Math.sin(age*4);
                if(age>=6.5)vault(now,false);
            }
            case RAIL_VAULT -> {
                double t=Math.min(1,age/.76);
                barOffset=vaultStart*(1-t)-29*Math.sin(Math.PI*t);
                if(t==1)finishBar();
            }
            case RAIL_HOP -> {
                double t=Math.min(1,age/2.4);
                pet.frame.setLocation(bar.shift(edge,0,(int)Math.round(110*hopDirection*t),pet.frame.getSize()));
                barOffset=20-35*Math.abs(Math.sin(3*Math.PI*t));
                if(t==1)vault(now,false);
            }
            case HANG -> {if(age>=6)dropFromBar(now);}
            case HANG_DROP -> {
                double t=Math.min(1,age/.58);
                barOffset=60*(1-t*t);
                if(t==1)finishBar();
            }
            default -> {}
        }
    }

    private void vault(long now,boolean found){
        vaultStart=barOffset;
        pet.setPose(Action.FLIP_RAIL,found?I18n.t("被你找到啦！"):null,2);
        start(Scene.RAIL_VAULT,now);
    }

    private void dropFromBar(long now){
        pet.setPose(Action.DROP_RAIL,null,2);
        start(Scene.HANG_DROP,now);
    }

    private void finishBar(){
        cancel();
        pet.setPose(Action.STAND,null,2);
    }

    void step(long now){
        double age=(now-since)/1e9;
        if(pet.upgrading){cancel();return;}
        switch(scene){
            case NONE -> {}
            case BUBBLES -> animateBubbles(now,age);
            case WALK_TO_EDGE -> {
                double progress=Math.min(1,age/Math.max(.4,Math.abs(edge.x-origin.x)/185.0));
                pet.frame.setLocation(pet.roaming.clamp(new Point(
                        (int)Math.round(origin.x+(edge.x-origin.x)*progress),edge.y)));
                if(progress==1){
                    pet.look=-edgeSide;
                    pet.setPose(Action.PEEK,null,8);
                    start(Scene.PEEK,now);
                }
            }
            case PEEK -> {if(age>=6.5)reveal(now,false);}
            case COME_OUT -> {if(age>=1.7)cancel();}
            case DRIFT -> chaseProp(now,age);
            case CAUGHT -> {if(age>=1.8)cancel();}
            case TRASH_QUERY -> {}
            case WALK_TO_TRASH -> {
                if(moveToward(trashDestination,4.5))lookInTrash(now);
            }
            case TRASH_LOOK -> {
                if(age>=3.5){
                    if(trash.count()>0){
                        pet.setPose(Action.EAT_RICE,I18n.t("找到一口吃的！"),3);
                        start(Scene.TRASH_EAT,now);
                    }else finishForage();
                }
            }
            case TRASH_EAT -> {if(age>=2.8)finishForage();}
            case WALK_TO_RAIL,RAIL_PEEK,RAIL_VAULT,RAIL_HOP,HANG,HANG_DROP -> stepBar(now,age);
        }
    }

    private void reveal(long now,boolean found){
        start(Scene.COME_OUT,now);
        pet.setPose(Action.HOP,found?I18n.t("被你找到啦！"):I18n.t("我自己出来啦。"),2);
    }

    private void chaseProp(long now,double age){
        Rectangle work=prop.work();
        if(!pet.roaming.screens.contains(work) || age>=7){
            cancel();
            pet.setPose(Action.TILT,age>=7?I18n.t("飘远啦。"):null,3);
            return;
        }
        prop.move(age);
        if(age<.55)return;
        Point at=pet.frame.getLocation(), target=prop.position();
        Point nose=pet.dog.nose();
        nose.translate(at.x+Pup.DOG_X,at.y+Pup.DOG_Y);
        if(age>2.15 && nose.distance(target)<=25){
            catchDrift(now,false);
            return;
        }
        int face=target.x<at.x+110?-1:1;
        pet.look=face;
        if(pet.action!=Action.RUN)pet.setPose(Action.RUN,null,8);
        Dimension size=pet.frame.getSize();
        Point destination=new Point(
                DriftingProp.clamp(target.x-(face<0?81:155),work.x,work.x+work.width-size.width),
                DriftingProp.clamp(target.y-112,work.y,work.y+work.height-size.height));
        moveToward(destination,snow?4.2:5.6);
    }

    private boolean moveToward(Point destination,double pace){
        Point at=pet.frame.getLocation();
        double distance=at.distance(destination);
        if(distance<=pace){
            pet.frame.setLocation(destination);
            return true;
        }
        pet.frame.setLocation(at.x+(int)Math.round((destination.x-at.x)*pace/distance),
                at.y+(int)Math.round((destination.y-at.y)*pace/distance));
        return false;
    }

    private void closeProp(){
        if(prop!=null){prop.close();prop=null;}
    }

    private void catchDrift(long now,boolean joined){
        pet.look=prop.position().x<pet.frame.getX()+122?-1:1;
        closeProp();
        start(Scene.CAUGHT,now);
        pet.setPose(snow?Action.CATCH_SNOW:Action.CATCH_LEAF,snow?I18n.t("接到了！"):joined?I18n.t("你帮我接住啦！"):I18n.t("捉到落叶啦！"),2);
    }

    boolean beginForage(long now,boolean preview){
        if(!MAC && !WINDOWS)return false;
        if(!preview && (now<nextForageCheck || active()))return false;
        cancel();
        pet.roaming.target=null;
        if(!preview)nextForageCheck=now+TimeUnit.MINUTES.toNanos(1);
        previewForage=preview;
        var dock=pet.roaming.dock;
        boolean windowsCoordinatesMatch=pet.roaming.windowsCoordinatesMatch();
        start(Scene.TRASH_QUERY,now);
        pet.setPose(Action.TILT,null,3);
        trashProbe=new SwingWorker<>(){
            @Override protected DesktopShell.Trash doInBackground(){return DesktopShell.trash(dock,windowsCoordinatesMatch);}
            @Override protected void done(){
                if(trashProbe!=this || scene!=Scene.TRASH_QUERY)return;
                trashProbe=null;
                try{trash=get();}
                catch(Exception unavailable){trash=null;}
                if(trash==null){
                    finishBar();
                    if(preview)pet.say(I18n.t("暂时读不到系统回收站。"));
                    return;
                }
                Rectangle work=pet.roaming.currentWork();
                Point destination=null;
                if(work!=null && trash.icon()!=null){
                    if(WINDOWS && work.contains(trash.icon())){
                        destination=DesktopEdges.besideIcon(trash.icon(),work,pet.frame.getSize());
                    }else if(MAC){
                        for(var display:pet.roaming.displays){
                            Point icon=trash.icon();
                            Rectangle screen=display.bounds();
                            if(!screen.contains(icon))continue;
                            Point nose=pet.dog.nose();
                            destination=new Point(icon.x-Pup.DOG_X-nose.x,icon.y-Pup.DOG_Y-nose.y);
                            break;
                        }
                    }
                }
                long at=System.nanoTime();
                if(destination==null){
                    finishBar();
                    if(preview)pet.say(MAC?I18n.t("请先显示 Dock 废纸篓，再试一次。"):I18n.t("请先显示桌面回收站，再试一次。"));
                    return;
                }
                trashDestination=destination;
                pet.look=Integer.compare(destination.x,pet.frame.getX());
                pet.setPose(Action.WALK,null,15);
                start(Scene.WALK_TO_TRASH,at);
            }
        };
        trashProbe.execute();
        return true;
    }

    private void finishForage(){
        finishBar();
    }

    private void lookInTrash(long now){
        long count=trash.count();
        if(trash.icon()!=null)pet.look=Integer.compare(trash.icon().x,pet.frame.getX()+122);
        if(!previewForage && pet.shouldForage()){
            pet.data.setProperty("forageDay",pet.today());
            if(count>0)pet.food=Math.min(120,pet.food+8);
            pet.save();
        }
        String name=MAC?I18n.t("废纸篓"):I18n.t("回收站");
        pet.setPose(count>0?Action.FORAGE_TRASH:Action.WATCH_AROUND,
                count>0?name+I18n.t("里有 ")+count+I18n.t(" 项。"):name+I18n.t("空空的。"),4);
        start(Scene.TRASH_LOOK,now);
    }

    private void animateBubbles(long now,double age){
        bubbles.clear();
        for(int i=0;i<3;i++){
            double t=Math.max(0,age-i*.18);
            double direction=bubbleOrigin.x<122?1:-1;
            bubbles.add(new Bubble(Math.max(49,Math.min(193,bubbleOrigin.x+direction*(8+t*(13+i*4)+i*9))),
                    Math.max(53,bubbleOrigin.y-t*(13+i*2)-i*7+Math.sin(t*5+i)*5),7+i*2));
        }
        if(selfPop&&age>=2.4&&!popped[0]&&!popped[1]&&!popped[2]){
            int index=pet.rng.nextInt(bubbles.size());
            pop(index,bubbles.get(index),now);
            pet.look=bubbles.get(index).x<122?-1:1;
            pet.setPose(Action.CATCH_BUBBLE,I18n.t("哎呀，自己先扑破了。"),2);
        }
        if(age>=4.6)cancel();
    }

    private void pop(int index,Bubble bubble,long now){
        popped[index]=true;
        pops.add(new Pop(bubble.x,bubble.y,now));
        SoundEffects.play(SoundEffects.Clip.POP);
    }

    Point focus(){
        if(scene==Scene.DRIFT){
            Point at=prop.position();
            return new Point(at.x-pet.frame.getX()-Pup.DOG_X,at.y-pet.frame.getY()-Pup.DOG_Y);
        }
        if(scene==Scene.BUBBLES){
            for(int i=bubbles.size()-1;i>=0;i--)if(!popped[i]){
                var b=bubbles.get(i);
                return new Point((int)b.x-Pup.DOG_X,(int)b.y-Pup.DOG_Y);
            }
        }
        return null;
    }

    void paint(Graphics2D g,long now){
        if(scene==Scene.PEEK){
            g.setColor(new Color(57,83,70));
            g.drawString("?",edgeSide<0?76:163,57);
        }
        for(int i=0;i<bubbles.size();i++)if(!popped[i]){
            Bubble b=bubbles.get(i);
            var circle=new Ellipse2D.Double(b.x-b.radius,b.y-b.radius,b.radius*2,b.radius*2);
            g.setColor(new Color(212,247,247,160));g.fill(circle);
            g.setColor(new Color(77,158,168));g.draw(circle);
            g.setColor(Color.WHITE);
            g.fill(new Ellipse2D.Double(b.x-b.radius*.6,b.y-b.radius*.6,4,3));
        }
        for(Pop pop:pops){
            double age=(now-pop.at)/1e9;
            if(age>.45)continue;
            g.setColor(new Color(86,159,170,Math.max(0,220-(int)(age*460))));
            for(int i=0;i<6;i++){
                double angle=i*Math.PI/3,r=5+30*age;
                g.fill(new Ellipse2D.Double(pop.x+Math.cos(angle)*r,pop.y+Math.sin(angle)*r,3,3));
            }
        }
        if(scene==Scene.CAUGHT){
            Point nose=pet.dog.nose();
            DriftingProp.paint(g,nose.x+Pup.DOG_X,nose.y+Pup.DOG_Y+8,snow,(now-since)/1e9);
        }
    }

    private void start(Scene next,long now){scene=next;since=now;}
}
