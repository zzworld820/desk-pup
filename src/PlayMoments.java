import java.awt.*;
import java.awt.geom.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.swing.MenuSelectionManager;

/** Short interactions painted inside the pet's existing window. */
final class PlayMoments {
    private enum Scene {
        NONE, BUBBLES, WALK_TO_EDGE, PEEK, COME_OUT, DRIFT, CAUGHT,
        WALK_TO_RAIL, RAIL_PEEK, RAIL_VAULT, RAIL_HOP, HANG, HANG_DROP
    }
    private static final String OS=System.getProperty("os.name");
    private static final boolean MAC=OS.startsWith("Mac");
    private static final boolean WINDOWS=OS.startsWith("Windows");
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
    private int edgeSide,driftSide,hideOffset,lastHighFive=-1;
    private double flakeX,flakeY;
    private boolean snow,selfPop;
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
    int hideOffset(){return hideOffset;}

    DesktopEdges.Side barSide(){return bar==null?null:bar.side();}

    boolean onBar(){return bar!=null;}

    void positionBody(Graphics2D g,long now){
        g.translate(Pup.DOG_X+hideOffset,Pup.DOG_Y);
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

    void cancel(){
        scene=Scene.NONE;
        hideOffset=0;
        bar=null;
        barOffset=0;
        bubbles.clear();
        pops.clear();
    }

    void highFive(){
        cancel();
        pet.roaming.target=null;
        String[] poses={"左爪击掌","右爪击掌","双爪击掌"};
        lastHighFive=lastHighFive<0?pet.rng.nextInt(poses.length):(lastHighFive+1+pet.rng.nextInt(2))%poses.length;
        pet.act(poses[lastHighFive],"击掌！",2);
    }

    void blow(){
        cancel();
        pet.roaming.target=null;
        bubbleOrigin=pet.dog.nose();
        bubbleOrigin.translate(Pup.DOG_X,Pup.DOG_Y);
        java.util.Arrays.fill(popped,false);
        selfPop=pet.rng.nextBoolean();
        start(Scene.BUBBLES,System.nanoTime());
        pet.setPose("吹泡泡","呼，还吹得挺圆。",5);
    }

    boolean click(int x,int y,long now){
        if(scene==Scene.RAIL_PEEK || scene==Scene.HANG)return interact(now);
        if(scene==Scene.PEEK && peekHit(x,y)){
            reveal(now,true);
            return true;
        }
        if(scene==Scene.DRIFT && Point2D.distance(flakeX,flakeY,x,y)<=15){
            catchDrift(now,true);
            return true;
        }
        if(scene==Scene.BUBBLES){
            for(int i=bubbles.size()-1;i>=0;i--){
                Bubble bubble=bubbles.get(i);
                if(!popped[i] && bubble.contains(x,y)){
                    pop(i,bubble,now);
                    pet.setPose("歪头","噗！",3);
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
        Point target=focus();
        return target!=null&&click(target.x+Pup.DOG_X,target.y+Pup.DOG_Y,now);
    }

    private boolean peekHit(int x,int y){
        return (edgeSide<0?x>=34&&x<=109:x>=135&&x<=206) && y>=43&&y<=161;
    }

    boolean maybeStart(long now){
        if(active()||now<next||!pet.roaming.owner.idle||pet.roaming.owner.busy
                ||pet.roaming.target!=null||pet.food<40||pet.energy<35||pet.upgrading
                ||MenuSelectionManager.defaultManager().getSelectedPath().length>0)return false;
        schedule(now);
        boolean weatherSnow=pet.weather.current() && pet.weather.snowing();
        if(pet.rng.nextBoolean() && (beginRail(now,pet.rng.nextInt(3)==0) || beginHide(now)))return true;
        beginDrift(now,weatherSnow);
        return true;
    }

    void beginDrift(long now,boolean weatherSnow){
        origin=pet.frame.getLocation();
        snow=weatherSnow;
        driftSide=pet.rng.nextBoolean()?1:-1;
        pet.look=driftSide;
        start(Scene.DRIFT,now);
        drift(0);
        pet.setPose(snow?"看雪花":"盯落叶",snow?"接片雪花？":"有片叶子跑进来啦。",6);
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
        pet.setPose("散步",null,8);
        return true;
    }

    boolean beginRail(long now,boolean hop){
        if(!MAC && !WINDOWS)return false;
        Rectangle bounds=pet.frame.getBounds();
        DesktopEdges.Display display=pet.roaming.displays.stream()
                .filter(option->option.work().contains(bounds)).findFirst().orElse(null);
        if(display==null)return false;
        var rail=display.rail(MAC);
        if(rail==null)return false;
        cancel();
        pet.roaming.target=null;
        bar=rail;
        hopAtRail=hop;
        origin=bounds.getLocation();
        edge=bar.park(origin,bounds.getSize());
        pet.look=bar.side().x;
        pet.setPose("散步",null,8);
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
        pet.act("吊单杠",null,8);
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
            case BOTTOM -> 78;
            case TOP -> 48;
            case LEFT,RIGHT -> 100;
        };
    }

    private void stepBar(long now,double age){
        boolean hanging=scene==Scene.HANG || scene==Scene.HANG_DROP;
        boolean stillPresent=pet.roaming.displays.stream().anyMatch(display->
                bar.equals(hanging?display.menuBar(new Point(bar.work().x,bar.work().y)):display.rail(MAC)));
        if(!stillPresent){
            cancel();
            pet.frame.setLocation(pet.roaming.clamp(pet.frame.getLocation()));
            pet.setPose("站稳",null,2);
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
                        pet.setPose("蹦跶",null,4);
                        start(Scene.RAIL_HOP,now);
                    }else{
                        pet.look=-bar.side().x;
                        pet.setPose("探头",null,8);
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
        pet.setPose("翻过栏杆",found?"被你找到啦！":null,2);
        start(Scene.RAIL_VAULT,now);
    }

    private void dropFromBar(long now){
        pet.setPose("松爪跳下",null,2);
        start(Scene.HANG_DROP,now);
    }

    private void finishBar(){
        cancel();
        pet.setPose("站稳",null,2);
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
                    pet.setPose("探头",null,8);
                    start(Scene.PEEK,now);
                }
            }
            case PEEK -> {
                hideOffset=edgeSide*(int)Math.round(105*Math.min(1,age/.65));
                if(age>=6.5)reveal(now,false);
            }
            case COME_OUT -> {
                hideOffset=edgeSide*(int)Math.round(105*Math.max(0,1-age/.48));
                if(age>=1.7)cancel();
            }
            case DRIFT -> {
                drift(age);
                if(age>=4.2)catchDrift(now,false);
                else if(age>=1.2){
                    int advance=(int)Math.round(32*Math.min(1,(age-1.2)/1.25));
                    pet.look=-driftSide;
                    if(!pet.action.equals("跑步"))pet.setPose("跑步",null,4);
                    pet.frame.setLocation(pet.roaming.clamp(new Point(origin.x-driftSide*advance,origin.y)));
                }
            }
            case CAUGHT -> {if(age>=1.8)cancel();}
            case WALK_TO_RAIL,RAIL_PEEK,RAIL_VAULT,RAIL_HOP,HANG,HANG_DROP -> stepBar(now,age);
        }
    }

    private void reveal(long now,boolean found){
        start(Scene.COME_OUT,now);
        pet.setPose("蹦跶",found?"被你找到啦！":"我自己出来啦。",2);
    }

    private void drift(double age){
        double progress=Math.min(1,age/4.2);
        flakeX=122+driftSide*(67-134*progress)+Math.sin(age*5)*8;
        flakeY=57+progress*66+Math.cos(age*4)*5;
    }

    private void catchDrift(long now,boolean joined){
        pet.look=flakeX<122?-1:1;
        start(Scene.CAUGHT,now);
        pet.setPose(snow?"接雪花":"扑落叶",snow?"接到啦，凉凉的！":joined?"捉到啦，送给你！":"叶子归我啦。",2);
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
            pet.setPose("扑泡泡","哎呀，自己先扑破了。",2);
        }
        if(age>=4.6)cancel();
    }

    private void pop(int index,Bubble bubble,long now){
        popped[index]=true;
        pops.add(new Pop(bubble.x,bubble.y,now));
    }

    Point focus(){
        if(scene==Scene.DRIFT || scene==Scene.CAUGHT)
            return new Point((int)flakeX-Pup.DOG_X,(int)flakeY-Pup.DOG_Y);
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
        if(scene==Scene.DRIFT)paintDrift(g,flakeX,flakeY,now);
        if(scene==Scene.CAUGHT){
            Point nose=pet.dog.nose();
            paintDrift(g,nose.x+Pup.DOG_X,nose.y+Pup.DOG_Y+8,now);
        }
    }

    private void paintDrift(Graphics2D raw,double x,double y,long now){
        Graphics2D g=(Graphics2D)raw.create();
        g.translate(x,y);
        g.rotate(Math.sin((now-since)/3e8)*.5);
        if(snow){
            g.setStroke(new BasicStroke(2));
            g.setColor(new Color(88,153,178));
            for(int i=0;i<3;i++){g.drawLine(-7,0,7,0);g.rotate(Math.PI/3);}
        }else{
            var leaf=new Path2D.Double();
            leaf.moveTo(-10,3);leaf.quadTo(-6,-11,10,-5);
            leaf.quadTo(6,10,-10,3);
            g.setColor(new Color(213,143,57));g.fill(leaf);
            g.setColor(new Color(136,83,40));g.drawLine(-12,6,7,-3);
        }
        g.dispose();
    }

    private void start(Scene next,long now){scene=next;since=now;}
}
