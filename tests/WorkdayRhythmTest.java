import java.time.*;
import java.util.*;

public class WorkdayRhythmTest {
    static void check(boolean yes, String reason) {
        if (!yes) throw new AssertionError(reason);
    }

    public static void main(String[] args) {
        Pup pet = new Pup();
        pet.uid = "test";
        pet.title = "馒头";
        pet.data.setProperty("offWorkTime", "18:00");
        pet.data.setProperty("hydrateMinutes", "45");

        LocalDate today = LocalDate.of(2026, 12, 9);
        check(WorkdayRhythm.countdownText(pet, LocalTime.of(17, 52)).contains("8 分钟"), "10 分钟内应显示倒计时分钟数");
        check(WorkdayRhythm.countdownText(pet, LocalTime.of(18, 5)).contains("已到下班时间"), "下班后应提示已到下班时间");

        WorkdayRhythm rhythm = new WorkdayRhythm();
        check(rhythm.second(pet, today, LocalTime.of(17, 52), true, false), "距下班 <= 10 分钟应触发一次提醒");
        check(pet.action == Action.HOP, "距下班 10 分钟应蹦跶");
        check(!rhythm.second(pet, today, LocalTime.of(17, 53), true, false), "同一天不应重复触发 10 分钟提醒");
        check(rhythm.second(pet, today, LocalTime.of(18, 0), true, false), "到下班时间应触发下班庆祝");
        check(pet.action == Action.VICTORY_BALL, "下班时间应触发庆祝动作");

        pet.data.setProperty("offWorkTime", "off");
        check(WorkdayRhythm.countdownText(pet, LocalTime.of(17, 52)).contains("已关闭"), "off 应关闭倒计时");

        WorkdayRhythm hydrate = new WorkdayRhythm();
        for (int i = 0; i < 45 * 60 - 1; i++) {
            check(!hydrate.second(pet, today, LocalTime.of(14, 0), true, false), "未满间隔不应提前提醒喝水");
        }
        check(hydrate.second(pet, today, LocalTime.of(14, 45), true, false), "久坐满 45 分钟应触发喝水伸懒腰提醒");
        check(pet.action == Action.STRETCH, "久坐提醒应伸懒腰");

        SoundEffects.setEnabled(false);
        SoundEffects.play(SoundEffects.Clip.CHIME);
        System.out.println("WorkdayRhythmTest passed");
    }
}
