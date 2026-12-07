import java.time.LocalDate;

public class CompanionshipTest {
    public static void main(String[] args){
        LocalDate today=LocalDate.of(2026,12,7);
        Pup fresh=new Pup();
        fresh.initializeCompanionship(today);
        check(fresh.companionshipDay(today)==1,"the first day counts as day one");
        check(fresh.companionshipDay(today.plusDays(3))==4,"offline calendar days count");
        check(fresh.companionshipDay(today.minusDays(1))==1,"clock rollback never produces day zero");

        Pup old=new Pup();
        old.data.setProperty("mealDay","2026-12-03");
        old.data.setProperty("forageDay","2026-12-01");
        old.initializeCompanionship(today);
        check(old.companionshipDay(today)==7,"use the earliest saved activity for existing pets");

        Pup reopened=new Pup();
        reopened.data.putAll(old.data);
        reopened.data.setProperty("mealDay","2026-12-08");
        reopened.data.setProperty("forageDay","2026-12-05");
        reopened.initializeCompanionship(today.plusDays(1));
        check(reopened.companionshipDay(today.plusDays(1))==8,"the saved start survives later meals and restarts");

        Pup unknown=new Pup();
        unknown.data.setProperty("mealDay","invalid");
        unknown.data.setProperty("forageDay","2028-01-01");
        unknown.initializeCompanionship(today);
        check(unknown.companionshipDay(today)==1,"invalid or future records should fall back to today");
        System.out.println("CompanionshipTest passed");
    }

    private static void check(boolean condition,String reason){
        if(!condition)throw new AssertionError(reason);
    }
}
