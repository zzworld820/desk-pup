import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import javax.swing.*;

/**
 * Full-screen transparent 2.5D desktop racing & drifting mode:
 * desktop files are boulders, open windows are raised steps, Dock is a boost bridge,
 * and the top Menu Bar is a grab-able zipline.
 */
final class DesktopRace {
    static final boolean ENABLED = false;
    static final double STEP_HEIGHT = 28;
    private static final double RADIUS = 18;

    static final class Input {
        boolean up, down, left, right, drift;
        boolean jumpPressed;
    }

    private record Skid(double x, double y, double born, boolean boost) {}
    private static final class Dust {
        double x, y;
        final double vx, vy, born;
        final Color color;
        Dust(double x, double y, double vx, double vy, double born, Color color) {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy; this.born = born; this.color = color;
        }
    }
    private record Callout(String text, double x, double y, double born, Color color) {}

    /** Pure simulation state — kept independent of Swing windows so physics and collisions are unit-tested. */
    static final class Engine {
        final DesktopTrack.Snapshot track;
        double x, y, vx, vy, z, vz;
        double heading; // radians
        int look = 1;
        double driftCharge;
        double boostUntil, stunUntil, shakeUntil, menuCooldownUntil;
        boolean hangingMenu;
        DesktopTrack.Platform activePlatform;
        int clearedCount;
        final Set<DesktopTrack.Boulder> clearedThisJump = new HashSet<>();
        final Map<DesktopTrack.Boulder, Double> rockHitAt = new HashMap<>();
        final Map<DesktopTrack.Boulder, Double> rockGrazeAt = new HashMap<>();
        final List<Skid> skids = new ArrayList<>();
        final List<Dust> dusts = new ArrayList<>();
        final List<Callout> callouts = new ArrayList<>();
        private final Random rng = new Random();
        private double nextSkidAt;
        private DesktopTrack.Platform lastBumped;
        private double lastBumpAt = -10;

        Engine(DesktopTrack.Snapshot track, double startX, double startY) {
            this.track = track;
            this.x = Math.max(track.work().x + 30, Math.min(track.work().x + track.work().width - 30, startX));
            this.y = Math.max(track.work().y + 30, Math.min(track.work().y + track.work().height - 30, startY));
        }

        double speed() { return Math.hypot(vx, vy); }

        double surfaceHeight() { return activePlatform != null ? activePlatform.tier() * STEP_HEIGHT : 0; }

        boolean stunned(double now) { return now < stunUntil; }

        void step(double dt, double now, Input in) {
            skids.removeIf(s -> now - s.born > 1.8);
            dusts.removeIf(d -> now - d.born > 0.55);
            callouts.removeIf(c -> now - c.born > 1.1);
            for (Dust d : dusts) {
                d.x += d.vx * dt;
                d.y += d.vy * dt;
            }

            if (hangingMenu) {
                stepMenuZipline(dt, now, in);
                return;
            }

            boolean isStunned = stunned(now);
            double ix = (in.right ? 1 : 0) - (in.left ? 1 : 0);
            double iy = (in.down ? 1 : 0) - (in.up ? 1 : 0);
            double ilen = Math.hypot(ix, iy);
            if (ilen > 0) { ix /= ilen; iy /= ilen; }

            boolean boosting = now < boostUntil;
            boolean onDock = activePlatform != null && activePlatform.dock();
            double maxSpd = (boosting ? 650 : 470) * (onDock ? 1.32 : 1.0);
            double accel = (boosting ? 1350 : 980) * (onDock ? 1.25 : 1.0);

            if (!isStunned && ilen > 0) {
                if (ix != 0) look = ix > 0 ? 1 : -1;
                double targetAngle = Math.atan2(iy, ix);
                boolean sliding = in.drift && speed() > 130;
                if (sliding) {
                    // Drift: keep sideways momentum while turning heading aggressively
                    vx += ix * accel * 0.72 * dt;
                    vy += iy * accel * 0.72 * dt;
                    heading = lerpAngle(heading, targetAngle, Math.min(1, dt * 10));
                    driftCharge += dt;
                    if (now >= nextSkidAt) {
                        nextSkidAt = now + 0.04;
                        skids.add(new Skid(x, y + 8, now, false));
                        dusts.add(new Dust(x + (rng.nextDouble() - 0.5) * 14, y + 6,
                                -vx * 0.15, -vy * 0.15 - 15, now, new Color(250, 245, 232)));
                    }
                } else {
                    if (driftCharge >= 0.35) {
                        boostUntil = now + 0.68;
                        callouts.add(new Callout(I18n.t("漂移小喷！"), x, y - z - 55, now, new Color(214, 128, 36)));
                        SoundEffects.play(SoundEffects.Clip.POP);
                    }
                    driftCharge = 0;
                    // Auto slight corner skid when reversing/cutting hard
                    double spd = speed();
                    if (spd > 230 && (vx * ix + vy * iy) / spd < 0.25 && now >= nextSkidAt) {
                        nextSkidAt = now + 0.05;
                        skids.add(new Skid(x, y + 8, now, false));
                    }
                    vx += ix * accel * dt;
                    vy += iy * accel * dt;
                    heading = lerpAngle(heading, targetAngle, Math.min(1, dt * 14));
                }
            } else {
                if (driftCharge >= 0.35 && !isStunned) {
                    boostUntil = now + 0.68;
                    callouts.add(new Callout(I18n.t("漂移小喷！"), x, y - z - 55, now, new Color(214, 128, 36)));
                }
                driftCharge = 0;
            }

            if (boosting && now >= nextSkidAt) {
                nextSkidAt = now + 0.035;
                skids.add(new Skid(x, y + 8, now, true));
            }

            // Surface friction & speed cap
            double drag = ilen == 0 || isStunned ? 4.2 : (in.drift ? 1.15 : 1.9);
            double damp = Math.exp(-drag * dt);
            vx *= damp;
            vy *= damp;
            double spd = speed();
            if (spd > maxSpd) {
                vx *= maxSpd / spd;
                vy *= maxSpd / spd;
            }

            // Jump trigger
            double floorZ = surfaceHeight();
            if (in.jumpPressed && !isStunned && z <= floorZ + 3) {
                vz = 490;
                z = Math.max(z, floorZ + 1);
                activePlatform = null;
                clearedThisJump.clear();
                SoundEffects.play(SoundEffects.Clip.POP);
                for (int i = 0; i < 6; i++) {
                    double a = i * Math.PI / 3;
                    dusts.add(new Dust(x, y + 6, Math.cos(a) * 55, Math.sin(a) * 28, now, new Color(245, 238, 220)));
                }
            }
            in.jumpPressed = false;

            double prevX = x, prevY = y;
            x += vx * dt;
            y += vy * dt;

            // Vertical motion
            if (z > floorZ || vz > 0) {
                vz -= 1280 * dt;
                z += vz * dt;
            }

            // Menu bar zipline catch when jumping high near the top of the work area
            if (track.menuBar() != null && now >= menuCooldownUntil
                    && z >= 52 && y <= track.work().y + 38 && vz > -140 && !isStunned) {
                hangingMenu = true;
                activePlatform = null;
                z = 0;
                vz = 0;
                vy = 0;
                y = track.work().y + 10;
                if (Math.abs(vx) < 220) vx = look * 280;
                callouts.add(new Callout(I18n.t("抓住滑索！按 空格 或 S 跳下"), x, y + 25, now, Cabin.MOSS));
                SoundEffects.play(SoundEffects.Clip.CLAP);
                return;
            }

            // Platform (tiered open windows + Dock) collisions & landings
            resolvePlatforms(prevX, prevY, now);

            // Re-evaluate floor after platform resolution
            floorZ = surfaceHeight();
            if (z <= floorZ) {
                if (vz < -180) {
                    for (int i = 0; i < 5; i++) {
                        double a = i * Math.PI * 0.4;
                        dusts.add(new Dust(x, y - floorZ + 6, Math.cos(a) * 45, Math.sin(a) * 20, now, new Color(242, 234, 214)));
                    }
                }
                z = floorZ;
                vz = 0;
                clearedThisJump.clear();
            }

            // Desktop file/folder boulders
            resolveBoulders(now, in.drift);

            // Screen boundary guardrails
            resolveScreenBounds(now);
        }

        private void stepMenuZipline(double dt, double now, Input in) {
            double ix = (in.right ? 1 : 0) - (in.left ? 1 : 0);
            if (ix != 0) {
                look = ix > 0 ? 1 : -1;
                vx += ix * 900 * dt;
            } else {
                vx *= Math.exp(-1.5 * dt);
            }
            vx = Math.max(-460, Math.min(460, vx));
            x += vx * dt;
            int minX = track.work().x + 28, maxX = track.work().x + track.work().width - 28;
            if (x < minX) { x = minX; vx = -vx * 0.5; }
            if (x > maxX) { x = maxX; vx = -vx * 0.5; }
            if (in.jumpPressed || in.down) {
                in.jumpPressed = false;
                hangingMenu = false;
                menuCooldownUntil = now + 0.85;
                z = 48;
                vz = -180;
                vy = 230;
                callouts.add(new Callout(I18n.t("空中跳下！"), x, y + 24, now, Cabin.INK));
                SoundEffects.play(SoundEffects.Clip.POP);
            }
        }

        private void resolvePlatforms(double prevX, double prevY, double now) {
            if (activePlatform != null && !activePlatform.bounds().contains(x, y)) {
                // Rolled off the edge — drop smoothly into air from current tier height
                activePlatform = null;
                if (vz <= 0) vz = 65;
            }
            var candidates = new ArrayList<DesktopTrack.Platform>(track.platforms());
            if (track.dock() != null) candidates.add(track.dock());
            // Check highest tiers first so overlapping front windows take priority
            candidates.sort((a, b) -> Integer.compare(b.tier(), a.tier()));
            double currentFloor = surfaceHeight();

            for (var plat : candidates) {
                if (plat == activePlatform) continue;
                Rectangle b = plat.bounds();
                boolean insideNow = x + RADIUS * 0.5 > b.x && x - RADIUS * 0.5 < b.x + b.width
                        && y + RADIUS * 0.4 > b.y && y - RADIUS * 0.4 < b.y + b.height;
                if (!insideNow) continue;

                double targetZ = plat.tier() * STEP_HEIGHT;
                if (targetZ <= currentFloor) continue; // Already standing on a higher or equal tier

                if (z >= targetZ - 6 && vz <= 20) {
                    activePlatform = plat;
                    z = targetZ;
                    vz = 0;
                    String prefix = plat.dock() ? I18n.t("冲上 ") : I18n.t("跳上 ") + plat.tier() + I18n.t("层·");
                    callouts.add(new Callout(prefix + plat.label() + "！", x, y - z - 45, now, Cabin.MOSS));
                    SoundEffects.play(SoundEffects.Clip.CLAP);
                    return;
                }
                if (z < targetZ - 6) {
                    // Hit a higher raised step wall — push back along the shallowest axis
                    double penL = (x + RADIUS * 0.5) - b.x;
                    double penR = (b.x + b.width) - (x - RADIUS * 0.5);
                    double penT = (y + RADIUS * 0.4) - b.y;
                    double penB = (b.y + b.height) - (y - RADIUS * 0.4);
                    double min = Math.min(Math.min(penL, penR), Math.min(penT, penB));
                    if (min == penL) { x = b.x - RADIUS * 0.5; vx = -Math.abs(vx) * 0.45; }
                    else if (min == penR) { x = b.x + b.width + RADIUS * 0.5; vx = Math.abs(vx) * 0.45; }
                    else if (min == penT) { y = b.y - RADIUS * 0.4; vy = -Math.abs(vy) * 0.45; }
                    else { y = b.y + b.height + RADIUS * 0.4; vy = Math.abs(vy) * 0.45; }
                    if (lastBumped != plat || now - lastBumpAt > 1.2) {
                        lastBumped = plat;
                        lastBumpAt = now;
                        callouts.add(new Callout(I18n.t("按空格跳上 ") + plat.tier() + I18n.t("层·") + plat.label() + "！",
                                x, y - z - 48, now, new Color(172, 92, 42)));
                    }
                    return;
                }
            }
        }

        private void resolveBoulders(double now, boolean drifting) {
            if (activePlatform != null) return;
            for (var rock : track.boulders()) {
                Rectangle b = rock.bounds();
                double cx = Math.max(b.x, Math.min(x, b.x + b.width));
                double cy = Math.max(b.y, Math.min(y, b.y + b.height));
                double dx = x - cx, dy = y - cy;
                double dist = Math.hypot(dx, dy);

                // Near-miss drift slalom bonus!
                if (dist >= RADIUS && dist < RADIUS + 24 && z < 16 && drifting && speed() > 170) {
                    double prevGraze = rockGrazeAt.getOrDefault(rock, -10.0);
                    if (now - prevGraze > 1.2) {
                        rockGrazeAt.put(rock, now);
                        driftCharge += 0.22;
                        callouts.add(new Callout(I18n.t("极限绕桩！"), x, y - 46, now, new Color(214, 128, 36)));
                    }
                }

                if (dist >= RADIUS) continue;

                // Stomp-bounce off the top of a boulder while descending!
                if (z >= 14 && z <= 32 && vz <= 40) {
                    vz = 530;
                    z = 33;
                    boostUntil = now + 0.45;
                    rockHitAt.put(rock, now);
                    if (clearedThisJump.add(rock)) clearedCount++;
                    callouts.add(new Callout(I18n.t("踩顶借力跳！"), x, y - z - 48, now, Cabin.MOSS));
                    SoundEffects.play(SoundEffects.Clip.POP);
                    for (int i = 0; i < 6; i++) {
                        double a = i * Math.PI / 3;
                        dusts.add(new Dust(cx, cy, Math.cos(a) * 85, Math.sin(a) * 45 - 20, now,
                                rock.folder() ? new Color(242, 188, 52) : new Color(250, 245, 232)));
                    }
                    continue;
                }

                if (z > 32) {
                    if (clearedThisJump.add(rock)) {
                        clearedCount++;
                        callouts.add(new Callout(I18n.t("飞跃 ") + rock.label() + "！", x, y - z - 48, now, Cabin.MOSS));
                        SoundEffects.play(SoundEffects.Clip.POP);
                    }
                    continue;
                }

                double nx = dist > 0.01 ? dx / dist : (vx != 0 ? -Math.signum(vx) : 0);
                double ny = dist > 0.01 ? dy / dist : (vy != 0 ? -Math.signum(vy) : -1);
                x = cx + nx * (RADIUS + 2);
                y = cy + ny * (RADIUS + 2);
                double spd = speed();
                vx = nx * Math.max(130, spd * 0.55);
                vy = ny * Math.max(130, spd * 0.55);
                rockHitAt.put(rock, now);
                if (spd > 150) {
                    stunUntil = now + 0.65;
                    shakeUntil = now + 0.22;
                    callouts.add(new Callout((rock.folder() ? I18n.t("撞散文件夹「") : I18n.t("撞到「")) + rock.label() + "」！",
                            x, y - 55, now, new Color(196, 52, 38)));
                    SoundEffects.play(SoundEffects.Clip.BONK);
                    Color[] confetti = {new Color(252, 248, 236), new Color(235, 168, 52), new Color(120, 168, 132)};
                    int count = rock.folder() ? 9 : 5;
                    for (int i = 0; i < count; i++) {
                        double a = rng.nextDouble() * Math.PI * 2;
                        double pspd = 60 + rng.nextDouble() * 90;
                        dusts.add(new Dust(cx, cy, Math.cos(a) * pspd, Math.sin(a) * pspd - 30, now,
                                confetti[i % confetti.length]));
                    }
                }
            }
        }

        private void resolveScreenBounds(double now) {
            Rectangle w = track.work();
            double minX = w.x + 28, maxX = w.x + w.width - 28;
            double minY = w.y + 32, maxY = w.y + w.height - 20;
            boolean hitEdge = false;
            double impact = 0;
            if (x < minX) { impact = Math.abs(vx); x = minX; vx = Math.abs(vx) * 0.5; hitEdge = true; }
            else if (x > maxX) { impact = Math.abs(vx); x = maxX; vx = -Math.abs(vx) * 0.5; hitEdge = true; }
            if (y < minY) { impact = Math.max(impact, Math.abs(vy)); y = minY; vy = Math.abs(vy) * 0.5; hitEdge = true; }
            else if (y > maxY) { impact = Math.max(impact, Math.abs(vy)); y = maxY; vy = -Math.abs(vy) * 0.5; hitEdge = true; }

            if (hitEdge && impact > 235 && !stunned(now)) {
                stunUntil = now + 0.75;
                shakeUntil = now + 0.24;
                driftCharge = 0;
                callouts.add(new Callout(I18n.t("DUANG！撞屏幕边晕啦！"), x, y - z - 55, now, new Color(196, 52, 38)));
                SoundEffects.play(SoundEffects.Clip.BONK);
            }
        }

        private static double lerpAngle(double a, double b, double t) {
            double diff = Math.atan2(Math.sin(b - a), Math.cos(b - a));
            return a + diff * t;
        }
    }

    private final Pup pet;
    private final Dog dog;
    private final JFrame overlay;
    private final JPanel stage;
    private final Rectangle overlayBounds;
    private final boolean directPaint;
    private final Rectangle exitHit = new Rectangle();
    private final Engine engine;
    private final Input input = new Input();
    private final long started = System.nanoTime();
    private long lastTick = System.nanoTime();
    private final javax.swing.Timer clock;
    private boolean closed;

    private DesktopRace(Pup pet, DesktopTrack.Snapshot track) {
        this.pet = pet;
        this.dog = new Dog(pet.pack);
        Point start = pet.frame.getLocation();
        this.engine = new Engine(track, start.x + 122, start.y + 140);
        this.directPaint = DesktopShell.MAC
                || "wayland".equalsIgnoreCase(System.getenv("XDG_SESSION_TYPE"))
                || (System.getenv("WAYLAND_DISPLAY") != null && !System.getenv("WAYLAND_DISPLAY").isBlank());

        Rectangle scr = track.screen();
        int topY = DesktopShell.MAC ? track.work().y : scr.y;
        this.overlayBounds = new Rectangle(scr.x, topY, scr.width, scr.y + scr.height - topY);

        overlay = new JFrame(I18n.t("桌面飙车")) {
            @Override public void paint(Graphics graphics) {
                if (directPaint && getRootPane().getWidth() > 0) {
                    // Window.paint clears the native surface before painting its children;
                    // bypassing it avoids fullscreen flicker on macOS translucent windows.
                    getRootPane().paint(graphics);
                } else {
                    super.paint(graphics);
                }
            }
        };
        overlay.setUndecorated(true);
        overlay.setAlwaysOnTop(true);
        overlay.setBackground(new Color(0, 0, 0, 0));
        overlay.setBounds(overlayBounds);

        stage = new JPanel(null) {
            private BufferedImage surface;
            @Override protected void paintComponent(Graphics raw) {
                if (getWidth() <= 0 || getHeight() <= 0) return;
                AffineTransform tf = ((Graphics2D) raw).getTransform();
                double sx = tf.getScaleX(), sy = tf.getScaleY();
                int bw = (int) Math.ceil(getWidth() * sx), bh = (int) Math.ceil(getHeight() * sy);
                if (surface == null || surface.getWidth() != bw || surface.getHeight() != bh) {
                    surface = new BufferedImage(bw, bh, BufferedImage.TYPE_INT_ARGB_PRE);
                }
                Graphics2D off = surface.createGraphics();
                off.setComposite(AlphaComposite.Clear);
                off.fillRect(0, 0, bw, bh);
                off.setComposite(AlphaComposite.SrcOver);
                off.scale(sx, sy);
                paintRace(off);
                off.dispose();

                Graphics2D out = (Graphics2D) raw.create();
                out.setComposite(AlphaComposite.Src);
                out.drawImage(surface, 0, 0, getWidth(), getHeight(), null);
                out.dispose();
            }
        };
        stage.setOpaque(false);
        if (directPaint) {
            overlay.getRootPane().setDoubleBuffered(false);
            stage.setDoubleBuffered(false);
        }
        overlay.setContentPane(stage);

        stage.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e) && exitHit.contains(e.getPoint())) close();
            }
        });

        overlay.addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                switch (e.getKeyCode()) {
                    case KeyEvent.VK_W, KeyEvent.VK_UP -> input.up = true;
                    case KeyEvent.VK_S, KeyEvent.VK_DOWN -> input.down = true;
                    case KeyEvent.VK_A, KeyEvent.VK_LEFT -> input.left = true;
                    case KeyEvent.VK_D, KeyEvent.VK_RIGHT -> input.right = true;
                    case KeyEvent.VK_SHIFT -> input.drift = true;
                    case KeyEvent.VK_SPACE -> input.jumpPressed = true;
                    case KeyEvent.VK_R -> {
                        engine.x = track.work().getCenterX();
                        engine.y = track.work().getCenterY();
                        engine.vx = engine.vy = engine.z = engine.vz = 0;
                        engine.activePlatform = null;
                        engine.hangingMenu = false;
                        engine.stunUntil = 0;
                    }
                    case KeyEvent.VK_ESCAPE -> close();
                }
            }
            @Override public void keyReleased(KeyEvent e) {
                switch (e.getKeyCode()) {
                    case KeyEvent.VK_W, KeyEvent.VK_UP -> input.up = false;
                    case KeyEvent.VK_S, KeyEvent.VK_DOWN -> input.down = false;
                    case KeyEvent.VK_A, KeyEvent.VK_LEFT -> input.left = false;
                    case KeyEvent.VK_D, KeyEvent.VK_RIGHT -> input.right = false;
                    case KeyEvent.VK_SHIFT -> input.drift = false;
                }
            }
        });
        overlay.addWindowFocusListener(new WindowAdapter() {
            @Override public void windowLostFocus(WindowEvent e) {
                input.up = input.down = input.left = input.right = input.drift = false;
            }
        });

        clock = new javax.swing.Timer(25, e -> tick());
    }

    static void start(Pup pet) {
        if (pet.upgrading) return;
        GraphicsConfiguration gc = pet.frame.getGraphicsConfiguration();
        var dock = pet.roaming.dock;
        pet.say(I18n.t("正在布置桌面赛道…"));
        new SwingWorker<DesktopTrack.Snapshot, Void>() {
            @Override protected DesktopTrack.Snapshot doInBackground() {
                return DesktopTrack.scan(gc, dock);
            }
            @Override protected void done() {
                try {
                    DesktopTrack.Snapshot track = get();
                    if (!track.screen().getSize().equals(gc.getBounds().getSize())) return;
                    new DesktopRace(pet, track).show();
                } catch (Exception failure) {
                    pet.say(I18n.t("桌面赛道暂时打不开。"));
                }
            }
        }.execute();
    }

    private void show() {
        pet.frame.setVisible(false);
        overlay.setVisible(true);
        overlay.toFront();
        overlay.requestFocus();
        clock.start();
    }

    private void close() {
        if (closed) return;
        closed = true;
        clock.stop();
        overlay.dispose();
        Point landed = pet.roaming.clamp(new Point(
                (int) Math.round(engine.x - 122),
                (int) Math.round(engine.y - 140)));
        pet.frame.setLocation(landed);
        pet.look = engine.look;
        pet.frame.setVisible(true);
        pet.act(Action.PANT, I18n.t("呼…跑得好爽！"), 4);
    }

    private void tick() {
        long nowNs = System.nanoTime();
        double dt = Math.min(0.05, (nowNs - lastTick) / 1e9);
        lastTick = nowNs;
        double now = (nowNs - started) / 1e9;
        engine.step(dt, now, input);
        if (directPaint) overlay.repaint();
        else stage.repaint();
    }

    private void paintRace(Graphics2D raw) {
        Graphics2D g = (Graphics2D) raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        double now = (System.nanoTime() - started) / 1e9;
        g.translate(-overlayBounds.x, -overlayBounds.y);

        if (now < engine.shakeUntil) {
            double mag = 6 * ((engine.shakeUntil - now) / 0.24);
            g.translate((Math.random() - 0.5) * mag * 2, (Math.random() - 0.5) * mag * 2);
        }

        // 1. Highlight raised window platforms & Dock boost bridge
        for (var plat : engine.track.platforms()) drawPlatform(g, plat, engine.activePlatform == plat);
        if (engine.track.dock() != null) drawPlatform(g, engine.track.dock(), engine.activePlatform == engine.track.dock());
        if (engine.track.menuBar() != null) {
            g.setColor(engine.hangingMenu ? new Color(76, 89, 49, 180) : new Color(76, 89, 49, 95));
            g.fillRect(overlayBounds.x, overlayBounds.y, overlayBounds.width, 5);
        }

        // 2. Desktop file/folder boulders
        for (var rock : engine.track.boulders()) drawBoulder(g, rock, now);

        // 3. Skid marks & dust particles
        for (var s : engine.skids) {
            float a = (float) Math.max(0, Math.min(1, 1 - (now - s.born) / 1.8));
            g.setColor(s.boost ? new Color(235, 168, 52, Math.round(a * 170))
                    : new Color(255, 250, 236, Math.round(a * 135)));
            g.fillOval((int) s.x - 5, (int) s.y - 3, 10, 6);
        }
        for (var d : engine.dusts) {
            double age = now - d.born;
            float a = (float) Math.max(0, Math.min(1, 1 - age / 0.55));
            int size = (int) Math.round(8 + age * 22);
            g.setColor(new Color(d.color.getRed(), d.color.getGreen(), d.color.getBlue(), Math.round(a * 165)));
            g.fillOval((int) d.x - size / 2, (int) d.y - size / 2, size, size);
        }

        // 4. Shadow & 2.5D Pet
        drawRacer(g, now);

        // 5. Floating callouts
        g.setFont(Cabin.font(Font.BOLD, 15f));
        for (var c : engine.callouts) {
            double age = now - c.born;
            int a = Math.max(0, Math.min(255, (int) (255 * (1 - age / 1.1))));
            int cx = (int) c.x - g.getFontMetrics().stringWidth(c.text) / 2;
            int cy = (int) (c.y - age * 30);
            g.setColor(new Color(255, 250, 236, a));
            g.drawString(c.text, cx + 1, cy + 1);
            g.setColor(new Color(c.color.getRed(), c.color.getGreen(), c.color.getBlue(), a));
            g.drawString(c.text, cx, cy);
        }

        // 6. Top HUD pill (rendered inside overlay coordinates)
        g.translate(overlayBounds.x, overlayBounds.y);
        drawHud(g, now);
        g.dispose();
    }

    private static void drawPlatform(Graphics2D g, DesktopTrack.Platform plat, boolean current) {
        Rectangle b = plat.bounds();
        int bevel = plat.dock() ? 4 : plat.tier() * 5;
        if (!plat.dock()) {
            // Solid 3D step shadow showing relative elevation of stacked windows
            g.setColor(new Color(88, 66, 44, 70 + plat.tier() * 25));
            g.fillRoundRect(b.x + 2, b.y + bevel, b.width, b.height, 10, 10);
        }
        Color fill = plat.dock()
                ? new Color(76, 89, 49, current ? 85 : 42)
                : new Color(248, 238, 214, current ? 82 : 24 + plat.tier() * 14);
        Color edge = plat.dock() ? new Color(76, 89, 49, 200)
                : plat.tier() >= 2 ? new Color(172, 92, 42, current ? 235 : 185)
                : new Color(142, 108, 68, current ? 220 : 150);
        g.setColor(fill);
        g.fillRoundRect(b.x, b.y, b.width, b.height, 10, 10);
        g.setColor(edge);
        g.setStroke(new BasicStroke(current ? 3f : 2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1,
                plat.dock() ? null : new float[]{8, 6}, 0));
        g.drawRoundRect(b.x, b.y, b.width, b.height, 10, 10);
        // Step-edge bevel + tier label badge
        g.setStroke(new BasicStroke(1f));
        String badge = plat.dock() ? "⚡ " + plat.label() : plat.tier() + I18n.t("层 · ") + plat.label();
        g.setFont(Cabin.font(Font.BOLD, 11.5f));
        int bw = g.getFontMetrics().stringWidth(badge) + 14;
        g.setColor(new Color(248, 238, 214, 230));
        g.fillRoundRect(b.x + 8, Math.max(4, b.y - 11), bw, 20, 8, 8);
        g.setColor(plat.tier() >= 2 ? new Color(164, 76, 36) : Cabin.INK);
        g.drawString(badge, b.x + 15, Math.max(18, b.y + 3));
    }

    private void drawBoulder(Graphics2D g, DesktopTrack.Boulder rock, double now) {
        Rectangle b = rock.bounds();
        double hitAge = now - engine.rockHitAt.getOrDefault(rock, -10.0);
        double grazeAge = now - engine.rockGrazeAt.getOrDefault(rock, -10.0);
        int ox = 0, oy = 0;
        if (hitAge >= 0 && hitAge < 0.45) {
            double kick = Math.exp(-6 * hitAge);
            ox = (int) Math.round(6 * kick * Math.sin(hitAge * 55));
            oy = (int) Math.round(-6 * kick * Math.abs(Math.sin(hitAge * 32)));
        }
        int x = b.x + ox, y = b.y + oy;
        if (grazeAge >= 0 && grazeAge < 0.5) {
            int r = (int) Math.round(grazeAge * 26);
            int a = Math.max(0, (int) (200 * (1 - grazeAge / 0.5)));
            g.setColor(new Color(235, 168, 52, a));
            g.setStroke(new BasicStroke(2f));
            g.drawRoundRect(x - r / 2, y - r / 2, b.width + r, b.height + r, 20, 20);
        }
        g.setColor(rock.folder() ? new Color(184, 134, 62, 85) : new Color(120, 96, 70, 65));
        g.fillRoundRect(x, y, b.width, b.height, 16, 16);
        g.setColor(rock.folder() ? new Color(148, 102, 42, 200) : new Color(118, 88, 54, 185));
        g.setStroke(new BasicStroke(2f));
        g.drawRoundRect(x, y, b.width, b.height, 16, 16);
        if (rock.folder()) {
            g.fillRoundRect(x + 6, y - 5, 20, 7, 4, 4);
        }
        g.setFont(Cabin.font(Font.BOLD, 11f));
        String tag = (rock.folder() ? I18n.t("文件夹·") : "") + rock.label();
        int lw = g.getFontMetrics().stringWidth(tag) + 10;
        int lx = x + (b.width - lw) / 2, ly = y + b.height + 2;
        g.setColor(new Color(248, 238, 214, 225));
        g.fillRoundRect(lx, ly, lw, 17, 6, 6);
        g.setColor(Cabin.INK);
        g.drawString(tag, lx + 5, ly + 12);
    }

    private void drawRacer(Graphics2D g, double now) {
        double shadowY = engine.y - engine.surfaceHeight();
        double air = Math.max(0, engine.z - engine.surfaceHeight());
        if (!engine.hangingMenu) {
            double sScale = Math.max(0.45, 1.0 - air / 140.0);
            int sw = (int) Math.round(76 * sScale), sh = (int) Math.round(20 * sScale);
            g.setColor(new Color(39, 32, 24, (int) Math.round(95 * sScale)));
            g.fillOval((int) Math.round(engine.x - sw / 2.0), (int) Math.round(shadowY - sh / 2.0), sw, sh);
        }

        Action pose = engine.hangingMenu ? Action.HANG
                : engine.stunned(now) ? Action.TILT
                : air > 10 ? Action.LEAP_BALL
                : engine.speed() > 260 ? Action.RUN
                : engine.speed() > 35 ? Action.WALK
                : Action.GUARD;

        Graphics2D dg = (Graphics2D) g.create();
        double drawY = engine.y - engine.z;
        double popScale = 0.85;
        dg.translate(engine.x, drawY);
        double tilt = engine.driftCharge > 0 ? Math.signum(engine.vx == 0 ? engine.look : engine.vx) * 0.16
                : Math.max(-0.14, Math.min(0.14, engine.vy / 950.0)) * engine.look;
        dg.rotate(tilt);
        dg.scale(popScale, popScale);
        dg.translate(-Dog.DISPLAY_WIDTH / 2.0, -Dog.DISPLAY_HEIGHT + 24);
        dog.draw(dg, pose, now, engine.look);
        dg.dispose();

        if (engine.stunned(now)) {
            for (int i = 0; i < 3; i++) {
                double a = now * 6 + i * Math.PI * 2 / 3;
                int sx = (int) Math.round(engine.x + Math.cos(a) * 26);
                int sy = (int) Math.round(drawY - 88 + Math.sin(a) * 6);
                g.setColor(new Color(242, 188, 52));
                g.fillOval(sx - 4, sy - 4, 8, 8);
            }
        }
    }

    private void drawHud(Graphics2D g, double now) {
        int hudW = 550, hudH = 44;
        int hx = (overlayBounds.width - hudW) / 2;
        int hy = 8;
        g.setColor(new Color(248, 238, 214, 240));
        g.fillRoundRect(hx, hy, hudW, hudH, 16, 16);
        g.setColor(Cabin.BORDER);
        g.setStroke(new BasicStroke(1.8f));
        g.drawRoundRect(hx, hy, hudW, hudH, 16, 16);

        int kmh = (int) Math.round(engine.speed() / 7.2);
        String zone = engine.hangingMenu ? I18n.t("菜单栏滑索")
                : engine.activePlatform != null
                ? (engine.activePlatform.dock() ? engine.activePlatform.label()
                        : engine.activePlatform.tier() + I18n.t("层·") + engine.activePlatform.label())
                : I18n.t("桌面赛道");
        g.setColor(now < engine.boostUntil ? new Color(196, 86, 34) : Cabin.INK);
        g.setFont(Cabin.font(Font.BOLD, 13.5f));
        g.drawString(kmh + " km/h  ·  " + zone + I18n.t("  ·  飞跃 ") + engine.clearedCount, hx + 14, hy + 19);

        g.setColor(engine.hangingMenu ? new Color(172, 68, 36) : Cabin.MUTED);
        g.setFont(Cabin.font(Font.PLAIN, 11f));
        g.drawString(engine.hangingMenu ? I18n.t("滑索中：A / D 左右滑行 · 按 空格 或 S 跳回桌面！")
                : I18n.t("WASD/方向键 驾驶 · Shift 漂移 · 空格 跳跃 · R 复位"), hx + 14, hy + 36);

        // Drawn exit pill inside the same single ARGB surface (no Swing child flicker)
        exitHit.setBounds(hx + hudW - 122, hy + 8, 112, 28);
        g.setColor(Cabin.MOSS);
        g.fillRoundRect(exitHit.x, exitHit.y, exitHit.width, exitHit.height, 8, 8);
        g.setColor(Color.WHITE);
        g.setFont(Cabin.font(Font.BOLD, 12f));
        g.drawString(I18n.t("退出飙车 (ESC)"), exitHit.x + 11, exitHit.y + 19);
    }
}
