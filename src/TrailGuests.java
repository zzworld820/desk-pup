import java.awt.*;
import java.util.Random;

/** A trail visitor lives in world coordinates; drawing and pointing share the same pose. */
final class TrailGuests {
    enum Kind {
        DEER(26,48),
        RABBIT(16,25),
        SQUIRREL(20,27),
        CAT(22,26),
        FOX(23,30),
        BEAR(19,34),
        PANDA(19,34),
        DOG(23,30),
        BIRD(16,15),
        EGRET(24,20),
        HORNBILL(23,19),
        BIKE(29,48),
        RUNNER(19,49),
        PHOTO(17,48),
        RAFT(28,27),
        FERRY(31,20);
        final int half,height;
        Kind(int half,int height){
            this.half=half;this.height=height;
        }
        boolean flies(){return this==BIRD||this==EGRET||this==HORNBILL;}
        boolean floats(){return this==RAFT||this==FERRY;}
    }
    private final Random random;
    private Kind kind,last;
    private double x,age,wait,reaction,pace;
    private int coat;
    private AlpineTrail.Outfit outfit;
    private LongActivities.HikeScene scene;
    TrailGuests(Random random){this.random=random;}
    void reset(LongActivities.HikeScene route){
        scene=route;
        kind=last=null;
        wait=2+random.nextInt(5);
    }
    Kind active(){return kind;}
    private Kind pick(Kind... pool){return pool[random.nextInt(pool.length)];}
    private Kind next(){
        if(scene.city() && random.nextInt(10)<6)
            return pick(Kind.BIKE,Kind.RUNNER,Kind.PHOTO,Kind.DOG,Kind.CAT);
        return switch(scene){
            case GUILIN -> pick(Kind.RAFT,Kind.RAFT,Kind.EGRET,Kind.BIRD,Kind.PHOTO);
            case HUASHAN -> pick(Kind.SQUIRREL,Kind.BIRD,Kind.PHOTO,Kind.RABBIT);
            case GLACIER -> pick(Kind.BEAR,Kind.RABBIT,Kind.BEAR,Kind.DEER);
            case DUNHUANG -> pick(Kind.FOX,Kind.FOX,Kind.BIRD,Kind.PHOTO);
            case JUNGLE -> pick(Kind.HORNBILL,Kind.SQUIRREL,Kind.DEER,Kind.HORNBILL);
            case PRAIRIE,MEADOW -> pick(Kind.DEER,Kind.RABBIT,Kind.DEER,Kind.BIRD,Kind.DOG);
            case GUANGZHOU,SHANGHAI -> pick(Kind.FERRY,Kind.FERRY,Kind.BIRD);
            case SHENZHEN -> pick(Kind.EGRET,Kind.BIKE,Kind.EGRET);
            case XIAN -> pick(Kind.CAT,Kind.PHOTO,Kind.BIRD);
            case BEIJING -> pick(Kind.BIRD,Kind.SQUIRREL,Kind.CAT);
            case CHENGDU -> pick(Kind.PANDA,Kind.PANDA,Kind.BIRD);
            case VILLAGE -> pick(Kind.CAT,Kind.RABBIT,Kind.DOG,Kind.BIKE,Kind.RUNNER);
            default -> pick(Kind.SQUIRREL,Kind.CAT,Kind.RABBIT,Kind.DEER,Kind.BIRD,Kind.RABBIT,Kind.DEER);
        };
    }
    void begin(Kind visit){
        last=kind=visit;
        age=reaction=0;
        x=422+kind.half*scale();
        pace=switch(kind){
            case BIKE -> 45;
            case DOG,RUNNER -> 33;
            case BIRD,EGRET,HORNBILL -> 34;
            case FERRY,RAFT -> 16;
            case PHOTO,PANDA,BEAR -> 0;
            default -> 11;
        };
        coat=new int[]{0xd45346,0x368390,0xf6ad42,0x805cac,0x4772b5}[random.nextInt(5)];
        outfit=AlpineTrail.Outfit.values()[random.nextInt(AlpineTrail.Outfit.values().length)];
    }
    void advance(double dt,double speed,boolean free){
        if(scene==null)return;
        if(kind==null){
            wait-=dt;
            if(!free || wait>0)return;
            Kind k=next();
            for(int i=0;k==last && i<5;i++)k=next();
            begin(k);
        }
        age+=dt;
        reaction=Math.max(0,reaction-dt);
        double scroll=kind.floats()?6:kind.flies()?12:34;
        double v=pace+scroll*speed;
        if(reaction>0 && !kind.flies() && !kind.floats())v*=.32;
        x-=dt*v;
        if(x < -kind.half*scale()-4){kind=null;wait=3+random.nextInt(6);}
    }
    private int y(){
        if(kind.flies())return (int)(69+9*Math.sin(age*2)-18*Math.sin(Math.PI*reaction/1.6));
        if(kind.floats())return (kind==Kind.RAFT?121:119)+(int)Math.round(Math.sin(age*3));
        double hop=switch(kind){
            case RABBIT -> 5*Math.max(0,Math.sin(age*9));
            case RUNNER,DOG -> 2*Math.abs(Math.sin(age*9));
            default -> 0;
        };
        if(reaction>0.8 && switch(kind){
            case RABBIT,DEER,SQUIRREL,FOX,CAT,DOG -> true;
            default -> false;
        })hop+=15*Math.sin((1.6-reaction)*Math.PI/.8);
        return 162-(int)hop;
    }
    private double scale(){
        return switch(kind){
            case RABBIT,DEER,SQUIRREL,CAT,FOX,DOG,BEAR,PANDA -> 1.19;
            default -> 1;
        };
    }
    boolean contains(double px,double py){
        return kind!=null && Math.abs(px-x)<=kind.half*scale() && py>=y()-kind.height*scale()-3 && py<=y()+(kind.flies()?14:3);
    }
    boolean reacting(){return kind!=null && reaction>0;}
    void react(){
        if(kind==null)return;
        reaction=1.6;
        if(kind==Kind.BIKE)SoundEffects.play(SoundEffects.Clip.CHIME);
        if(kind==Kind.PHOTO)SoundEffects.play(SoundEffects.Clip.KNOCK);
        if(kind==Kind.FERRY)SoundEffects.play(SoundEffects.Clip.HORN);
    }
    void paint(Graphics2D base,int w,int h){
        if(kind==null)return;
        Graphics2D g=(Graphics2D)base.create();
        g.scale(w/(double)AlpineTrail.W,h/(double)AlpineTrail.H);
        g.translate(Math.round(x),0);
        if(!kind.flies()&&!kind.floats()){
            g.setColor(new Color(43,26,40,72));g.fillOval(-kind.half+4,160,2*kind.half-8,4);
        }
        g.translate(0,y());
        g.scale(scale(),scale());
        boolean hello=reacting();
        switch(kind){
            case PHOTO -> AlpineTrail.hiker(g,0,0,age,0,outfit,AlpineTrail.Pose.PHOTO,
                    reaction>1.28 || (!hello && age%4<.15),AlpineTrail.Traveler.BIRDWATCHER);
            case RUNNER,BIKE -> GuestArt.sport(g,kind==Kind.BIKE,age,coat,hello);
            case RAFT,FERRY -> GuestArt.boat(g,kind==Kind.RAFT,age,hello);
            case BIRD,EGRET,HORNBILL -> GuestArt.bird(g,kind,age,hello);
            default -> GuestArt.animal(g,kind,age,hello);
        }
        if(hello){
            g.translate(0,-kind.height-5-(int)((1.6-reaction)*6));
            GuestArt.heart(g);
        }
        g.dispose();
    }
}
