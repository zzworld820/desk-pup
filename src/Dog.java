import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.Properties;

/** Art and hit areas follow the same independently animated joints. */
class Dog {
    private static final Color MARK_DROP=new Color(213,170,72);
    static final Color ink=new Color(39,38,35);
    private static final Color SCARF=new Color(146,46,39);
    private static final Color MINT=new Color(177,153,131);
    private static final Color PANDA_BELLY=new Color(247,248,249);
    private static final Color PINK=new Color(165,88,76);
    private static final Color WATER=new Color(129,150,151,160);
    private enum Ears { STANDARD, FLOPPY, POINTED }
    private final boolean terrier, calico;
    private final RescueArt rescue;
    private final PetdexArt petdex;
    private final Ears ears;
    private final BufferedImage pixelFrame;
    private BufferedImage litFrame;
    private static final Color PAPER_HIGHLIGHT=new Color(247,243,232);
    private final Color coat,cream,shade,toasted,biscuit;
    private static final double SCALE=2.5;
    static final int DISPLAY_WIDTH=160, DISPLAY_HEIGHT=150;

    Dog(Properties p) {
        String art=p.getProperty("art","classic");
        terrier=art.equals("terrier");
        rescue=RescueArt.forStyle(art);
        petdex=art.startsWith("petdex:")?PetdexArt.load(p.getProperty("petdexSheet")):null;
        calico=art.equals("chestnut");
        ears=switch(p.getProperty("ears","")){
            case "floppy" -> Ears.FLOPPY;
            case "pointed" -> Ears.POINTED;
            default -> Ears.STANDARD;
        };
        pixelFrame=terrier||rescue!=null?new BufferedImage(DISPLAY_WIDTH/2,DISPLAY_HEIGHT/2,BufferedImage.TYPE_INT_ARGB):null;
        Color accent=Color.decode(p.getProperty("coat"));
        coat=blend(new Color(154,149,137),accent,ears==Ears.STANDARD?.10:.83);
        cream=blend(PAPER_HIGHLIGHT,Color.decode(p.getProperty("cream")),ears==Ears.STANDARD?.12:.7);
        shade=blend(ink,coat,.23);
        toasted=blend(ink,coat,.38);
        biscuit=blend(coat,cream,.65);
    }

    private static Color blend(Color a, Color b, double w) {
        return new Color((int)(a.getRed()*(1-w)+b.getRed()*w),
                (int)(a.getGreen()*(1-w)+b.getGreen()*w),
                (int)(a.getBlue()*(1-w)+b.getBlue()*w));
    }
    private static int round(double x) { return (int)Math.round(x); }
    private static void rect(Graphics2D g, Color c, int x,int y,int w,int h) {
        g.setColor(c); g.fillRect(x,y,w,h);
    }
    private static void egg(Graphics2D g,Color color,double x,double y,double width,double height){
        fill(g,color,new Ellipse2D.Double(x,y,width,height));
    }
    private static void fill(Graphics2D g,Color color,Shape shape){
        g.setColor(color);g.fill(shape);
    }
    private static void line(Graphics2D g,Color color,double width,Shape shape){
        g.setColor(color);
        g.setStroke(new BasicStroke((float)width,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.draw(shape);
    }
    private static void stroke(Graphics2D g,Color color,double width,int... xy){
        Path2D path=new Path2D.Double();
        path.moveTo(xy[0],xy[1]);
        for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);
        line(g,color,width,path);
    }
    private static Color opacity(Color c,int alpha){
        return new Color(c.getRed(),c.getGreen(),c.getBlue(),alpha);
    }

    private static void fur(Graphics2D g,Shape shape,Color edge,Color pigment){
        Rectangle2D r=shape.getBounds2D();
        Graphics2D brush=(Graphics2D)g.create();
        brush.clip(shape);
        float x=(float)r.getX(),y=(float)r.getY(),w=(float)r.getWidth(),h=(float)r.getHeight();
        brush.setPaint(new LinearGradientPaint(x+w*.24f,y,x+w*.86f,y+h,
                new float[]{0,.36f,.73f,1},
                new Color[]{blend(pigment,PAPER_HIGHLIGHT,.48),blend(pigment,PAPER_HIGHLIGHT,.16),pigment,blend(pigment,edge,.42)}));
        brush.fill(shape);
        brush.setPaint(new RadialGradientPaint(new Point2D.Float(x+w*.42f,y+h*.23f),Math.max(w,h)*.52f,
                new float[]{0,.58f,1},new Color[]{opacity(PAPER_HIGHLIGHT,99),opacity(PAPER_HIGHLIGHT,34),opacity(PAPER_HIGHLIGHT,0)}));
        brush.fill(shape);
        // Stable dry-brush flecks follow each part as it moves.
        for(int i=0;i<94;i++){
            double u=((i*37+9)%103)/103.0,v=((i*59+41)%107)/107.0;
            egg(brush,opacity(i%3==0?PAPER_HIGHLIGHT:edge,18+i%17),
                    x+u*w,y+v*h,.18+.85*v,.12+.42*u);
        }
        brush.dispose();
        line(g,opacity(edge,126),.51,shape);
    }

    private static void inkGround(Graphics2D g){
        Path2D wash=new Path2D.Double();
        wash.moveTo(8,50);wash.curveTo(18,47.4,45,48,56,50);
        wash.curveTo(46,53.2,22,53,8,50);wash.closePath();
        g.setPaint(new RadialGradientPaint(new Point2D.Double(32,49.5),25,
                new float[]{0,.68f,1},new Color[]{opacity(ink,67),opacity(ink,29),opacity(ink,0)}));
        g.fill(wash);
        line(g,opacity(ink,37),.45,new QuadCurve2D.Double(15,51.2,28,50.7,35,51.4));
        line(g,opacity(ink,23),.32,new Line2D.Double(40,52.1,49,51.6));
    }

    private enum Motion { REST,WALK,RUN,JUMP,SLEEP,STRETCH,SWIM,PUSHUP,TAP,NUZZLE,GREET,PEEK,BEG,DIG,EAT,SHIVER,PANT,WATCH,FETCH,RELEASE,TRAP,CATCH,NUDGE,VICTORY,HIGH_FIVE,PUFF,SNIFF,REFUSE,HANG,MARK,BELLY }
    private static Motion motion(Action a) {
        return switch(a) {
            case WALK,HIKING_TRIP -> Motion.WALK;
            case CHASE_BALL,RUN,RETURN_BALL,CHASE_HAT,CHASE_SCARF -> Motion.RUN;
            case WATCH_BALL,WATCH_LEAF,WATCH_SNOW -> Motion.WATCH;
            case PICK_BALL,PICK_HAT,PICK_SCARF -> Motion.FETCH;
            case TRAP_BALL -> Motion.TRAP;
            case LEAP_BALL,CATCH_BUBBLE,CATCH_LEAF,CATCH_SNOW -> Motion.CATCH;
            case NUDGE_BALL -> Motion.NUDGE;
            case VICTORY_BALL -> Motion.VICTORY;
            case DROP_BALL,WAIT_FOOD -> Motion.RELEASE;
            case HOP,HOP_FOOD,FLIP_RAIL,DROP_RAIL -> Motion.JUMP;
            case NAP,SUNBATHE,NAP_ICON,BEACH_SHADE -> Motion.SLEEP;
            case STRETCH -> Motion.STRETCH;
            case SWIM -> Motion.SWIM;
            case PUSHUP -> Motion.PUSHUP;
            case DEBUG,OFFICE_WORK -> Motion.TAP;
            case NUZZLE -> Motion.NUZZLE;
            case GREET,WEAR_HAT,WEAR_SCARF,LEAN_ICON -> Motion.GREET;
            case TILT,WATCH_AROUND,PEEK -> Motion.PEEK;
            case HANG -> Motion.HANG;
            case MARK_ICON -> Motion.MARK;
            case HIGH_FIVE_LEFT,HIGH_FIVE_RIGHT,HIGH_FIVE_BOTH -> Motion.HIGH_FIVE;
            case BLOW_BUBBLE -> Motion.PUFF;
            case BEG -> Motion.BEG;
            case FORAGE,FORAGE_TRASH -> Motion.DIG;
            case SHIVER -> Motion.SHIVER;
            case PANT -> Motion.PANT;
            case SNIFF_FOOD,SNIFF_ICON -> Motion.SNIFF;
            case REFUSE_FOOD -> Motion.REFUSE;
            case EAT_RICE,EAT_SKEWER,EAT_NOODLE,EAT_WRAP,EAT_SALAD,EAT_TREAT -> Motion.EAT;
            case BELLY -> Motion.BELLY;
            case GUARD,STAND,HELD,WARM_STOVE -> Motion.REST;
        };
    }

    private record Pose(double hip,double chest,double lift,double shift,double headX,double headY,
                        double tilt,double ear,double gaze,double blink,double tongue,double beat,
                        double leftEar,double rightEar,double gazeY,double jaw,
                        double[] feet,double[] tail) {}
    private Action active, previous;
    private Pose current, blended, from;
    private double changedAt;
    double bellyRemaining=4;
    private int facing=-1;
    private Shape headHit,bodyHit,hatHit,scarfHit;
    private boolean wearingHat,wearingScarf;
    private final Point2D[] paws=new Point2D[4];
    private Shape tailHit;
    private Point2D nose;

    boolean hitsPaw(int x,int y){
        for(int i=0;i<paws.length;i+=2)if(paws[i]!=null&&paws[i].distance(x,y)<=10)return true;
        return false;
    }
    boolean hitsNose(int x,int y){return nose!=null&&nose.distance(x,y)<=9;}
    boolean isPetdex(){return petdex!=null;}

    void setPetdexHitboxes(int dx,int dy,int dw,int dh){
        headHit=new Ellipse2D.Double(dx+dw*0.20,dy+dh*0.10,dw*0.60,dh*0.42);
        bodyHit=new Ellipse2D.Double(dx+dw*0.18,dy+dh*0.46,dw*0.64,dh*0.42);
        tailHit=new Ellipse2D.Double(dx+dw*0.72,dy+dh*0.52,dw*0.20,dh*0.24);
        hatHit=null;scarfHit=null;
        nose=new Point2D.Double(dx+dw*0.50,dy+dh*0.36);
        paws[0]=new Point2D.Double(dx+dw*0.34,dy+dh*0.86);
        paws[1]=new Point2D.Double(dx+dw*0.66,dy+dh*0.86);
        paws[2]=new Point2D.Double(dx+dw*0.42,dy+dh*0.88);
        paws[3]=new Point2D.Double(dx+dw*0.58,dy+dh*0.88);
    }

    Point nose(){return nose==null?new Point(40,65):new Point(round(nose.getX()),round(nose.getY()));}


    boolean hitsHead(int x,int y){return headHit!=null && headHit.contains(x,y);}
    boolean hitsBody(int x,int y){return bodyHit!=null && bodyHit.contains(x,y);}

    DogDrag.Grip gripAt(int x,int y){
        Point pivot=new Point(x,y);
        int nearest=-1;
        double distance=11;
        for(int i=0;i<paws.length;i++){
            if(paws[i]==null)continue;
            double gap=paws[i].distance(x,y);
            if(gap<distance){
                nearest=i;
                distance=gap;
            }
        }
        if(nearest>=0)return new DogDrag.Grip(DogDrag.Part.PAW,nearest,pivot);
        if(hitsHead(x,y))return new DogDrag.Grip(DogDrag.Part.HEAD,-1,pivot);
        if(tailHit!=null&&tailHit.contains(x,y)&&!hitsBody(x,y))
            return new DogDrag.Grip(DogDrag.Part.TAIL,-1,pivot);
        return new DogDrag.Grip(DogDrag.Part.BODY,-1,pivot);
    }

    DogDrag.Grip previewGrip(DogDrag.Part part){
        return switch(part){
            case PAW -> paws[2]==null?null:new DogDrag.Grip(part,2,new Point(round(paws[2].getX()),round(paws[2].getY())));
            case HEAD -> gripAtCenter(part,headHit);
            case BODY -> gripAtCenter(part,bodyHit);
            case TAIL -> gripAtCenter(part,tailHit);
        };
    }

    private static DogDrag.Grip gripAtCenter(DogDrag.Part part,Shape shape){
        if(shape==null)return null;
        var bounds=shape.getBounds2D();
        return new DogDrag.Grip(part,-1,new Point(round(bounds.getCenterX()),round(bounds.getCenterY())));
    }

    BallGame.Accessory accessoryAt(int x,int y){
        if(wearingHat&&hatHit!=null&&hatHit.contains(x,y))return BallGame.Accessory.HAT;
        if(wearingScarf&&scarfHit!=null&&scarfHit.contains(x,y))return BallGame.Accessory.SCARF;
        return null;
    }

    Point accessoryPoint(BallGame.Accessory item){
        Shape part=item==BallGame.Accessory.HAT?hatHit:scarfHit;
        if(part==null)return nose();
        var bounds=part.getBounds2D();
        return new Point(round(bounds.getCenterX()),round(bounds.getCenterY()));
    }

    void paintAccessory(Graphics2D raw,BallGame.Accessory item,FestivalTheme theme){
        Graphics2D g=(Graphics2D)raw.create();
        if(item==BallGame.Accessory.HAT){
            g.translate(-9,7);
            theme.headwear().accept(g);
        }else if(terrier){
            TerrierArt.scarfItem(g);
        }else if(rescue!=null&&rescue.hasBandana()){
            rescue.bandanaItem(g);
        }else{
            g.translate(-6,-15);
            g.scale(1.1,1.1);
            drawScarf(g);
        }
        g.dispose();
    }

    private static Shape displayShape(AffineTransform transform,Shape shape){
        return transform.createTransformedShape(shape);
    }

    private static double mix(double a,double b,double t){return a+(b-a)*t;}
    private static double[] mix(double[] a,double[] b,double t){
        double[] result=new double[a.length];
        for(int i=0;i<result.length;i++)result[i]=mix(a[i],b[i],t);
        return result;
    }
    private static Pose mix(Pose a,Pose b,double t){
        return new Pose(mix(a.hip,b.hip,t),mix(a.chest,b.chest,t),mix(a.lift,b.lift,t),mix(a.shift,b.shift,t),
                mix(a.headX,b.headX,t),mix(a.headY,b.headY,t),mix(a.tilt,b.tilt,t),mix(a.ear,b.ear,t),mix(a.gaze,b.gaze,t),
                mix(a.blink,b.blink,t),mix(a.tongue,b.tongue,t),mix(a.beat,b.beat,t),
                mix(a.leftEar,b.leftEar,t),mix(a.rightEar,b.rightEar,t),mix(a.gazeY,b.gazeY,t),mix(a.jaw,b.jaw,t),
                mix(a.feet,b.feet,t),mix(a.tail,b.tail,t));
    }

    private Pose pose(Action act,double time,int look,double elapsed,Point focus){
        Motion m=motion(act);
        double t=time;
        double phase=t*(m==Motion.RUN?11:7), step=Math.sin(phase);
        boolean swim=m==Motion.SWIM, sleep=m==Motion.SLEEP;
        boolean moving=m==Motion.WALK || m==Motion.RUN || swim;
        int lift=switch(m){
            case RUN -> round(3*Math.abs(Math.sin(phase)));
            case WALK -> round(Math.abs(step));
            case JUMP,VICTORY -> round(9*Math.max(0,step));
            case CATCH -> round(13*Math.sin(Math.PI*Math.min(1,Math.max(0,(elapsed-.03)/.52))));
            default -> 0;
        };
        int hip=sleep||m==Motion.BELLY?42:swim?39:35;
        int chest=switch(m){
            case SLEEP -> 44;
            case BELLY -> 43;
            case STRETCH -> 41+round(Math.sin(t*2));
            case PUSHUP -> 38+round(3*Math.cos(t*4));
            case EAT,DIG,SWIM,FETCH,TRAP,NUDGE -> 39;
            case WATCH,HANG -> 40;
            case RELEASE,VICTORY -> 37;
            case BEG,GREET,HIGH_FIVE -> 31;
            default -> hip+1;
        };
        if(calico&&!sleep&&!swim&&m!=Motion.BELLY){
            hip-=3;
            chest-=3;
        }
        boolean bounding=calico&&m==Motion.RUN;
        if(bounding){
            hip+=round(1.8*Math.cos(phase));
            chest-=round(1.4*Math.cos(phase));
            lift=round(3*Math.max(0,Math.cos(phase)));
        }
        double wag=sleep?.4: m==Motion.NUZZLE || m==Motion.GREET || m==Motion.RELEASE || m==Motion.VICTORY || m==Motion.HIGH_FIVE || m==Motion.BELLY?4.2:2;
        int tip=round(wag*Math.sin(phase));
        double[] tail=sleep
                ?new double[]{48,3,53,5,50,7,43,7}
                :new double[]{47,0,52,-2,55+tip,-6,54+tip,-10};
        double[] feet=new double[8];
        double markLift=m==Motion.MARK?Math.max(0,Math.min(1,Math.min(elapsed/.4,(2.25-elapsed)/.45))):0;
        for(int side=0;side<2;side++){
            for(int end=0;end<2;end++){
                boolean front=end==0;
                int x=legJointX(front,side), y=front?chest:hip;
                double stride=phase+(end+side)*Math.PI;
                if(m==Motion.RUN)stride=phase+end*2.8+side*.85;
                int footX=x,footY=49;
                if(calico&&!front&&!sleep)footX+=side==1?6:-5;
                if(m==Motion.BELLY){
                    // Lying low with tummy open to the viewer and paws curled outward kicking happily
                    footX=(front?18:47)+(side==0?2:-2)+round(2.5*Math.cos(phase+side*Math.PI+end));
                    footY=(front?34:35)+round(3.0*Math.sin(phase+side*Math.PI+end*1.4));
                }else if(bounding){
                    // Rear feet gather under the belly, then extend as the forefeet reach forward.
                    double cycle=phase+side*.95;
                    if(front){
                        double recovery=Math.max(0,Math.cos(cycle));
                        footX=x-1-round(8*Math.sin(cycle));
                        footY+=round(lift*(1-recovery)-6*recovery);
                    }else{
                        footX=x+round(12*Math.cos(cycle));
                        footY-=round(8*Math.max(0,-Math.sin(cycle)));
                    }
                }else if(moving){
                    footX+=round((m==Motion.RUN?7:4)*Math.cos(stride));
                    footY-=round(5*Math.max(0,Math.sin(stride)));
                    if(swim){footX-=3;footY-=2;}
                }else if(sleep){footX-=front?7:5;footY=48;}
                else if((m==Motion.STRETCH || m==Motion.WATCH) && front){footX-=9;footY=49;}
                else if(m==Motion.TRAP && front && side==1){footX-=8;footY=43;}
                else if(m==Motion.CATCH){footX+=front?-2:3;footY-=lift/3;}
                else if(m==Motion.JUMP || m==Motion.VICTORY){footX+=front?-2:3;footY-=lift/2;}
                else if(!front && side==1 && m==Motion.MARK){
                    footX+=round(5*markLift);
                    footY-=round(15*markLift);
                }
                else if(front && m==Motion.HANG){
                    footX=16+side*5;
                    footY=8+side*2;
                }
                else if(front && m==Motion.HIGH_FIVE
                        && (act==Action.HIGH_FIVE_BOTH || side==(act==Action.HIGH_FIVE_LEFT?0:1))){
                    double up=Math.max(0,Math.sin(Math.PI*Math.min(1,elapsed/1.7)));
                    footX-=round(12*up);
                    footY-=round(19*up);
                }
                else if(front && (m==Motion.GREET || m==Motion.BEG || m==Motion.TAP || m==Motion.DIG)){
                    if(side==1 || m==Motion.BEG){footX-=8;footY=y+3+round(3*Math.sin(phase+side*2));}
                }
                if(front && side==1 && m==Motion.EAT){
                    switch(act){
                        case EAT_WRAP,EAT_SKEWER,EAT_TREAT -> {footX=16;footY=43+round(step);}
                        case EAT_SALAD -> {footX=14+round(2*Math.cos(phase));footY=44+round(step);}
                        default -> {}
                    }
                }
                int index=side*4+end*2;
                feet[index]=footX;feet[index+1]=footY;
            }
        }
        int hx=8,hy=chest-24;
        if(calico&&!sleep&&m!=Motion.BELLY)hy-=2;
        double tilt=0;
        switch(m){
            case FETCH -> {hx-=2;hy+=10;tilt=-.27;}
            case WATCH -> {hx-=2;hy+=1;tilt=.12;}
            case TRAP -> {hx-=1;hy+=5;tilt=-.18;}
            case NUDGE -> {hx-=round(4*Math.min(1,elapsed/.6));hy+=7;tilt=-.22;}
            case CATCH -> {hy-=2;tilt=.20;}
            case VICTORY -> tilt=.10*step;
            case RELEASE -> tilt=-.18;
            case EAT,DIG -> {hy+=4+round(2*step);tilt=-.15-.08*step;}
            case SLEEP -> {hx+=1;hy+=3;tilt=-.16;}
            case PEEK -> tilt=.17+.05*Math.sin(t*2);
            case MARK -> tilt=.08*markLift;
            case SNIFF -> {hx-=3;hy+=3+round(Math.sin(elapsed*18));tilt=-.18;}
            case REFUSE -> {hx+=3+round(2*Math.sin(elapsed*11));hy-=2;tilt=.24*Math.sin(elapsed*11);}
            case STRETCH -> tilt=-.15;
            case BELLY -> {hx+=2;hy+=3;tilt=.34+.09*Math.sin(t*5);}
            case NUZZLE -> {hx+=round(2*step);tilt=.12*step;}
            case RUN,JUMP -> tilt=.07*step;
            case BEG,GREET -> tilt=.14;
            default -> {}
        }
        double ear=(moving||m==Motion.JUMP?2:1)*Math.sin(phase-.9);
        double blinkPulse=Math.min(t%3.6,3.6-t%3.6);
        double blink=Math.max(0,1-blinkPulse/.16);
        if(sleep||m==Motion.NUZZLE||m==Motion.BELLY)blink=1;
        double tongue=m==Motion.PANT||m==Motion.GREET||m==Motion.EAT||m==Motion.NUZZLE||m==Motion.BELLY?3+step:0;
        double leftEar=.08*Math.sin(phase-.9),rightEar=.06*Math.sin(phase-1.7);
        double gaze=moving?-1:look,gazeY=0,jaw=.1;
        switch(m){
            case WATCH -> {leftEar=.2;rightEar=-.2;gaze=-1.4;gazeY=-.7;jaw=.05;}
            case FETCH,TRAP,NUDGE,BEG -> {leftEar=-.14;rightEar=.12;gaze=-.8;gazeY=1;jaw=.25;}
            case CATCH -> {leftEar=.23*Math.sin(elapsed*8);rightEar=-.2;gaze=-.65;gazeY=-1.2;jaw=.85;}
            case RUN,JUMP,VICTORY -> {leftEar*=3.2;rightEar*=3;gaze=-1;gazeY=-.5;jaw=act==Action.RETURN_BALL?.08:.68+.25*step;}
            case EAT -> {leftEar=-.08+.10*step;rightEar=.08;gazeY=.75;jaw=(1+Math.sin(t*17))*.46;}
            case PUFF -> {gazeY=.25;jaw=.12+.45*Math.max(0,Math.sin(elapsed*9));}
            case PANT -> jaw=.77+.22*Math.sin(t*13);
            case GREET,RELEASE -> {leftEar*=2.2;rightEar*=1.7;jaw=.68+.22*step;}
            case NUZZLE,BELLY -> {leftEar=-.16+.10*step;rightEar=.17+.08*step;jaw=.42+.20*step;}
            case SLEEP -> {leftEar=-.21+.025*step;rightEar=.19-.025*step;gaze=gazeY=jaw=0;}
            case PEEK -> {leftEar=.15;rightEar=-.13;gazeY=-.65;jaw=.13;}
            case SNIFF -> {leftEar=.13;rightEar=-.08;gaze=-1;gazeY=.85;jaw=.04;}
            case REFUSE -> {leftEar=-.20;rightEar=.16;gaze=.95;jaw=.03;}
            case REST -> {gaze=look==0?.9*Math.sin(t*1.2):look;jaw=.40+.36*Math.sin(t*2);}
            default -> {}
        }
        if(focus!=null){
            double headCenter=(hx+14)*SCALE;
            double dx=(facing>0?DISPLAY_WIDTH-focus.x:focus.x)-headCenter;
            double dy=focus.y-(hy+14-lift)*SCALE;
            gaze=Math.max(-1.5,Math.min(1.5,dx/38));
            gazeY=Math.max(-1.25,Math.min(1.25,dy/29));
            tilt-=gazeY*.06;
        }
        return new Pose(hip,chest,lift,m==Motion.SHIVER?Math.sin(t*24):0,hx,hy,tilt,ear,
                gaze,blink,tongue,step,leftEar,rightEar,gazeY,jaw,feet,tail);
    }

    private Pose dragged(Pose pose,DogDrag.Pose drag,double time){
        var part=drag.grip().part();
        double weight=drag.weight(),vertical=drag.vertical();
        double horizontal=drag.horizontal()*(facing>0?-1:1);
        double chest=pose.chest+weight*(part==DogDrag.Part.HEAD?2:part==DogDrag.Part.TAIL?4:0)
                +4*drag.landing();
        double hip=pose.hip+weight*(part==DogDrag.Part.HEAD?4:part==DogDrag.Part.TAIL?-3:0)
                +4*drag.landing();
        double[] feet=pose.feet.clone(),tail=pose.tail.clone();
        for(int i=0;i<4;i++){
            if(part==DogDrag.Part.PAW&&i==drag.grip().paw())continue;
            double swing=Math.sin(time*14+i*1.65);
            feet[2*i]+=weight*(-horizontal*5+swing*(2+Math.abs(horizontal)));
            feet[2*i+1]+=weight*(-4+vertical*3+swing*2);
        }
        if(part!=DogDrag.Part.TAIL){
            tail[4]-=horizontal*3*weight;
            tail[6]-=horizontal*6*weight;
            tail[7]+=(5-vertical*4+Math.sin(time*11)*2)*weight;
        }
        double headPull=part==DogDrag.Part.HEAD?.22:1;
        return new Pose(hip,chest,pose.lift+drag.landing()*2,pose.shift,
                pose.headX-horizontal*3*weight*headPull,
                pose.headY+(2+vertical*3)*weight*headPull+drag.landing()*2,
                pose.tilt+(.14+horizontal*.19)*weight*headPull,pose.ear,pose.gaze,pose.blink,
                pose.tongue,pose.beat,pose.leftEar-horizontal*.16*weight,
                pose.rightEar+vertical*.20*weight,pose.gazeY,.14+weight*.22,feet,tail);
    }

    private double carryAngle(DogDrag.Pose drag){
        double gravity=switch(drag.grip().part()){
            case HEAD -> .20;
            case TAIL -> -.23;
            case PAW -> drag.grip().paw()%2==0?.15:-.17;
            case BODY -> .035;
        };
        double angle=drag.weight()*(gravity*(facing>0?-1:1)
                -drag.horizontal()*.21+drag.vertical()*gravity*.30);
        return Math.max(-.34,Math.min(.34,angle));
    }

    void draw(Graphics2D base,Action act,double time,int look){
        draw(base,act,time,look,null,null);
    }

    void draw(Graphics2D base,Action act,double time,int look,Point focus){
        draw(base,act,time,look,focus,null);
    }

    void draw(Graphics2D base,Action act,double time,int look,Point focus,Ambience air){
        draw(base,act,time,look,focus,air,FestivalTheme.NONE);
    }

    void draw(Graphics2D base,Action act,double time,int look,Point focus,Ambience air,FestivalTheme festival) {
        draw(base,act,time,look,focus,air,festival,null);
    }

    void draw(Graphics2D base,Action act,double time,int look,Point focus,Ambience air,
              FestivalTheme festival,DogDrag.Pose carry) {
        draw(base,act,time,look,focus,air,festival,carry,null);
    }

    void draw(Graphics2D base,Action act,double time,int look,Point focus,Ambience air,
              FestivalTheme festival,DogDrag.Pose carry,BallGame.Accessory removed) {
        wearingHat=festival!=FestivalTheme.NONE && removed!=BallGame.Accessory.HAT;
        wearingScarf=removed!=BallGame.Accessory.SCARF;
        if(act!=active){
            previous=active;
            active=act;
            from=blended;
            changedAt=time;
        }
        Motion m=motion(act);
        if((m==Motion.WALK||m==Motion.RUN||m==Motion.SWIM||m==Motion.WATCH||m==Motion.FETCH||m==Motion.RELEASE||m==Motion.TRAP||m==Motion.CATCH||m==Motion.NUDGE||m==Motion.VICTORY||act==Action.PEEK)&&look!=0)facing=look;
        if(m==Motion.HANG)facing=-1;
        if((m==Motion.MARK || act==Action.SNIFF_ICON || act==Action.LEAN_ICON
                || act==Action.NAP_ICON) && look!=0)facing=look;
        double progress=Math.max(0,Math.min(1,(time-changedAt)/.36));
        double eased=progress*progress*(3-2*progress);
        Pose target=pose(act,time,-look*facing,time-changedAt,focus);
        blended=from==null||progress==1?target:mix(from,target,eased);
        current=carry==null?blended:dragged(blended,carry,time);

        if(petdex!=null){
            petdex.draw(base,m.name(),time,facing,carry,this);
            return;
        }

        if(pixelFrame==null&&air!=null&&litFrame==null)litFrame=new BufferedImage(DISPLAY_WIDTH,DISPLAY_HEIGHT,BufferedImage.TYPE_INT_ARGB);
        BufferedImage layer=pixelFrame!=null?pixelFrame:(air==null?null:litFrame);
        Graphics2D g=layer==null?(Graphics2D)base.create():layer.createGraphics();
        if(layer!=null){
            g.setComposite(AlphaComposite.Clear);
            g.fillRect(0,0,layer.getWidth(),layer.getHeight());
            g.setComposite(AlphaComposite.SrcOver);
        }
        if(pixelFrame!=null){
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.scale(.5,.5);
        }else{
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
        }
        AffineTransform placement=AffineTransform.getScaleInstance(SCALE,SCALE);
        if(facing>0){placement.translate(64,0);placement.scale(-1,1);}
        Graphics2D ground=carry==null?g:(Graphics2D)g.create();
        ground.transform(placement);
        if(m!=Motion.HANG){
            if(terrier)egg(ground,new Color(74,51,33,42),8,49,48,4);
            else inkGround(ground);
        }
        if(m==Motion.MARK)markEffect(ground,time-changedAt,current.hip);
        scenery(ground,previous,1-eased);
        scenery(ground,act,from==null?1:eased);
        if(carry!=null){
            ground.dispose();
            Point pivot=carry.grip().pivot();
            placement.preConcatenate(AffineTransform.getRotateInstance(carryAngle(carry),pivot.x,pivot.y));
            g.transform(placement);
        }
        if(act==Action.BELLY){
            double settle=Math.max(0,Math.min(1,Math.min((time-changedAt)/.35,bellyRemaining/.4)));
            // Gentle playful side-to-side belly wiggle low on the floor without inverting the whole sprite
            double wiggle=settle*(.11*Math.sin(time*5.5));
            var rock=new AffineTransform();
            rock.translate(32,45);
            rock.rotate(wiggle);
            rock.translate(-32,-45);
            placement.concatenate(rock);g.transform(rock);
        }
        double hip=current.hip,chest=current.chest;
        double xOffset=current.shift;
        // Keep the crown below the speech area even during high catches.
        double yOffset=-Math.min(current.lift,Math.max(0,current.headY-(terrier?7:5)));
        placement.translate(xOffset,yOffset);
        g.translate(xOffset,yOffset);

        for(int i=0;i<paws.length;i++){
            int index=i*2;
            paws[i]=placement.transform(new Point2D.Double(current.feet[index],current.feet[index+1]),null);
        }
        var tail=current.tail;
        Shape tailPath=new CubicCurve2D.Double(tail[0],hip+tail[1],tail[2],hip+tail[3],
                tail[4],hip+tail[5],tail[6],hip+tail[7]);
        boolean cat=calico;
        boolean curled=cat&&m==Motion.SLEEP;
        var catTail=cat?RescueArt.catTail(hip,tail,curled):null;
        if(cat)tailPath=catTail.outline();
        tailHit=displayShape(placement,rescue!=null&&!cat?rescue.tailHit(hip,tail):new BasicStroke(8,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND)
                .createStrokedShape(tailPath));
        Shape body=bodyShape(chest,hip);
        bodyHit=displayShape(placement,body);
        if(terrier){
            TerrierArt.tail(g,hip,current.tail);
            drawPaws(g,chest,hip,0);
            TerrierArt.body(g,chest,hip);
        }else if(rescue!=null){
            if(cat){
                if(!curled)catTail.draw(g);
            }else rescue.tail(g,hip,current.tail);
            drawPaws(g,chest,hip,0);
            rescue.body(g,chest,hip);
        }else{
            drawTail(g,hip);
            drawPaws(g,chest,hip,0);
            drawInkBody(g,chest,hip,body);
        }
        if(m==Motion.BELLY){
            // Exposed soft belly patch turned toward the viewer while paws kick upward
            boolean panda=rescue!=null&&!calico;
            egg(g,opacity(panda?PANDA_BELLY:cream,230),24,chest-5,22,10);
            if(!panda)egg(g,opacity(PINK,65),27,chest-3,15,6);
        }
        drawPaws(g,chest,hip,1);
        if(curled)catTail.draw(g);

        double hx=current.headX,hy=current.headY-1.5;
        AffineTransform headPose=AffineTransform.getTranslateInstance(hx,hy);
        headPose.rotate(current.tilt,15,17);
        if(rescue!=null&&rescue.hasBandana()){
            // Keep the neck joint anchored while restoring the calico's smaller head.
            headPose.translate(20,25);
            headPose.scale(.65,.71);
            headPose.translate(-20,-25);
        }
        Graphics2D head=(Graphics2D)g.create();
        head.transform(headPose);
        Shape face;
        AffineTransform accessoryPlacement=terrier?TerrierArt.headPlacement():
                new AffineTransform(.76,0,0,.74,rescue==null?2:0,rescue==null?-4:rescue.hatY());
        if(terrier){
            double gust=air==null?0:air.wind()*(.73+.27*Math.sin(time*7))*-facing;
            face=TerrierArt.head(head,current.blink,current.gaze,current.gazeY,current.jaw,
                    current.leftEar+gust*.29,current.rightEar+gust*.20,gust*.34,
                    wearingHat?festival:FestivalTheme.NONE,wearingScarf);
        }
        else{
            if(rescue!=null){
                face=rescue.head(head,current.blink,current.jaw,wearingScarf);
                if(wearingScarf&&!rescue.hasBandana())drawScarf(head);
            }else face=drawHead(head,current,wearingScarf);
            if(wearingHat){
                Graphics2D hat=(Graphics2D)head.create();
                hat.transform(accessoryPlacement);
                festival.headwear().accept(hat);hat.dispose();
            }
        }
        placement.concatenate(headPose);
        headHit=displayShape(placement,face);
        AffineTransform accessories=new AffineTransform(placement);
        accessories.concatenate(accessoryPlacement);
        hatHit=displayShape(accessories,new Ellipse2D.Double(10,1,29,16));
        scarfHit=terrier?displayShape(accessories,new Ellipse2D.Double(11,39,24,16))
                :displayShape(placement,rescue!=null&&rescue.hasBandana()?rescue.bandanaHit():new Ellipse2D.Double(12,23,16,8));
        nose=placement.transform(rescue==null?new Point2D.Double(5.5,terrier?17:19):rescue.nose(),null);
        head.dispose();
        Point2D mouth=headPose.transform(rescue==null?new Point2D.Double(9,terrier?20:22):rescue.mouth(),null);
        int mouthX=round(mouth.getX()),mouthY=round(mouth.getY());
        if(previous!=null && progress<1){
            g.setComposite(AlphaComposite.SrcOver.derive((float)(1-eased)));
            props(g,previous,current.beat,mouthX,mouthY);
        }
        g.setComposite(AlphaComposite.SrcOver.derive(from==null?1f:(float)eased));
        props(g,act,current.beat,mouthX,mouthY);
        g.dispose();
        if(layer!=null){
            if(air!=null){
                Graphics2D tint=layer.createGraphics();
                air.tint(tint,layer.getWidth(),layer.getHeight());
                tint.dispose();
            }
            Graphics2D output=(Graphics2D)base.create();
            output.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            output.drawImage(layer,0,0,DISPLAY_WIDTH,DISPLAY_HEIGHT,null);
            output.dispose();
        }
        if(air!=null)air.particles(base,time);
    }

    private void drawInkBody(Graphics2D g,double chest,double hip,Shape body){
        fur(g,body,shade,coat);
        Graphics2D bodyShading=(Graphics2D)g.create();
        bodyShading.clip(body);
        Path2D flank=new Path2D.Double();
        flank.moveTo(24,chest+3);flank.curveTo(28,chest+8,43,hip+10,51,hip-1);
        line(bodyShading,opacity(toasted,105),4.8,flank);
        line(bodyShading,opacity(ink,76),2.3,flank);
        line(bodyShading,opacity(ink,81),.7,new QuadCurve2D.Double(43,hip-7,52,hip-9,53,hip-1));
        line(bodyShading,opacity(cream,155),2.4,new QuadCurve2D.Double(31,chest-3,40,hip-7,47,hip-3));
        egg(bodyShading,cream,19,chest-3,12,14);
        bodyShading.dispose();
    }

    private static Shape bodyShape(double chest,double hip){
        Path2D body=new Path2D.Double();
        body.moveTo(24,chest-7);
        body.curveTo(31,chest-8,34,hip-6,42,hip-8);
        body.curveTo(53,hip-9,55,hip+3,49,hip+7);
        body.curveTo(45,hip+11,31,chest+5,26,chest+9);
        body.curveTo(18,chest+8,17,chest-2,24,chest-7);
        body.closePath();
        return body;
    }

    private void drawTail(Graphics2D g,double hip){
        var tail=current.tail;
        Path2D curve=new Path2D.Double();
        curve.moveTo(tail[0],hip+tail[1]);
        curve.curveTo(tail[2],hip+tail[3],tail[4]+2,hip+tail[5],tail[6],hip+tail[7]);
        Shape plume=new BasicStroke(5.8f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND).createStrokedShape(curve);
        fur(g,plume,shade,toasted);
        egg(g,biscuit,tail[6]-1.65,hip+tail[7]-1.9,3.15,3.65);
    }

    private int legJointX(boolean front,int side){
        int nearJoint=front?25:44;
        return nearJoint+(side==0?3:0);
    }

    private void drawPaws(Graphics2D g,double chest,double hip,int side){
        for(int end=0;end<2;end++){
            boolean front=end==0;
            double x=legJointX(front,side),y=front?chest:hip;
            int index=side*4+end*2;
            double footX=current.feet[index],footY=current.feet[index+1];
            if(terrier){
                TerrierArt.paw(g,x,y,footX,footY,side==0);
                continue;
            }
            if(rescue!=null){
                rescue.paw(g,x,y,footX,footY,side==0,front,calico&&motion(active)==Motion.RUN);
                continue;
            }
            Path2D leg=new Path2D.Double();
            leg.moveTo(x,y+1);
            leg.quadTo((x+footX)/2+(front?1:4),(y+footY)/2,footX,footY-1);
            line(g,shade,5.7,leg);
            line(g,side==0?toasted:coat,4.5,leg);
            var paw=new Ellipse2D.Double(footX-3.8,footY-2,7,4.4);
            fur(g,paw,shade,side==0?biscuit:cream);
            if(side!=0){
                line(g,toasted,.45,new Line2D.Double(footX-2,footY+.1,footX-1.8,footY+1.4));
                line(g,toasted,.45,new Line2D.Double(footX-.5,footY+.2,footX-.4,footY+1.5));
            }
        }
    }

    private Shape drawHead(Graphics2D g,Pose pose,boolean scarf){
        double ear=pose.ear;
        Shape far=profileEar(3,7,.3*ear);
        fur(g,far,shade,toasted);

        Path2D skull=new Path2D.Double();
        skull.moveTo(-1,14);
        skull.curveTo(-1,5,5,-1,14,-1);
        skull.curveTo(23,-2,30,4,31,13);
        skull.curveTo(32,22,25,26,15,26);
        skull.curveTo(6,27,-2,23,-1,14);
        skull.closePath();
        fur(g,skull,shade,coat);
        Path2D crown=new Path2D.Double();
        crown.moveTo(2,10);crown.quadTo(5,1,13,.8);
        line(g,opacity(cream,130),1.3,crown);
        Path2D inkEdge=new Path2D.Double();
        inkEdge.moveTo(-.7,13.5);inkEdge.curveTo(-.6,7,2.2,2.8,7,.2);
        line(g,opacity(ink,132),1.15,inkEdge);
        line(g,opacity(ink,98),.45,new QuadCurve2D.Double(-1.6,12.1,.1,5.2,3.5,3.3));
        line(g,opacity(shade,86),.55,new QuadCurve2D.Double(20,1,24,2,26,5));

        Path2D blaze=new Path2D.Double();
        blaze.moveTo(12,1);blaze.curveTo(16,1,16,4,14,7);
        blaze.curveTo(12,10,15,14,13,18);blaze.lineTo(7,17);
        blaze.curveTo(11,13,9,8,11,5);blaze.closePath();
        fill(g,opacity(cream,231),blaze);

        Path2D muzzle=new Path2D.Double();
        muzzle.moveTo(-1,16);
        muzzle.curveTo(1,12,6,13,10,15);
        muzzle.curveTo(15,12,22,15,23,20);
        muzzle.curveTo(22,25,16,26,9,25);
        muzzle.curveTo(2,26,-3,22,-1,16);
        muzzle.closePath();
        fill(g,cream,muzzle);
        line(g,opacity(shade,73),.42,new QuadCurve2D.Double(0,20,2.5,24,8,24.5));

        Shape near=profileEar(24,5,ear);
        fur(g,near,shade,toasted);
        if(ears==Ears.POINTED){
            Path2D inner=new Path2D.Double();
            inner.moveTo(24,6);inner.lineTo(29+ear,-6);inner.quadTo(32+ear,3,28,8);inner.closePath();
            fill(g,blend(toasted,PINK,.62),inner);
        }else{
            Path2D earFold=new Path2D.Double();
            earFold.moveTo(25,8);earFold.quadTo(31+ear,13,27+ear,19);
            line(g,opacity(ink,148),2.35,earFold);
            line(g,opacity(ink,86),.8,new QuadCurve2D.Double(27,5,34+ear,10,31+ear,16));
            line(g,opacity(cream,103),.62,new QuadCurve2D.Double(27,8,32+ear,11,30+ear,16));
        }

        for(double x:new double[]{4.8,16.3}){
            double eyeHeight=5.9*(1-pose.blink);
            double eyeX=x+pose.gaze*.45;
            if(eyeHeight<1.2){
                Path2D relaxed=new Path2D.Double();
                relaxed.moveTo(x-2,13.7);relaxed.quadTo(x,16,x+2,13.7);
                line(g,ink,.95,relaxed);
            }else{
                double top=12.5-eyeHeight/2;
                egg(g,ink,eyeX-2.05,top,4.1,eyeHeight);
                egg(g,new Color(114,103,87),eyeX-.6,top+eyeHeight*.58,1.8,eyeHeight*.30);
                egg(g,Color.WHITE,eyeX-1.3,top+.5,1.65,1.5);
            }
            egg(g,opacity(PINK,73),x+1.25,15.5,3.6,1.25);
        }
        Path2D nose=new Path2D.Double();
        nose.moveTo(4.6,16.5);nose.curveTo(6,15.2,10.6,15.3,11.3,16.7);
        nose.curveTo(11.6,18,9.2,19.7,8.1,19.6);
        nose.curveTo(6.8,19.6,3.8,17.9,4.6,16.5);nose.closePath();
        fill(g,ink,nose);egg(g,opacity(cream,173),6,16.2,2.15,.65);

        Path2D smile=new Path2D.Double();
        smile.moveTo(4.5,20.4);smile.quadTo(6,22.3,8.1,20);
        smile.quadTo(11,23.2,13.3,20.7);
        line(g,ink,.78,smile);
        if(pose.tongue>=.5){
            egg(g,ink,9.1,20.7,4.8,.8+pose.tongue*.85);
            egg(g,PINK,10,21.6,3.1,pose.tongue*.68);
        }
        egg(g,toasted,15,19.2,.65,.65);egg(g,toasted,16.6,18.7,.55,.55);

        if(scarf)drawScarf(g);
        Area hit=new Area(skull);hit.add(new Area(muzzle));hit.add(new Area(near));hit.add(new Area(far));
        return hit;
    }

    private static void drawScarf(Graphics2D g){
        Path2D cord=new Path2D.Double();
        cord.moveTo(12,25);cord.quadTo(20.5,26.5,27,22);
        line(g,SCARF,1.2,cord);
        egg(g,SCARF,20.35,25.1,2.15,2.15);
        Path2D tassel=new Path2D.Double();
        tassel.moveTo(21.6,26.3);tassel.quadTo(20.3,28,21,30);
        tassel.moveTo(21.9,26.4);tassel.quadTo(22.6,28.6,23.5,29.4);
        line(g,SCARF,.65,tassel);

    }

    private Shape profileEar(double x,double y,double swing){
        if(ears==Ears.STANDARD)return earShape(x,y,swing);
        Path2D path=new Path2D.Double();
        path.moveTo(x-3,y+2);
        if(ears==Ears.FLOPPY){
            path.curveTo(x+3,y-6,x+9+swing,y-3,x+10+swing,y+4);
            path.curveTo(x+11+swing,y+11,x+7+swing,y+24,x+2+swing,y+22);
            path.curveTo(x-4,y+20,x-1,y+12,x-3,y+2);
        }else{
            path.curveTo(x-3,y-4,x-1,y-10,x+6+swing,y-14);
            path.curveTo(x+12+swing,y-10,x+12+swing,y+2,x+8,y+6);
            path.quadTo(x+3,y+10,x-3,y+2);
        }
        path.closePath();
        return path;
    }

    private static Shape earShape(double x,double y,double swing){
        Path2D path=new Path2D.Double();
        path.moveTo(x-3,y);
        path.curveTo(x+1,y-3,x+6,y-1,x+7+swing,y+5);
        path.curveTo(x+9+swing,y+12,x+5+swing,y+16,x+2+swing,y+14);
        path.curveTo(x-1+swing,y+12,x+1,y+5,x-3,y);
        path.closePath();
        return path;
    }

    private static void markEffect(Graphics2D g,double elapsed,double hip){
        if(elapsed<.5 || elapsed>=2.8)return;
        double puddle=Math.max(0,Math.min(1,Math.min((elapsed-.85)/.45,(2.8-elapsed)/.65)));
        egg(g,opacity(MARK_DROP,round(75*puddle)),56,49,7,1.8);
        if(elapsed>=1.7)return;
        for(int i=0;i<3;i++){
            double fall=((elapsed-.5)*2.6+i/3.0)%1;
            egg(g,MARK_DROP,52+9*fall,hip+4+(45-hip)*fall*fall,1.55,1.8);
        }
    }

    private static void scenery(Graphics2D g,Action act,double opacity){
        if(act==null||opacity<=0)return;
        g.setComposite(AlphaComposite.SrcOver.derive((float)opacity));
        if(act==Action.SWIM)egg(g,WATER,4,40,56,12);
        g.setComposite(AlphaComposite.SrcOver);
    }

    private void props(Graphics2D g,Action a,double beat,int mouthX,int mouthY){
        int b=round(beat);
        switch(a){
            case EAT_RICE,EAT_NOODLE,EAT_SALAD,BEG -> {
                rect(g,SCARF,4,47,14,3);rect(g,MINT,3,46,16,2);rect(g,SCARF,6,50,10,1);
                egg(g,a==Action.EAT_SALAD?MINT:biscuit,6,44,10,3);
                if(a==Action.EAT_NOODLE)stroke(g,biscuit,1,mouthX,mouthY,12+b,42,12,46);
            }
            case EAT_WRAP -> {egg(g,biscuit,mouthX-5,mouthY,8,4);rect(g,MINT,mouthX-5,mouthY+1,2,2);}
            case EAT_SKEWER -> {stroke(g,ink,1,mouthX-9,mouthY+5,mouthX+1,mouthY);for(int i=0;i<3;i++)rect(g,toasted,mouthX-8+i*3,mouthY+3-i,3,3);}
            case EAT_TREAT -> egg(g,PINK,mouthX-4,mouthY+1,6,4);
            case SWIM -> {stroke(g,MINT,2,4,46,12,47,19,46);stroke(g,WATER,2,21,47,37,47+b,54,45);rect(g,Color.WHITE,7,46,4,1);}
            case RETURN_BALL -> {egg(g,PINK,mouthX-7,mouthY-4,8,8);rect(g,cream,mouthX-6,mouthY-2,4,1);}
            case FORAGE -> {rect(g,SCARF,3,41,9,10);rect(g,MINT,2,40,11,2);rect(g,biscuit,5,38+b,4,3);}
            case DEBUG -> {rect(g,ink,2,34,12,10);rect(g,SCARF,3,35,10,7);rect(g,MINT,5,38,3,1);rect(g,ink,3,44,17,2);}
            case PUSHUP -> {rect(g,SCARF,10,50,34,2);rect(g,MINT,10,50,4,1);}
            case PANT -> {rect(g,WATER,32,17+b,2,3);rect(g,WATER,33,20+b,1,1);}
            case NAP -> {stroke(g,shade,1,8,20-b,11,20-b,8,23-b,11,23-b);}
            case BELLY -> {
                double rise=Math.abs(b);
                egg(g,opacity(PINK,220),29,7-rise,2.3,2.3);
                egg(g,opacity(PINK,220),31,7-rise,2.3,2.3);
                fill(g,opacity(PINK,220),new Polygon(new int[]{29,33,31},new int[]{8-round(rise),8-round(rise),11-round(rise)},3));
            }
            default -> {}
        }
    }
}
