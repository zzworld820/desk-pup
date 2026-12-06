import java.awt.Color;
import java.awt.Graphics2D;

final class ChristmasSnow {
    private record Flake(double x,double top,double fall,double speed,double phase,int size) {}

    // Side paths stay within the existing pet window shape and below the speech bubble.
    private static final Flake[] FLAKES={
        new Flake(47,52,103,11,1,2),
        new Flake(61,46,96,15,7,3),
        new Flake(55,64,101,13,4,1),
        new Flake(181,47,109,12,3,2),
        new Flake(194,58,105,16,6,1),
        new Flake(186,54,112,10,8,3)
    };

    static void paint(Graphics2D graphics,FestivalTheme theme,double seconds){
        if(theme!=FestivalTheme.CHRISTMAS)return;
        for(Flake flake:FLAKES){
            double elapsed=seconds+flake.phase;
            double progress=(elapsed*flake.speed%flake.fall)/flake.fall;
            double fade=Math.min(1,Math.min(progress,1-progress)*7);
            int x=(int)Math.round(flake.x+4*Math.sin(elapsed*1.15));
            int y=(int)Math.round(flake.top+progress*flake.fall);
            int alpha=(int)(fade*195);
            graphics.setColor(new Color(141,179,193,alpha*2/3));
            graphics.fillOval(x-flake.size/2-1,y-flake.size/2-1,flake.size+2,flake.size+2);
            graphics.setColor(new Color(244,251,255,alpha));
            graphics.fillOval(x-flake.size/2,y-flake.size/2,flake.size,flake.size);
        }
    }
}
