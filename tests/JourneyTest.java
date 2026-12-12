import java.awt.image.BufferedImage;
import java.time.LocalTime;
import java.util.*;

public class JourneyTest {
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception{
        check(TravelRoutes.area("Xi’an")==TravelRoutes.Area.URBAN,"pinyin");
        check(TravelRoutes.area("深圳市")==TravelRoutes.Area.URBAN,"urban");
        check(TravelRoutes.area("龙胜县")==TravelRoutes.Area.RURAL,"county");
        check(TravelRoutes.area("unknown")==TravelRoutes.Area.UNKNOWN,"ambiguous");
        check(TravelRoutes.area(null)==TravelRoutes.Area.UNKNOWN,"no location");
        for(var area:TravelRoutes.Area.values()){
            var random=new Random(1234);
            int cities=0;
            int[] hits=new int[14];
            for(int i=0;i<28000;i++){
                var route=TravelRoutes.choose(random,area);
                if(route.city())cities++;
                hits[route.number==0?(route==LongActivities.HikeScene.VILLAGE?13:0):route.number]++;
            }
            for(int count:hits)check(count>0 && (area!=TravelRoutes.Area.UNKNOWN || Math.abs(count-2000)<200),"route coverage");
            double expected=switch(area){case URBAN->.3;case RURAL->.7;case UNKNOWN->6./14;};
            check(Math.abs(cities/28000.-expected)<.015,"weight "+area);
        }
        var pet=new Pup();
        var h=pet.longActivity;
        var field=LongActivities.class.getDeclaredField("guests");
        field.setAccessible(true);
        var guests=(TrailGuests)field.get(h);
        var buffer=new BufferedImage(720,366,BufferedImage.TYPE_INT_ARGB);
        var g=buffer.createGraphics();
        Set<Integer> colors=new HashSet<>();
        for(var route:LongActivities.HikeScene.values()){
            h.startHiking(pet,route,LocalTime.NOON,null,false);
            check(pet.speech.isEmpty(),"no scene caption "+route);
            var overlay=new BufferedImage(720,366,BufferedImage.TYPE_INT_ARGB);
            var controls=overlay.createGraphics();
            h.paintControls(controls,720,366,null);
            check(overlay.getRGB(35,65)==0,"no hint at rest");
            h.paintControls(controls,720,366,new java.awt.Point(350,170));
            check(overlay.getRGB(35,65)!=0,"hint on hover");
            controls.dispose();
            long now=System.nanoTime();
            h.paintBehind(g,720,366,3,now+1_000_000_000L,LocalTime.NOON,null);
            if(route.number>0)colors.add(buffer.getRGB(307,122));
            for(int i=1;i<=1500;i++)h.stepFrame(now+i*80_000_000L);
            h.requestSmoothExit();
            check(h.stepFrame(now+121_000_000_000L),"exit "+route);
        }
        check(colors.size()==12,"12 distinct landscapes");
        for(var kind:TrailGuests.Kind.values()){
            h.startHiking(pet,LongActivities.HikeScene.GUILIN,LocalTime.NOON,null,false);
            guests.begin(kind);
            boolean clicked=false;
            for(int i=0;i<550 && guests.active()!=null;i++){
                guests.advance(.06,1,true);
                if(clicked || !guests.contains(270,kind.flies()?69:kind.floats()?116:153))continue;
                int x=460;
                for(int y=43;y<354;y++){
                    var hit=h.targetAt(x,y,720,366);
                    if(hit.target()!=LongActivities.TrailTarget.GUEST)continue;
                    h.clickTarget(pet,hit,x,y);
                    check(guests.reacting() && pet.speech.isEmpty() && !h.isSprinting(),"reaction "+kind);
                    guests.advance(.08,1,true);
                    guests.paint(g,700,316);
                    clicked=true;
                    break;
                }
            }
            check(clicked && guests.active()==null,"click and leave "+kind);
        }
        g.dispose();
        System.out.println("PASS 14 routes, 12 new panoramas, 16 guests, 84,000 weighted choices");
    }
}
