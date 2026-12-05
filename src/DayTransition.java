import java.awt.*;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.time.LocalTime;

final class DayTransition {
    enum Period {
        SUNRISE(6,0xff9a64), MORNING(7,0xffbe47), NOON(12,0xffd23f),
        AFTERNOON(14,0xebaa57), SUNSET(18,0xe88172), NIGHT(19,0xa5a3f0);

        final int startHour;
        final Color color;

        Period(int startHour,int rgb){
            this.startHour=startHour;
            this.color=new Color(rgb);
        }
    }

    static final long DURATION_NANOS=2_600_000_000L;
    private static final Period[] PERIODS=Period.values();
    private Period period;
    private long changedAt;
    private boolean changed;

    static Period periodAt(LocalTime time){
        for(int i=PERIODS.length-1;i>=0;i--){
            if(time.getHour()>=PERIODS[i].startHour)return PERIODS[i];
        }
        return Period.NIGHT;
    }

    void update(LocalTime time,long now){
        Period next=periodAt(time);
        if(period!=null&&next!=period){
            changed=true;
            changedAt=now;
        }
        period=next;
    }

    void paint(Graphics2D base,long now){
        long elapsed=now-changedAt;
        if(!changed||elapsed<0||elapsed>=DURATION_NANOS)return;

        double progress=elapsed/(double)DURATION_NANOS;
        double movement=progress*progress*(3-2*progress);
        double fade=Math.min(1,Math.min(progress/.16,(1-progress)/.30));
        Graphics2D g=(Graphics2D)base.create();
        g.translate(130,24);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        AlphaComposite baseComposite=(AlphaComposite)g.getComposite();
        g.setComposite(baseComposite.derive((float)(baseComposite.getAlpha()*fade)));
        g.setStroke(new BasicStroke(1.5f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.setColor(period.color);

        switch(period){
            case SUNRISE -> horizon(g,9-20*movement);
            case MORNING -> sun(g,0,5-9*movement,6,6,0);
            case NOON -> sun(g,0,0,7,12,movement*Math.PI/3);
            case AFTERNOON -> {
                sun(g,5-10*movement,-2,5.5,4,Math.PI/4);
                g.draw(new Line2D.Double(-12,8,4,8));
                g.draw(new Line2D.Double(-6,12,10,12));
            }
            case SUNSET -> horizon(g,9-20*(1-movement));
            case NIGHT -> {
                double y=1-8*movement;
                Area moon=new Area(new Ellipse2D.Double(-11,y,15,15));
                moon.subtract(new Area(new Ellipse2D.Double(-6,y-3,14,14)));
                g.fill(moon);
                star(g,7,-6,2+1.4*Math.sin(Math.PI*progress));
                star(g,13,2,1.7);
            }
        }
        g.dispose();
    }

    private static void horizon(Graphics2D g,double y){
        Graphics2D sky=(Graphics2D)g.create();
        sky.clipRect(-16,-19,32,25);
        sky.fill(new Ellipse2D.Double(-7,y-7,14,14));
        sky.dispose();
        g.draw(new Line2D.Double(-13,6,13,6));
        g.draw(new Line2D.Double(-7,10,7,10));
    }

    private static void sun(Graphics2D g,double x,double y,double radius,int rays,double rotation){
        g.fill(new Ellipse2D.Double(x-radius,y-radius,radius*2,radius*2));
        for(int i=0;i<rays;i++){
            double angle=rotation+2*Math.PI*i/rays;
            double dx=Math.cos(angle),dy=Math.sin(angle);
            g.draw(new Line2D.Double(x+dx*(radius+2.5),y+dy*(radius+2.5),
                    x+dx*(radius+5),y+dy*(radius+5)));
        }
    }

    private static void star(Graphics2D g,double x,double y,double radius){
        g.draw(new Line2D.Double(x-radius,y,x+radius,y));
        g.draw(new Line2D.Double(x,y-radius,x,y+radius));
    }
}
