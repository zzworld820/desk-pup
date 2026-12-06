import java.awt.*;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import javax.swing.*;
import java.util.ArrayList;
import java.util.Random;

/** A fetch round stays inside a single display's usable area. */
final class BallGame {
    enum Stage { HELD, WATCH, CHASE, PICK_UP, RETURN, DROP }
    enum Accessory {
        HAT("帽子"), SCARF("围巾");
        final String label;
        Accessory(String label){this.label=label;}
    }
    private enum Catch { SCOOP, PAW, LEAP }
    private enum Finish { WAG, NUDGE, HOP }
    private static final int BALL_SIZE=19;
    private static final Color BALL_RED=new Color(221,113,112);
    private final Pup pet;
    private JWindow ball;
    private Point start, destination;
    private int direction;
    private Catch pickup;
    private Finish finish;
    private double chaseSeconds;
    private long since;
    private Stage stage;
    private Accessory accessory;
    private FestivalTheme hatTheme=FestivalTheme.NONE;
    private Point releasePoint;
    private Accessory windowAccessory;
    private BufferedImage accessorySprite;

    BallGame(Pup pet){this.pet=pet;}

    boolean active(){return stage!=null;}
    Accessory accessory(){return accessory;}
    boolean holding(){return stage==Stage.HELD;}

    boolean hold(Accessory item,FestivalTheme theme,Point pointer){
        if(active() || (item==Accessory.HAT && theme==FestivalTheme.NONE))return false;
        start=pet.frame.getLocation();
        if(workArea()==null)return false;
        accessory=item;
        hatTheme=theme;
        stage=Stage.HELD;
        moveHeld(pointer);
        return true;
    }

    void moveHeld(Point pointer){
        Rectangle work=workArea();
        if(!holding()||work==null)return;
        releasePoint=boundedPoint(pointer,work);
        showBall(releasePoint.x,releasePoint.y);
    }

    boolean throwHeld(Point pointer,long now){
        if(!holding())return false;
        Rectangle work=workArea();
        if(work==null){cancel();return false;}
        moveHeld(pointer);
        int facing=pointer.x<start.x+pet.frame.getWidth()/2?-1:1;
        int x=releasePoint.x-mouth(facing),y=releasePoint.y-161;
        destination=new Point(Math.max(work.x,Math.min(work.x+work.width-pet.frame.getWidth(),x)),
                Math.max(work.y,Math.min(work.y+work.height-pet.frame.getHeight(),y)));
        direction=facing;
        chaseSeconds=.65+start.distance(destination)/285.0;
        pet.look=direction;
        pet.roaming.target=null;
        enter(Stage.CHASE,now);
        return true;
    }

    private Rectangle workArea(){
        var bounds=new Rectangle(start,pet.frame.getSize());
        return pet.roaming.screens.stream().filter(area->area.contains(bounds)).findFirst().orElse(null);
    }

    private static Point boundedPoint(Point point,Rectangle work){
        int x=Math.max(work.x+15,Math.min(work.x+work.width-15,point.x));
        int y=Math.max(work.y+15,Math.min(work.y+work.height-15,point.y));
        return new Point(x,y);
    }

    Point gazeTarget(){
        if(ball==null||!ball.isVisible())return null;
        return new Point(ball.getX()+ball.getWidth()/2-pet.frame.getX()-Pup.DOG_X,
                ball.getY()+ball.getHeight()/2-pet.frame.getY()-Pup.DOG_Y);
    }

    boolean start(){
        if(active())return false;
        int width=pet.frame.getWidth(),height=pet.frame.getHeight();
        Point location=pet.roaming.clamp(pet.frame.getLocation());
        Rectangle bounds=new Rectangle(location.x,location.y,width,height);
        Rectangle work=pet.roaming.screens.stream().filter(r->r.contains(bounds)).findFirst().orElse(null);
        if(work==null)return false;

        Point landing=chooseLanding(location,work,new Dimension(width,height),pet.rng);
        if(landing==null)return false;
        start=location;
        destination=landing;
        direction=landing.x==start.x?(pet.rng.nextBoolean()?1:-1):Integer.compare(landing.x,start.x);
        chaseSeconds=.7+start.distance(destination)/285.0;
        pickup=nextVariant(Catch.values(),pickup,pet.rng);
        finish=nextVariant(Finish.values(),finish,pet.rng);
        pet.look=direction;
        pet.roaming.target=null;
        enter(Stage.WATCH,System.nanoTime());
        showBall(start.x+mouth(direction),start.y+159);
        return true;
    }

    static Point chooseLanding(Point start,Rectangle work,Dimension petSize,Random random){
        int left=start.x-work.x,right=work.x+work.width-petSize.width-start.x;
        int up=start.y-work.y,down=work.y+work.height-petSize.height-start.y;
        var longThrows=new ArrayList<Point>();
        var shortThrows=new ArrayList<Point>();
        double offset=random.nextDouble()*(Math.PI/8);
        for(int i=0;i<16;i++){
            double angle=offset+i*Math.PI/8;
            double dx=Math.cos(angle),dy=Math.sin(angle);
            double xLimit=(dx<0?left:right)/Math.max(.0001,Math.abs(dx));
            double yLimit=(dy<0?up:down)/Math.max(.0001,Math.abs(dy));
            double limit=Math.min(245,Math.min(xLimit,yLimit));
            if(limit<24)continue;
            double distance=Math.min(limit,105+random.nextInt(141));
            Point point=new Point(start.x+(int)Math.round(dx*distance),start.y+(int)Math.round(dy*distance));
            (distance>=92?longThrows:shortThrows).add(point);
        }
        var candidates=longThrows.isEmpty()?shortThrows:longThrows;
        if(!candidates.isEmpty())return candidates.get(random.nextInt(candidates.size()));
        // A very narrow display can have room only along an exact axis.
        int longest=Math.max(Math.max(left,right),Math.max(up,down));
        if(longest<24)return null;
        int distance=Math.min(245,longest);
        if(longest==left)return new Point(start.x-distance,start.y);
        if(longest==right)return new Point(start.x+distance,start.y);
        return new Point(start.x,start.y+(longest==up?-distance:distance));
    }

    private static <T extends Enum<T>> T nextVariant(T[] all,T previous,Random random){
        return previous==null?all[random.nextInt(all.length)]
                :all[(previous.ordinal()+1+random.nextInt(all.length-1))%all.length];
    }

    void cancel(){
        stage=null;
        accessory=null;
        windowAccessory=null;
        if(ball!=null)ball.setVisible(false);
    }

    private void enter(Stage next,long now){
        stage=next;
        since=now;
        if(accessory!=null){
            enterAccessory(next);
            return;
        }
        switch(next){
            case HELD -> {}
            case WATCH -> pet.setPose("盯着球",pet.line("ballWatch"),15);
            case CHASE -> pet.setPose("追球",null,15);
            case PICK_UP -> pet.setPose(switch(pickup){
                case SCOOP -> "捡球";
                case PAW -> "用爪按球";
                case LEAP -> "跳起来接球";
            },null,15);
            case RETURN -> {
                ball.setVisible(false);
                pet.look=-direction;
                pet.setPose("叼球回来",null,15);
            }
            case DROP -> {
                switch(finish){
                    case WAG -> pet.setPose("放球摇尾巴",pet.line("ballReturn"),15);
                    case NUDGE -> pet.setPose("用鼻子推球",pet.line("ballNudge"),15);
                    case HOP -> pet.setPose("捡到球蹦跶",pet.line("ballCatch"),15);
                }
                showBall(start.x+mouth(-direction),start.y+161);
            }
        }
    }

    private void enterAccessory(Stage next){
        String item=accessory.label;
        switch(next){
            case CHASE -> pet.setPose("追"+item,"哎，我的"+item+"！",15);
            case PICK_UP -> pet.setPose("捡"+item,null,15);
            case RETURN -> {
                pet.look=-direction;
                pet.setPose("叼"+item+"回来",null,15);
            }
            case DROP -> pet.setPose(accessory==Accessory.HAT?"戴帽子":"系围巾","自己戴好啦！",3);
            default -> {}
        }
    }

    private void stepAccessory(long now,double time){
        switch(stage){
            case CHASE -> {
                double flight=Math.min(1,time/.38);
                showBall(lerp(releasePoint.x,destination.x+mouth(direction),flight),
                        lerp(releasePoint.y,destination.y+161,flight)-(int)(13*Math.sin(Math.PI*flight)));
                double run=Math.max(0,Math.min(1,(time-.12)/chaseSeconds));
                move(start,destination,smooth(run));
                if(run>=1)enter(Stage.PICK_UP,now);
            }
            case PICK_UP -> {if(time>=.45)enter(Stage.RETURN,now);}
            case RETURN -> {
                double run=Math.min(1,time/(chaseSeconds+.1));
                move(destination,start,smooth(run));
                carryProp(0);
                if(run>=1)enter(Stage.DROP,now);
            }
            case DROP -> {
                carryProp(Math.min(1,time/.52));
                if(time>=.65){
                    String pose=accessory==Accessory.HAT?"戴帽子":"系围巾";
                    pet.act(pose,null,2);
                }
            }
            default -> {}
        }
    }

    private void carryProp(double lift){
        Point from=pet.dog.nose(),to=pet.dog.accessoryPoint(accessory);
        showBall(pet.frame.getX()+Pup.DOG_X+lerp(from.x,to.x,lift),
                pet.frame.getY()+Pup.DOG_Y+lerp(from.y,to.y,lift));
    }

    void step(long now){
        if(stage==null)return;
        if(stage==Stage.HELD){
            if(workArea()==null)cancel();
            return;
        }
        if(!pet.roaming.usable.contains(new Rectangle(destination,pet.frame.getSize())) ||
                !pet.roaming.usable.contains(new Rectangle(start,pet.frame.getSize()))){
            pet.act("值班",null,4);
            return;
        }
        double t=(now-since)/1e9;
        if(accessory!=null){stepAccessory(now,t);return;}
        switch(stage){
            case HELD -> {}
            case WATCH -> {if(t>=.65)enter(Stage.CHASE,now);}
            case CHASE -> {
                double flight=Math.min(1,t/.86);
                int bx=lerp(start.x+mouth(direction),destination.x+mouth(direction),flight);
                int by=lerp(start.y+159,destination.y+161,flight);
                double hop=flight<.7?(pickup==Catch.LEAP?50:36)*Math.sin(Math.PI*flight/.7)
                        :12*Math.sin(Math.PI*(flight-.7)/.3);
                showBall(bx,by-(int)Math.round(hop));
                double run=Math.max(0,Math.min(1,(t-.17)/chaseSeconds));
                move(start,destination,smooth(run));
                if(run>=1)enter(Stage.PICK_UP,now);
            }
            case PICK_UP -> {
                if(pickup==Catch.LEAP){
                    double leap=Math.min(1,t/.52);
                    if(leap>=.62)ball.setVisible(false);
                    else showBall(destination.x+mouth(direction),destination.y+161-(int)Math.round(37*Math.sin(Math.PI*leap)));
                }
                if(t>=(pickup==Catch.SCOOP?.45:.58))enter(Stage.RETURN,now);
            }
            case RETURN -> {
                double run=Math.min(1,t/(chaseSeconds+.1));
                move(destination,start,smooth(run));
                if(run>=1)enter(Stage.DROP,now);
            }
            case DROP -> {
                if(finish==Finish.NUDGE){
                    double roll=smooth(Math.max(0,Math.min(1,(t-.22)/.62)));
                    showBall(start.x+mouth(-direction)-direction*(int)Math.round(32*roll),start.y+161);
                }
                if(t>=1.05)pet.act("值班",null,6);
            }
        }
    }

    private static int mouth(int face){return face>0?155:81;}
    private static int lerp(int a,int b,double t){return a+(int)Math.round((b-a)*t);}
    private static double smooth(double t){return t*t*(3-2*t);}

    private void move(Point from,Point to,double t){
        Point next=new Point(lerp(from.x,to.x,t),lerp(from.y,to.y,t));
        if(!next.equals(pet.frame.getLocation()))pet.frame.setLocation(next);
    }

    private void showBall(int x,int y){
        if(ball==null){
            ball=new JWindow(pet.frame);
            ball.setFocusableWindowState(false);
            ball.setAutoRequestFocus(false);
            ball.setAlwaysOnTop(true);
            ball.setContentPane(new JPanel(){
                @Override protected void paintComponent(Graphics raw){
                    if(accessory!=null){
                        super.paintComponent(raw);
                        raw.drawImage(accessorySprite,0,0,null);
                        return;
                    }
                    raw.setColor(BALL_RED);
                    raw.fillRect(0,0,getWidth(),getHeight());
                    raw.setColor(new Color(252,209,182));
                    raw.fillRect(4,5,9,3);
                    raw.setColor(new Color(171,74,91));
                    raw.fillRect(4,14,12,3);
                }
            });
        }
        int size=accessory==null?BALL_SIZE:30;
        if(ball.getWidth()!=size || windowAccessory!=accessory){
            windowAccessory=accessory;
            ball.setSize(size,size);
            accessorySprite=accessory==null?null:new BufferedImage(size,size,BufferedImage.TYPE_INT_ARGB);
            if(accessorySprite!=null){
                var graphics=accessorySprite.createGraphics();
                pet.dog.paintAccessory(graphics,accessory,hatTheme);
                graphics.dispose();
            }
            if(ball.getGraphicsConfiguration().getDevice().isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSPARENT)){
                ball.setShape(accessorySprite==null?new Ellipse2D.Double(0,0,size,size):silhouette(accessorySprite));
            }
        }
        Point next=new Point(x-size/2,y-size/2);
        if(!next.equals(ball.getLocation()))ball.setLocation(next);
        if(!ball.isVisible())ball.setVisible(true);
        ball.repaint();
    }
    private static Shape silhouette(BufferedImage image){
        Area shape=new Area();
        for(int y=0;y<image.getHeight();y++){
            int x=0;
            while(x<image.getWidth()){
                if((image.getRGB(x,y)>>>24)==0){x++;continue;}
                int start=x++;
                while(x<image.getWidth()&&(image.getRGB(x,y)>>>24)!=0)x++;
                shape.add(new Area(new Rectangle(start,y,x-start,1)));
            }
        }
        return shape;
    }

}
