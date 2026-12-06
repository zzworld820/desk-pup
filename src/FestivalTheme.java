import java.awt.Graphics2D;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import java.util.function.Consumer;

record FestivalTheme(FestivalWindow window, Consumer<Graphics2D> headwear,
                     String homeIcon,Consumer<Graphics2D> homeBadge) {
    static final FestivalTheme NONE = new FestivalTheme(null,g -> {},"ordinary",g -> {});
    static final FestivalTheme CHRISTMAS =
            new FestivalTheme(FestivalWindow.fixed(MonthDay.of(12,25)),Christmas::hat,
                    "christmas",HomeIcon::christmasBadge);
    private static final List<FestivalTheme> CALENDAR = List.of(CHRISTMAS);

    static FestivalTheme forDate(LocalDate day) {
        return select(day,CALENDAR);
    }

    static FestivalTheme select(LocalDate day,List<FestivalTheme> calendar) {
        FestivalTheme active=NONE;
        int nearest=Integer.MAX_VALUE;
        for(FestivalTheme theme:calendar){
            int distance=theme.window.distance(day);
            if(distance<nearest){
                active=theme;
                nearest=distance;
            }
        }
        return active;
    }
}
