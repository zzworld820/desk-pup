import java.awt.*;
import java.time.LocalDate;
import java.time.MonthDay;

enum Christmas {
    AUTO("随日期开启"), ON("一直开启"), OFF("关闭");

    private static final FestivalWindow WINDOW=FestivalWindow.fixed(MonthDay.of(12,25));
    final String label;
    Christmas(String label){this.label=label;}

    static Christmas saved(String value){
        if(value!=null){
            for(Christmas mode:values())if(mode.name().equals(value))return mode;
        }
        return AUTO;
    }

    boolean enabled(LocalDate date){
        return this==ON || this==AUTO && WINDOW.includes(date);
    }

    static void hat(Graphics2D g){
        g.setColor(new Color(98,42,49));
        g.fillPolygon(new int[]{11,13,18,22,28,31,36,35,27,23,18,11},
                new int[]{11,6,3,1,2,4,4,7,7,11,14,14},12);
        g.setColor(new Color(194,53,66));
        g.fillPolygon(new int[]{12,15,18,22,27,30,34,29,25,21,17,12},
                new int[]{11,7,4,2,3,5,5,6,7,11,13,13},12);
        g.setColor(new Color(235,104,103));
        g.fillPolygon(new int[]{15,18,22,26,23,19,16},new int[]{9,5,3,3,5,6,10},7);
        g.setColor(new Color(112,86,72));
        g.fillPolygon(new int[]{10,16,21,24,24,19,14,9},new int[]{12,11,10,11,14,16,17,16},8);
        g.setColor(new Color(255,246,225));
        g.fillPolygon(new int[]{10,15,21,23,23,19,14,10},new int[]{13,12,11,11,14,15,16,15},8);
        g.setColor(new Color(255,239,214));g.fillRect(34,3,4,5);g.fillRect(33,4,6,3);
        g.setColor(new Color(246,200,189));g.fillRect(35,7,3,1);
    }

}
