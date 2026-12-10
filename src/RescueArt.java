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
    private final boolean calico;

    private static final class Packs {
        static final RescueArt SESAME=new RescueArt("/sesame-parts.png",
                new Rectangle(112,69,416,519),new Rectangle(664,195,539,276),
                new Rectangle(137,730,434,450),new Rectangle(809,785,231,319),
                new Face(-9,35,42,new Point(2,10),new Point(12,13),new Point(0,16),new Point(6,22),-7,
                        new Color(64,57,60)),
                new Color(59,57,64),new Color(121,107,95),1.55,false,
                polygon(0,0,539,0,539,262,500,258,447,238,386,225,326,240,
                        278,221,223,261,173,253,144,233,111,228,71,205,0,218));
        static final RescueArt CHESTNUT=new RescueArt("/chestnut-parts.png",
                new Rectangle(120,115,407,457),new Rectangle(682,203,488,266),
                new Rectangle(134,750,388,373),new Rectangle(827,831,183,276),
                new Face(-5,33,37,new Point(1,13),new Point(11,14),new Point(1,17),new Point(4,20),-7,
                        new Color(252,241,224)),
                new Color(220,198,174),new Color(252,246,234),1.05,true,null);
    }

    static RescueArt forStyle(String style){
        return switch(style){
            case "sesame" -> Packs.SESAME;
            case "chestnut" -> Packs.CHESTNUT;
            default -> null;
        };
    }

    private RescueArt(String resource,Rectangle head,Rectangle body,Rectangle tail,Rectangle paw,
                      Face face,Color leg,Color legLight,double tailAngle,boolean calico,Shape bodyMask){
        try(var input=RescueArt.class.getResourceAsStream(resource)){
            if(input==null)throw new IOException("Missing "+resource);
            BufferedImage atlas=ImageIO.read(input);
            this.head=part(atlas,head,null,96);
            this.body=part(atlas,body,bodyMask,92);
            this.tail=part(atlas,tail,null,50);
            this.paw=part(atlas,paw,null,26);
        }catch(IOException e){throw new ExceptionInInitializerError(e);}
        this.face=face;
        this.leg=leg;
        this.legLight=legLight;
        this.tailAngle=tailAngle;
        this.calico=calico;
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

    boolean hasBandana(){return calico;}
    Shape bandanaHit(){return new Ellipse2D.Double(5,23,19,9);}

    // The calico atlas includes a bandana. Its edge follows the white chin.
    private static final Shape CALICO_FACE=polygon(-6,-6,29,-6,29,17,25,19,24,20,
            22,21,19,22,15,23,11,24,6,24,3,23,-1,21,-6,21);

    void bandanaItem(Graphics2D g){
        var brush=(Graphics2D)g.create();
        brush.translate(-14,-27);
        var scarf=new Area(new Rectangle2D.Double(-5,17,33,16));
        scarf.subtract(new Area(CALICO_FACE));
        brush.clip(scarf);
        sprite(brush,head,-5,face.top,face.width,face.height);
        brush.dispose();
    }

    Shape head(Graphics2D g,double blink,double jaw,boolean scarf){
        var brush=(Graphics2D)g.create();
        if(calico&&!scarf)brush.clip(CALICO_FACE);
        sprite(brush,head,-5,face.top,face.width,face.height);
        brush.dispose();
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
        if(calico){
            brush.scale(.92,1);
            drawCalicoBody(brush);
        }
        else sprite(brush,body,0,-10,41,20);
        brush.dispose();
    }

    private static final Color CAT_INK=new Color(94,64,48), IVORY=new Color(252,240,218),
            GINGER=new Color(225,151,76), CHARCOAL=new Color(88,72,66);

    private static void drawCalicoBody(Graphics2D g){
        var torso=new Path2D.Double();
        torso.moveTo(4,-11);
        torso.curveTo(12,-10,14,-5,23,-8);
        torso.curveTo(32,-11,38,-7,38,-1);
        torso.quadTo(38,5,34,6);
        torso.quadTo(29,5,25,1);
        torso.curveTo(18,1,12,8,5,6);
        torso.curveTo(0,4,-1,-4,4,-11);
        torso.closePath();
        g.setColor(IVORY);
        g.fill(torso);
        var fur=(Graphics2D)g.create();
        fur.clip(torso);
        fur.setColor(GINGER);
        fur.fillOval(12,-13,12,10);
        fur.setColor(CHARCOAL);
        fur.fillOval(20,-14,8,10);
        fur.fillOval(29,-10,15,16);
        fur.setColor(GINGER);
        fur.fillOval(35,0,7,7);
        fur.dispose();
        g.setColor(CAT_INK);
        g.setStroke(new BasicStroke(.8f));
        g.draw(torso);
    }

    record CatTail(CubicCurve2D lower,CubicCurve2D upper){
        Shape outline(){
            var line=new Path2D.Double(lower);
            line.append(upper,true);
            return line;
        }

        void draw(Graphics2D g){
            var brush=(Graphics2D)g.create();
            brush.setColor(CAT_INK);
            brush.setStroke(new BasicStroke(4.8f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            brush.draw(outline());
            brush.setStroke(new BasicStroke(3.3f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            drawBands(brush,lower,IVORY,GINGER);
            drawBands(brush,upper,CHARCOAL,IVORY);
            brush.dispose();
        }

        private static void drawBands(Graphics2D brush,CubicCurve2D curve,Color first,Color second){
            var base=new CubicCurve2D.Double();
            var tip=new CubicCurve2D.Double();
            curve.subdivide(base,tip);
            brush.setColor(first);
            brush.draw(base);
            brush.setColor(second);
            brush.draw(tip);
        }
    }

    static CatTail catTail(double hip,double[] joints,boolean resting){
        if(resting){
            var base=new CubicCurve2D.Double();
            var tip=new CubicCurve2D.Double();
            new CubicCurve2D.Double(48,hip-1,59,hip+9,45,hip+12,34,hip+7).subdivide(base,tip);
            return new CatTail(base,tip);
        }
        double sway=(joints[6]-54)*.65, bend=hip+joints[7]+1;
        return new CatTail(new CubicCurve2D.Double(48,hip,53,hip+1,59+sway,hip-3,55+sway,bend),
                new CubicCurve2D.Double(55+sway,bend,51+sway,bend-6,51+sway,bend-12,57+sway,bend-12));
    }

    void tail(Graphics2D g,double hip,double[] joints){
        var brush=(Graphics2D)g.create();
        brush.translate(joints[0]+2,hip+joints[1]+2);
        brush.rotate(Math.atan2(joints[7]-joints[1],joints[6]-joints[0])+tailAngle);
        sprite(brush,tail,-2.5,-17,16,18);
        brush.dispose();
    }

    void paw(Graphics2D g,double jointX,double jointY,double footX,double footY,boolean far,boolean front,boolean running){
        var brush=(Graphics2D)g.create();
        if(far)brush.setComposite(AlphaComposite.SrcOver.derive(.78f));
        Shape legLine=new QuadCurve2D.Double(jointX,jointY,(jointX+footX)/2+2,
                (jointY+footY)/2,footX+.5,footY-5);
        double pawAngle=Math.max(-.76,Math.min(.76,Math.atan2(footX-jointX,Math.max(4,footY-jointY))*.58));
        if(running&&front){
            // Bend the elbow behind the shoulder as the wrist comes back under the chest.
            double wristX=footX-1.5*Math.cos(pawAngle)+4*Math.sin(pawAngle);
            double wristY=footY+1.5-1.5*Math.sin(pawAngle)-4*Math.cos(pawAngle);
            double dx=wristX-jointX,dy=wristY-jointY;
            double length=Math.max(1,Math.hypot(dx,dy));
            double bend=Math.sqrt(Math.max(0,7.4*7.4-length*length*.25));
            double elbowX=(jointX+wristX)*.5+bend*dy/length;
            double elbowY=(jointY+wristY)*.5-bend*dx/length;
            var foreleg=new Path2D.Double();
            foreleg.moveTo(jointX,jointY);
            foreleg.lineTo(elbowX,elbowY);
            foreleg.lineTo(wristX,wristY);
            legLine=foreleg;
        }
        if(calico&&!front){
            // Knee points forward and hock back, including when the paw swings under the hip.
            double reach=footX-jointX, span=footY-jointY;
            double knee=jointX-3+reach*.3, hock=footX+2;
            var hind=new Path2D.Double();
            hind.moveTo(jointX-3.4,jointY-2);
            hind.quadTo(knee-2,jointY+span*.35,knee-1.2,jointY+span*.48);
            hind.lineTo(hock-1.3,jointY+span*.72);
            hind.lineTo(footX-1.3,footY-2);
            hind.lineTo(footX+1.3,footY-2);
            hind.lineTo(hock+1.4,jointY+span*.68);
            hind.quadTo(knee+4,jointY+span*.42,jointX+4,jointY);
            brush.setColor(far?leg:IVORY);
            brush.fill(hind);
            brush.setColor(far?leg:CAT_INK);
            brush.setStroke(new BasicStroke(.85f));
            brush.draw(hind);
        }else{
            brush.setColor(calico?(far?new Color(169,143,121):new Color(151,119,96)):leg);
            brush.setStroke(new BasicStroke(calico?4.7f:6.5f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            brush.draw(legLine);
            brush.setColor(legLight);
            brush.setStroke(new BasicStroke(calico?2.5f:3.2f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            brush.draw(legLine);
        }
        brush.translate(footX,footY+1.5);
        brush.rotate(pawAngle);
        sprite(brush,paw,-4.7,-10.4,calico?6.3:8.5,10.8);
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
