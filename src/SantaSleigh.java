import java.awt.*;
import java.awt.geom.Area;
import java.awt.image.BufferedImage;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import javax.swing.*;

final class SantaSleigh {
    enum FlightState { WAIT, LAUNCH, FLY }
    static final long MIN_INTERVAL=TimeUnit.HOURS.toNanos(1);
    static final long MAX_INTERVAL=TimeUnit.HOURS.toNanos(2);
    static final long FLIGHT=TimeUnit.SECONDS.toNanos(6);
    private static final int SCALE=3;
    private static final BufferedImage SPRITE=drawSprite();
    private final Random random;
    private long next=Long.MIN_VALUE, launched;
    private Rectangle screen;
    private JWindow window;

    SantaSleigh(Random random){this.random=random;}

    FlightState advance(long now,boolean enabled,boolean resting){
        if(!enabled){
            next=Long.MIN_VALUE;
            screen=null;
            return FlightState.WAIT;
        }
        if(next==Long.MIN_VALUE)schedule(now);
        if(screen!=null){
            if(resting && now-launched<FLIGHT)return FlightState.FLY;
            screen=null;
            return FlightState.WAIT;
        }
        return resting && now-next>=0?FlightState.LAUNCH:FlightState.WAIT;
    }

    void step(Pup p,long now,boolean enabled,boolean resting){
        FlightState state=advance(now,enabled,resting);
        if(state==FlightState.WAIT){hide();return;}
        if(state==FlightState.LAUNCH){
            Rectangle bounds=p.frame.getBounds();
            screen=p.roaming.screens.stream().filter(r->r.contains(bounds)).findFirst().orElse(null);
            if(screen==null)return;
            schedule(now);
            launched=now;
            if(!createWindow(p)){screen=null;return;}
        }
        if(!p.roaming.screens.contains(screen)){
            screen=null;hide();return;
        }
        double progress=(now-launched)/(double)FLIGHT;
        int width=window.getWidth();
        int right=screen.x+screen.width-width;
        int x=right-(int)Math.round((screen.width-width)*progress);
        int base=screen.y+Math.min(105,screen.height/5);
        int y=base+(int)Math.round(9*Math.sin(progress*Math.PI*2));
        window.setLocation(x,y);
        if(!window.isVisible())window.setVisible(true);
    }

    private void schedule(long now){next=now+MIN_INTERVAL+random.nextLong(MAX_INTERVAL-MIN_INTERVAL+1);}

    private void hide(){
        if(window!=null){
            window.dispose();
            window=null;
        }
    }

    private boolean createWindow(Pup p){
        var configuration=p.frame.getGraphicsConfiguration();
        var device=configuration.getDevice();
        boolean alpha=device.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT);
        boolean shaped=device.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSPARENT);
        if(!alpha&&!shaped)return false;
        window=new JWindow(p.frame,configuration);
        window.setFocusableWindowState(false);
        window.setAutoRequestFocus(false);
        window.setAlwaysOnTop(true);
        window.setSize(SPRITE.getWidth()*SCALE,SPRITE.getHeight()*SCALE);
        if(alpha)window.setBackground(new Color(0,0,0,0));
        JPanel panel=new JPanel(){
            @Override protected void paintComponent(Graphics raw){
                Graphics2D g=(Graphics2D)raw.create();
                g.setComposite(AlphaComposite.Src);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                g.drawImage(SPRITE,0,0,getWidth(),getHeight(),null);
                g.dispose();
            }
        };
        panel.setOpaque(false);
        window.setContentPane(panel);
        if(shaped)window.setShape(silhouette());
        return true;
    }

    private static Area silhouette(){
        Area shape=new Area();
        for(int y=0;y<SPRITE.getHeight();y++){
            int x=0;
            while(x<SPRITE.getWidth()){
                int start=x;
                while(x<SPRITE.getWidth()&&(SPRITE.getRGB(x,y)>>>24)>0)x++;
                if(x>start)shape.add(new Area(new Rectangle(start*SCALE,y*SCALE,(x-start)*SCALE,SCALE)));
                else x++;
            }
        }
        return shape;
    }

    static BufferedImage drawSprite(){
        var image=new BufferedImage(69,27,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=image.createGraphics();
        Color dark=new Color(92,46,46),red=new Color(172,53,64);
        Color cream=new Color(255,237,207),gold=new Color(231,166,91);
        deer(g,1,2,dark);
        deer(g,18,5,dark);
        g.setColor(gold);g.drawLine(6,12,46,15);g.drawLine(21,15,46,16);
        g.setColor(dark);g.fillRect(48,10,12,10);g.fillRect(45,17,17,5);
        g.setColor(red);g.fillRect(48,11,10,8);g.fillRect(46,15,6,3);
        g.setColor(cream);g.fillRect(45,15,2,3);g.fillRect(47,8,6,5);g.fillRect(48,11,6,2);
        g.setColor(new Color(234,177,144));g.fillRect(47,7,5,3);
        g.setColor(dark);g.fillRect(47,8,1,1);
        g.setColor(red);
        g.fillPolygon(new int[]{46,48,53,57,55,51,46},new int[]{6,3,1,4,5,5,7},7);
        g.setColor(cream);g.fillRect(46,6,8,1);g.fillRect(55,3,3,3);
        g.setColor(new Color(82,131,98));g.fillRect(60,12,6,7);g.fillRect(59,15,8,5);
        g.setColor(dark);
        g.fillPolygon(new int[]{42,49,65,67,67,63,48,44},new int[]{16,19,19,15,20,23,23,21},8);
        g.setColor(red);
        g.fillPolygon(new int[]{43,49,65,66,65,62,49,45},new int[]{17,20,20,17,20,22,22,21},8);
        g.setColor(gold);g.drawLine(49,21,63,21);g.drawLine(46,24,64,24);
        g.drawLine(45,25,67,25);g.drawLine(43,23,45,25);g.drawLine(49,22,49,24);g.drawLine(63,22,63,24);
        g.dispose();
        return image;
    }

    private static void deer(Graphics2D g,int x,int y,Color dark){
        g.translate(x,y);
        g.setColor(dark);
        g.drawLine(3,7,3,2);g.drawLine(3,3,1,1);g.drawLine(3,4,5,2);
        g.drawLine(6,7,7,3);g.drawLine(7,5,10,3);
        g.setColor(new Color(133,75,56));
        g.fillRect(4,7,4,7);g.fillRect(1,9,6,3);g.fillRect(6,12,9,6);
        g.drawLine(13,16,16,12);g.drawLine(8,17,4,21);g.drawLine(9,17,11,21);
        g.drawLine(13,17,16,20);
        g.setColor(new Color(195,130,85));g.fillRect(8,12,6,3);g.fillRect(2,8,4,2);
        g.setColor(dark);g.fillRect(4,9,1,1);g.fillRect(1,10,1,1);
        g.setColor(new Color(188,58,62));g.fillRect(5,12,3,1);
        g.translate(-x,-y);
    }
}
