import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import javax.swing.*;

final class DriftingProp {
    private static final int SIZE=40;

    record Path(Rectangle work,Point start,int direction,double wind,boolean snow){
        Point at(double age){
            double drift=(snow?51:84)+12*Math.min(1.5,Math.abs(wind));
            double x=start.x+direction*(age*drift+13*Math.sin(age*4.1)+8*Math.sin(age*7.3+wind)*Math.sin(age));
            double y=start.y+age*(snow?12:19)+Math.sin(age*3.2)*(snow?8:16);
            return new Point(clamp(x,work.x+72,work.x+work.width-72),
                    clamp(y,work.y+62,work.y+work.height-38));
        }
    }

    private final JWindow window;
    private final Path path;
    private final BufferedImage surface=new BufferedImage(SIZE,SIZE,BufferedImage.TYPE_INT_ARGB_PRE);
    private double age;
    private Point position;

    DriftingProp(JFrame owner,Path path,Runnable caught){
        this.path=path;
        window=new JWindow(owner){
            @Override public void paint(Graphics graphics){
                if(DesktopShell.MAC && getRootPane().getWidth()>0)getRootPane().paint(graphics);
                else super.paint(graphics);
            }
        };
        window.getRootPane().setDoubleBuffered(false);
        window.setBackground(new Color(0,0,0,0));
        window.setFocusableWindowState(false);
        window.setAutoRequestFocus(false);
        window.setAlwaysOnTop(true);
        JComponent canvas=new JComponent(){
            @Override protected void paintComponent(Graphics raw){
                var g=surface.createGraphics();
                g.setComposite(AlphaComposite.Clear);g.fillRect(0,0,SIZE,SIZE);
                g.setComposite(AlphaComposite.SrcOver);
                DriftingProp.paint(g,SIZE/2,SIZE/2,path.snow(),age);
                g.dispose();
                var output=(Graphics2D)raw.create();
                output.setComposite(AlphaComposite.Src);output.drawImage(surface,0,0,null);output.dispose();
            }
        };
        canvas.setDoubleBuffered(false);
        canvas.addMouseListener(new MouseAdapter(){
            @Override public void mouseClicked(MouseEvent e){if(SwingUtilities.isLeftMouseButton(e))caught.run();}
        });
        window.setContentPane(canvas);
        window.setSize(SIZE,SIZE);
        if(owner.getGraphicsConfiguration().getDevice().isWindowTranslucencySupported(
                GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSPARENT))
            window.setShape(new Ellipse2D.Double(3,3,SIZE-6,SIZE-6));
        move(0);
        window.setVisible(true);
    }

    Point position(){return position;}
    Rectangle work(){return path.work();}
    void close(){window.dispose();}
    void move(double age){
        this.age=age;
        Point next=path.at(age);
        if(!next.equals(position)){
            position=next;
            window.setLocation(next.x-SIZE/2,next.y-SIZE/2);
        }
        window.repaint();
    }

    static int clamp(double value,int low,int high){
        return (int)Math.round(Math.max(low,Math.min(high,value)));
    }

    static void paint(Graphics2D raw,double x,double y,boolean snow,double age){
        Graphics2D g=(Graphics2D)raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.translate(x,y);
        g.rotate(snow?age*.55:Math.sin(age*4.2)*.7+age*1.25);
        if(snow){
            Path2D.Double arm=new Path2D.Double();
            arm.moveTo(0,0);arm.lineTo(0,-14);
            arm.moveTo(-4,-11);arm.lineTo(0,-8);arm.lineTo(4,-11);
            arm.moveTo(-3,-6);arm.lineTo(0,-3);arm.lineTo(3,-6);
            for(int i=0;i<6;i++){
                g.setColor(new Color(70,111,145,210));
                g.setStroke(new BasicStroke(2.8f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));g.draw(arm);
                g.setColor(new Color(236,251,255));
                g.setStroke(new BasicStroke(1.45f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));g.draw(arm);
                g.rotate(Math.PI/3);
            }
            g.fill(new Ellipse2D.Double(-2,-2,4,4));
        }else{
            var leaf=new Path2D.Double();
            leaf.moveTo(-10,5);leaf.lineTo(-13,0);leaf.lineTo(-8,0);
            leaf.quadTo(-10,-5,-7,-9);leaf.lineTo(-4,-7);
            leaf.quadTo(2,-11,9,-11);leaf.lineTo(8,-7);leaf.lineTo(14,-8);
            leaf.quadTo(12,1,6,2);leaf.lineTo(9,5);
            leaf.quadTo(1,10,-10,5);leaf.closePath();
            g.setPaint(new GradientPaint(-8,5,new Color(184,72,39),10,-8,new Color(255,191,74)));
            g.fill(leaf);
            g.setColor(new Color(122,67,34));
            g.setStroke(new BasicStroke(1.25f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));g.draw(leaf);
            g.draw(new QuadCurve2D.Double(-15,9,-1,0,11,-7));
            g.setColor(new Color(255,207,101));
            g.draw(new Line2D.Double(-2,1,-6,-5));
            g.draw(new Line2D.Double(2,-1,5,-6));
        }
        g.dispose();
    }
}
