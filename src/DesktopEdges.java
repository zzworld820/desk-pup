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

    record Edge(Side side,Rectangle work){
        Point park(Point origin,Dimension pet){
            Point at=fit(origin,pet);
            switch(side){
                case BOTTOM -> at.y=work.y+work.height-pet.height;
                case LEFT -> at.x=work.x;
                case RIGHT -> at.x=work.x+work.width-pet.width;
                case TOP -> at.y=work.y;
            }
            return at;
        }

        Point fit(Point at,Dimension size){
            return new Point(
                    Math.max(work.x,Math.min(work.x+work.width-size.width,at.x)),
                    Math.max(work.y,Math.min(work.y+work.height-size.height,at.y)));
        }

        Point shift(Point from,int outward,int along,Dimension size){
            return fit(new Point(from.x+side.x*outward+side.y*along,from.y+side.y*outward+side.x*along),size);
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
