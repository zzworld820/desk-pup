import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;

public class DesktopEdgesTest {
    public static void main(String[] args){
        var pet=new Dimension(244,193);
        var main=new Rectangle(0,0,1440,900);
        var dock=new Rectangle(0,26,1440,804);
        var mac=new DesktopEdges.Display(main,dock);
        var bottom=mac.rail(true);
        check(bottom.side()==DesktopEdges.Side.BOTTOM,"macOS bottom Dock");
        Point at=bottom.park(new Point(1290,200),pet);
        check(at.y+pet.height==dock.y+dock.height,"pet meets the Dock without overlapping it");
        check(dock.contains(new Rectangle(bottom.shift(at,0,110,pet),pet)),"hops stay in the work area");
        check(mac.menuBar(new Point(600,32)).side()==DesktopEdges.Side.TOP,"drop near the menu bar");
        check(mac.menuBar(new Point(600,86))==null,"ordinary drops must not trigger hanging");

        var second=new Rectangle(-1280,100,1280,720);
        var sideWork=new Rectangle(-1230,100,1230,720);
        var side=new DesktopEdges.Display(second,sideWork).rail(false);
        check(side.side()==DesktopEdges.Side.LEFT,"Windows taskbar on a secondary monitor");
        check(side.park(new Point(-50,980),pet).equals(new Point(-1230,627)),"clamp to the correct screen");
        var topOnly=new DesktopEdges.Display(main,new Rectangle(0,26,1440,874));
        check(topOnly.rail(true)==null,"do not confuse the menu bar with an auto-hidden Dock");
        check(topOnly.rail(false).side()==DesktopEdges.Side.TOP,"a Windows taskbar can use the top edge");
        check(new DesktopEdges.Display(main,new Rectangle(0,0,1440,899)).rail(false)==null,
                "do not treat the auto-hide activation strip as a visible taskbar");

        check(DesktopIcons.parse("-1,-1")==null && DesktopIcons.parse("missing value")==null,
                "unavailable icons should not get a guessed destination");
        check(DesktopIcons.parse("-980,480").equals(new Point(-980,480)),"negative monitor coordinates are valid");
        Point beside=DesktopEdges.besideIcon(new Point(-1200,500),sideWork,pet);
        check(beside.x>-1230 && sideWork.contains(new Rectangle(beside,pet)),
                "approach an icon from the side that fits");
        System.out.println("DesktopEdgesTest passed");
    }

    private static void check(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
    }
}
