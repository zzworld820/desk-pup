import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public class DayTransitionTest {
    private static final long MIDPOINT=DayTransition.DURATION_NANOS/2;

    public static void main(String[] args){
        DayTransition.Period[] periods=DayTransition.Period.values();
        int[] starts={6,7,12,14,18,19};
        Set<Integer> renderedFrames=new HashSet<>();
        for(int i=0;i<starts.length;i++){
            LocalTime boundary=LocalTime.of(starts[i],0);
            LocalTime before=boundary.minusNanos(1);
            DayTransition.Period previous=periods[(i+periods.length-1)%periods.length];
            check(DayTransition.periodAt(before)==previous,"period before "+boundary);
            check(DayTransition.periodAt(boundary)==periods[i],"period at "+boundary);

            DayTransition transition=new DayTransition();
            transition.update(before,0);
            check(blank(frame(transition,MIDPOINT)),"startup animation");
            transition.update(boundary,MIDPOINT);
            int[] middle=frame(transition,2*MIDPOINT);
            check(!blank(middle),"empty transition into "+periods[i]);
            check(renderedFrames.add(Arrays.hashCode(middle)),"duplicate animation frame");
            check(!Arrays.equals(middle,frame(transition,MIDPOINT+MIDPOINT/2)),
                    "static animation into "+periods[i]);
            transition.update(boundary.plusSeconds(2),MIDPOINT+2_000_000_000L);
            check(blank(frame(transition,3*MIDPOINT)),"transition replayed in same period");
        }

        DayTransition night=new DayTransition();
        night.update(LocalTime.MAX,0);
        night.update(LocalTime.MIDNIGHT,1_000_000_000L);
        check(blank(frame(night,1_000_000_000L+MIDPOINT)),"midnight replayed night");
        System.out.println("DayTransitionTest passed");
    }

    private static int[] frame(DayTransition transition,long time){
        BufferedImage image=new BufferedImage(160,140,BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics=image.createGraphics();
        transition.paint(graphics,time);
        graphics.dispose();
        return image.getRGB(0,0,160,140,null,0,160);
    }

    private static boolean blank(int[] frame){
        return Arrays.stream(frame).allMatch(pixel->pixel==0);
    }

    private static void check(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
    }
}
