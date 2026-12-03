import java.awt.*;
import java.awt.geom.Ellipse2D;
import javax.swing.*;
import java.util.ArrayList;
import java.util.Random;

/** A fetch round stays inside a single display's usable area. */
final class BallGame {
    enum Stage { WATCH, CHASE, PICK_UP, RETURN, DROP }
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

    BallGame(Pup pet){this.pet=pet;}

    boolean active(){return stage!=null;}

    Point gazeTarget(){
        if(ball==null||!ball.isVisible())return null;
        return new Point(ball.getX()+BALL_SIZE/2-pet.frame.getX()-Pup.DOG_X,
                ball.getY()+BALL_SIZE/2-pet.frame.getY()-Pup.DOG_Y);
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
        if(ball!=null)ball.setVisible(false);
    }

    private void enter(Stage next,long now){
        stage=next;
        since=now;
        switch(next){
            case WATCH -> pet.setPose("盯着球","来，扔给我！",15);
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
                    case WAG -> pet.setPose("放球摇尾巴","捡回来啦！再来一次？",15);
                    case NUDGE -> pet.setPose("用鼻子推球","给你，往那边扔！",15);
                    case HOP -> pet.setPose("捡到球蹦跶","看我接住啦！",15);
                }
                showBall(start.x+mouth(-direction),start.y+161);
            }
        }
    }

    void step(long now){
        if(stage==null)return;
        if(!pet.roaming.usable.contains(new Rectangle(destination,pet.frame.getSize())) ||
                !pet.roaming.usable.contains(new Rectangle(start,pet.frame.getSize()))){
            pet.act("值班",null,4);
            return;
        }
        double t=(now-since)/1e9;
        switch(stage){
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
            ball.setSize(BALL_SIZE,BALL_SIZE);
            if(ball.getGraphicsConfiguration().getDevice().isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSPARENT)){
                ball.setShape(new Ellipse2D.Double(0,0,BALL_SIZE,BALL_SIZE));
            }
            ball.setContentPane(new JPanel(){
                @Override protected void paintComponent(Graphics g){
                    g.setColor(BALL_RED);
                    g.fillRect(0,0,getWidth(),getHeight());
                    g.setColor(new Color(252,209,182));
                    g.fillRect(4,5,9,3);
                    g.setColor(new Color(171,74,91));
                    g.fillRect(4,14,12,3);
                }
            });
        }
        Point next=new Point(x-BALL_SIZE/2,y-BALL_SIZE/2);
        if(!next.equals(ball.getLocation()))ball.setLocation(next);
        if(!ball.isVisible())ball.setVisible(true);
    }
}
