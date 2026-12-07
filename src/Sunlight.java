import java.awt.*;
import java.awt.geom.*;

final class Sunlight {
    private static final Color CLEAR=new Color(255,213,108,0);

    static void paint(Graphics2D raw,double time){
        var g=(Graphics2D)raw.create();
        float x=167,y=71;
        g.setPaint(new RadialGradientPaint(x,y,34,new float[]{0,.44f,1},
                new Color[]{new Color(255,245,177,196),new Color(255,210,105,115),CLEAR}));
        g.fill(new Ellipse2D.Double(x-34,y-34,68,68));
        g.setPaint(new RadialGradientPaint(122,164,68,new float[]{0,1},
                new Color[]{new Color(255,219,133,116),CLEAR}));
        g.fill(new Ellipse2D.Double(51,150,144,27));
        g.setPaint(new RadialGradientPaint(x-4,y-6,16,new float[]{0,.67f,1},
                new Color[]{new Color(255,255,239),new Color(255,234,138),new Color(245,173,57)}));
        g.fill(new Ellipse2D.Double(x-13,y-13,26,26));
        g.setColor(new Color(255,211,101,206));
        g.setStroke(new BasicStroke(1.8f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        for(int i=0;i<12;i++){
            double a=i*Math.PI/6+time*.08;
            double length=22+2*Math.sin(time*1.5+i);
            g.draw(new Line2D.Double(x+17*Math.cos(a),y+17*Math.sin(a),x+length*Math.cos(a),y+length*Math.sin(a)));
        }
        g.dispose();
    }
}
