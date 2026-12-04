import java.time.LocalDate;
import java.time.MonthDay;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.function.IntFunction;

/** A recurring festival, whose observed date can vary from year to year. */
record FestivalWindow(IntFunction<LocalDate> dateInYear) {
    private static final int DAYS_BEFORE=20;
    private static final int DAYS_AFTER=10;

    FestivalWindow {
        Objects.requireNonNull(dateInYear);
    }

    static FestivalWindow fixed(MonthDay day){
        return new FestivalWindow(day::atYear);
    }

    int distance(LocalDate day){
        int distance=Integer.MAX_VALUE;
        int year=day.getYear();
        // An early-January festival can start in December, and vice versa.
        for(int festivalYear=year-1;festivalYear<=year+1;festivalYear++){
            LocalDate festival=dateInYear.apply(festivalYear);
            long offset=ChronoUnit.DAYS.between(festival,day);
            if(offset>=-DAYS_BEFORE && offset<=DAYS_AFTER){
                distance=Math.min(distance,(int)Math.abs(offset));
            }
        }
        return distance;
    }
}
