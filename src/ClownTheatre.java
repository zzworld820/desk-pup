import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.util.*;
import java.util.List;
import javax.swing.*;

final class ClownTheatre extends JPanel {
    private enum Weapon {
        HAMMER("大木槌", "咚！", 14),
        SLAP("大巴掌", "啪！", 10),
        SPEC("需求书", "DUANG！", 12),
        KICK("飞毛腿", "砰！", 16);
        final String label, sound;
        final int damage;
        Weapon(String label, String sound, int damage) {
            this.label = label;
            this.sound = sound;
            this.damage = damage;
        }
    }

    private enum Zone { HEAD, BELLY, LEGS }
    private enum PupMove { IDLE, BITE_PANTS, PAW_FLURRY, MARK_SHOE }
    private enum ParticleKind { STAR, PAPER, DROP, BUTTON }

    private static final class Particle {
        double x, y, vx, vy, rot, vrot, born, life;
        ParticleKind kind;
        Particle(double x, double y, double vx, double vy, double rot, double vrot, double born, double life, ParticleKind kind) {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy;
            this.rot = rot; this.vrot = vrot; this.born = born; this.life = life; this.kind = kind;
        }
    }

    private static final class FloatingText {
        final String text;
        final double x, y, born;
        final Color color;
        FloatingText(String text, double x, double y, double born, Color color) {
            this.text = text; this.x = x; this.y = y; this.born = born; this.color = color;
        }
    }

    private static final String[] HEAD_BEGS = {
            I18n.t("别打头！地中海要彻底反光了！"),
            I18n.t("眼镜歪了！下午还要见客户呢！"),
            I18n.t("再打真傻了，需求你说了算！"),
            I18n.t("哎哟！我再也不说『很快的』了！")
    };
    private static final String[] BELLY_BEGS = {
            I18n.t("刚喝的冰美式要喷出来了！"),
            I18n.t("别戳肚子！这季度奖金翻倍！"),
            I18n.t("唔…年终奖这就批！真的批！"),
            I18n.t("求放过，周末双休写进合同！")
    };
    private static final String[] LEG_BEGS = {
            I18n.t("别踢膝盖！我给你跪下行不行！"),
            I18n.t("明天全员居家办公！别踢了！"),
            I18n.t("皮鞋刚擦的！脚下留情啊！")
    };
    private static final String[] MERCY_BEGS = {
            I18n.t("哥/姐我错了！以后我给你端咖啡！"),
            I18n.t("群里@你的消息我全部撤回！"),
            I18n.t("求饶了！『再改一版』四个字我删了！"),
            I18n.t("你当老板行了吧，我真画不动饼了！")
    };
    private String pupReactBeg(int idx) {
        return switch (idx) {
            case 0 -> I18n.t("管管你的") + petName + I18n.t("！它撕我需求书！");
            case 1 -> I18n.t("救命啊！") + petName + I18n.t("专挑我西裤咬！");
            default -> I18n.t("哎呀！") + petName + I18n.t("挠花我皮鞋了！");
        };
    }

    private final Dog dog;
    private final String petName;
    private final Random rng = new Random();
    private final long started = System.nanoTime();
    private final List<Particle> particles = new ArrayList<>();
    private final List<FloatingText> floaters = new ArrayList<>();

    private Weapon weapon = Weapon.HAMMER;
    private Zone lastZone = Zone.HEAD;
    private double pull, amplitude, hit = -10, hitDir = 1, gripX;
    private double shakeUntil;
    private boolean holding;
    private int taps, combo, headHits, bellyHits, legHits, morale = 100;
    private int slapMarkSide;
    private String name;
    private String bossLine = I18n.t("小王，下班前再改一版？");
    private double bossLineUntil = 4.0;

    private PupMove pupMove = PupMove.IDLE;
    private double pupSince = -10;
    private double nextAutoAttack = 5.5;
    private String pupLine = "";
    private double pupLineUntil;
    private boolean pupCarryPaper;

    private final javax.swing.Timer clock = new javax.swing.Timer(25, e -> step());

    private double seconds() { return (System.nanoTime() - started) / 1e9; }

    ClownTheatre(Pup p) {
        dog = new Dog(p.pack);
        String resolvedName = (p.title != null && !p.title.isBlank())
                ? p.title.strip()
                : (p.pack != null ? p.pack.getProperty("name", I18n.t("小伙伴")) : I18n.t("小伙伴"));
        this.petName = resolvedName;
        name = p.data.getProperty("clownName", I18n.t("加班张总"));
        setPreferredSize(new Dimension(580, 330));
        var mouse = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                if (!SwingUtilities.isLeftMouseButton(e)) return;
                int cx = bossX();
                int floor = getHeight() - 28;
                if (Math.abs(e.getX() - cx) > 74 || e.getY() < floor - 205 || e.getY() > floor + 4) return;
                holding = true;
                gripX = e.getX();
                pull = 0;
                lastZone = classifyZone(e.getY() - floor);
            }

            @Override public void mouseDragged(MouseEvent e) {
                if (!holding) return;
                pull = Math.max(-1, Math.min(1, (e.getX() - gripX) / 80.0));
                if (Math.abs(pull) > 0.35) {
                    bossLine = I18n.t("别晃！头晕要吐了！");
                    bossLineUntil = seconds() + 1.5;
                }
            }

            @Override public void mouseReleased(MouseEvent e) {
                if (!holding) return;
                holding = false;
                double now = seconds();
                boolean dragged = Math.abs(pull) > 0.14;
                if (dragged) {
                    amplitude = pull;
                    hitDir = Math.signum(pull);
                } else {
                    hitDir = e.getX() < bossX() ? 1 : -1;
                    amplitude = hitDir * (0.55 + Math.min(0.45, combo * 0.06));
                }
                pull = 0;
                strike(lastZone, e.getX(), e.getY(), now, dragged);
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }

    private int bossX() { return (int) (getWidth() * 0.62); }

    private static Zone classifyZone(int dy) {
        if (dy < -118) return Zone.HEAD;
        if (dy < -46) return Zone.BELLY;
        return Zone.LEGS;
    }

    private void strike(Zone zone, int px, int py, double now, boolean dragged) {
        if (now - hit > 1.8) combo = 0;
        hit = now;
        taps++;
        combo++;
        shakeUntil = now + (weapon == Weapon.HAMMER || weapon == Weapon.KICK ? 0.24 : 0.15);
        SoundEffects.play(weapon == Weapon.HAMMER || weapon == Weapon.KICK ? SoundEffects.Clip.BONK : SoundEffects.Clip.CLAP);
        nextAutoAttack = now + 5.0 + rng.nextDouble() * 3.0;

        int dmg = weapon.damage + (combo >= 5 ? 4 : 0) + (dragged ? 4 : 0);
        morale = Math.max(0, morale - dmg);

        switch (zone) {
            case HEAD -> {
                headHits++;
                if (weapon == Weapon.SLAP) slapMarkSide = hitDir > 0 ? -1 : 1;
                spawnBurst(px, py, 6, ParticleKind.STAR);
            }
            case BELLY -> {
                bellyHits++;
                spawnBurst(px, py, 4, weapon == Weapon.SPEC ? ParticleKind.PAPER : ParticleKind.BUTTON);
                spawnBurst(px, py, 3, ParticleKind.DROP);
            }
            case LEGS -> {
                legHits++;
                spawnBurst(px, py, 5, ParticleKind.DROP);
            }
        }
        if (weapon == Weapon.SPEC) spawnBurst(px, py - 10, 5, ParticleKind.PAPER);

        String callout = dragged ? I18n.t("甩飞！") : combo >= 5 ? weapon.sound + " x" + combo : weapon.sound;
        floaters.add(new FloatingText(callout, px, py - 12, now,
                combo >= 5 ? new Color(196, 52, 38) : Cabin.INK));

        bossLine = pickBegLine(zone);
        bossLineUntil = now + 2.8;

        if (pupMove == PupMove.IDLE && (taps % 3 == 0 || combo == 5)) {
            triggerPupAttack(PupMove.values()[1 + rng.nextInt(3)], now, true);
        }
        repaint();
    }

    private String pickBegLine(Zone zone) {
        String[] pool = morale <= 15 ? MERCY_BEGS : switch (zone) {
            case HEAD -> HEAD_BEGS;
            case BELLY -> BELLY_BEGS;
            case LEGS -> LEG_BEGS;
        };
        String choice = pool[rng.nextInt(pool.length)];
        if (pool.length > 1 && choice.equals(bossLine)) {
            choice = pool[(Arrays.asList(pool).indexOf(choice) + 1) % pool.length];
        }
        return choice;
    }

    private void triggerPupAttack(PupMove move, double now, boolean comboAssist) {
        pupMove = move;
        pupSince = now;
        pupCarryPaper = false;
        boolean customPet = dog.isPetdex();
        pupLine = switch (move) {
            case BITE_PANTS -> customPet
                    ? (comboAssist ? I18n.t("冲呀！我来帮你撕需求！") : I18n.t("抱住裤脚不松口！"))
                    : (comboAssist ? I18n.t("汪！我来帮你撕需求！") : I18n.t("汪呜！咬住裤脚不松口！"));
            case PAW_FLURRY -> customPet ? I18n.t("看我的无影连击！") : I18n.t("看我的无影狗爪！");
            case MARK_SHOE -> I18n.t("嘿嘿，皮鞋归我做记号啦！");
            case IDLE -> "";
        };
        pupLineUntil = now + 2.6;
        nextAutoAttack = now + 6.5 + rng.nextDouble() * 3.5;
    }

    private void resetBoss() {
        morale = 100;
        combo = 0;
        headHits = 0;
        bellyHits = 0;
        legHits = 0;
        slapMarkSide = 0;
        amplitude = 0;
        bossLine = I18n.t("哼，刚才是让着你的，再改一版！");
        bossLineUntil = seconds() + 3.0;
        repaint();
    }

    private void spawnBurst(double x, double y, int count, ParticleKind kind) {
        double now = seconds();
        for (int i = 0; i < count; i++) {
            double ang = -Math.PI * rng.nextDouble();
            double spd = 65 + rng.nextDouble() * 140;
            particles.add(new Particle(x, y, Math.cos(ang) * spd + (rng.nextDouble() - 0.5) * 60,
                    Math.sin(ang) * spd - 40, rng.nextDouble() * Math.PI,
                    (rng.nextDouble() - 0.5) * 9, now, 0.75 + rng.nextDouble() * 0.45, kind));
        }
    }

    private void step() {
        double now = seconds();
        particles.removeIf(pt -> now - pt.born >= pt.life);
        floaters.removeIf(ft -> now - ft.born >= 0.9);
        for (Particle pt : particles) {
            pt.x += pt.vx * 0.025;
            pt.y += pt.vy * 0.025;
            pt.vy += 260 * 0.025;
            pt.rot += pt.vrot * 0.025;
        }
        if (pupMove != PupMove.IDLE) {
            double age = now - pupSince;
            if (pupMove == PupMove.BITE_PANTS && age >= 0.75 && !pupCarryPaper) {
                pupCarryPaper = true;
                morale = Math.max(0, morale - 8);
                hit = now;
                hitDir = 1;
                amplitude = 0.45;
                lastZone = Zone.LEGS;
                legHits++;
                spawnBurst(bossX() - 20, getHeight() - 75, 5, ParticleKind.PAPER);
                floaters.add(new FloatingText(I18n.t("嘶啦！"), bossX() - 25, getHeight() - 105, now, Cabin.MOSS));
                bossLine = pupReactBeg(0);
                bossLineUntil = now + 2.4;
            } else if (pupMove == PupMove.PAW_FLURRY && Math.abs(age - 0.7) < 0.03) {
                morale = Math.max(0, morale - 10);
                hit = now;
                hitDir = 1;
                amplitude = 0.55;
                lastZone = Zone.BELLY;
                bellyHits++;
                spawnBurst(bossX() - 10, getHeight() - 120, 4, ParticleKind.BUTTON);
                floaters.add(new FloatingText(I18n.t("刷刷刷！"), bossX() - 20, getHeight() - 140, now, Cabin.MOSS));
                bossLine = pupReactBeg(1);
                bossLineUntil = now + 2.4;
            } else if (pupMove == PupMove.MARK_SHOE && Math.abs(age - 0.85) < 0.03) {
                morale = Math.max(0, morale - 6);
                hit = now;
                hitDir = -1;
                amplitude = -0.35;
                lastZone = Zone.LEGS;
                legHits++;
                floaters.add(new FloatingText(I18n.t("滴答~"), bossX() - 40, getHeight() - 55, now, new Color(186, 134, 34)));
                bossLine = pupReactBeg(2);
                bossLineUntil = now + 2.4;
            }
            if (age >= 2.2) {
                pupMove = PupMove.IDLE;
                pupCarryPaper = false;
            }
        } else if (!holding && now >= nextAutoAttack) {
            triggerPupAttack(PupMove.values()[1 + rng.nextInt(3)], now, false);
        }
        repaint();
    }

    static void open(Pup p) {
        JDialog d = new JDialog(p.frame, I18n.t("暴打老板 · 解压剧场"), false);
        var stage = new ClownTheatre(p);
        var page = new JPanel(new BorderLayout(0, 6));
        page.add(stage, BorderLayout.CENTER);

        var controls = new JPanel(new BorderLayout(8, 4));
        controls.setBorder(BorderFactory.createEmptyBorder(4, 10, 8, 10));

        var weapons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        ButtonGroup group = new ButtonGroup();
        List<JToggleButton> tabs = new ArrayList<>();
        for (Weapon w : Weapon.values()) {
            JToggleButton btn = new JToggleButton(w.label, w == stage.weapon);
            btn.setFont(Cabin.font(Font.PLAIN, 12.5f));
            btn.setFocusPainted(false);
            btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            btn.addActionListener(e -> {
                stage.weapon = w;
                for (JToggleButton t : tabs) styleWeaponTab(t);
            });
            group.add(btn);
            tabs.add(btn);
            styleWeaponTab(btn);
            weapons.add(btn);
        }

        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        JButton sic = new JButton(stage.petName + I18n.t("上！"));
        sic.addActionListener(e -> {
            if (stage.pupMove == PupMove.IDLE) {
                stage.triggerPupAttack(PupMove.values()[1 + stage.rng.nextInt(3)], stage.seconds(), false);
            }
        });
        JButton reset = new JButton(I18n.t("重置形象"));
        reset.addActionListener(e -> stage.resetBoss());
        JButton edit = new JButton(I18n.t("改名字"));
        edit.addActionListener(e -> {
            String s = Cabin.prompt(d, I18n.t("给老板起个称呼"), I18n.t("称呼（最多 16 个字）"), stage.name);
            if (s != null && !s.isBlank() && s.strip().codePointCount(0, s.strip().length()) <= 16) {
                stage.name = s.strip();
                p.data.setProperty("clownName", stage.name);
                p.save();
                stage.repaint();
            }
        });
        actions.add(sic);
        actions.add(reset);
        actions.add(edit);

        JLabel tip = new JLabel(I18n.t("点头部、肚子、腿脚不同部位反应不同，也可按住左右甩扯"), SwingConstants.CENTER);
        tip.setFont(Cabin.font(Font.PLAIN, 12f));
        tip.setForeground(Cabin.MUTED);

        controls.add(weapons, BorderLayout.WEST);
        controls.add(actions, BorderLayout.EAST);
        controls.add(tip, BorderLayout.SOUTH);
        page.add(controls, BorderLayout.SOUTH);

        d.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        d.setContentPane(Cabin.frame(I18n.t("暴打老板 · 解压剧场"), page));
        sic.setBackground(Cabin.MOSS);
        sic.setForeground(Color.WHITE);
        d.pack();
        d.setLocationRelativeTo(p.frame);
        d.setVisible(true);
    }

    private static void styleWeaponTab(JToggleButton b) {
        b.setOpaque(true);
        b.setBackground(b.isSelected() ? Cabin.MOSS : Cabin.LINEN);
        b.setForeground(b.isSelected() ? Color.WHITE : Cabin.INK);
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Cabin.BORDER, 1, true),
                BorderFactory.createEmptyBorder(4, 10, 4, 10)));
    }

    @Override public void addNotify() { super.addNotify(); clock.start(); }
    @Override public void removeNotify() { clock.stop(); super.removeNotify(); }

    @Override protected void paintComponent(Graphics raw) {
        super.paintComponent(raw);
        Graphics2D g = (Graphics2D) raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        double now = seconds();
        int w = getWidth(), h = getHeight(), cx = bossX(), floor = h - 28;
        if (now < shakeUntil) {
            double mag = 4.5 * ((shakeUntil - now) / 0.24);
            g.translate((rng.nextDouble() - 0.5) * mag * 2, (rng.nextDouble() - 0.5) * mag * 1.4);
        }

        // Office-meets-cabin backdrop
        g.setPaint(new GradientPaint(0, 0, new Color(241, 224, 188), 0, h, Cabin.PAPER));
        g.fillRect(-10, -10, w + 20, h + 20);
        g.setColor(new Color(224, 206, 170));
        g.drawLine(0, floor - 1, w, floor - 1);
        g.setColor(new Color(133, 85, 52));
        g.fillRect(-10, floor, w + 20, 38);

        drawHeader(g, w);

        double age = now - hit;
        double kick = age < 0 ? 0 : Math.exp(-3.2 * age);
        double lean = holding ? pull : amplitude * kick * Math.cos(age * 16);
        boolean freshHit = age >= 0 && age < 0.45;
        int jumpY = (freshHit && lastZone == Zone.LEGS) ? (int) Math.round(22 * Math.sin(Math.PI * age / 0.45)) : 0;
        double squash = (freshHit && lastZone == Zone.BELLY) ? 0.14 * Math.sin(Math.PI * age / 0.35) : 0;

        drawBoss(g, cx, floor - jumpY, lean, squash, kick, freshHit, now);

        if (freshHit) drawWeaponSwing(g, cx, floor, age);
        drawPup(g, cx, floor, now);
        drawParticles(g, now);
        drawFloaters(g, now);

        if (now < bossLineUntil && !bossLine.isEmpty()) {
            drawBubble(g, bossLine, cx - 25, floor - 235, true);
        }
        g.dispose();
    }

    private void drawHeader(Graphics2D g, int w) {
        g.setColor(Cabin.INK);
        g.setFont(Cabin.font(Font.BOLD, 17f));
        g.drawString(name, 16, 26);

        int barX = 16, barY = 34, barW = 148, barH = 9;
        g.setFont(Cabin.font(Font.PLAIN, 11.5f));
        g.setColor(Cabin.MUTED);
        g.drawString(I18n.t("嚣张值 ") + morale + "%", barX, barY + 23);
        g.setColor(Cabin.RULE);
        g.fillRoundRect(barX, barY, barW, barH, 8, 8);
        g.setColor(morale > 40 ? new Color(179, 86, 62) : Cabin.MOSS);
        g.fillRoundRect(barX, barY, Math.max(0, barW * morale / 100), barH, 8, 8);

        String stats = (combo >= 2 ? I18n.t("连击 x") + combo + "  ·  " : "") + I18n.t("已揍 ") + taps + I18n.t(" 下");
        g.setFont(Cabin.font(Font.BOLD, 13f));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(combo >= 4 ? new Color(189, 58, 42) : Cabin.MUTED);
        g.drawString(stats, w - fm.stringWidth(stats) - 16, 26);
    }

    private void drawBoss(Graphics2D raw, int cx, int floor, double lean, double squash, double kick, boolean freshHit, double now) {
        Graphics2D g = (Graphics2D) raw.create();
        g.translate(cx, floor);
        g.rotate(lean * 0.55);

        Color suit = new Color(56, 62, 74);
        Color suitDark = new Color(39, 44, 54);
        Color shirt = new Color(251, 248, 240);
        Color tie = new Color(188, 52, 46);
        Color skin = new Color(252, 221, 186);

        // Leather shoes & suit trousers
        double legSpread = (freshHit && lastZone == Zone.LEGS) ? 14 * kick : 0;
        g.setColor(suitDark);
        g.fillRoundRect((int) (-24 - legSpread), -52, 18, 44, 8, 8);
        g.fillRoundRect((int) (6 + legSpread), -52, 18, 44, 8, 8);
        g.setColor(new Color(32, 29, 28));
        g.fillOval((int) (-30 - legSpread), -14, 28, 14);
        g.fillOval((int) (4 + legSpread), -14, 28, 14);

        // Suit jacket + beer belly (squashes inward on belly hit)
        Graphics2D torso = (Graphics2D) g.create();
        torso.scale(1.0 + squash * 0.8, 1.0 - squash * 0.6);
        if (freshHit && lastZone == Zone.BELLY) torso.translate(0, 6);

        // Jacket body
        torso.setColor(suit);
        torso.fillRoundRect(-36, -120, 72, 74, 24, 28);
        // Protruding beer belly highlight
        torso.setColor(new Color(66, 73, 86));
        torso.fillOval(-31, -92, 62, 44);

        // White shirt V-neck & red tie
        Polygon collar = new Polygon(new int[]{-13, 13, 0}, new int[]{-119, -119, -78}, 3);
        torso.setColor(shirt);
        torso.fillPolygon(collar);

        double tieSwing = lean * 0.65 + (bellyHits > 2 ? 0.25 : 0);
        Graphics2D tieG = (Graphics2D) torso.create();
        tieG.translate(0, -116);
        tieG.rotate(tieSwing);
        tieG.setColor(tie);
        tieG.fillPolygon(new int[]{-5, 5, 8, 0, -8}, new int[]{0, 0, 34, 42, 34}, 5);
        tieG.dispose();

        // Suit buttons (pop off after repeated belly hits)
        torso.setColor(new Color(220, 212, 195));
        if (bellyHits < 2) torso.fillOval(-2, -74, 5, 5);
        if (bellyHits < 4) torso.fillOval(-2, -62, 5, 5);

        // Left arm holding briefcase
        torso.setColor(suitDark);
        torso.fillRoundRect(-46, -114, 15, 44, 10, 10);
        torso.setColor(skin);
        torso.fillOval(-44, -74, 12, 12);
        torso.setColor(new Color(118, 72, 42));
        torso.fillRoundRect(-55, -66, 30, 22, 5, 5);
        torso.setColor(new Color(204, 174, 96));
        torso.fillRect(-43, -60, 6, 4);

        // Right arm holding "再改一版" spec stack
        torso.setColor(suitDark);
        torso.fillRoundRect(31, -114, 15, 42, 10, 10);
        torso.setColor(skin);
        torso.fillOval(33, -76, 12, 12);
        Graphics2D doc = (Graphics2D) torso.create();
        doc.translate(38, -94);
        doc.rotate(0.18 + lean * 0.4);
        doc.setColor(Color.WHITE);
        doc.fillRoundRect(-4, -18, 46, 28, 4, 4);
        doc.setColor(Cabin.BORDER);
        doc.drawRoundRect(-4, -18, 46, 28, 4, 4);
        doc.setColor(Cabin.INK);
        doc.setFont(Cabin.font(Font.BOLD, 10f));
        doc.drawString(morale <= 20 ? I18n.t("不用改了") : I18n.t("再改一版"), -1, -1);
        doc.dispose();
        torso.dispose();

        // Head (whips back/sideways on head hit)
        Graphics2D head = (Graphics2D) g.create();
        head.translate(0, -148);
        double headTilt = (freshHit && lastZone == Zone.HEAD) ? hitDir * 0.42 * kick : lean * 0.25;
        head.rotate(headTilt);

        // Ears & round boss face + double chin
        head.setColor(skin);
        head.fillOval(-31, -8, 10, 16);
        head.fillOval(21, -8, 10, 16);
        head.fillOval(-28, -28, 56, 56);
        head.setColor(new Color(238, 198, 156));
        head.drawArc(-16, 16, 32, 12, 200, 140);

        // Balding "Mediterranean" hair on sides + shiny pate
        head.setColor(new Color(52, 46, 44));
        head.fillArc(-30, -28, 16, 26, 90, 170);
        head.fillArc(14, -28, 16, 26, -80, 170);
        if (headHits >= 3) {
            // Messy stray strands when beaten
            head.setStroke(new BasicStroke(1.6f));
            head.drawLine(-24, -24, -31, -33);
            head.drawLine(24, -24, 32, -32);
            head.drawLine(-2, -28, 3, -36);
        }
        // Bald head shine
        head.setColor(new Color(255, 245, 228, 190));
        head.fillOval(-10, -25, 16, 7);

        // Big bump on head after head hits
        if (headHits > 0) {
            int bumpSize = Math.min(18, 8 + headHits * 2);
            head.setColor(new Color(224, 92, 76));
            head.fillOval(-bumpSize / 2 + 6, -28 - bumpSize / 2, bumpSize, bumpSize);
            head.setColor(new Color(255, 185, 172));
            head.fillOval(-bumpSize / 4 + 7, -26 - bumpSize / 2, bumpSize / 3, bumpSize / 3);
        }

        // Slap mark on cheek
        if (slapMarkSide != 0 && headHits > 0) {
            head.setColor(new Color(220, 74, 68, 150));
            int mx = slapMarkSide < 0 ? -18 : 8;
            head.fillOval(mx, 2, 12, 10);
            head.setStroke(new BasicStroke(1.4f));
            for (int i = 0; i < 3; i++) head.drawLine(mx + 2 + i * 3, 0, mx + 3 + i * 3, 12);
        }

        // Band-aid after multiple hits
        if (headHits + bellyHits >= 4) {
            Graphics2D aid = (Graphics2D) head.create();
            aid.translate(-14, -10);
            aid.rotate(-0.4);
            aid.setColor(new Color(249, 236, 206));
            aid.fillRoundRect(-7, -3, 14, 6, 2, 2);
            aid.setColor(new Color(210, 184, 138));
            aid.drawRoundRect(-7, -3, 14, 6, 2, 2);
            aid.dispose();
        }

        // Eyes & expressions
        head.setColor(Cabin.INK);
        head.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        if (freshHit || morale <= 20) {
            // Dizzy X_X or >< eyes when hit or defeated
            if (lastZone == Zone.HEAD && freshHit) {
                head.drawLine(-16, -8, -8, 0); head.drawLine(-8, -8, -16, 0);
                head.drawLine(8, -8, 16, 0); head.drawLine(16, -8, 8, 0);
            } else {
                head.drawLine(-16, -6, -8, -3); head.drawLine(-16, 0, -8, -3);
                head.drawLine(16, -6, 8, -3); head.drawLine(16, 0, 8, -3);
            }
            // Wailing mouth
            head.setColor(new Color(168, 56, 52));
            head.fillOval(-7, 8, 14, 10);
        } else {
            // Smug boss eyes & brows
            head.fillOval(-14, -6, 5, 6);
            head.fillOval(9, -6, 5, 6);
            head.drawLine(-18, -12, -7, -10);
            head.drawLine(7, -10, 18, -12);
            // Mustache + smug grin
            head.drawArc(-9, 7, 18, 9, 195, 150);
        }
        // Small boss mustache
        head.setColor(new Color(52, 46, 44));
        head.fillOval(-9, 3, 9, 4);
        head.fillOval(0, 3, 9, 4);

        // Glasses (crooked after head hits, cracked when morale is low)
        Graphics2D glasses = (Graphics2D) head.create();
        glasses.rotate(Math.min(0.28, headHits * 0.06) * (headHits % 2 == 0 ? 1 : -1));
        glasses.setColor(new Color(38, 36, 34));
        glasses.setStroke(new BasicStroke(2f));
        glasses.drawRoundRect(-20, -10, 16, 12, 4, 4);
        glasses.drawRoundRect(4, -10, 16, 12, 4, 4);
        glasses.drawLine(-4, -5, 4, -5);
        if (headHits >= 3) {
            glasses.setColor(new Color(255, 255, 255, 210));
            glasses.setStroke(new BasicStroke(1.2f));
            glasses.drawLine(7, -9, 15, 0);
            glasses.drawLine(12, -9, 10, -2);
        }
        glasses.dispose();

        // Spinning stars above head when recently hit in head or low morale
        if ((freshHit && lastZone == Zone.HEAD) || morale <= 15) {
            for (int i = 0; i < 3; i++) {
                double a = now * 5 + i * Math.PI * 2 / 3;
                drawStar(head, Math.cos(a) * 22, -38 + Math.sin(a) * 5, 5, new Color(242, 188, 52));
            }
        }
        head.dispose();
        g.dispose();
    }

    private void drawWeaponSwing(Graphics2D raw, int cx, int floor, double age) {
        double p = Math.min(1, age / 0.35);
        int targetY = switch (lastZone) {
            case HEAD -> floor - 155;
            case BELLY -> floor - 86;
            case LEGS -> floor - 30;
        };
        Graphics2D g = (Graphics2D) raw.create();
        switch (weapon) {
            case HAMMER -> {
                g.translate(cx + 56, targetY - 22);
                g.rotate(-0.85 + p * 1.1);
                g.setColor(Cabin.INK);
                g.fillRoundRect(0, 0, 8, 66, 6, 6);
                g.setColor(new Color(197, 92, 59));
                g.fillRoundRect(-18, -12, 46, 24, 10, 10);
            }
            case SLAP -> {
                g.translate(cx - 56 + p * 44, targetY);
                g.rotate(-0.35 + p * 0.6);
                g.setColor(new Color(250, 214, 178));
                g.fillOval(-18, -14, 34, 28);
                for (int i = 0; i < 4; i++) g.fillRoundRect(10, -14 + i * 7, 14, 5, 4, 4);
                g.setColor(new Color(220, 110, 90, 180));
                g.drawOval(-18, -14, 34, 28);
            }
            case SPEC -> {
                g.translate(cx + 46 - p * 34, targetY - 10);
                g.rotate(0.5 - p * 0.9);
                g.setColor(Color.WHITE);
                g.fillRoundRect(-18, -22, 36, 44, 4, 4);
                g.setColor(Cabin.INK);
                g.drawRoundRect(-18, -22, 36, 44, 4, 4);
                g.setFont(Cabin.font(Font.BOLD, 10f));
                g.drawString("PRD", -11, 2);
            }
            case KICK -> {
                g.translate(cx - 66 + p * 44, targetY + 4);
                g.rotate(-0.2 + p * 0.25);
                g.setColor(new Color(74, 86, 62));
                g.fillRoundRect(-36, -9, 38, 18, 8, 8);
                g.setColor(new Color(48, 42, 38));
                g.fillOval(-4, -12, 26, 20);
            }
        }
        g.dispose();
    }

    private void drawPup(Graphics2D g, int cx, int floor, double now) {
        int homeX = 28;
        int targetX = cx - 98;
        int x = homeX;
        int y = floor - 91;
        Action action = Action.GUARD;
        int look = 1;

        if (pupMove != PupMove.IDLE) {
            double age = now - pupSince;
            if (age < 0.65) {
                double t = age / 0.65;
                x = (int) Math.round(homeX + (targetX - homeX) * t);
                action = Action.RUN;
            } else if (age < 1.45) {
                x = targetX;
                action = switch (pupMove) {
                    case BITE_PANTS -> Action.NUDGE_BALL;
                    case PAW_FLURRY -> Action.HIGH_FIVE_BOTH;
                    case MARK_SHOE -> Action.MARK_ICON;
                    case IDLE -> Action.GUARD;
                };
                if (pupMove == PupMove.PAW_FLURRY) {
                    y -= (int) Math.round(14 * Math.abs(Math.sin((age - 0.65) * 10)));
                }
            } else {
                double t = Math.min(1, (age - 1.45) / 0.75);
                x = (int) Math.round(targetX + (homeX - targetX) * t);
                action = pupCarryPaper ? Action.RETURN_BALL : Action.RUN;
                look = -1;
            }
        }

        Graphics2D pup = (Graphics2D) g.create();
        pup.translate(x, y);
        pup.scale(0.68, 0.68);
        dog.draw(pup, action, now, look);
        pup.dispose();

        if (pupCarryPaper) {
            g.setColor(Color.WHITE);
            g.fillRect(x + 14, y + 48, 20, 14);
            g.setColor(Cabin.BORDER);
            g.drawRect(x + 14, y + 48, 20, 14);
        }
        if (now < pupLineUntil && !pupLine.isEmpty()) {
            drawBubble(g, pupLine, Math.max(12, x - 4), y - 28, false);
        }
    }

    private void drawParticles(Graphics2D g, double now) {
        for (Particle pt : particles) {
            float alpha = (float) Math.max(0, Math.min(1, 1 - (now - pt.born) / pt.life));
            Graphics2D pg = (Graphics2D) g.create();
            pg.setComposite(AlphaComposite.SrcOver.derive(alpha));
            pg.translate(pt.x, pt.y);
            pg.rotate(pt.rot);
            switch (pt.kind) {
                case STAR -> drawStar(pg, 0, 0, 6.5, new Color(242, 188, 52));
                case PAPER -> {
                    pg.setColor(Color.WHITE);
                    pg.fillRect(-7, -5, 14, 10);
                    pg.setColor(Cabin.BORDER);
                    pg.drawRect(-7, -5, 14, 10);
                }
                case DROP -> {
                    pg.setColor(new Color(129, 174, 198));
                    pg.fillOval(-3, -4, 6, 8);
                }
                case BUTTON -> {
                    pg.setColor(new Color(45, 48, 56));
                    pg.fillOval(-4, -4, 8, 8);
                }
            }
            pg.dispose();
        }
    }

    private void drawFloaters(Graphics2D g, double now) {
        g.setFont(Cabin.font(Font.BOLD, 17f));
        for (FloatingText ft : floaters) {
            double age = now - ft.born;
            float alpha = (float) Math.max(0, Math.min(1, 1 - age / 0.9));
            int a = Math.round(alpha * 255);
            int x = (int) ft.x, y = (int) (ft.y - age * 36);
            g.setColor(new Color(255, 250, 236, a));
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    if (dx != 0 || dy != 0) g.drawString(ft.text, x + dx, y + dy);
                }
            }
            g.setColor(new Color(ft.color.getRed(), ft.color.getGreen(), ft.color.getBlue(), a));
            g.drawString(ft.text, x, y);
        }
    }

    private static void drawStar(Graphics2D g, double x, double y, double r, Color color) {
        Path2D star = new Path2D.Double();
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            double len = i % 2 == 0 ? r : r * 0.38;
            double px = x + Math.cos(a) * len, py = y + Math.sin(a) * len;
            if (i == 0) star.moveTo(px, py); else star.lineTo(px, py);
        }
        star.closePath();
        g.setColor(color);
        g.fill(star);
    }

    private void drawBubble(Graphics2D g, String text, int cx, int y, boolean clampRight) {
        g.setFont(Cabin.font(Font.PLAIN, 12.5f));
        FontMetrics fm = g.getFontMetrics();
        int bw = fm.stringWidth(text) + 20;
        int bh = 28;
        int x = cx - bw / 2;
        if (clampRight) x = Math.min(getWidth() - bw - 10, Math.max(10, x));
        else x = Math.max(10, Math.min(getWidth() - bw - 10, x));
        int by = Math.max(46, y);
        g.setColor(new Color(255, 252, 244, 245));
        g.fillRoundRect(x, by, bw, bh, 14, 14);
        int tipX = Math.max(x + 14, Math.min(x + bw - 14, cx));
        Polygon tail = new Polygon(new int[]{tipX - 5, tipX + 5, tipX}, new int[]{by + bh - 1, by + bh - 1, by + bh + 6}, 3);
        g.fillPolygon(tail);
        g.setColor(Cabin.BORDER);
        g.drawRoundRect(x, by, bw, bh, 14, 14);
        g.drawLine(tipX - 5, by + bh, tipX, by + bh + 6);
        g.drawLine(tipX + 5, by + bh, tipX, by + bh + 6);
        g.setColor(Cabin.INK);
        g.drawString(text, x + 10, by + 18);
    }
}
