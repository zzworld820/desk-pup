import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.Random;

/** Side-on landscape in logical pixels. Only the slow-changing relief is cached. */
final class AlpineTrail {
    static final int W = 420, H = 186;
    private final BufferedImage frame = new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);
    private BufferedImage relief;
    private int reliefStart, reliefLight = -1;

    private static double noise(int x,int y){
        int n=x*374761393+y*668265263;
        n=(n^(n>>>13))*1274126177;
        return ((n^(n>>>16)) & 65535)/65535.0;
    }
    private static double mix(double a,double b,double t){return a+(b-a)*t;}
    private static double field(double x,double y){
        int i=(int)Math.floor(x), j=(int)Math.floor(y);
        double u=x-i,v=y-j;
        return mix(mix(noise(i,j),noise(i+1,j),u),mix(noise(i,j+1),noise(i+1,j+1),u),v);
    }
    private static int blend(int a,int b,double t){
        int r=(int)mix(a>>16,b>>16,t),g=(int)mix(a>>8&255,b>>8&255,t);
        return r<<16|g<<8|(int)mix(a&255,b&255,t);
    }
    private static int lit(int rgb,int light){
        return light==2?blend(rgb,0x182647,.70):light==1?blend(rgb,0xea987f,.17):rgb;
    }
    private static void color(Graphics2D g,int rgb,int light){g.setColor(new Color(lit(rgb,light)));}
    private static double height(double x,double z){
        double fold=x*.022+z*.032+field(x*.016,z*.017)*1.8;
        return 18+35*(1-Math.abs(Math.sin(fold)))+37*field(x*.011,z*.023)
                +12*field(x*.09,z*.075)+4*field(x*.27,z*.21);
    }
    private void mountain(int start,int light){
        reliefStart=start; reliefLight=light;
        relief=new BufferedImage(W+128,118,BufferedImage.TYPE_INT_ARGB);
        int snow=light==2?0x46598a:light==1?0xffafbb:0xfffcf0;
        int shade=light==2?0x283455:light==1?0xb17698:0xa6bad6;
        for(int i=0;i<relief.getWidth();i++){
            double x=i+start;
            for(int z=0;z<88;z++){
                double h=height(x,z);
                int top=(int)(109+z*.43-h);
                double slope=height(x+1,z)-h, depth=height(x,z+1)-h;
                double sun=Math.max(0,Math.min(1,.53+.29*slope-.17*depth));
                sun=Math.round(sun*6)/6.0;
                boolean snowy=h>59+z*.12+Math.max(0,-slope)*2+4*field(x*.16,z*.11);
                int rgb=snowy?blend(shade,snow,sun):lit(blend(0x485979,0xa3a2ae,sun),light);
                // Fill the vertical face between this sample and the next terrain slice.
                if(z==0) for(int y=Math.max(0,top);y<118;y++) relief.setRGB(i,y,0xff000000|lit(0x65768a,light));
                for(int y=Math.max(0,top);y<Math.min(118,top+6);y++)relief.setRGB(i,y,0xff000000|rgb);
            }
        }
    }
    BufferedImage render(double distance,double seconds,int hour,boolean overcast,LongActivities.HikeScene scene,int car,int carColor){
        int light=hour>=19||hour<5?2:hour>=17||hour<8?1:0;
        Graphics2D g=frame.createGraphics();
        int zenith=light==2?0x152544:light==1?0x9787b6:0x66aadc;
        int horizon=light==2?0x546184:light==1?0xffcfaa:0xdaf0e7;
        if(overcast){zenith=blend(zenith,0x687888,.45);horizon=blend(horizon,0x9aa8aa,.45);}
        for(int y=0;y<H;y++){
            g.setColor(new Color(blend(zenith,horizon,Math.min(1,y/100.))));g.drawLine(0,y,W,y);
        }
        Random sky=new Random(382);
        if(light==2){
            for(int i=0;i<55;i++){color(g,0xcad6ec,0);g.fillRect(sky.nextInt(W),sky.nextInt(62),1,1);}
            // Crisp pixel crescent moon in the upper right night sky
            g.setColor(new Color(0xf8ebc0));g.fillOval(W-56,12,13,13);
            g.setColor(new Color(blend(zenith,horizon,18/100.)));g.fillOval(W-52,10,12,12);
        }
        for(int i=0;i<(overcast?13:5);i++){
            int x=Math.floorMod(sky.nextInt(700)-(int)(seconds*1.2+distance*.025),560)-70,y=sky.nextInt(38);
            for(int j=0;j<6;j++){color(g,j<3?0xafbed0:0xf4ece1,light);g.fillOval(x+j*6,y-sky.nextInt(6),16+sky.nextInt(14),5+sky.nextInt(6));}
        }
        int far=(int)(distance*.065);
        if(relief==null||light!=reliefLight||far<reliefStart||far-reliefStart>128)mountain(far,light);
        g.drawImage(relief,reliefStart-far,0,null);
        for(int layer=0;layer<3;layer++){
            int scroll=(int)(distance*(.13+.11*layer));
            for(int x=0;x<W;x++){
                int wx=x+scroll;
                int y=(int)(99+layer*8+9*Math.sin(wx*.021+layer)+8*field(wx*.027,layer));
                color(g,new int[]{0x638998,0x497776,0x406c59}[layer],light);
                g.drawLine(x,y, x,143);
                int tip=(int)(noise(wx/2,layer)*5);
                g.drawLine(x,y-tip,x,y);
            }
        }
        for(int x=0;x<W;x++){
            double bank=(x+distance*.39)*.022;
            int y=130+(int)(4*Math.sin(bank)+2*Math.sin(bank*2.8));
            color(g,0x648954,light);g.drawLine(x,y-2,x,150);
            color(g,0x4f959d,light);g.drawLine(x,y,x,y+6);
            if(noise((int)((x+distance*.39+seconds*3)/4),3)>.71){
                color(g,0xb2d9c9,light);g.drawLine(x,y+2,x,y+2);
            }
        }
        int scroll=(int)(distance*.47);
        for(int k=scroll/22-1;k<(scroll+W)/22+2;k++){
            Random r=new Random(k*13007L+531);
            int x=k*22-scroll+r.nextInt(10),y=125+(int)(4*Math.sin(k*.63))+r.nextInt(4);
            if(Math.floorMod(k,13)==4){cabin(g,x,y,light,seconds);continue;}
            if(scene==LongActivities.HikeScene.MEADOW && k%2==0)continue;
            pine(g,x,y,15+r.nextInt(20),r,light);
        }
        color(g,0x86867a,light);g.fillRect(0,146,W,4);
        color(g,carColor,light);g.fillRect(car,142,14,4);g.fillRect(car+4,139,7,3);
        color(g,0xbedbdf,light);g.fillRect(car+7,140,3,2);
        color(g,0x313d43,light);g.fillRect(car+2,145,3,2);g.fillRect(car+10,145,3,2);
        color(g,0xe4cf95,light);g.fillRect(car+12,143,2,1);
        if(light==2 && car>-20 && car<W+10){
            g.setColor(new Color(255,232,148,95));
            g.fillPolygon(new int[]{car+14,car+30,car+30},new int[]{143,140,147},3);
        }
        color(g,0x87939a,light);g.fillRect(car+3,146,1,1);g.fillRect(car+11,146,1,1);
        for(int x=0;x<W;x++){
            int wx=x+(int)distance;
            int rise=grade(wx);
            int path=155+rise;
            color(g,0x779956,light);g.drawLine(x,150,x,path);
            color(g,0xc9a576,light);g.drawLine(x,path+1,x,168+rise);
            color(g,0x627f40,light);g.drawLine(x,169+rise,x,H);
            int pebble=(int)(noise(wx,19)*11);
            if(pebble<5){color(g,0x9f815f,light);g.drawLine(x,158+rise+pebble,x+1,158+rise+pebble);}
        }
        grass(g,distance,seconds,light,false);
        g.dispose();return frame;
    }
    static int grade(double x){return (int)Math.round(5*Math.sin(x*.019)+2*Math.sin(x*.041));}
    static void grass(Graphics2D g,double distance,double seconds,int light,boolean front){
        int scroll=(int)(distance*(front?1.15:1)), step=front?3:5;
        for(int k=scroll/step-3;k<(W+scroll)/step+2;k++){
            double seed=noise(k,front?72:18);
            int x=k*step-scroll, y=(front?171:151)+(int)(seed*(front?17:6));
            y+=grade(k*step);
            int length=2+(int)(noise(k,3)*6);
            int lean=(int)Math.round(2*Math.sin(seconds*2+k*.42));
            color(g,seed>.5?0x435f39:0x779246,light);g.drawLine(x,y,x+lean-2,y-length);
            color(g,seed>.6?0xb6bd62:0x91ab56,light);g.drawLine(x+1,y,x+lean+2,y-length+1);
            if(seed>.95){color(g,0xe5ba75,light);g.fillRect(x+lean-2,y-length,2,2);}
        }
    }
    private static void pine(Graphics2D g,int x,int y,int h,Random r,int light){
        color(g,0x62533e,light);g.fillRect(x-1,y-h,3,h);
        for(int j=1;j<h-2;j++){
            int span=1+(int)(j*.24*(.65+.35*((j%6)/5.)));
            color(g,0x284f48,light);g.drawLine(x-span,y-h+j,x+span+r.nextInt(3),y-h+j);
            color(g,j%5==0?0x809350:0x547b50,light);g.drawLine(x-span,y-h+j,x-span/3,y-h+j);
        }
    }
    private static void cabin(Graphics2D g,int x,int y,int light,double seconds){
        // Chimney + gentle drifting pixel smoke puffs
        color(g,0x7d6558,light);g.fillRect(x+5,y-22,4,8);
        for(int s=0;s<3;s++){
            double p=(seconds*.45+s*.33)%1.0;
            int sx=x+6+(int)Math.round(Math.sin(seconds*1.8+s*2)*2+p*4);
            int sy=y-24-(int)Math.round(p*11);
            g.setColor(new Color(236,240,244,(int)(145*(1-p))));
            g.fillRect(sx,sy,p>.5?3:2,2);
        }
        color(g,0xb19871,light);g.fillRect(x-10,y-13,21,14);
        color(g,0x7b5947,light);
        for(int j=0;j<5;j++)g.drawLine(x-10,y-j*3,x+10,y-j*3);
        for(int j=0;j<9;j++)g.drawLine(x-13+j,y-13-j,x+13-j,y-13-j);
        g.setColor(new Color(light==2?0xffcb69:0xbed9d7));g.fillRect(x-7,y-10,4,5);g.fillRect(x+4,y-10,4,5);
    }

    /** Renders a pixel-art passing backpacker walking along the trail (waves when greeting the pet). */
    static void hiker(Graphics2D g,int x,int y,double phase,int light,int coatColor,boolean waving){
        int step=(int)Math.round(Math.sin(phase*7.5)*2);
        // Ground shadow
        g.setColor(new Color(24,30,24,70));g.fillRect(x-4,y,9,2);
        // Legs walking
        color(g,0x3a4756,light);
        g.fillRect(x-2+step/2,y-6,2,6);
        g.fillRect(x+1-step/2,y-6,2,6);
        // Hiking backpack slung on the back (right side, walking left toward the pet)
        color(g,0x4c7c52,light);g.fillRect(x+3,y-14,4,7);
        color(g,0xd9a857,light);g.fillRect(x+4,y-15,3,2);
        // Torso jacket
        color(g,coatColor,light);g.fillRect(x-3,y-14,6,8);
        // Arm (waves up when near the pet)
        color(g,coatColor,light);
        if(waving){
            int wv=(int)Math.round(Math.sin(phase*14)*1.5);
            g.fillRect(x-5,y-17+wv,2,5);
            color(g,0xf2cfb0,light);g.fillRect(x-5,y-18+wv,2,2);
        }else{
            g.fillRect(x-4,y-12-step/2,2,5);
        }
        // Head + sun hat
        color(g,0xf2cfb0,light);g.fillRect(x-2,y-19,5,5);
        color(g,0x2a2d34,light);g.fillRect(x-2,y-17,1,1);
        color(g,0xc6965c,light);g.fillRect(x-4,y-20,9,2);g.fillRect(x-2,y-22,5,2);
    }
}
