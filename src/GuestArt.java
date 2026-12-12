import java.awt.*;
import static java.lang.Math.*;

/** Small pixel sprites. The feet, wings, pedals and paws move independently. */
final class GuestArt {
    private static final int INK=0x302736, CREAM=0xffefd1, GOLD=0xf2af51, SKIN=0xf6bc89;
    private static void rect(Graphics2D g,int c,int x,int y,int w,int h){
        g.setColor(new Color(c));g.fillRect(x,y,w,h);
    }
    private static void blob(Graphics2D g,int c,int x,int y,int w,int h){
        g.setColor(new Color(INK));g.fillOval(x-1,y-1,w+2,h+2);
        Color color=new Color(c);
        g.setColor(color.darker());g.fillOval(x,y,w,h);
        g.setColor(color);g.fillOval(x,y,Math.max(1,w-1),Math.max(1,h-h/4));
        if(w>=6 && h>=5){
            g.setColor(new Color(255,237,182,95));
            g.fillRect(x+w/4,y+1,w/3,1);
            g.fillRect(x+1,y+h/3,1,2);
        }
    }
    private static void limb(Graphics2D g,int c,int x,int y,int u,int v,int width){
        g.setColor(new Color(c));g.setStroke(new BasicStroke(width,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.drawLine(x,y,u,v);
    }
    private static int wave(double angle,int range){return (int)round(sin(angle)*range);}
    static void heart(Graphics2D g){
        rect(g,0xe24460,-4,-5,3,3);rect(g,0xe24460,1,-5,3,3);
        for(int i=0;i<4;i++)rect(g,0xe24460,i-4,i-3,8-2*i,1);
        rect(g,0xffc5ad,-3,-4,1,1);
    }
    static void sport(Graphics2D g,boolean bike,double t,int coat,boolean hello){
        double angle=t*(bike?8:10);
        int hip=bike?4:0, y=bike?-24:-20;
        if(bike){
            for(int a:new int[]{-16,16}){
                g.setStroke(new BasicStroke(2));
                g.setColor(new Color(INK));g.drawOval(a-10,-21,20,20);
                g.setStroke(new BasicStroke(1));g.setColor(new Color(0xe5ded1));g.drawOval(a-9,-20,18,18);
                for(int k=0;k<4;k++){
                    int u=wave(t*5+k*PI/2,8),v=wave(t*5+k*PI/2+PI/2,8);
                    g.drawLine(a,-11,a+u,-11+v);
                }
            }
            limb(g,coat,-16,-11,-11,-24,2);limb(g,coat,-12,-21,5,-21,2);
            limb(g,coat,5,-21,16,-11,2);limb(g,coat,16,-11,0,-10,2);
            limb(g,coat,0,-10,-12,-21,2);limb(g,INK,0,-10,5,-24,2);
            rect(g,INK,-15,-26,7,2);rect(g,INK,2,-24,8,2);
            blob(g,0x83979e,-2,-12,4,4);
        }
        if(!bike){
            int elbow=-wave(angle,7);
            limb(g,INK,-3,-34,elbow,-27,4);
            limb(g,SKIN,elbow,-27,elbow-6,-32,3);
        }
        for(int side:new int[]{-1,1}){
            int u=side*wave(angle,1+ (bike?4:10)),v=side*wave(angle+PI/2,5);
            int footY=bike?-10+v:-3-min(7,max(0,3-v));
            int kneeX=bike?-4+u/2:u/2-4,kneeY=y+8+v/2;
            int color=side<0?0x2f324b:0x485476;
            limb(g,color,hip,y,kneeX,kneeY,5);
            limb(g,bike?color:SKIN,kneeX,kneeY,u,footY,3);
            rect(g,INK,u-4,footY,6,2);rect(g,CREAM,u-4,footY+1,6,1);
        }
        int head=bike?-6:-3,top=y-(bike?11:15);
        limb(g,INK,hip,y-2,head,top,11);
        limb(g,coat,hip,y-2,head,top,9);
        limb(g,CREAM,hip-3,y-3,head-3,top,1);
        blob(g,SKIN,head-5,top-10,10,10);
        rect(g,INK,head-4,top-5,2,2);rect(g,INK,head+2,top-8,4,7);
        blob(g,bike?GOLD:coat,head-6,top-12,12,6);
        rect(g,CREAM,head-9,top-7,13,1);
        rect(g,INK,head+3,top-4,4,3);
        rect(g,0x984b37,head+2,top-4,2,2);
        rect(g,CREAM,head-4,top-10,5,1);
        rect(g,0x673e33,head-6,top-2,2,1);
        rect(g,CREAM,head-4,top+3,5,4);
        rect(g,coat,head-2,top+4,1,2);
        int ex=bike?-10:wave(angle,7),ey=top+7;
        int handX=bike?-13:ex-6,handY=bike?-25:ey-4;
        if(hello){ex=head-8;ey=top+2;handX=ex+wave(16*t,3);handY=ey-8;}
        limb(g,coat,head,top,ex,ey,5);limb(g,SKIN,ex,ey,handX,handY,3);
        blob(g,SKIN,handX-1,handY-1,3,3);
    }

    static void animal(Graphics2D g,TrailGuests.Kind k,double t,boolean hello){
        if(k==TrailGuests.Kind.PANDA || k==TrailGuests.Kind.BEAR){
            boolean panda=k==TrailGuests.Kind.PANDA;
            int coat=panda?0xfff8e6:0xb2794c,legs=panda?0x292433:0x77432e;
            blob(g,legs,-11,-21,22,20);blob(g,coat,-8,-18,16,16);
            for(int s:new int[]{-1,1}){
                blob(g,legs,s*8-4,-7,8,7);blob(g,legs,s*8-4,-32,8,8);
            }
            blob(g,coat,-12,-29,24,17);
            for(int s:new int[]{-1,1}){
                if(panda)blob(g,legs,s*5-3,-24,6,6);
                rect(g,INK,s*5-1,-23,3,3);rect(g,CREAM,s*5,-23,1,1);
            }
            blob(g,CREAM,-5,-20,10,6);rect(g,INK,-2,-19,4,2);
            if(panda){
                limb(g,0x82a52d,-12,-4,-5,-16+wave(t*6,1),2);
                limb(g,0x458439,-6,-15,-14,-20,3);
            }
            blob(g,legs,-12,-14,7,8);
            if(hello)limb(g,legs,8,-13,14+wave(t*14,2),-22,7);
            else blob(g,legs,5,-14,7,8);
            return;
        }
        boolean deer=k==TrailGuests.Kind.DEER,rabbit=k==TrailGuests.Kind.RABBIT;
        boolean squirrel=k==TrailGuests.Kind.SQUIRREL,cat=k==TrailGuests.Kind.CAT;
        boolean dog=k==TrailGuests.Kind.DOG,fox=k==TrailGuests.Kind.FOX;
        int coat=deer?0xc18a54:rabbit?0xffefd9:squirrel?0xc36a33:fox?0xe89a41:cat?0xf4ac54:0xaa7145;
        int dark=rabbit?0xb9918a:0x774332;
        int y=deer?-21:rabbit?-9:-12;
        int length=deer?26:rabbit?15:20;
        double phase=t*(dog?13:8);
        for(int i=0;i<4;i++){
            int x=(i<2?-1:1)*(length/2-4);
            int u=x+wave(phase+(i==0||i==3?PI:0),deer?5:3);
            int v=-2-(int)max(0,3*cos(phase+(i==0||i==3?PI:0)));
            limb(g,i%2==0?dark:coat,x,y+2,u,v,deer?3:4);
            rect(g,INK,u-2,v,4,2);
        }
        int tailY=y-6+wave(t*(hello?20:9),hello?4:2);
        if(squirrel){
            blob(g,coat,4,tailY-6,14,17);blob(g,GOLD,7,tailY-4,9,9);
            rect(g,dark,11,tailY,5,3);
        }else if(deer || rabbit)blob(g,CREAM,length/2-3,y-5,6,6);
        else{
            limb(g,coat,7,y,16,tailY,fox?8:4);
            limb(g,cat?dark:CREAM,16,tailY,18,tailY-4,fox?6:4);
        }
        blob(g,coat,-length/2,y-6,length,13);
        rect(g,CREAM,-length/2+3,y+3,length-7,3);
        if(cat || squirrel)for(int i=0;i<3;i++)rect(g,dark,i*4-3,y-5,2,3-i%2);
        if(dog){blob(g,CREAM,2,y-5,6,7);rect(g,CREAM,-7,y-4,4,7);}
        if(deer)for(int i=0;i<5;i++)rect(g,CREAM,i*4-7,y-4+i%2*3,2,2);
        int x=-length/2-1,head=y-(deer?11:4)+wave(phase,1);
        if(deer){
            limb(g,coat,x+4,y,x,head,7);
            for(int side:new int[]{-1,1}){
                limb(g,dark,x,head-4,x+side*6,head-13,2);
                limb(g,dark,x+side*4,head-10,x+side*3,head-15,2);
            }
        }
        for(int i=0;i<2;i++){
            int ear=x-4+i*7;
            if(dog)blob(g,dark,ear,head-6,5,10);
            else if(rabbit)blob(g,0xf8bdaf,ear,head-13,4,11);
            else{
                g.setColor(new Color(dark));
                g.fillPolygon(new int[]{ear-2,ear+1,ear+5},new int[]{head-3,head-(fox?13:9),head-3},3);
            }
        }
        blob(g,coat,x-7,head-5,14,12);
        rect(g,CREAM,x-9,head+1,9,5);rect(g,INK,x-10,head+1,3,2);
        rect(g,INK,x-5,head-2,3,3);rect(g,CREAM,x-5,head-2,1,1);
        if(cat || fox){
            rect(g,CREAM,x-6,head+4,8,2);
            rect(g,0xe38466,x-2,head+1,2,1);
            rect(g,INK,x-9,head+4,4,1);
        }
        if(deer){
            limb(g,dark,x+2,head-4,x+8,head-8,3);
            limb(g,CREAM,x+3,head-4,x+7,head-7,1);
            rect(g,CREAM,x-2,head+4,2,6);
        }
        if(cat)for(int i=0;i<3;i++)rect(g,dark,x+i*3-1,head-5,1,3);
        if(dog){
            blob(g,dark,x+1,head-5,6,10);
            rect(g,0xbc4148,x-4,head+6,11,2);rect(g,GOLD,x-4,head+8,3,2);
        }
        if(squirrel)blob(g,0x774332,x-5,head+6,5,6);
    }

    static void bird(Graphics2D g,TrailGuests.Kind kind,double t,boolean hello){
        boolean white=kind==TrailGuests.Kind.EGRET,big=kind==TrailGuests.Kind.HORNBILL;
        int color=white?0xf7f5df:big?0x252034:0x226897;
        int flap=wave(t*(hello?18:10),white?14:10);
        limb(g,color,3,0,white?19:12,2,3);
        blob(g,color,-9,-4,19,9);
        if(white)limb(g,color,-6,-1,-13,-6,4);
        int head=white?-14:-9;
        blob(g,color,head-3,-8,8,8);rect(g,white?INK:CREAM,head,-6,2,2);
        rect(g,GOLD,head-(big?12:8),-5,big?10:6,big?5:2);
        if(big)rect(g,0xffda62,head-9,-8,7,3);
        g.setColor(new Color(white?0xc8d6ea:big?0x514262:0x224066));
        g.fillPolygon(new int[]{-5,3,14,7},new int[]{0,flap,flap+flap/3,2},4);
        rect(g,white?0xd3d4ed:GOLD,-6,2,9,2);
    }
    static void boat(Graphics2D g,boolean raft,double t,boolean hello){
        for(int i=0;i<4;i++)rect(g,0xffecaf,-18+i*13+wave(t*3+i,3),1+i%2,10,1);
        if(raft){
            rect(g,0x673f2b,-25,-4,50,4);rect(g,GOLD,-24,-4,48,2);
            rect(g,0x273547,2,-14,6,11);rect(g,SKIN,2,-20,6,6);
            rect(g,0x965328,-2,-21,14,2);rect(g,GOLD,1,-23,8,2);
            limb(g,0x67432f,1,-19,17+wave(t*3,5),1,1);
            limb(g,SKIN,3,-13,-4,hello?-17+wave(t*9,2):-9,2);
            blob(g,0x9e5935,-17,-11,10,7);
            rect(g,0xf9d886,-17,-9,9,1);
            rect(g,0x57352e,2,-19,2,3);
            rect(g,0x65412a,7,-19,2,5);
            rect(g,0x216769,3,-14,6,6);
            rect(g,0x2f292e,1,-17,2,1);
            for(int i=-20;i<=20;i+=7)rect(g,0x805632,i,-4,1,4);
        }else{
            rect(g,0x493248,-28,-6,56,6);
            rect(g,0x503557,-8,-22,3,5);rect(g,0xffcd54,-9,-23,5,2);
            rect(g,0xf6c17c,-26,-1,52,1);rect(g,0xeb8146,-28,-6,56,2);
            for(int i=0;i<2;i++){
                int w=23-i*7;
                rect(g,CREAM,-w,-12-6*i,w*2,6);
                for(int x=-w+1;x<w-2;x+=5)rect(g,hello?0xffb336:0x594475,x,-11-6*i,4,4);
            }
        }
    }
}
