import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import javax.imageio.ImageIO;

/** Pixel pieces for the rescue dogs, positioned by the same joints as the original terrier. */
final class RescueArt {
    private record Face(double top,double width,double height,Point farEye,Point nearEye,
                        Point nose,Point mouth,double hatY,Color eyelid) {}
    private static final Color INK=new Color(61,39,34);
    private final BufferedImage head,body,tail,paw;
    private final Face face;
    private final Color leg,legLight;
    private final double tailAngle;

    private static final class Packs {
        static final RescueArt SESAME=new RescueArt("/sesame-parts.png",
                new Rectangle(112,69,416,519),new Rectangle(664,195,539,276),
                new Rectangle(137,730,434,450),new Rectangle(809,785,231,319),
                new Face(-9,35,42,new Point(2,10),new Point(12,13),new Point(0,16),new Point(6,22),-7,
                        new Color(64,57,60)),
                new Color(59,57,64),new Color(121,107,95),1.55,
                polygon(0,0,539,0,539,262,500,258,447,238,386,225,326,240,
                        278,221,223,261,173,253,144,233,111,228,71,205,0,218));
        static final RescueArt CHESTNUT=new RescueArt("/chestnut-parts.png",
                new Rectangle(104,128,312,280),new Rectangle(620,136,292,288),
                new Rectangle(108,616,316,289),new Rectangle(700,676,136,224),
                new Face(-6,39,35,new Point(5,13),new Point(15,14),new Point(9,18),new Point(9,22),-10,
                        new Color(172,82,46)),
                new Color(64,41,32),new Color(102,61,44),1.15,null);
    }

    static RescueArt forStyle(String style){
        return switch(style){
            case "sesame" -> Packs.SESAME;
            case "chestnut" -> Packs.CHESTNUT;
            default -> null;
        };
    }

    private RescueArt(String resource,Rectangle head,Rectangle body,Rectangle tail,Rectangle paw,
                      Face face,Color leg,Color legLight,double tailAngle,Shape bodyMask){
        try(var input=RescueArt.class.getResourceAsStream(resource)){
            if(input==null)throw new IOException("Missing "+resource);
            BufferedImage atlas=ImageIO.read(input);
            this.head=part(atlas,head,null,240);
            this.body=part(atlas,body,bodyMask,220);
            this.tail=part(atlas,tail,null,130);
            this.paw=part(atlas,paw,null,72);
        }catch(IOException e){throw new ExceptionInInitializerError(e);}
        this.face=face;
        this.leg=leg;
        this.legLight=legLight;
        this.tailAngle=tailAngle;
    }

    private static BufferedImage part(BufferedImage atlas,Rectangle bounds,Shape mask,int width){
        int height=(int)Math.round(width*bounds.getHeight()/bounds.getWidth());
        var texture=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
        var g=texture.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.scale(width/bounds.getWidth(),height/bounds.getHeight());
        if(mask!=null)g.clip(mask);
        g.drawImage(atlas,-bounds.x,-bounds.y,null);
        g.dispose();
        return texture;
    }

    Point nose(){return face.nose;}
    Point mouth(){return face.mouth;}
    double hatY(){return face.hatY;}

    Shape head(Graphics2D g,double blink,double jaw){
        sprite(g,head,-5,face.top,face.width,face.height);
        eye(g,face.farEye,blink,2.5);
        eye(g,face.nearEye,blink,3.6);
        if(jaw>.5){
            double open=(jaw-.5)*4;
            Point at=face.mouth;
            g.setColor(INK);
            g.fill(new Ellipse2D.Double(at.x-2,at.y-.7,6,1.1+open));
            if(jaw>.72){
                g.setColor(new Color(218,125,107));
                g.fill(new Ellipse2D.Double(at.x,at.y+.25,2.65,open*.64));
            }
        }
        return new Ellipse2D.Double(-4,face.top+3,face.width-1,face.height-4);
    }

    private void eye(Graphics2D g,Point at,double blink,double radius){
        if(blink<.62)return;
        g.setColor(face.eyelid);
        g.fill(new Ellipse2D.Double(at.x-radius,at.y-radius,radius*2,radius*2.16));
        g.setColor(INK);
        g.setStroke(new BasicStroke(.7f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.draw(new QuadCurve2D.Double(at.x-radius*.8,at.y,at.x,at.y+1.45,at.x+radius*.74,at.y-.28));
    }

    void body(Graphics2D g,double chest,double hip){
        var brush=(Graphics2D)g.create();
        brush.translate(16,chest);
        brush.rotate(Math.atan2(hip-chest,29));
        sprite(brush,body,0,-10,41,20);
        brush.dispose();
    }

    void tail(Graphics2D g,double hip,double[] joints){
        var brush=(Graphics2D)g.create();
        brush.translate(joints[0]+2,hip+joints[1]+2);
        brush.rotate(Math.atan2(joints[7]-joints[1],joints[6]-joints[0])+tailAngle);
        sprite(brush,tail,-2.5,-17,16,18);
        brush.dispose();
    }

    void paw(Graphics2D g,double jointX,double jointY,double footX,double footY,boolean far){
        var brush=(Graphics2D)g.create();
        if(far)brush.setComposite(AlphaComposite.SrcOver.derive(.78f));
        var legLine=new QuadCurve2D.Double(jointX,jointY,(jointX+footX)/2+2,
                (jointY+footY)/2,footX+.5,footY-5);
        brush.setColor(leg);
        brush.setStroke(new BasicStroke(6.5f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        brush.draw(legLine);
        brush.setColor(legLight);
        brush.setStroke(new BasicStroke(3.2f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        brush.draw(legLine);
        brush.translate(footX,footY+1.5);
        brush.rotate(Math.max(-.76,Math.min(.76,Math.atan2(footX-jointX,Math.max(4,footY-jointY))*.58)));
        sprite(brush,paw,-4.7,-10.4,8.5,10.8);
        brush.dispose();
    }

    private static Shape polygon(int... points){
        var path=new Path2D.Double();
        path.moveTo(points[0],points[1]);
        for(int i=2;i<points.length;i+=2)path.lineTo(points[i],points[i+1]);
        path.closePath();
        return path;
    }

    private static void sprite(Graphics2D g,BufferedImage image,double x,double y,double width,double height){
        var transform=AffineTransform.getTranslateInstance(x,y);
        transform.scale(width/image.getWidth(),height/image.getHeight());
        g.drawImage(image,transform,null);
    }
}
