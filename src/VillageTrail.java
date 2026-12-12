import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;

/** Empty village scenery. Moving pets, people and traffic are painted separately. */
final class VillageTrail {
    private static final BufferedImage LANDSCAPE = load();

    private static BufferedImage load() {
        try (var stream = VillageTrail.class.getResourceAsStream("/village-trail.png")) {
            return ImageIO.read(stream);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void band(Graphics2D g, double offset, int top, int bottom) {
        int width = LANDSCAPE.getWidth();
        int scroll = (int)offset;
        int tile = scroll / width;
        for (int x = -(scroll % width); x < AlpineTrail.W; x += width, tile++) {
            boolean reverse = (tile & 1) != 0;
            g.drawImage(LANDSCAPE, x, top, x+width, bottom,
                    reverse ? width : 0, top, reverse ? 0 : width, bottom, null);
        }
    }

    static void paint(Graphics2D g,double distance,double seconds,int light,boolean cloudy) {
        band(g,distance*.18,0,134);
        band(g,distance*.47,134,151);
        band(g,distance,151,167);
        band(g,distance*1.08,167,AlpineTrail.H);
        for(int i=0;i<11;i++){
            int x=Math.floorMod((int)(i*93+seconds*9-distance*.26+4*Math.sin(seconds+i)),AlpineTrail.W);
            int y=(int)((i*39+seconds*(6+i%3))%153);
            g.setColor(i%2==0?new Color(255,193,196):new Color(235,157,174));
            g.fillRect(x,y,2,1);
        }
        for(int i=0;i<18;i++){
            int x=Math.floorMod((int)(i*37-distance*1.08+seconds*3),AlpineTrail.W);
            g.setColor(new Color(255,213,184,75));
            g.fillRect(x,176+i%9,2+i%4,1);
        }
        if(light==2 || cloudy){
            g.setColor(light==2?new Color(20,34,69,132):new Color(72,85,99,45));
            g.fillRect(0,0,AlpineTrail.W,AlpineTrail.H);
        }
    }
}
