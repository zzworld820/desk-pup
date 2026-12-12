import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;

public class DesktopScenesTest {
    public static void main(String[] args){
        var bounds=new Rectangle(0,0,1440,900);
        var work=new Rectangle(0,24,1440,799);
        var walk=Pup.hikeBounds(work,new Point(1436,819),720,366);
        check(walk.equals(new Rectangle(716,453,720,366)),"walk starts above the taskbar");
        var moved=Pup.hikeBounds(work,new Point(930,580),720,366);
        check(moved.getLocation().equals(new Point(210,214)),"drag moves the whole view");
        var clamped=Pup.hikeBounds(work,new Point(3000,-1000),720,366);
        var close=LongActivities.closeBounds(clamped.width);
        close.translate(clamped.x,clamped.y);
        check(work.contains(clamped) && work.contains(close),"drag keeps close control reachable");
        var display=new DesktopEdges.Display(bounds,work);
        var size=new Dimension(244,193);
        var edge=display.dockRail(new Rectangle(310,830,720,70),size);
        check(edge!=null,"a visible Dock should have a rail");
        Point right=edge.park(new Point(1170,470),size);
        check(right.x+size.width/2<1030 && right.y+size.height==830,"align the dog with the visible Dock");
        Point afterHop=edge.shift(right,0,220,size);
        check(afterHop.x==right.x,"a hop cannot leave the visible Dock span");
        check(display.dockRail(new Rectangle(310,900,720,70),size)==null,"skip an auto-hidden Dock");
        check(display.dockRail(null,size)==null,"skip clipping when Dock bounds are unavailable");

        for(boolean snow:new boolean[]{false,true}){
            var prop=new DriftingProp.Path(work,new Point(800,180),-1,.3,snow);
            Point a=prop.at(0),b=prop.at(1.2),c=prop.at(2.5);
            check(a.distance(c)>120 && a.x>b.x && b.x>c.x,"prop must move independently across the screen");
            check(b.y!=a.y && work.contains(prop.at(20)),"prop drifts vertically but stays on-screen");
            var image=new BufferedImage(60,60,BufferedImage.TYPE_INT_ARGB);
            var g=image.createGraphics();
            DriftingProp.paint(g,30,30,snow,1);
            g.dispose();
            int shape=0;
            for(int x=0;x<60;x++)for(int y=0;y<60;y++)if((image.getRGB(x,y)>>>24)>128)shape++;
            check(shape>100,"prop should render a visible silhouette");
        }
        check(DesktopShell.trashResult("0",null).count()==0,"empty system bin is different from unavailable");
        check(DesktopShell.trashResult("7",new Point(20,40)).count()==7,"real item count");
        check(DesktopShell.trashResult("",null)==null,"unavailable system bin");
        System.out.println("DesktopScenesTest passed");
    }

    private static void check(boolean okay,String message){
        if(!okay)throw new AssertionError(message);
    }
}
