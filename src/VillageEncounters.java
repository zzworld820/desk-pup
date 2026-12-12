import java.awt.*;
import java.io.*;
import java.util.Properties;
import java.util.Random;

/** A single village encounter followed by a quiet stretch of path. */
final class VillageEncounters {
    enum Kind { COMPANION, WALKERS, BIRDS }
    private final Random random;
    private Kind kind;
    private double age, progress, wait;
    private int count;
    private final int[] spacing = new int[5];
    private final AlpineTrail.Outfit[] outfits = new AlpineTrail.Outfit[5];
    private final AlpineTrail.Traveler[] styles = new AlpineTrail.Traveler[5];
    private Dog companion;
    private String homeArt;
    private double gait;
    private int greeted = -1;
    private double waveUntil,cheerUntil;

    VillageEncounters(Random random){ this.random=random; }
    void reset(String art){
        homeArt=art;
        kind=null;
        wait=12+random.nextInt(15);
    }
    boolean due(){return wait<=0;}
    boolean active(){return kind!=null;}

    void advance(double dt,double pace,boolean clear){
        if(kind==null){
            wait-=dt;
            if(wait>0 || !clear)return;
            begin(Kind.values()[random.nextInt(Kind.values().length)]);
        }
        age+=dt;
        gait+=dt*pace;
        progress+=dt*(22+pace*19);
        boolean finished=switch(kind){
            case COMPANION -> age>=17;
            case WALKERS -> groupX(count-1)<-18;
            case BIRDS -> age>10;
        };
        if(finished){kind=null;wait=19+random.nextInt(17);}
    }
    private void begin(Kind next){
        kind=next;
        age=progress=gait=0;
        greeted=-1;
        cheerUntil=0;
        count=3+random.nextInt(3);
        for(int i=0;i<count;i++){
            spacing[i]=i==0?0:spacing[i-1]+20+random.nextInt(8);
            outfits[i]=AlpineTrail.Outfit.values()[random.nextInt(AlpineTrail.Outfit.values().length)];
            styles[i]=AlpineTrail.Traveler.values()[random.nextInt(AlpineTrail.Traveler.values().length)];
        }
        if(kind==Kind.COMPANION){
            boolean cat="sesame".equals(homeArt)||(!"chestnut".equals(homeArt)&&random.nextBoolean());
            Properties pack=new Properties();
            String file=cat?"/dog-chestnut.properties":"/dog-sesame.properties";
            try(var stream=VillageEncounters.class.getResourceAsStream(file)){
                pack.load(stream);
            }catch(IOException e){throw new UncheckedIOException(e);}
            companion=new Dog(pack);
        }
    }
    private int groupX(int i){return (int)(AlpineTrail.W+16+spacing[i]-progress);}
    private int feet(int i){return 154+(i%3)*2;}
    int walkerAt(double x,double y){
        if(kind!=Kind.WALKERS)return -1;
        for(int i=count-1;i>=0;i--)
            if(Math.abs(x-groupX(i))<13 && y>=feet(i)-46 && y<=feet(i)+1)return i;
        return -1;
    }
    void greet(int i){if(kind==Kind.WALKERS && i>=0){greeted=i;waveUntil=age+2;}}
    private double companionX(){return age<3?-20+age*41:103+Math.sin(gait*2)*2+Math.max(0,age-13)*85;}
    private int hop(){return (int)(12*Math.sin(Math.PI*Math.max(0,cheerUntil-age)));}
    private int birdX(int i){return (int)(age*58-18-i*15);}
    private int birdY(int i){return 24+(i%3)*5+(int)(3*Math.sin(age*2+i))-hop();}
    boolean companionAt(double x,double y){
        return kind==Kind.COMPANION && Math.abs(x-companionX())<20 && y>=125-hop() && y<=161-hop();
    }
    boolean birdsAt(double x,double y){
        if(kind==Kind.BIRDS)for(int i=0;i<count;i++)
            if(Math.abs(x-birdX(i))<8 && Math.abs(y-birdY(i))<8)return true;
        return false;
    }
    void cheer(){cheerUntil=age+1;}
    void paint(Graphics2D base,int width,int height,int hour){
        if(kind==null)return;
        Graphics2D g=(Graphics2D)base.create();
        g.scale(width/(double)AlpineTrail.W,height/(double)AlpineTrail.H);
        int light=hour>=19||hour<5?2:hour>=17||hour<8?1:0;
        switch(kind){
            case COMPANION -> {
                double x=companionX();
                double scale=.25;
                g.translate(x-Dog.DISPLAY_WIDTH*.5*scale,158-hop()-Dog.DISPLAY_HEIGHT*.84*scale);
                g.scale(scale,scale);
                companion.draw(g,age<3||age>13?Action.RUN:Action.WALK,gait+age*.22,1);
            }
            case WALKERS -> {
                int speaker=(int)(age/2)%count;
                for(int i=0;i<count;i++){
                    int x=groupX(i),y=feet(i);
                    boolean hello=i==greeted && age<waveUntil;
                    AlpineTrail.hiker(g,x,y,age+i*.41,light,outfits[i],
                            hello?AlpineTrail.Pose.WAVE:AlpineTrail.Pose.WALK,false,styles[i]);
                    if(i==speaker && age%2<1.25){
                        g.setColor(new Color(252,241,217));g.fillRoundRect(x-7,y-57,16,9,5,5);
                        g.fillRect(x-3,y-49,3,3);g.setColor(new Color(92,77,61));
                        for(int j=0;j<3;j++)g.fillRect(x-4+j*4,y-53,2,2);
                    }
                }
            }
            case BIRDS -> {
                g.setColor(light==2?new Color(149,151,165):new Color(68,62,79));
                for(int i=0;i<count;i++){
                    int x=birdX(i);
                    int y=birdY(i);
                    int wing=(int)Math.round(3*Math.sin(age*9+i));
                    g.fillRect(x,y,4,2);g.drawLine(x+1,y,x-3,y+wing);g.drawLine(x+2,y,x+5,y+wing-1);
                }
            }
        }
        g.dispose();
    }
}
