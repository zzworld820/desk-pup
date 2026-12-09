import java.awt.Rectangle;
import java.util.List;

public class DesktopRaceTest {
    static void check(boolean yes, String reason) {
        if (!yes) throw new AssertionError(reason);
    }

    public static void main(String[] args) {
        Rectangle screen = new Rectangle(0, 0, 1280, 800);
        Rectangle work = new Rectangle(0, 25, 1280, 715);
        Rectangle menuBar = new Rectangle(0, 0, 1280, 25);
        var dock = new DesktopTrack.Platform(new Rectangle(240, 740, 800, 60), "Dock 加速带", true, 1);
        var boulder = new DesktopTrack.Boulder(new Rectangle(400, 380, 56, 56), "需求文档.pdf", false);
        var folder = new DesktopTrack.Boulder(new Rectangle(300, 500, 56, 56), "摸鱼资料", true);
        // Front-to-back overlapping windows -> assignTiers puts front window at Tier 2, rear at Tier 1
        var rawPlatforms = List.of(
                new DesktopTrack.Platform(new Rectangle(760, 260, 300, 220), "浏览器", false, 1),
                new DesktopTrack.Platform(new Rectangle(620, 300, 340, 220), "终端", false, 1));
        var tiered = DesktopTrack.assignTiers(rawPlatforms);
        var backStep = tiered.get(0);
        var frontStep = tiered.get(1);
        check(backStep.tier() == 1 && frontStep.tier() == 2, "叠在前面的窗口层数应高于后面的窗口");

        var track = new DesktopTrack.Snapshot(screen, work, menuBar, dock, List.of(boulder, folder), tiered);

        // 1. Driving into screen edge at high speed bounces back and stuns
        var edgeEngine = new DesktopRace.Engine(track, 100, 200);
        var in = new DesktopRace.Input();
        in.left = true;
        double now = 0;
        for (int i = 0; i < 40; i++) { now += 0.02; edgeEngine.step(0.02, now, in); }
        check(edgeEngine.stunned(now), "高速撞屏幕边缘应进入击晕状态");
        check(edgeEngine.vx > 0, "撞到左边屏幕应向右反弹");

        // 2. Drift charge + release triggers turbo boost
        var driftEngine = new DesktopRace.Engine(track, 200, 620);
        in = new DesktopRace.Input();
        in.right = true;
        now = 0;
        for (int i = 0; i < 25; i++) { now += 0.02; driftEngine.step(0.02, now, in); }
        in.drift = true;
        in.down = true;
        for (int i = 0; i < 25; i++) { now += 0.02; driftEngine.step(0.02, now, in); }
        check(driftEngine.driftCharge >= 0.35, "按住 Shift 漂移应累积能量");
        in.drift = false;
        now += 0.02;
        driftEngine.step(0.02, now, in);
        check(now < driftEngine.boostUntil, "松开漂移应触发漂移小喷加速");

        // 3. Running into boulder without jumping crashes & records rockHitAt; stomp-bounce vaults higher
        var crashEngine = new DesktopRace.Engine(track, 320, 408);
        in = new DesktopRace.Input();
        in.right = true;
        now = 0;
        for (int i = 0; i < 35; i++) { now += 0.02; crashEngine.step(0.02, now, in); }
        check(crashEngine.stunned(now) && crashEngine.rockHitAt.containsKey(boulder), "不跳直撞文件石头应被撞晕且石头震动");

        var stompEngine = new DesktopRace.Engine(track, 428, 408);
        stompEngine.z = 22;
        stompEngine.vz = -60;
        stompEngine.step(0.02, 1.0, new DesktopRace.Input());
        check(stompEngine.vz > 400 && stompEngine.clearedCount >= 1, "降落踩到石头顶部应触发借力高跳");

        // 4. Tier 1 -> Tier 2 stacked window jumping
        var tierEngine = new DesktopRace.Engine(track, 540, 400);
        in = new DesktopRace.Input();
        in.right = true;
        now = 0;
        for (int i = 0; i < 12; i++) { now += 0.02; tierEngine.step(0.02, now, in); }
        in.jumpPressed = true;
        for (int i = 0; i < 30; i++) { now += 0.02; tierEngine.step(0.02, now, in); }
        check(tierEngine.activePlatform == backStep && tierEngine.z == DesktopRace.STEP_HEIGHT, "起跳应先落到 1 层窗口上");

        // Drive across 1层 into 2层 edge without jumping -> blocked; jump -> lands on 2层
        for (int i = 0; i < 22; i++) { now += 0.02; tierEngine.step(0.02, now, in); }
        check(tierEngine.activePlatform == backStep && tierEngine.x < frontStep.bounds().x, "1层窗口上不跳应被前面的 2层窗口边挡住");
        in.jumpPressed = true;
        for (int i = 0; i < 35; i++) { now += 0.02; tierEngine.step(0.02, now, in); }
        check(tierEngine.activePlatform == frontStep && tierEngine.z == DesktopRace.STEP_HEIGHT * 2, "在 1层再起跳应能落到 2层窗口上");

        // 5. Menu bar zipline catch and clean drop-off (must not re-catch!)
        var zipEngine = new DesktopRace.Engine(track, 500, 45);
        zipEngine.z = 56;
        zipEngine.vz = 100;
        in = new DesktopRace.Input();
        zipEngine.step(0.02, 1.0, in);
        check(zipEngine.hangingMenu, "高跳靠近菜单栏应抓住滑索");
        in.jumpPressed = true;
        zipEngine.step(0.02, 1.02, in);
        check(!zipEngine.hangingMenu, "按空格应脱离菜单栏滑索");
        for (int i = 0; i < 15; i++) zipEngine.step(0.02, 1.04 + i * 0.02, new DesktopRace.Input());
        check(!zipEngine.hangingMenu, "松手跳下后不应立刻重新粘回菜单栏");

        System.out.println("DesktopRaceTest passed");
    }
}
