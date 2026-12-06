import java.awt.Point;
import java.awt.Rectangle;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import javax.imageio.ImageIO;

public class MacFinderHomeTest {
    public static void main(String[] args)throws Exception{
        var screen=new Rectangle(0,25,1250,850);
        var second=new Rectangle(-1050,25,1050,780);
        var snapshot=MacFinderHome.FinderBounds.parse("100,70,900,630,160,applied");
        check(snapshot.decorApplied(),"Finder background read-back");
        check(!MacFinderHome.FinderBounds.parse("100,70,900,630,160,unconfirmed").decorApplied(),
                "a valid room rectangle does not confirm the artwork");
        var before=MacFinderHome.walkingArea(snapshot.frame(),snapshot.sidebar(),List.of(screen));
        check(before.x>=260,"floor should exclude the sidebar");
        checkContained(before,0,0);
        checkContained(before,1,1);

        var oversized=MacFinderHome.walkingArea(new Rectangle(100,70,1100,720),160,List.of(screen));
        check(oversized.x+oversized.width<=100+160+624 && oversized.y+oversized.height<=70+52+416,
                "the dog should stay within the artwork when Finder has extra space");

        var resized=MacFinderHome.walkingArea(new Rectangle(100,70,520,420),160,List.of(screen));
        check(resized.width<before.width && resized.height<before.height,
                "shrinking the window should reduce the floor");
        Point rebased=MacFinderHome.position(resized,.84,.81);
        check(resized.contains(rebased) && !rebased.equals(MacFinderHome.position(before,.84,.81)),
                "resize should rebase the playing position");
        checkContained(resized,1.5,2);
        checkContained(resized,-1,-1);
        check(MacFinderHome.walkingArea(new Rectangle(100,70,240,161),160,List.of(screen))==null,
                "a window with no space for a whole pet should hide the overlay");

        var crossing=MacFinderHome.walkingArea(new Rectangle(-450,50,720,460),90,List.of(second,screen));
        check(second.contains(crossing)||screen.contains(crossing),"a dog should not straddle the monitor edge");
        checkContained(crossing,1,1);
        check(MacFinderHome.FinderBounds.parse("")==null,"closed or unfocused Finder should give no floor");
        try{
            MacFinderHome.FinderBounds.parse("9,9,5,1,10,not-checked");
            throw new AssertionError("negative window dimensions should fail");
        }catch(IOException expected){}

        try(var artwork=MacFinderHome.class.getResourceAsStream("/finder-home.jpg")){
            check(artwork!=null && ImageIO.read(artwork).getWidth()==624,"packaged Finder background");
        }
        var data=Files.createTempDirectory("deskpup-room-test-");
        var home=Files.createDirectory(data.resolve("小狗的家"));
        var installed=MacFinderHome.installArtwork(home);
        check(installed.equals(data.resolve("home-artwork/finder-home.jpg")) &&
                ImageIO.read(installed.toFile()).getWidth()==624,"Finder background should live outside the room");
        var legacy=Files.createDirectory(home.resolve(".desk-pup-room"));
        Files.copy(installed,legacy.resolve("finder-home.jpg"));
        MacFinderHome.removeLegacyArtwork(home,installed);
        check(!Files.exists(legacy),"remove the legacy folder when it only contains generated artwork");
        Files.createDirectory(legacy);
        Files.copy(installed,legacy.resolve("finder-home.jpg"));
        var note=Files.writeString(legacy.resolve("留言.txt"),"留在家里");
        MacFinderHome.removeLegacyArtwork(home,installed);
        check(Files.readString(note).equals("留在家里"),"keep personal files during artwork migration");
        Files.delete(note);
        Files.delete(legacy);
        Files.delete(installed);
        Files.delete(installed.getParent());
        Files.delete(home);
        Files.delete(data);
        check(MacFinderHome.class.getResource("/finder-home.applescript")!=null,"packaged Finder helper");
        System.out.println("MacFinderHomeTest passed");
    }

    private static void checkContained(Rectangle floor,double x,double y){
        Point spot=MacFinderHome.position(floor,x,y);
        check(floor.contains(new Rectangle(spot.x,spot.y,MacFinderHome.WIDTH,MacFinderHome.HEIGHT)),
                "the whole sprite should fit inside the current floor");
    }

    private static void check(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
    }
}
