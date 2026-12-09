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
        var actions=List.of("值班","散步","跑步","追球","盯着球","叼球回来","捡球","放球摇尾巴","用爪按球",
                "跳起来接球","用鼻子推球","捡到球蹦跶","打盹","晒太阳","伸懒腰","游泳","健身","调试",
                "翻肚皮","蹭手","迎客","戴帽子","系围巾","围观","探头","讨饭","翻找","哆嗦","出汗",
                "丢帽子","追帽子","捡帽子","追围巾","捡围巾","击掌","左爪击掌","右爪击掌","双爪击掌",
                "吹泡泡","看雪花","盯落叶","接雪花","扑落叶","扑泡泡","蹦跶","翻过栏杆","吊单杠",
                "松爪跳下","嗅嗅图标","扶着图标","靠着图标打盹","抬腿做记号","闻闻食物","摇尾巴等饭",
                "蹦跶迎饭","摇头拒餐","干饭","啃串","拉面","卷饼","拌菜","舔点心","站稳");
        for(Properties pack:packs){
            String id=pack.getProperty("id");
            String art=pack.getProperty("art");
            if(!id.equals("mantou"))check(RescueArt.forStyle(art)!=null,"packaged sprite pieces for "+id);
            Dog dog=new Dog(pack);
            appearances.add(hash(render(dog,"值班",1,0,null,FestivalTheme.NONE,null,null)));

            double time=2;
            for(String action:actions){
                render(dog,action,time,1,null,FestivalTheme.NONE,null,null);
                var image=render(dog,action,time+.46,1,new Ambience(false,true,.4),FestivalTheme.CHRISTMAS,null,null);
                check(visiblePixels(image)>650,id+" should remain visible during "+action);
                time+=1.1;
            }
            for(DogDrag.Part part:DogDrag.Part.values()){
                var grip=dog.previewGrip(part);
                check(grip!=null,id+" needs a grip for "+part);
                var pose=new DogDrag.Pose(grip,.8,.45,.7,0);
                check(visiblePixels(render(dog,"被抱起来",time+=1,0,null,FestivalTheme.NONE,pose,null))>650,
                        id+" should render while held by "+part);
            }
            for(BallGame.Accessory accessory:BallGame.Accessory.values()){
                var worn=render(dog,"值班",time+=1,0,null,FestivalTheme.CHRISTMAS,null,null);
                Point at=dog.accessoryPoint(accessory);
                check(dog.accessoryAt(at.x,at.y)==accessory,id+" can grab "+accessory);
                var thrown=render(dog,"值班",time+=.1,0,null,FestivalTheme.CHRISTMAS,null,accessory);
                check(dog.accessoryAt(at.x,at.y)!=accessory && hash(worn)!=hash(thrown),
                        id+" should take off "+accessory);
            }
            saveAndReopen(pack);
        }
        check(appearances.size()==3,"all three dogs have distinct rendered portraits");
        System.out.println("RescueDogArtTest passed ("+actions.size()+" poses for each dog)");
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

    private static BufferedImage render(Dog dog,String action,double time,int look,Ambience air,FestivalTheme theme,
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
