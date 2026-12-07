import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;

final class DesktopEdges {
    private static final int MIN_BAR=12;
    enum Side {
        BOTTOM(0,1), LEFT(-1,0), RIGHT(1,0), TOP(0,-1);
        final int x,y;
        Side(int x,int y){this.x=x;this.y=y;}
    }

    record Display(Rectangle bounds,Rectangle work){
        Edge rail(boolean mac){
            Side best=null;
            int size=MIN_BAR-1;
            for(Side side:Side.values()){
                if(mac && side==Side.TOP)continue;
                if(inset(side)>size){size=inset(side);best=side;}
            }
            return best==null?null:new Edge(best,work);
        }

        Edge dockRail(Rectangle dock,Dimension pet){
            var rail=rail(true);
            if(rail==null || dock==null || !bounds.intersects(dock))return null;
            Rectangle visible=dock.intersection(bounds);
            Rectangle usable=new Rectangle(work);
            switch(rail.side()){
                case BOTTOM -> {
                    if(visible.width<pet.width*.62 || visible.width<visible.height
                        || Math.abs(visible.y-(work.y+work.height))>26)return null;
                    usable.height=visible.y-usable.y;
                }
                case LEFT -> {
                    if(visible.height<pet.height*.68 || visible.height<visible.width
                        || Math.abs(visible.x+visible.width-work.x)>26)return null;
                    usable.x=visible.x+visible.width;
                    usable.width=work.x+work.width-usable.x;
                }
                case RIGHT -> {
                    if(visible.height<pet.height*.68 || visible.height<visible.width
                        || Math.abs(visible.x-(work.x+work.width))>26)return null;
                    usable.width=visible.x-usable.x;
                }
                default -> {return null;}
            }
            if(usable.width<pet.width || usable.height<pet.height)return null;
            return new Edge(rail.side(),usable,visible);
        }

        Edge menuBar(Point pointer){
            if(inset(Side.TOP)<MIN_BAR || !bounds.contains(pointer) || pointer.y>work.y+20)return null;
            return new Edge(Side.TOP,work);
        }

        private int inset(Side side){
            return switch(side){
                case BOTTOM -> bounds.y+bounds.height-work.y-work.height;
                case LEFT -> work.x-bounds.x;
                case RIGHT -> bounds.x+bounds.width-work.x-work.width;
                case TOP -> work.y-bounds.y;
            };
        }
    }

    record Edge(Side side,Rectangle work,Rectangle span){
        Edge(Side side,Rectangle work){this(side,work,null);}
        Point park(Point origin,Dimension pet){
            Point at=fit(origin,pet);
            switch(side){
                case BOTTOM -> at.y=work.y+work.height-pet.height;
                case LEFT -> at.x=work.x;
                case RIGHT -> at.x=work.x+work.width-pet.width;
                case TOP -> at.y=work.y;
            }
            return span==null?at:fit(alongSpan(at,pet),pet);
        }

        private Point alongSpan(Point at,Dimension pet){
            boolean horizontal=side.y!=0;
            int size=horizontal?pet.width:pet.height;
            int start=horizontal?span.x:span.y, length=horizontal?span.width:span.height;
            int center=horizontal?at.x+size/2:at.y+size/2;
            int margin=Math.min(length/2,(int)(size*.35));
            int aligned=Math.max(start+margin,Math.min(start+length-margin,center))-size/2;
            return horizontal?new Point(aligned,at.y):new Point(at.x,aligned);
        }

        Point fit(Point at,Dimension size){
            return new Point(
                    Math.max(work.x,Math.min(work.x+work.width-size.width,at.x)),
                    Math.max(work.y,Math.min(work.y+work.height-size.height,at.y)));
        }

        Point shift(Point from,int outward,int along,Dimension size){
            Point target=new Point(from.x+side.x*outward+side.y*along,from.y+side.y*outward+side.x*along);
            return span==null?fit(target,size):fit(alongSpan(target,size),size);
        }
    }

    static Point besideIcon(Point icon,Rectangle work,Dimension size){
        int top=Math.max(work.y,Math.min(work.y+work.height-size.height,icon.y-110));
        Point left=new Point(icon.x-size.width+12,top);
        Point right=new Point(icon.x-12,top);
        if(work.contains(new Rectangle(left,size)))return left;
        if(work.contains(new Rectangle(right,size)))return right;
        return null;
    }
}
