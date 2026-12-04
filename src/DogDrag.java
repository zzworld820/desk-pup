import java.awt.Point;
import java.awt.geom.Point2D;
import java.util.concurrent.TimeUnit;

/** The cursor sets the grab point. The window tracks it, while the joints lag and settle. */
final class DogDrag {
    enum Part { HEAD, BODY, PAW, TAIL }
    record Grip(Part part, int paw, Point pivot) {}
    record Pose(Grip grip, double weight, double horizontal, double vertical, double landing) {}

    private static final long SETTLE = TimeUnit.MILLISECONDS.toNanos(560);
    private Grip grip;
    private Point pointer, desired, origin;
    private final Point2D.Double position = new Point2D.Double();
    private long sampledAt, steppedAt, releasedAt;
    private double horizontal, vertical, forceX, forceY, weight;

    boolean active(){return grip!=null;}
    boolean held(){return active()&&releasedAt==0;}

    void start(Grip grab,Point frame,Point mouse,Point pressed,long now){
        grip=grab;
        origin=new Point(frame.x-pressed.x,frame.y-pressed.y);
        desired=new Point(frame);
        pointer=new Point(pressed);
        position.setLocation(frame);
        steppedAt=now;
        sampledAt=now-TimeUnit.MILLISECONDS.toNanos(30);
        releasedAt=0;
        weight=horizontal=vertical=forceX=forceY=0;
        move(mouse,now);
    }

    void move(Point mouse,long now){
        if(!held())return;
        double seconds=Math.max(.016,(now-sampledAt)/1e9);
        forceX=clamp((mouse.x-pointer.x)/(650*seconds),-1,1);
        forceY=clamp((mouse.y-pointer.y)/(650*seconds),-1,1);
        pointer=new Point(mouse);
        desired.setLocation(origin.x+mouse.x,origin.y+mouse.y);
        sampledAt=now;
    }

    void release(long now){
        if(held())releasedAt=now;
    }

    Point step(long now,Point boundedTarget){
        long elapsed=held()?0:now-releasedAt;
        if(elapsed>=SETTLE){
            cancel();
            return boundedTarget;
        }
        double seconds=clamp((now-steppedAt)/1e9,0,.12);
        steppedAt=now;
        double ease=1-Math.exp(-seconds*18);
        position.x=follow(position.x,boundedTarget.x,ease);
        position.y=follow(position.y,boundedTarget.y,ease);
        double motion=held()?Math.exp(-Math.max(0,now-sampledAt)/95e6):0;
        horizontal+=(forceX*motion-horizontal)*ease;
        vertical+=(forceY*motion-vertical)*ease;
        weight+=(1-weight)*ease;
        return new Point((int)Math.round(position.x),(int)Math.round(position.y));
    }

    private static double follow(double value,int target,double ease){
        double lag=clamp((value-target)*(1-ease),-23,23);
        return Math.abs(lag)<.4?target:target+lag;
    }

    Point destination(){return desired;}

    Pose pose(long now){
        if(!active())return null;
        double progress=held()?0:clamp((now-releasedAt)/(double)SETTLE,0,1);
        double landing=held()?0:Math.sin(progress*Math.PI)*Math.exp(-progress*2);
        return new Pose(grip,weight*(1-progress)*(1-progress),horizontal,vertical,landing);
    }

    void cancel(){grip=null;releasedAt=0;}

    private static double clamp(double value,double min,double max){
        return Math.max(min,Math.min(max,value));
    }
}
