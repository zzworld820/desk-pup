import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.Random;

/** Side-on landscape in logical pixels. Only the slow-changing relief is cached. */
final class AlpineTrail {
    static final int W = 420, H = 186;
    private final BufferedImage frame = new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);
    private final JourneyScenery journey=new JourneyScenery();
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
    BufferedImage render(double distance,double seconds,int hour,boolean overcast,LongActivities.HikeScene scene,int car,CarFinish finish,boolean facingRight,Vehicle kind){
        int light=hour>=19||hour<5?2:hour>=17||hour<8?1:0;
        Graphics2D g=frame.createGraphics();
        if(scene.number>0){
            journey.paint(g,scene.number,distance,seconds,overcast);
            if(scene.traffic()){
                g.translate(0,7);
                vehicle(g,car,finish,facingRight,kind,light);
            }
            g.dispose();
            return frame;
        }
        if(scene==LongActivities.HikeScene.VILLAGE){
            VillageTrail.paint(g,distance,seconds,light,overcast);
            vehicle(g,car,finish,facingRight,kind,light);
            g.dispose();
            return frame;
        }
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
        vehicle(g,car,finish,facingRight,kind,light);
        color(g,0x779956,light);g.fillRect(0,150,W,6);
        color(g,0xc9a576,light);g.fillRect(0,156,W,13);
        color(g,0x627f40,light);g.fillRect(0,169,W,H-169);
        for(int x=0;x<W;x++){
            int pebble=(int)(noise(x+(int)distance,19)*11);
            if(pebble<5){color(g,0x9f815f,light);g.fillRect(x,158+pebble,2,1);}
        }
        grass(g,distance,seconds,light,false);
        g.dispose();return frame;
    }
    private static void vehicle(Graphics2D g,int car,CarFinish finish,boolean facingRight,Vehicle kind,int light){
        if(car > -CAR_WIDTH && car < W){
            int[] paint = finish.pixels;
            Graphics2D vehicle=(Graphics2D)g.create();
            vehicle.translate(car,148-26*1.25);
            vehicle.scale(1.25,1.25);
            String[] pixels=switch(kind){
                case WAGON -> CAR;
                case CAMPERVAN -> CAMPER;
                case FARM_PICKUP -> PICKUP;
                case TOWN_CAR -> COMPACT;
            };
            stamp(vehicle,pixels,0,26-pixels.length,facingRight,paint,light);
            // A strapped canvas roll sits between the two roof bars.
            if(kind==Vehicle.WAGON)stamp(vehicle,ROOF_PACK,facingRight?14:34,-3,facingRight,paint,light);
            vehicle.dispose();
            if(light==2){
                int lamp=car+(facingRight?86:2), reach=lamp+(facingRight?16:-16);
                g.setColor(new Color(255,232,148,95));
                g.fillPolygon(new int[]{lamp,reach,reach},new int[]{133,132,145},3);
            }
        }
    }
    static void grass(Graphics2D g,double distance,double seconds,int light,boolean front){
        int scroll=(int)(distance*(front?1.15:1)), step=front?3:5;
        for(int k=scroll/step-3;k<(W+scroll)/step+2;k++){
            double seed=noise(k,front?72:18);
            int x=k*step-scroll, y=(front?171:151)+(int)(seed*(front?17:6));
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

    // Each digit is one painted pixel; dots leave scenery visible through the sprite.
    static final int CAR_WIDTH = 90;
    private static final String[] CAR = {
        "........................................................................",
        "........................................................................",
        "...............0000000000000000000000000................................",
        ".............001111111111111111111111111000.............................",
        "..........000111100000000000000000000000111000..........................",
        "........000100000000300333333333003333330011110.........................",
        ".......001100034444330033444433300334444330111100.......................",
        ".....001110003444433300344443333003444433330011110......................",
        "....00111000334444333003444433333004444333333001110.....................",
        "....0111000334444333300444433333304444333333330022200...................",
        "...001100033333333333003333333333003333333333330000010..................",
        "...01111000000000000000000000000000000000000000001111110000.............",
        "..011112222222222222222222222222222222222222222222111122222222220.......",
        "..77711111111111111118155511111111811155511111111811111111111111110.....",
        ".077711111110000011118111111111111811111111111111811110000011111166666..",
        ".077711111000000000181111111111118111111111111118111000000000111166666..",
        ".0111111100005550000811111111111181111111111111181100005550000111111180.",
        "00811111100559995500811111111111181111111111111181100559995500888888880.",
        "000888880055944995500888888888888888888888888888880055944995500555555510",
        ".00555580055944995500888888888888888888888888888880055944995500888888810",
        "..018000005594499550000000000000000000000000000000005594499550000000000.",
        "...00000005599999550000000000000000000000000000000005599999550000000000.",
        ".........00559995500...............................00559995500..........",
        ".........00005550000...............................00005550000..........",
        "..........000000000.................................000000000...........",
        "............00000.....................................00000............."
    };
    private static final String[] CAMPER = {
        "...............bbbbbbbbbbbbbbbbbbbbbbbb.................................",
        "............666bbbbbbbbbbbbbbbbbbbbbbbb66...............................",
        "............66666666666666666666666666666...............................",
        "............66666666666666666666666666666...............................",
        ".....0000000000000000000000000000000000000000000........................",
        "....0111111111111111111111111111111111111111111100......................",
        "...0bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb1111100....................",
        "..01bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb111111100..................",
        "..01bbb0000000000bbbb0000000000bbbb000000000011000111100................",
        "..01bbb0333333330bbbb0333333330b88b0333333330110440001110...............",
        "..01bbb0333333330bbbb0333333330b88b03333333301104444401110..............",
        "..01bbb0333333330bbbb0333333330b88b033333333011044444401110.............",
        "..01bbb0333333330bbbb0333333330b88b033333333011044444440110.............",
        "..01bbb0333333330bbbb0333333330b88b0333333330110444444440110............",
        "..01bbb0000000000bbbb0000000000b88b00000000001104444444440110...........",
        "..01bbbbbbbbbbbbbbbbbbbbbbbbbbbb88bbbbbbbbbbb110000000000001100.........",
        "..01bbbbbbbbbbbbbbbbbbbbbbbbbbbb88bbbbbbbbbbb1111111111111111110000.....",
        "..0111111111111111111111111111118811111111111111111111111111111111100...",
        "..0111111111111111111111111111118811111111111111111111111111111111666...",
        "..011bbbbbbbbbbbbbbbbbbbbbbbbbbb88bbbbbbbbbbbbbbbbbbbbbbbbbbb11111666...",
        "..011bbbbbbbb0000bbbbbbbbbbbbbbb88bbbbbbbbbbbbbbbbbbb0000bbbb11111110...",
        "..01111111100000000111111111111188111111111111111110000000011111111110..",
        "..01111111000000000011111111111188111111111111111100000000001111111110..",
        "..01111111000055000011111111111188111111111111111100005500001111111110..",
        "..01111110000544500001111111111188111111111111111000054450000111111110..",
        "...0111110005544550001111111111188111111111111111000554455000111111110..",
        "...011111000554455000111111111118811111111111111100055445500011111100...",
        "....000000000555500000000000000000000000000000000000055550000000000.....",
        "..........0000550000..............................0000550000............",
        "..........0000000000..............................0000000000............",
        "...........00000000................................00000000.............",
        ".............0000....................................0000..............."
    };
    private static final String[] PICKUP = {
        "........................................................................",
        "........................................................................",
        "........................................................................",
        "........................................................................",
        "........................................0000000.........................",
        "..................................00000011111110........................",
        ".................aaaa66aaaa.......011111000001110.......................",
        ".................aaaa66aaaa......01000003003301110......................",
        ".......aaaaaaaaaaaaaa66aaaa......010333330033301110.....................",
        ".......aaaaaaaaaaaaaa66aaaa.....010333333003333011100...................",
        ".......aaaaaaaaaaaaaa66aaaa.....0103333330033333011110..................",
        ".......aaaaaaaaaaaaaa66aaaa....011033333300333333011110.................",
        ".......aaaaaaaaaaaaaa66aaaa....0103333333003333333011110................",
        "...55555555555555555555555555.01100000000000000000001111000.............",
        "..05555555555555555555555555500111111111111111111111111111100000........",
        "..05555555555555555555555555518111111111111111111111111111111111000.....",
        "..011111111111111111111111111181115551111111111111111111111111111110....",
        "..02222222222222222222222222228111111111111111111111111111111111116666..",
        "..02222222222222222222222222228111111111111111111111111111111111116666..",
        "..011111111111111111111111111181111111111111111111111111111111111166660.",
        "..011111111110000111111111111181111111111111111111111000011111111111110.",
        "..011111111000000001111111111181111111111111111111100000000111111111110.",
        "..011111110000000000111111111181111111111111111111000000000011111111110.",
        "..01111111000055000011111111118111111111111111111100005500001111111110..",
        "..01111110000544500001111111111111111111111111111000054450000111111110..",
        "..01111110005544550001111111111111111111111111111000554455000111111110..",
        "..00000000005544550000000000000000000000000000000000554455000000000000..",
        ".........000055550000............................000055550000...........",
        "..........0000550000..............................0000550000............",
        "..........0000000000..............................0000000000............",
        "...........00000000................................00000000.............",
        ".............0000....................................0000..............."
    };
    private static final String[] COMPACT = {
        "........................................................................",
        "........................................................................",
        "........................................................................",
        "........................................................................",
        "........................................................................",
        ".......................0000000000000000.................................",
        ".....................00111111111111111100...............................",
        "...................001110000011000111111100.............................",
        ".................0011100333301104400001111100...........................",
        "................0111003333330110444444001111100.........................",
        "...............011103333333301104444444401111110........................",
        "..............01110333333333011044444444401111110.......................",
        "..............011033333333330110444444444400111110......................",
        ".............011033333333333011044444444444401111100....................",
        "............01103333333333330110444444444444400111110...................",
        "..........00110000000000000001100000000000000000111110..................",
        "........0011111111111111111111111111111111111111111111000...............",
        "......0011111bbbbbbbbbbbbbbbb88bbbbbbbbbbbbbbbbbbbbbb11110000...........",
        ".....01111111bbbbbbbbbbbbbbbb88bbbbbbbbbbbbbbbbbbbbbb11111111000........",
        ".....011111111111111111111111881155551111111111111111111111166666.......",
        "....01111111100001111111111118811111111111111111111110000111666660......",
        "....011111100000000111111111188111111111111111111110000000016666610.....",
        "...01111110000000000111111111881111111111111111111000000000011111110....",
        "...0111111000055000011111111188111111111111111111100005500001111110.....",
        "....00111000054450000111111118811111111111111111100005445000011110......",
        "......011000554455000111111111111111111111111111100055445500011110......",
        ".......0000055445500000000000000000000000000000000005544550000000.......",
        ".........000055550000............................000055550000...........",
        "..........0000550000..............................0000550000............",
        "..........0000000000..............................0000000000............",
        "...........00000000................................00000000.............",
        ".............0000....................................0000..............."
    };
    private static final String[] WALKER = {
        ".......00000.......",
        "......7777770......",
        ".....07777770......",
        "....6666666666.....",
        ".007777777777770...",
        ".00003333366600....",
        "....303333666......",
        "....333333666......",
        "...333333333.......",
        ".....3444333.......",
        "......333333.0000..",
        "......34440..07770.",
        ".......11271007778.",
        "......2222171088880",
        "......2222171088880",
        ".....02221117088880",
        ".....02221117088880",
        ".....22221110066660",
        ".....22221110088880",
        ".....21111110088880",
        ".....01999990000000",
        ".....011111110000..",
        ".....00000001000...",
        "...........0......."
    };
    private static final String[] RANGER = {
        ".......00..........",
        "......088000.......",
        ".....08888880......",
        "...00666666660.....",
        ".00888888888880....",
        "00000000000000000..",
        "....303333666......",
        "....333333666......",
        "...333333333.......",
        ".....3444333.......",
        "......333333.0000..",
        "......34440..07770.",
        ".......71271007778.",
        "......7772171088880",
        "......2777171088880",
        ".....02277717088880",
        ".....02227717088880",
        ".....22227770066660",
        ".....22221777088880",
        ".....21111177788880",
        ".....01999997000000",
        ".....011111110000..",
        ".....00000001000...",
        "...........0......."
    };
    private static final String[] BIRDER = {
        ".......111.........",
        ".....1111111.......",
        "....111111111......",
        "....111111111......",
        "....222222222......",
        ".00022222222200....",
        "....311111666......",
        "....333111666......",
        "...3333333666......",
        ".....34443666......",
        "......333333.0000..",
        "......04440..07770.",
        ".......01271007778.",
        "......2022171088880",
        "......2202171088880",
        ".....02201117088880",
        ".....00000007088880",
        ".....20500500066660",
        ".....20000000088880",
        ".....21111110088880",
        ".....01999990000000",
        ".....011111110000..",
        ".....00000001000...",
        "...........0......."
    };
    private static final String[] RAINCOAT = {
        ".......000.........",
        ".....00111000......",
        "....011111110......",
        "....0111111110.....",
        "....0111111110.....",
        ".00011110000110....",
        "...000003360110....",
        "....33333301110....",
        "...33333330110.....",
        ".....344401110.....",
        "......33301110000..",
        "......344400007770.",
        "......000271007778.",
        "......0120000088880",
        ".....01121110088880",
        ".....01211111088880",
        ".....01211111088880",
        "....011211111106660",
        "....011211111108880",
        "...0112111111108880",
        "...0112111111110000",
        "...07777777777700..",
        "..011111111111110..",
        "..000000000000000.."
    };
    private static final String[][] BOOTS = {
        {
        ".....55555aaa......",
        ".....5555aaaa......",
        "....55555aaaaa.....",
        "....5555..aaaa.....",
        "....5555..aaaa.....",
        "...5555....aaaa....",
        "...5555....aaaa....",
        "..5555.....aaaa....",
        "..5555.....aaaa....",
        ".5555.......aaaa...",
        "66005......66600...",
        "0000.......00000...",
        "0000.......00000..."
        },
        {
        ".....55555aaa......",
        ".....55555aaa......",
        ".....55555aaa......",
        ".....5555aaaa......",
        ".....5555aaaa......",
        ".....5555aaaa......",
        ".....5555aaaa......",
        ".....5555aaaa......",
        ".....5555aaaa......",
        "....5555.aaaa......",
        "...6660066600......",
        "...0000000000......",
        "...0000000000......"
        },
        {
        ".....55555aaa......",
        "......5555aa.......",
        "......55555a.......",
        ".......5555........",
        ".......5555........",
        "......aa5555.......",
        "......aa5555.......",
        ".....aaa5555.......",
        ".....aaaa5555......",
        "....aaaa.5555......",
        "..66600a.66600.....",
        "..00000..00000.....",
        "..00000..00000....."
        },
        {
        ".....55555aaa......",
        ".....55555aaa......",
        ".....55555aa.......",
        "......5555aa.......",
        "......5555aa.......",
        "......5555a........",
        "......5555a........",
        "......5555.........",
        "......5555.........",
        ".....a5555.........",
        "...6666600.........",
        "...0000000.........",
        "...0000000........."
        }
    };
    private static void stamp(Graphics2D g,String[] rows,int x,int y,boolean forward,int[] palette,int light){
        for(int row=0;row<rows.length;row++){
            String pixels=rows[row];
            for(int col=0;col<pixels.length();col++){
                char ink=pixels.charAt(col);
                if(ink=='.')continue;
                color(g,palette[Character.digit(ink,16)],light);
                g.fillRect(x+(forward?col:pixels.length()-1-col),y+row,1,1);
            }
        }
    }
    private static final String[] ROOF_PACK={
        "..0000000000000000..",".055055555555055550.","0555a5555555a5555550","00000000000000000000","..00.............00."
    };
    enum CarFinish {
        BRICK(0xb55345,0xd9bd93), LAKE(0x487b99,0xd4dfdf),
        HONEY(0xe1ac50,0x765c49), SPRUCE(0x436e59,0xe4cf9e),
        CREAM(0xe5d6ae,0x72887a), PLUM(0x856480,0xe5cbb4),
        MINT(0x86b9a6,0xf5e4bb), MIDNIGHT(0x394e6e,0xb5c5c9);

        private final int[] pixels;
        CarFinish(int body,int trim){
            pixels=new int[]{0x30353b,body,blend(body,0xffffff,.30),0x83a9b3,
                    0xcde0dc,0x5b6265,0xeed692,0xae5243,blend(body,0x242831,.4),
                    0x414954,trim,trim};
        }
    }
    enum Outfit {
        MAPLE(0xba5948,0xe2bd88,0x526d58), DENIM(0x507e9b,0xceac77,0x886041),
        OCHRE(0xd8a248,0x5f6453,0x55677e), HEATHER(0x906e9c,0xd1b8a4,0x635871),
        MOSS(0x65805a,0xd9bb86,0x8b553f), GLACIER(0x87b7bd,0x526780,0xaf764a),
        BERRY(0xa3506b,0xe1c5b2,0x495876), LINEN(0xe3d3ad,0x8a604c,0x537965);

        private final int[] pixels;
        Outfit(int coat,int hat,int pack){
            pixels=new int[]{0x353438,coat,blend(coat,0xffffff,.38),0xebba91,0xba856a,
                    0x475367,blend(hat,0x342c28,.30),hat,pack,0x786948,0x374354};
        }
    }
    enum Vehicle { WAGON, CAMPERVAN, FARM_PICKUP, TOWN_CAR }
    enum Traveler { HIKER, FORESTER, BIRDWATCHER, RAIN_WALKER }
    enum Pose { WALK, PHOTO, FLOWERS, WAVE, PAT }
    static void hiker(Graphics2D canvas,int x,int y,double phase,int light,Outfit outfit,Pose pose,boolean shutter,Traveler style){
        Graphics2D g=(Graphics2D)canvas.create();
        g.translate(x,y);
        g.scale(1.25,1.25);
        int[] paint = outfit.pixels;
        int stride=(int)(phase*6)%4;
        boolean kneeling=pose==Pose.FLOWERS || pose==Pose.PAT;
        int left=-9, top=kneeling?-29:-36;
        if(pose==Pose.FLOWERS){
            color(g,0x55824c,light);g.fillRect(-12,-7,1,7);
            color(g,0xffcc69,light);g.fillRect(-14,-8,5,2);g.fillRect(-13,-9,3,4);
        }
        String[] jacket=switch(style){
            case HIKER -> WALKER;
            case FORESTER -> RANGER;
            case BIRDWATCHER -> BIRDER;
            case RAIN_WALKER -> RAINCOAT;
        };
        stamp(g,jacket,left,top,true,paint,light);
        if(kneeling)stamp(g,KNEES,left-3,top+23,true,paint,light);
        else stamp(g,BOOTS[pose==Pose.WALK?stride:0],left,top+24,true,paint,light);
        switch(pose){
            case WALK -> stamp(g,ARM,left+3+stride%3,top+14,true,paint,light);
            case WAVE -> stamp(g,WAVE,left-2,top+9+stride%2,true,paint,light);
            case FLOWERS -> stamp(g,REACH,left-2,top+16,true,paint,light);
            case PAT -> stamp(g,PAT_HAND,left-6,top+14+(stride%2),true,paint,light);
            case PHOTO -> {
                stamp(g,CAMERA,left-2,top+7,true,paint,light);
                stamp(g,REACH,left,top+10,true,paint,light);
                if(shutter){
                    g.setColor(new Color(255,242,189));
                    g.fillRect(left-6,top+8,5,1);g.fillRect(left-4,top+6,1,5);
                }
            }
        }
        g.dispose();
    }
    private static final String[] KNEES={"..55555555555","055555aaaa555","0555....aa555","0555.....aaaa","..55555555aaa","..06666600000","..0000000...."};
    private static final String[] PAT_HAND={".......2221","......22211","..33333211.","33443311...","33........."};
    private static final String[] CAMERA={"..0000..",".0a55500","055500a0","0a5a55a0",".0000000"};
    private static final String[] REACH={"33.....","433...2",".433122","..11121","...111."};
    private static final String[] ARM={"122","112",".12",".11",".34",".33"};
    private static final String[] WAVE={"33....","43....",".21...","..211.","...112","....11"};
}
