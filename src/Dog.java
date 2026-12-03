import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.geom.Rectangle2D;
import java.util.Properties;

/** Pixel art rendered from the independently posed paws, ears, muzzle and tail. */
class Dog {
    static final Color ink = new Color(62, 47, 49);
    private static final Color SCARF = new Color(47, 119, 112);
    private static final Color MINT = new Color(106, 179, 152);
    private static final Color PINK = new Color(222, 136, 128);
    private static final Color WATER = new Color(110, 187, 201);
    private final Color coat, cream, shade, toasted, biscuit;
    private static final int PIXEL_WIDTH=80, PIXEL_HEIGHT=75;
    static final int DISPLAY_WIDTH=PIXEL_WIDTH*2, DISPLAY_HEIGHT=PIXEL_HEIGHT*2;
    private final BufferedImage pixels=new BufferedImage(PIXEL_WIDTH,PIXEL_HEIGHT,BufferedImage.TYPE_INT_ARGB);

    Dog(Properties p) {
        coat = Color.decode(p.getProperty("coat"));
        cream = Color.decode(p.getProperty("cream"));
        shade = blend(coat, ink, .52);
        toasted = blend(coat, ink, .25);
        biscuit = blend(coat, cream, .42);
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
    private static void detail(Graphics2D g,Color color,double x,double y,double width,double height){
        g.setColor(color);
        g.fill(new Rectangle2D.Double(x,y,width,height));
    }
    private static void egg(Graphics2D g, Color c, int x,int y,int w,int h) {
        g.setColor(c); g.fillOval(x,y,w,h);
    }
    private static void stroke(Graphics2D g, Color c, int width, int... xy) {
        g.setColor(c); g.setStroke(new BasicStroke(width,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        for(int i=2;i<xy.length;i+=2) g.drawLine(xy[i-2],xy[i-1],xy[i],xy[i+1]);
    }

    private enum Motion { REST,WALK,RUN,JUMP,SLEEP,STRETCH,SWIM,PUSHUP,TAP,NUZZLE,GREET,PEEK,BEG,DIG,EAT,SHIVER,PANT }
    private static Motion motion(String a) {
        return switch(a) {
            case "散步" -> Motion.WALK;
            case "追球","跑步" -> Motion.RUN;
            case "蹦跶" -> Motion.JUMP;
            case "打盹","晒太阳" -> Motion.SLEEP;
            case "伸懒腰" -> Motion.STRETCH;
            case "游泳" -> Motion.SWIM;
            case "健身" -> Motion.PUSHUP;
            case "调试" -> Motion.TAP;
            case "蹭手" -> Motion.NUZZLE;
            case "迎客" -> Motion.GREET;
            case "歪头","围观" -> Motion.PEEK;
            case "讨饭" -> Motion.BEG;
            case "翻找" -> Motion.DIG;
            case "哆嗦" -> Motion.SHIVER;
            case "出汗" -> Motion.PANT;
            case "干饭","啃串","拉面","卷饼","拌菜","舔点心" -> Motion.EAT;
            default -> Motion.REST;
        };
    }

    private record Pose(double hip,double chest,double lift,double shift,double headX,double headY,
                        double tilt,double ear,double gaze,double blink,double tongue,double beat,
                        double[] feet,double[] tail) {}
    private String active, previous;
    private Pose current, from;
    private double changedAt;
    private int facing=-1;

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
                mix(a.feet,b.feet,t),mix(a.tail,b.tail,t));
    }

    private Pose pose(String act,double time,int look){
        Motion m=motion(act);
        double t=Math.floor(time*12)/12.0;
        double phase=t*(m==Motion.RUN?11:7), step=Math.sin(phase);
        boolean swim=m==Motion.SWIM, sleep=m==Motion.SLEEP;
        boolean moving=m==Motion.WALK || m==Motion.RUN || swim;
        int lift=switch(m){
            case RUN -> round(3*Math.abs(Math.sin(phase)));
            case WALK -> round(Math.abs(step));
            case JUMP -> round(9*Math.max(0,step));
            default -> 0;
        };
        int hip=sleep?41:swim?39:35;
        int chest=switch(m){
            case SLEEP -> 44;
            case STRETCH -> 41+round(Math.sin(t*2));
            case PUSHUP -> 38+round(3*Math.cos(t*4));
            case EAT,DIG,SWIM -> 39;
            case BEG,GREET -> 31;
            default -> hip+1;
        };
        double wag=sleep?.4: m==Motion.NUZZLE || m==Motion.GREET?4:2;
        int tip=round(wag*Math.sin(phase));
        double[] tail=sleep
                ?new double[]{48,3,53,5,50,7,43,7}
                :new double[]{47,0,52,-2,55+tip,-6,54+tip,-10};
        double[] feet=new double[8];
        for(int side=0;side<2;side++){
            for(int end=0;end<2;end++){
                boolean front=end==0;
                int x=(front?25:44)+(side==0?3:0), y=front?chest:hip;
                double stride=phase+(end+side)*Math.PI;
                if(m==Motion.RUN)stride=phase+end*2.8+side*.85;
                int footX=x,footY=49;
                if(moving){
                    footX+=round((m==Motion.RUN?7:4)*Math.cos(stride));
                    footY-=round(5*Math.max(0,Math.sin(stride)));
                    if(swim){footX-=3;footY-=2;}
                }else if(sleep){footX-=front?7:5;footY=48;}
                else if(m==Motion.STRETCH && front){footX-=9;footY=49;}
                else if(m==Motion.JUMP){footX+=front?-2:3;footY-=lift/2;}
                else if(front && (m==Motion.GREET || m==Motion.BEG || m==Motion.TAP || m==Motion.DIG)){
                    if(side==1 || m==Motion.BEG){footX-=8;footY=y+3+round(3*Math.sin(phase+side*2));}
                }
                if(front && side==1 && m==Motion.EAT){
                    switch(act){
                        case "卷饼","啃串","舔点心" -> {footX=16;footY=43+round(step);}
                        case "拌菜" -> {footX=14+round(2*Math.cos(phase));footY=44+round(step);}
                        default -> {}
                    }
                }
                int index=side*4+end*2;
                feet[index]=footX;feet[index+1]=footY;
            }
        }
        int hx=8,hy=chest-24;
        double tilt=0;
        switch(m){
            case EAT,DIG -> {hy+=4+round(2*step);tilt=-.15-.08*step;}
            case SLEEP -> {hx+=1;hy+=3;tilt=-.16;}
            case PEEK -> tilt=.17+.05*Math.sin(t*2);
            case STRETCH -> tilt=-.15;
            case NUZZLE -> {hx+=round(2*step);tilt=.12*step;}
            case RUN,JUMP -> tilt=.07*step;
            case BEG,GREET -> tilt=.14;
            default -> {}
        }
        double ear=(moving||m==Motion.JUMP?2:1)*Math.sin(phase-.9);
        double blink=sleep||m==Motion.NUZZLE||t%3.8<.15?1:0;
        double tongue=m==Motion.PANT||m==Motion.GREET||m==Motion.EAT||m==Motion.NUZZLE?3+step:0;
        return new Pose(hip,chest,lift,m==Motion.SHIVER?Math.sin(t*24):0,hx,hy,tilt,ear,
                moving||sleep?0:look,blink,tongue,step,feet,tail);
    }

    void draw(Graphics2D base,String act,double time,int look) {
        if(!act.equals(active)){
            previous=active;
            active=act;
            from=current;
            changedAt=time;
        }
        Motion m=motion(act);
        if((m==Motion.WALK||m==Motion.RUN||m==Motion.SWIM)&&look!=0)facing=look;
        double progress=Math.max(0,Math.min(1,(time-changedAt)/.36));
        double eased=progress*progress*(3-2*progress);
        Pose target=pose(act,time,-look*facing);
        current=from==null||progress==1?target:mix(from,target,eased);

        Graphics2D g=pixels.createGraphics();
        g.setComposite(AlphaComposite.Clear);g.fillRect(0,0,PIXEL_WIDTH,PIXEL_HEIGHT);
        g.setComposite(AlphaComposite.SrcOver);
        g.scale(1.25,1.25);
        if(facing>0){g.translate(64,0);g.scale(-1,1);}
        egg(g,new Color(55,47,48,45),10,49,45,4);
        scenery(g,previous,1-eased);
        scenery(g,act,from==null?1:eased);
        g.translate(round(current.shift),-round(current.lift));
        int hip=round(current.hip),chest=round(current.chest);
        int[] tail=new int[8];
        for(int i=0;i<tail.length;i++)tail[i]=round(current.tail[i])+(i%2==1?hip:0);
        stroke(g,shade,6,tail);
        stroke(g,coat,4,tail);
        egg(g,cream,tail[6]-2,tail[7]-2,4,4);
        for(int side=0;side<2;side++){
            if(side==1){
                stroke(g,shade,15,26,chest,36,(chest+hip)/2,44,hip);
                stroke(g,coat,14,26,chest-1,36,(chest+hip)/2-1,44,hip-1);
                stroke(g,biscuit,3,36,(chest+hip)/2-6,43,hip-6);
                egg(g,coat,39,hip-4,10,11);
                rect(g,biscuit,42,hip-5,3,2);
                rect(g,toasted,48,hip+1,2,3);
                stroke(g,toasted,1,45,hip+3,47,hip+2,48,hip);
                detail(g,biscuit,34,(chest+hip)/2-4,3.2,.8);
                detail(g,biscuit,40,hip-3,2.4,.8);
                stroke(g,cream,5,24,chest,25,chest+4,29,chest+5);
            }
            for(int end=0;end<2;end++){
                boolean front=end==0;
                int x=(front?25:44)+(side==0?3:0), y=front?chest:hip;
                int index=side*4+end*2;
                int footX=round(current.feet[index]),footY=round(current.feet[index+1]);
                int kneeX=(x+footX)/2+(front?1:3),kneeY=(y+footY)/2;
                stroke(g,side==0?shade:toasted,5,x,y+2,kneeX,kneeY,footX,footY-1);
                if(side==1)stroke(g,coat,4,x,y+1,kneeX,kneeY,footX,footY-2);
                rect(g,side==0?biscuit:cream,footX-3,footY-1,5,3);
                rect(g,shade,footX-3,footY+2,4,1);
                if(side==1){
                    detail(g,toasted,footX-2.2,footY+.8,.8,1.2);
                    detail(g,toasted,footX-.6,footY+.8,.8,1.2);
                }
            }
        }
        int hx=round(current.headX),hy=round(current.headY);
        Graphics2D head=(Graphics2D)g.create();
        head.translate(hx,hy);head.rotate(current.tilt,15,17);
        // The near ear hangs in front of the cheek, the far ear sits behind the crown.
        egg(head,shade,1,5,9,16);egg(head,toasted,1,6,7,13);
        egg(head,shade,2,1,25,24);egg(head,coat,2,1,24,23);
        egg(head,biscuit,7,2,13,5);
        rect(head,cream,10,3,4,4);rect(head,biscuit,9,6,4,3);
        detail(head,cream,11,7,1.6,.8);
        detail(head,toasted,4.8,7,2.4,.8);
        detail(head,toasted,16.8,7,2.4,.8);
        egg(head,cream,0,13,19,11);egg(head,cream,13,15,10,9);
        int ear=round(current.ear);
        stroke(head,shade,8,24,7,25,12,23+ear,17);
        stroke(head,toasted,7,24,7,25,12,23+ear,16);
        stroke(head,coat,2,23,6,23,10);
        stroke(head,shade,1,26,10,26+ear,14,24+ear,17);
        detail(head,biscuit,22.4,6.4,.8,2.4);
        int eyeHeight=4-round(3*current.blink);
        int eyeY=12;
        head.translate(round(current.gaze),0);
        for(int x:new int[]{5,15}){
            if(eyeHeight==1)stroke(head,ink,1,x-1,eyeY+1,x,eyeY+2,x+2,eyeY+1);
            else{
                int top=eyeY+2-eyeHeight/2;
                rect(head,ink,x,top,3,eyeHeight);
                if(eyeHeight>=3)detail(head,shade,x+1.2,top+2,1.6,1.6);
                detail(head,Color.WHITE,x,top,.8,.8);
            }
        }
        rect(head,ink,4,16,5,2);detail(head,biscuit,4.8,16,1.6,.8);rect(head,ink,5,18,3,1);
        rect(head,ink,7,19,1,2);rect(head,ink,8,20,3,1);
        if(current.tongue>=1)rect(head,PINK,9,20,3,round(current.tongue));
        rect(head,biscuit,15,18,3,1);detail(head,PINK,17,17,2.4,.8);
        detail(head,toasted,3,19,.8,.8);detail(head,toasted,11,18.4,.8,.8);
        stroke(head,SCARF,3,10,24,17,24,22,21);
        rect(head,SCARF,13,25,5,3);rect(head,MINT,14,25,2,1);rect(head,SCARF,14,28,2,1);
        head.dispose();
        if(previous!=null && progress<1){
            g.setComposite(AlphaComposite.SrcOver.derive((float)(1-eased)));
            props(g,previous,current.beat,hx+8,hy+23);
        }
        g.setComposite(AlphaComposite.SrcOver.derive(from==null?1f:(float)eased));
        props(g,act,current.beat,hx+8,hy+23);
        g.dispose();
        Graphics2D out=(Graphics2D)base.create();
        out.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        out.drawImage(pixels,0,0,DISPLAY_WIDTH,DISPLAY_HEIGHT,null);out.dispose();
    }

    private static void scenery(Graphics2D g,String act,double opacity){
        if(act==null||opacity<=0)return;
        g.setComposite(AlphaComposite.SrcOver.derive((float)opacity));
        if(act.equals("游泳"))egg(g,WATER,4,40,56,12);
        if(act.equals("晒太阳"))egg(g,new Color(251,206,113),47,8,8,8);
        g.setComposite(AlphaComposite.SrcOver);
    }

    private void props(Graphics2D g,String a,double beat,int mouthX,int mouthY){
        int b=round(beat);
        switch(a){
            case "干饭","拉面","拌菜","讨饭" -> {
                rect(g,SCARF,4,47,14,3);rect(g,MINT,3,46,16,2);rect(g,SCARF,6,50,10,1);
                egg(g,a.equals("拌菜")?MINT:biscuit,6,44,10,3);
                if(a.equals("拉面"))stroke(g,biscuit,1,mouthX,mouthY,12+b,42,12,46);
            }
            case "卷饼" -> {egg(g,biscuit,mouthX-5,mouthY,8,4);rect(g,MINT,mouthX-5,mouthY+1,2,2);}
            case "啃串" -> {stroke(g,ink,1,mouthX-9,mouthY+5,mouthX+1,mouthY);for(int i=0;i<3;i++)rect(g,toasted,mouthX-8+i*3,mouthY+3-i,3,3);}
            case "舔点心" -> egg(g,PINK,mouthX-4,mouthY+1,6,4);
            case "游泳" -> {stroke(g,MINT,2,4,46,12,47,19,46);stroke(g,WATER,2,21,47,37,47+b,54,45);rect(g,Color.WHITE,7,46,4,1);}
            case "追球" -> {egg(g,PINK,0,42-2*b,7,7);rect(g,cream,1,44-2*b,5,1);}
            case "翻找" -> {rect(g,SCARF,3,41,9,10);rect(g,MINT,2,40,11,2);rect(g,biscuit,5,38+b,4,3);}
            case "调试" -> {rect(g,ink,2,34,12,10);rect(g,SCARF,3,35,10,7);rect(g,MINT,5,38,3,1);rect(g,ink,3,44,17,2);}
            case "健身" -> {rect(g,SCARF,10,50,34,2);rect(g,MINT,10,50,4,1);}
            case "出汗" -> {rect(g,WATER,32,17+b,2,3);rect(g,WATER,33,20+b,1,1);}
            case "打盹" -> {stroke(g,shade,1,8,20-b,11,20-b,8,23-b,11,23-b);}
            default -> {}
        }
    }
}
