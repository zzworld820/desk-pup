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
        var dock = new DesktopTrack.Platform(new Rectangle(240, 740, 800, 60), "Dock 加速带", true);
        var boulder = new DesktopTrack.Boulder(new Rectangle(400, 380, 56, 56), "需求文档.pdf");
        var windowStep = new DesktopTrack.Platform(new Rectangle(620, 300, 340, 220), "浏览器", false);
        var track = new DesktopTrack.Snapshot(screen, work, menuBar, dock, List.of(boulder), List.of(windowStep));

        // 1. Driving into screen edge at high speed bounces back and stuns
        var edgeEngine = new DesktopRace.Engine(track, 100, 200);
        var in = new DesktopRace.Input();
        in.left = true;
        double now = 0;
        for (int i = 0; i < 40; i++) {
            now += 0.02;
            edgeEngine.step(0.02, now, in);
        }
        check(edgeEngine.stunned(now), "高速撞屏幕边缘应进入击晕状态");
        check(edgeEngine.vx > 0, "撞到左边屏幕应向右反弹");

        // 2. Drift charge + release triggers turbo boost
        var driftEngine = new DesktopRace.Engine(track, 200, 500);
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

        // 3. Running into desktop boulder without jumping crashes & stuns; jumping over clears it
        var crashEngine = new DesktopRace.Engine(track, 320, 408);
        in = new DesktopRace.Input();
        in.right = true;
        now = 0;
        for (int i = 0; i < 35; i++) { now += 0.02; crashEngine.step(0.02, now, in); }
        check(crashEngine.stunned(now), "不跳直撞桌面文件石头应被撞晕");

        var jumpEngine = new DesktopRace.Engine(track, 310, 408);
        in = new DesktopRace.Input();
        in.right = true;
        now = 0;
        for (int i = 0; i < 12; i++) { now += 0.02; jumpEngine.step(0.02, now, in); }
        in.jumpPressed = true;
        for (int i = 0; i < 28; i++) { now += 0.02; jumpEngine.step(0.02, now, in); }
        check(jumpEngine.clearedCount >= 1 && !jumpEngine.stunned(now), "按空格起跳应能飞跃桌面文件石头");

        // 4. Window step blocks ground approach, jumping lands on top of the window platform
        var stepBlocked = new DesktopRace.Engine(track, 540, 400);
        in = new DesktopRace.Input();
        in.right = true;
        now = 0;
        for (int i = 0; i < 30; i++) { now += 0.02; stepBlocked.step(0.02, now, in); }
        check(stepBlocked.activePlatform == null && stepBlocked.x < windowStep.bounds().x, "不跳时应被窗口台阶挡在外面");

        var stepJump = new DesktopRace.Engine(track, 535, 400);
        in = new DesktopRace.Input();
        in.right = true;
        now = 0;
        for (int i = 0; i < 12; i++) { now += 0.02; stepJump.step(0.02, now, in); }
        in.jumpPressed = true;
        for (int i = 0; i < 30; i++) { now += 0.02; stepJump.step(0.02, now, in); }
        check(stepJump.activePlatform == windowStep && stepJump.z == DesktopRace.STEP_HEIGHT, "起跳后应落在窗口高台上");

        System.out.println("DesktopRaceTest passed");
    }
}
