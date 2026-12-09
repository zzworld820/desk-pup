import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;

public class RescueDogArtTest {
    public static void main(String[] args)throws Exception{
        List<Properties> packs=Pup.builtInDogs();
        check(packs.stream().map(p->p.getProperty("id")).toList().equals(List.of("mantou","chestnut","sesame")),
                "three stable adoption IDs");
        var appearances=new HashSet<Integer>();
        var actions=Action.values();
        for(Properties pack:packs){
            String id=pack.getProperty("id");
            String art=pack.getProperty("art");
            if(!id.equals("mantou"))check(RescueArt.forStyle(art)!=null,"packaged sprite pieces for "+id);
            Dog dog=new Dog(pack);
            appearances.add(hash(render(dog,Action.GUARD,1,0,null,FestivalTheme.NONE,null,null)));

            double time=2;
            for(Action action:actions){
                render(dog,action,time,1,null,FestivalTheme.NONE,null,null);
                var image=render(dog,action,time+.46,1,new Ambience(false,true,.4),FestivalTheme.CHRISTMAS,null,null);
                check(visiblePixels(image)>650,id+" should remain visible during "+action.label);
                time+=1.1;
            }
            for(DogDrag.Part part:DogDrag.Part.values()){
                var grip=dog.previewGrip(part);
                check(grip!=null,id+" needs a grip for "+part);
                var pose=new DogDrag.Pose(grip,.8,.45,.7,0);
                check(visiblePixels(render(dog,Action.HELD,time+=1,0,null,FestivalTheme.NONE,pose,null))>650,
                        id+" should render while held by "+part);
            }
            for(BallGame.Accessory accessory:BallGame.Accessory.values()){
                var worn=render(dog,Action.GUARD,time+=1,0,null,FestivalTheme.CHRISTMAS,null,null);
                Point at=dog.accessoryPoint(accessory);
                check(dog.accessoryAt(at.x,at.y)==accessory,id+" can grab "+accessory);
                var thrown=render(dog,Action.GUARD,time+=.1,0,null,FestivalTheme.CHRISTMAS,null,accessory);
                check(dog.accessoryAt(at.x,at.y)!=accessory && hash(worn)!=hash(thrown),
                        id+" should take off "+accessory);
            }
            saveAndReopen(pack);
        }
        check(appearances.size()==3,"all three dogs have distinct rendered portraits");
        System.out.println("RescueDogArtTest passed ("+actions.length+" poses for each dog)");
    }

    private static void saveAndReopen(Properties original)throws Exception{
        Files.createDirectories(Pup.home);
        Pup first=new Pup();
        first.uid="00000000-0000-0000-0000-000000000001";
        first.title="测试小狗";
        first.pack=original;
        first.food=64;
        check(first.save(),"save the adopted dog");
        var reopened=new Pup(){
            @Override void desktop(){}
            @Override void adopt(){throw new AssertionError("existing dog should open without choosing again");}
        };
        reopened.open();
        check(original.getProperty("id").equals(reopened.pack.getProperty("id"))
                && original.getProperty("art").equals(reopened.pack.getProperty("art"))
                && reopened.title.equals(first.title) && reopened.food==64,"resume the saved dog and state");
    }

    private static BufferedImage render(Dog dog,Action action,double time,int look,Ambience air,FestivalTheme theme,
                                        DogDrag.Pose grip,BallGame.Accessory removed){
        var image=new BufferedImage(Dog.DISPLAY_WIDTH,Dog.DISPLAY_HEIGHT,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=image.createGraphics();
        dog.draw(g,action,time,look,null,air,theme,grip,removed);
        g.dispose();
        return image;
    }

    private static int hash(BufferedImage image){return Arrays.hashCode(pixels(image));}
    private static long visiblePixels(BufferedImage image){return Arrays.stream(pixels(image)).filter(pixel->(pixel>>>24)>127).count();}
    private static int[] pixels(BufferedImage image){
        return image.getRGB(0,0,image.getWidth(),image.getHeight(),null,0,image.getWidth());
    }
    private static void check(boolean okay,String reason){
        if(!okay)throw new AssertionError(reason);
    }
}
