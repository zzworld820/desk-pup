import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import javax.imageio.ImageIO;

final class TerrierArt {
    private static final BufferedImage ATLAS=load();
    private static final BufferedImage SMILE=ATLAS.getSubimage(0,0,42,56);
    private static final BufferedImage WATCH=ATLAS.getSubimage(95,0,42,56);
    private static final BufferedImage BODY=ATLAS.getSubimage(0,56,53,27);
    private static final BufferedImage TAIL=ATLAS.getSubimage(0,83,29,36);
    private static final BufferedImage PAW=ATLAS.getSubimage(29,83,24,33);
    private static final Shape FLOP=polygon(0,10, 3,9, 10,6, 15,7, 15,11, 11,15, 8,20, 0,22);
    private static final Shape PERK=polygon(21,1, 27,0, 42,0, 42,13, 37,15, 32,12, 28,9, 23,9);
    private static final Shape EYE_LEFT=polygon(11,19,12,16,14,15,16,16,16,20,13,21,11,21);
    private static final Shape EYE_RIGHT=polygon(21,21,23,18,26,18,28,20,29,23,28,25,23,25,21,24);
    private static final BufferedImage EAR_LEFT=piece(WATCH,FLOP), EAR_RIGHT=piece(WATCH,PERK);
    private static final BufferedImage PUPIL_LEFT=piece(WATCH,EYE_LEFT), PUPIL_RIGHT=piece(WATCH,EYE_RIGHT);
    private static final BufferedImage SCARF_TIP=piece(WATCH,polygon(7,42,35,42,35,56,7,56));
    private static final BufferedImage HEAD=prepareHead(true), BARE_HEAD=prepareHead(false);
    private static final Color INK=new Color(62,43,31);
    private static final Color INNER_MOUTH=new Color(139,68,55);
    private static final Color TONGUE=new Color(229,126,112);

    private static Shape polygon(int... coordinates){
        Path2D p=new Path2D.Double();
        p.moveTo(coordinates[0],coordinates[1]);
        for(int i=2;i<coordinates.length;i+=2)p.lineTo(coordinates[i],coordinates[i+1]);
        p.closePath();
        return p;
    }

    private static BufferedImage piece(BufferedImage original,Shape shape){
        var part=new BufferedImage(42,56,BufferedImage.TYPE_INT_ARGB);
        var g=part.createGraphics();
        g.clip(shape);g.drawImage(original,0,0,null);g.dispose();
        return part;
    }

    private static BufferedImage prepareHead(boolean scarf){
        var result=new BufferedImage(42,56,BufferedImage.TYPE_INT_ARGB);
        var g=result.createGraphics();g.drawImage(WATCH,0,0,null);
        g.setComposite(AlphaComposite.Clear);
        // The ear roots overlap the head so rotation does not pull out a seam.
        g.fill(polygon(0,11, 4,8, 10,6, 12,7, 11,11, 7,17, 5,21, 0,22));
        g.fill(polygon(23,0, 42,0, 42,13, 37,13, 32,9, 28,6, 23,7));
        g.fillRect(0,44,42,12);
        if(!scarf)g.fill(polygon(9,40,14,39,18,42,23,42,30,38,36,34,40,35,35,46,8,46));
        g.dispose();
        for(int y=15;y<26;y++)for(int x=10;x<30;x++){
            if(EYE_LEFT.contains(x+.5,y+.5)){
                result.setRGB(x,y,WATCH.getRGB(11+(x%3),12+(y%3)));
            }else if(EYE_RIGHT.contains(x+.5,y+.5)){
                result.setRGB(x,y,WATCH.getRGB(25+(x%3),15+(y%3)));
            }
        }
        return result;
    }

    private static BufferedImage load(){
        try(var stream=TerrierArt.class.getResourceAsStream("/terrier-parts.png")){
            if(stream==null)throw new IOException("Missing terrier-parts.png");
            return ImageIO.read(stream);
        }catch(IOException e){throw new ExceptionInInitializerError(e);}
    }

    static AffineTransform headPlacement(){
        AffineTransform placement=AffineTransform.getTranslateInstance(-2,-4);
        placement.scale(32.0/42,41.5/56);
        return placement;
    }

    static void scarfItem(Graphics2D g){
        g.drawImage(SCARF_TIP,1,7,29,23,8,42,36,56,null);
    }

    static Shape head(Graphics2D g,double blink,double gazeX,double gazeY,double jaw,
                      double leftEar,double rightEar,double scarf,FestivalTheme festival,boolean wearingScarf){
        AffineTransform placement=headPlacement();
        Graphics2D face=(Graphics2D)g.create();
        face.transform(placement);
        face.drawImage(wearingScarf?HEAD:BARE_HEAD,0,0,null);
        if(wearingScarf)face.drawImage(SCARF_TIP,AffineTransform.getRotateInstance(scarf,22,42),null);
        ear(face,EAR_LEFT,12,9,leftEar);
        ear(face,EAR_RIGHT,27,7,rightEar);
        eye(face,PUPIL_LEFT,13,18,blink,gazeX,gazeY);
        eye(face,PUPIL_RIGHT,25,22,blink,gazeX,gazeY);
        mouth(face,jaw);
        festival.headwear().accept(face);
        face.dispose();

        Area hit=new Area(new Ellipse2D.Double(1,9,40,33));
        hit.add(new Area(AffineTransform.getRotateInstance(leftEar,12,9).createTransformedShape(FLOP)));
        hit.add(new Area(AffineTransform.getRotateInstance(rightEar,27,7).createTransformedShape(PERK)));
        return placement.createTransformedShape(hit);
    }

    private static void ear(Graphics2D g,BufferedImage ear,int x,int y,double angle){
        g.drawImage(ear,AffineTransform.getRotateInstance(angle,x,y),null);
    }

    private static void eye(Graphics2D face,BufferedImage pupil,int x,int y,double blink,double gazeX,double gazeY){
        if(blink>=.8){
            face.setColor(INK);
            face.fillRect(x-2,y,1,1);
            face.fillRect(x-1,y+1,3,1);
            face.fillRect(x+2,y,1,1);
            return;
        }
        Graphics2D eye=(Graphics2D)face.create();
        int aperture=Math.max(1,10-(int)Math.round(blink*9));
        eye.clipRect(x-4,y-(aperture-1)/2,9,aperture);
        eye.drawImage(pupil,(int)Math.round(gazeX),(int)Math.round(gazeY),null);
        eye.dispose();
    }

    private static void mouth(Graphics2D face,double jaw){
        if(jaw>=.68){
            Graphics2D smile=(Graphics2D)face.create();
            smile.clipRect(7,27,16,11);
            smile.drawImage(SMILE,0,0,null);
            smile.dispose();
        }else if(jaw>=.16){
            int open=1+(int)(jaw*4);
            face.setColor(INK);
            face.fillRect(10,30,9,open);
            face.fillRect(12,30+open,5,1);
            face.setColor(INNER_MOUTH);
            face.fillRect(12,31,5,Math.max(1,open-1));
            if(open>=3){
                face.setColor(TONGUE);
                face.fillRect(12,32,4,1);
            }
        }
    }

    static void body(Graphics2D g,double chest,double hip){
        Graphics2D body=(Graphics2D)g.create();
        body.translate(18,chest);
        body.rotate(Math.atan2(hip-chest,27));
        sprite(body,BODY,0,-9,34,17.3);
        body.dispose();
    }

    static void tail(Graphics2D g,double hip,double[] tail){
        var brush=(Graphics2D)g.create();
        brush.translate(tail[0]-1,hip+tail[1]+2);
        double angle=Math.atan2(tail[7]-tail[1],tail[6]-tail[0]);
        brush.rotate(angle+1);
        sprite(brush,TAIL,-1,-16,13,16.2);
        brush.dispose();
    }

    static void paw(Graphics2D g,double jointX,double jointY,double footX,double footY,boolean far){
        var leg=(Graphics2D)g.create();
        if(far)leg.setComposite(AlphaComposite.SrcOver.derive(.85f));
        double kneeX=(jointX+footX)/2,kneeY=(jointY+footY)/2;
        Path2D thigh=new Path2D.Double();
        thigh.moveTo(jointX,jointY);
        thigh.quadTo(kneeX+2,kneeY,kneeX,Math.min(footY-6,kneeY+3));
        leg.setColor(new Color(163,100,62));
        leg.setStroke(new BasicStroke(5.5f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        leg.draw(thigh);
        leg.setColor(new Color(229,172,119));
        leg.setStroke(new BasicStroke(3.5f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        leg.draw(thigh);
        leg.translate(footX,footY+2);
        double angle=Math.atan2(footX-jointX,Math.max(4,footY-jointY));
        leg.rotate(Math.max(-.8,Math.min(.8,angle*.57)));
        sprite(leg,PAW,-3.9,-11.4,8.3,11.4);
        leg.dispose();
    }

    private static void sprite(Graphics2D g,BufferedImage asset,double x,double y,double width,double height){
        AffineTransform transform=AffineTransform.getTranslateInstance(x,y);
        transform.scale(width/asset.getWidth(),height/asset.getHeight());
        g.drawImage(asset,transform,null);
    }
}
