import java.awt.*;
import java.awt.geom.*;
import java.time.LocalTime;
import java.util.Random;

/**
 * Long-running immersive desktop scenes for Desk Pup:
 * 1. OFFICE_WORK ("陪你搬砖"): Mirrors the user's real-time keyboard rhythm & mouse movement with a mini desk,
 *    glowing monitor, keyboard, and mouse while muttering relatable office buzzwords.
 * 2. HIKING_TRIP ("森林徒步"): Scenic scrolling nature hike across Snow Peak, River Stream, Meadow, Forest,
 *    and Lakeside Camp — dynamically tinted by time of day (sunrise, day, sunset, night) & weather, with
 *    a tiny backpack, trekking pole, photo-snap moments, map-reading, and night lantern.
 */
final class LongActivities {
    enum Mode { NONE, OFFICE_WORK, HIKING_TRIP }

    enum HikeScene {
        FOREST("幽静森林"),
        RIVER_STREAM("溪水河流"),
        SNOW_PEAK("云端雪山"),
        MEADOW("微风草原"),
        CAMP_HIKE("湖畔露营");
        final String label;
        HikeScene(String label) { this.label = label; }
    }

    private enum HikeMoment { WALKING, PHOTO, MAP, DRINK }

    private static final String[] OFFICE_LINES = {
            "对齐一下颗粒度…",
            "先拉个会赋能一下",
            "抓手呢？我的抓手呢！",
            "正在打通全链路闭环…",
            "马上沉淀一份方法论",
            "这个排期有点紧啊…",
            "先这样，明天再复盘",
            "底层逻辑好像通了！"
    };

    private static final String[] OFFICE_FAST_LINES = {
            "别急，我也在狂敲！",
            "键盘都要冒烟啦！",
            "这波手速直接拉满！"
    };

    private final Random rng = new Random();
    private Mode mode = Mode.NONE;
    private HikeScene hikeScene = HikeScene.FOREST;
    private HikeMoment hikeMoment = HikeMoment.WALKING;
    private long startedAt;
    private long endsAt;
    private long cooldownUntil;
    private long nextLineAt;
    private long momentUntil;
    private long photoFlashAt;
    private int lastKeyCount;
    private int recentKeyBurst;

    boolean active() { return mode != Mode.NONE; }
    Mode mode() { return mode; }
    HikeScene hikeScene() { return hikeScene; }

    /** Called every second from Pup.tick() to manage random starts, chatter, and graceful finish. */
    boolean tick(Pup pet, LocalTime time, OwnerActivity owner, Weather weather) {
        long nowMs = System.currentTimeMillis();
        long nowNs = System.nanoTime();
        if (owner != null) owner.pollPointer();

        if (mode != Mode.NONE) {
            if (nowMs >= endsAt) {
                finishNaturally(pet);
                return false;
            }
            if (mode == Mode.OFFICE_WORK) {
                // If user has been away from input for > 25s, pack up the mini desk gracefully
                if (owner != null && !owner.busy && !owner.recentlyMovedMouse(nowNs, 25_000) && !owner.recentlyTyped(nowNs, 25_000)) {
                    finishNaturally(pet);
                    return false;
                }
                if (owner != null) {
                    int deltaKeys = owner.keyStrokeCount - lastKeyCount;
                    lastKeyCount = owner.keyStrokeCount;
                    recentKeyBurst = Math.max(0, deltaKeys);
                }
                // Keep Action.OFFICE_WORK alive without expiring
                pet.action = Action.OFFICE_WORK;
                pet.until = nowMs + 5_000;
                if (nowMs >= nextLineAt) {
                    String line = recentKeyBurst >= 6
                            ? I18n.t(OFFICE_FAST_LINES[rng.nextInt(OFFICE_FAST_LINES.length)])
                            : I18n.t(OFFICE_LINES[rng.nextInt(OFFICE_LINES.length)]);
                    pet.say(line);
                    nextLineAt = nowMs + 22_000 + rng.nextInt(16_000);
                }
            } else if (mode == Mode.HIKING_TRIP) {
                if (hikeMoment != HikeMoment.WALKING && nowMs >= momentUntil) {
                    hikeMoment = HikeMoment.WALKING;
                } else if (hikeMoment == HikeMoment.WALKING && rng.nextInt(22) == 0) {
                    HikeMoment[] picks = { HikeMoment.PHOTO, HikeMoment.MAP, HikeMoment.DRINK };
                    hikeMoment = picks[rng.nextInt(picks.length)];
                    momentUntil = nowMs + 4_500;
                    if (hikeMoment == HikeMoment.PHOTO) {
                        photoFlashAt = nowNs;
                        pet.say(I18n.t("咔嚓！拍张风景照留念！"));
                    } else if (hikeMoment == HikeMoment.MAP) {
                        pet.say(I18n.t("看看地图，前面更好看～"));
                    } else {
                        pet.say(I18n.t("喝口山泉水继续走！"));
                    }
                    nextLineAt = nowMs + 20_000;
                }
                pet.action = Action.HIKING_TRIP;
                pet.until = nowMs + 5_000;
                if (nowMs >= nextLineAt) {
                    pet.say(pickHikeLine(hikeScene, time));
                    nextLineAt = nowMs + 24_000 + rng.nextInt(16_000);
                }
            }
            return true;
        }

        // Not currently active: check if we should randomly trigger a long scene
        if (nowMs < cooldownUntil) return false;

        // 1. When user is actively busy working: occasional chance to pull out the mini desk & mirror them
        if (owner != null && owner.busy && rng.nextInt(55) == 0) {
            startOfficeWork(pet, owner);
            return true;
        }

        // 2. When user is not busy (or peacefully idle): occasional chance to pack a backpack & go hiking!
        if (owner != null && !owner.busy && rng.nextInt(75) == 0) {
            startHiking(pet, chooseSceneForContext(time, weather), time);
            return true;
        }

        return false;
    }

    void startOfficeWork(Pup pet, OwnerActivity owner) {
        long nowMs = System.currentTimeMillis();
        mode = Mode.OFFICE_WORK;
        startedAt = nowMs;
        endsAt = nowMs + (120_000L + rng.nextInt(120_000)); // 2 ~ 4 minutes
        nextLineAt = nowMs + 16_000 + rng.nextInt(10_000);
        lastKeyCount = owner == null ? 0 : owner.keyStrokeCount;
        recentKeyBurst = 0;
        pet.roaming.target = null;
        pet.act(Action.OFFICE_WORK, I18n.t("搬出小电脑，陪你一起卷！"), 15);
    }

    void startHiking(Pup pet, HikeScene scene, LocalTime time) {
        long nowMs = System.currentTimeMillis();
        mode = Mode.HIKING_TRIP;
        hikeScene = scene == null ? HikeScene.FOREST : scene;
        hikeMoment = HikeMoment.WALKING;
        startedAt = nowMs;
        endsAt = nowMs + (100_000L + rng.nextInt(90_000)); // 1.7 ~ 3.2 minutes
        nextLineAt = nowMs + 18_000 + rng.nextInt(10_000);
        pet.roaming.target = null;
        pet.act(Action.HIKING_TRIP, pickHikeIntro(hikeScene, time), 15);
    }

    /** Immediately packs away all props when the user pets, clicks, drags, or feeds the pet. */
    void interrupt(Pup pet, boolean speak) {
        if (mode == Mode.NONE) return;
        Mode prev = mode;
        mode = Mode.NONE;
        hikeMoment = HikeMoment.WALKING;
        cooldownUntil = System.currentTimeMillis() + 90_000L;
        if (speak) {
            pet.say(prev == Mode.OFFICE_WORK
                    ? I18n.t("不卷啦！收起电脑陪你玩～")
                    : I18n.t("徒步回来啦！陪你聊会儿～"));
        }
    }

    private void finishNaturally(Pup pet) {
        Mode prev = mode;
        mode = Mode.NONE;
        hikeMoment = HikeMoment.WALKING;
        cooldownUntil = System.currentTimeMillis() + 180_000L; // 3-min breather before next long scene
        if (prev == Mode.OFFICE_WORK) {
            pet.act(Action.STRETCH, I18n.t("收工伸个懒腰，我去玩会啦～"), 6);
        } else {
            pet.act(Action.GREET, I18n.t("徒步回来啦，风景超美的！"), 6);
        }
    }

    private HikeScene chooseSceneForContext(LocalTime time, Weather weather) {
        int hour = time.getHour();
        if (weather != null && weather.current()) {
            if (weather.snowing() || weather.temperature <= 6) {
                return rng.nextInt(3) == 0 ? HikeScene.CAMP_HIKE : HikeScene.SNOW_PEAK;
            }
        }
        if (hour >= 19 || hour < 5) {
            return rng.nextBoolean() ? HikeScene.CAMP_HIKE : HikeScene.FOREST;
        }
        if (hour >= 17) {
            return rng.nextBoolean() ? HikeScene.CAMP_HIKE : HikeScene.RIVER_STREAM;
        }
        HikeScene[] daytime = { HikeScene.FOREST, HikeScene.RIVER_STREAM, HikeScene.MEADOW, HikeScene.SNOW_PEAK };
        return daytime[rng.nextInt(daytime.length)];
    }

    private String pickHikeIntro(HikeScene scene, LocalTime time) {
        int h = time.getHour();
        boolean night = h >= 19 || h < 5;
        return switch (scene) {
            case SNOW_PEAK -> I18n.t("背上小包，去雪山徒步啦！");
            case RIVER_STREAM -> I18n.t("听！去小溪边散步看水啦～");
            case MEADOW -> I18n.t("出发！去大草原吹风打滚！");
            case CAMP_HIKE -> night ? I18n.t("点起营地篝火，看星星去～") : I18n.t("去湖边扎个小帐篷露营吧！");
            case FOREST -> night ? I18n.t("提上小灯笼，夜游森林去！") : I18n.t("背上行囊，森林徒步出发！");
        };
    }

    private String pickHikeLine(HikeScene scene, LocalTime time) {
        int h = time.getHour();
        boolean night = h >= 19 || h < 5;
        boolean sunset = h >= 17 && h < 19;
        if (night && rng.nextBoolean()) return I18n.t("晚上的星空真亮呀，好安静～");
        if (sunset && rng.nextBoolean()) return I18n.t("晚霞把天空染成橘子色啦！");
        return switch (scene) {
            case SNOW_PEAK -> rng.nextBoolean() ? I18n.t("雪山顶上的云离我好近！") : I18n.t("一步一步爬山，腿脚倍棒！");
            case RIVER_STREAM -> rng.nextBoolean() ? I18n.t("溪水叮咚响，真清凉呀～") : I18n.t("河里好像有条小鱼游过去！");
            case MEADOW -> rng.nextBoolean() ? I18n.t("草原的风吹得毛毛好舒服！") : I18n.t("这片草坡开满小野花啦～");
            case CAMP_HIKE -> rng.nextBoolean() ? I18n.t("烤着营地小火，闻着草木香～") : I18n.t("湖面亮晶晶的，好治愈呀！");
            case FOREST -> rng.nextBoolean() ? I18n.t("松树林里全是清新的味道～") : I18n.t("踩着落叶沙沙响，真惬意！");
        };
    }

    // ==================== Painting ====================

    void paintBehind(Graphics2D raw, double elapsed, LocalTime time, OwnerActivity owner) {
        if (mode == Mode.HIKING_TRIP) {
            paintHikeBackdrop(raw, elapsed, time);
        } else if (mode == Mode.OFFICE_WORK) {
            paintOfficeGlow(raw, elapsed, time);
        }
    }

    void paintFront(Graphics2D raw, double elapsed, long nowNs, LocalTime time, OwnerActivity owner) {
        if (mode == Mode.OFFICE_WORK) {
            paintOfficeDesk(raw, elapsed, nowNs, owner);
        } else if (mode == Mode.HIKING_TRIP) {
            paintHikeGear(raw, elapsed, nowNs, time);
        }
    }

    private void paintOfficeGlow(Graphics2D raw, double elapsed, LocalTime time) {
        Graphics2D g = (Graphics2D) raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int h = time.getHour();
        boolean night = h >= 19 || h < 6;
        float alpha = night ? 0.32f : 0.16f;
        g.setPaint(new RadialGradientPaint(88f, 138f, 62f,
                new float[]{0f, 1f},
                new Color[]{new Color(148, 214, 255, Math.round(255 * alpha)), new Color(148, 214, 255, 0)}));
        g.fill(new Ellipse2D.Double(26, 76, 124, 124));
        g.dispose();
    }

    private void paintOfficeDesk(Graphics2D raw, double elapsed, long nowNs, OwnerActivity owner) {
        if (owner != null) owner.pollPointer();
        boolean typing = owner != null && (owner.recentlyTyped(nowNs, 420)
                || (owner.recentlyMovedMouse(nowNs, 800) && Math.sin(elapsed * 9.0) > 0.35));
        double mx = owner == null ? 0.5 : owner.mouseNormX;
        double my = owner == null ? 0.5 : owner.mouseNormY;
        int keyPulse = owner == null ? 0 : owner.keyStrokeCount;

        Graphics2D g = (Graphics2D) raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // Mini wooden desk surface right in front of the pet
        g.setColor(new Color(74, 52, 34, 55));
        g.fill(new Ellipse2D.Double(46, 171, 152, 12));
        g.setPaint(new GradientPaint(120, 152, new Color(214, 174, 124), 120, 174, new Color(176, 132, 84)));
        g.fillRoundRect(48, 153, 148, 21, 9, 9);
        g.setColor(new Color(122, 84, 48));
        g.setStroke(new BasicStroke(1.4f));
        g.drawRoundRect(48, 153, 148, 21, 9, 9);

        // 1. Mini glowing monitor on the left side of the desk
        int monX = 56, monY = 114;
        g.setColor(new Color(62, 68, 76));
        g.fillRoundRect(monX + 14, monY + 34, 12, 8, 3, 3);
        g.fillRoundRect(monX + 8, monY + 39, 24, 4, 2, 2);
        g.setColor(new Color(44, 50, 58));
        g.fillRoundRect(monX, monY, 42, 35, 6, 6);
        g.setColor(new Color(28, 42, 56));
        g.fillRoundRect(monX + 3, monY + 3, 36, 27, 4, 4);

        // Scrolling mini code / chart lines on monitor
        double scrollSpeed = typing ? 16.0 : 4.0;
        double scrollOff = (elapsed * scrollSpeed) % 6.0;
        Shape oldClip = g.getClip();
        g.setClip(new RoundRectangle2D.Double(monX + 3, monY + 3, 36, 27, 4, 4));
        Color[] codeColors = { new Color(116, 224, 172), new Color(126, 198, 255), new Color(252, 210, 118), new Color(242, 148, 138) };
        for (int row = 0; row < 5; row++) {
            int ly = (int) Math.round(monY + 6 + row * 6 - scrollOff);
            int lw = 12 + ((row * 7 + keyPulse * 3) % 18);
            g.setColor(codeColors[row % codeColors.length]);
            g.fillRoundRect(monX + 6, ly, lw, 2, 1, 1);
        }
        g.setClip(oldClip);

        // 2. Mini keyboard in the center (keys bounce & light up with user typing!)
        int kbX = 104, kbY = 156;
        double kbBounce = typing ? Math.abs(Math.sin(elapsed * 24.0)) * 1.8 : 0.0;
        g.setColor(new Color(238, 234, 224));
        g.fillRoundRect(kbX, (int) Math.round(kbY + kbBounce), 44, 13, 4, 4);
        g.setColor(new Color(132, 124, 112));
        g.setStroke(new BasicStroke(1.1f));
        g.drawRoundRect(kbX, (int) Math.round(kbY + kbBounce), 44, 13, 4, 4);
        int activeKey = typing ? ((keyPulse + (int) (elapsed * 14)) % 10) : -1;
        for (int r = 0; r < 2; r++) {
            for (int c = 0; c < 5; c++) {
                int idx = r * 5 + c;
                g.setColor(idx == activeKey ? new Color(84, 168, 118) : new Color(172, 166, 156));
                g.fillRoundRect(kbX + 4 + c * 7, (int) Math.round(kbY + kbBounce) + 3 + r * 4, 5, 3, 1, 1);
            }
        }
        // Little typing sparkle when tapping fast
        if (typing) {
            double sp = (elapsed * 6.0) % 1.0;
            g.setColor(new Color(255, 210, 96, (int) (220 * (1 - sp))));
            g.setFont(Cabin.font(Font.BOLD, 10f));
            g.drawString("✦", kbX + 18 + (int) (Math.sin(elapsed * 12) * 8), (int) (kbY - 4 - sp * 10));
        }

        // 3. Mini mousepad + live-mirrored mouse on the right!
        int padX = 154, padY = 155;
        g.setColor(new Color(86, 114, 98, 210));
        g.fillRoundRect(padX, padY, 34, 16, 5, 5);
        int mDrawX = padX + 4 + (int) Math.round(mx * 18.0);
        int mDrawY = padY + 2 + (int) Math.round(my * 6.0);
        // Subtle mouse cord curving toward monitor
        g.setColor(new Color(94, 94, 98, 170));
        g.setStroke(new BasicStroke(1.1f));
        g.draw(new QuadCurve2D.Double(mDrawX + 5, mDrawY, padX + 6, padY - 4, monX + 40, monY + 34));
        // Mini mouse body
        g.setColor(new Color(250, 248, 244));
        g.fill(new Ellipse2D.Double(mDrawX, mDrawY, 10, 12));
        g.setColor(new Color(102, 100, 96));
        g.draw(new Ellipse2D.Double(mDrawX, mDrawY, 10, 12));
        g.drawLine(mDrawX + 5, mDrawY + 1, mDrawX + 5, mDrawY + 5);

        // Little cute mug next to monitor
        g.setColor(new Color(232, 128, 86));
        g.fillRoundRect(monX + 43, 146, 8, 9, 3, 3);
        g.dispose();
    }

    private void paintHikeBackdrop(Graphics2D raw, double elapsed, LocalTime time) {
        Graphics2D g = (Graphics2D) raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        RoundRectangle2D card = new RoundRectangle2D.Double(40, 46, 162, 134, 22, 22);
        Shape oldClip = g.getClip();
        g.setClip(card);

        int h = time.getHour();
        boolean sunrise = h >= 5 && h < 8;
        boolean sunset = h >= 17 && h < 19;
        boolean night = h >= 19 || h < 5;

        // 1. Time-of-day sky gradient
        Color skyTop, skyBot;
        if (night) {
            skyTop = new Color(28, 36, 68);
            skyBot = new Color(64, 78, 118);
        } else if (sunrise) {
            skyTop = new Color(138, 164, 212);
            skyBot = new Color(252, 198, 152);
        } else if (sunset) {
            skyTop = new Color(118, 96, 148);
            skyBot = new Color(246, 146, 108);
        } else {
            skyTop = new Color(132, 196, 236);
            skyBot = new Color(224, 244, 250);
        }
        g.setPaint(new GradientPaint(120, 46, skyTop, 120, 136, skyBot));
        g.fill(card);

        // Celestial body (sun / sunset disc / crescent moon + stars)
        if (night) {
            g.setColor(new Color(250, 242, 198));
            Area moon = new Area(new Ellipse2D.Double(166, 56, 16, 16));
            moon.subtract(new Area(new Ellipse2D.Double(171, 53, 14, 14)));
            g.fill(moon);
            for (int i = 0; i < 9; i++) {
                int sx = 52 + (i * 19) % 140;
                int sy = 54 + (i * 13) % 42;
                int a = 120 + (int) (110 * Math.abs(Math.sin(elapsed * 2.2 + i)));
                g.setColor(new Color(255, 252, 226, a));
                g.fillOval(sx, sy, 2, 2);
            }
        } else {
            Color sunCol = sunset ? new Color(255, 132, 92) : sunrise ? new Color(255, 186, 112) : new Color(255, 234, 138);
            int sunY = (sunrise || sunset) ? 88 : 58;
            g.setColor(sunCol);
            g.fillOval(162, sunY, 20, 20);
            // Soft drifting clouds
            g.setColor(new Color(255, 255, 255, sunset ? 130 : 185));
            double cOff = (elapsed * 7.0) % 180.0;
            for (int i = 0; i < 2; i++) {
                double cx = 205 - ((cOff + i * 92) % 180);
                double cy = 62 + i * 16;
                g.fill(new Ellipse2D.Double(cx, cy, 24, 10));
                g.fill(new Ellipse2D.Double(cx + 8, cy - 5, 18, 11));
            }
        }

        // 2. Scene-specific parallax landscape
        double slowScroll = (elapsed * 14.0) % 162.0;
        double fastScroll = (elapsed * 30.0) % 48.0;
        switch (hikeScene) {
            case SNOW_PEAK -> {
                // Distant snow-capped peaks
                Color mtn = night ? new Color(64, 78, 108) : new Color(118, 142, 168);
                Color snow = night ? new Color(206, 218, 238) : new Color(248, 252, 255);
                for (int rep = 0; rep < 2; rep++) {
                    double bx = 40 - slowScroll + rep * 162;
                    paintPeak(g, bx + 20, 142, 76, 64, mtn, snow);
                    paintPeak(g, bx + 95, 144, 84, 72, mtn.darker(), snow);
                }
                g.setColor(night ? new Color(82, 96, 118) : new Color(204, 218, 228));
                g.fillRect(40, 136, 162, 46);
            }
            case RIVER_STREAM -> {
                // Rolling hills + sparkling river stream
                g.setColor(night ? new Color(46, 72, 66) : new Color(128, 182, 132));
                g.fillOval(26, 106, 120, 56);
                g.fillOval(112, 102, 110, 60);
                g.setColor(night ? new Color(46, 86, 124) : new Color(96, 184, 224));
                g.fillRect(40, 130, 162, 26);
                g.setColor(new Color(232, 248, 255, 180));
                g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                for (int i = 0; i < 6; i++) {
                    double rx = 205 - ((elapsed * 24 + i * 32) % 175);
                    double ry = 136 + (i % 3) * 6;
                    g.draw(new Line2D.Double(rx, ry, rx + 12, ry));
                }
                g.setColor(night ? new Color(76, 84, 72) : new Color(172, 198, 132));
                g.fillRect(40, 152, 162, 30);
            }
            case MEADOW -> {
                // Bright rolling meadow with swaying wildflowers
                g.setColor(night ? new Color(46, 82, 62) : new Color(138, 198, 114));
                g.fillOval(20, 114, 140, 62);
                g.setColor(night ? new Color(38, 72, 54) : new Color(118, 184, 96));
                g.fillOval(92, 118, 140, 68);
                g.fillRect(40, 142, 162, 40);
                Color[] petals = { new Color(255, 222, 106), new Color(255, 168, 178), new Color(248, 250, 244) };
                for (int i = 0; i < 8; i++) {
                    double fx = 205 - ((elapsed * 26 + i * 22) % 172);
                    double fy = 148 + (i % 3) * 8;
                    g.setColor(petals[i % petals.length]);
                    g.fill(new Ellipse2D.Double(fx, fy, 4, 4));
                }
            }
            case CAMP_HIKE -> {
                // Distant ridge + calm lake + glowing cozy campsite tent
                g.setColor(night ? new Color(42, 56, 74) : new Color(102, 144, 132));
                g.fillOval(22, 104, 124, 54);
                g.fillOval(110, 108, 118, 52);
                g.setColor(night ? new Color(40, 64, 96) : new Color(106, 172, 206));
                g.fillRect(40, 130, 162, 20);
                g.setColor(night ? new Color(42, 66, 54) : new Color(114, 164, 102));
                g.fillRect(40, 146, 162, 36);
                // Cozy tent in background
                int tx = 148, ty = 146;
                Polygon tent = new Polygon(new int[]{tx, tx + 22, tx + 44}, new int[]{ty, ty - 28, ty}, 3);
                g.setColor(new Color(228, 132, 74));
                g.fillPolygon(tent);
                Polygon door = new Polygon(new int[]{tx + 15, tx + 22, tx + 29}, new int[]{ty, ty - 16, ty}, 3);
                g.setColor(night ? new Color(255, 214, 118) : new Color(96, 62, 46));
                g.fillPolygon(door);
                // Mini campfire beside tent (especially cozy at night/sunset)
                double fl = Math.sin(elapsed * 12) * 2.0;
                g.setColor(new Color(248, 114, 42));
                g.fill(new Ellipse2D.Double(132, 140 + fl * 0.4, 10, 10));
                g.setColor(new Color(255, 214, 86));
                g.fill(new Ellipse2D.Double(134, 142 + fl * 0.2, 6, 6));
            }
            case FOREST -> {
                // Layered scrolling pine trees
                Color backPine = night ? new Color(34, 62, 54) : new Color(76, 134, 96);
                Color frontPine = night ? new Color(26, 48, 42) : new Color(54, 108, 74);
                g.setColor(night ? new Color(42, 66, 52) : new Color(122, 168, 108));
                g.fillRect(40, 136, 162, 46);
                for (int i = 0; i < 6; i++) {
                    double px = 208 - ((elapsed * 16 + i * 32) % 192);
                    paintPine(g, px, 144, 18, 34, i % 2 == 0 ? backPine : frontPine);
                }
            }
        }

        // 3. Scrolling dirt hiking trail under the pet's feet
        g.setColor(night ? new Color(92, 80, 66) : new Color(214, 188, 142));
        g.fillRect(40, 158, 162, 22);
        g.setColor(night ? new Color(72, 62, 50) : new Color(182, 152, 108));
        for (int i = 0; i < 5; i++) {
            double sx = 204 - ((fastScroll + i * 36) % 180);
            g.fill(new Ellipse2D.Double(sx, 166 + (i % 2) * 4, 8, 3));
        }

        g.setClip(oldClip);
        // Subtle postcard frame border
        g.setColor(new Color(255, 252, 244, 165));
        g.setStroke(new BasicStroke(2.0f));
        g.draw(card);
        g.dispose();
    }

    private void paintHikeGear(Graphics2D raw, double elapsed, long nowNs, LocalTime time) {
        Graphics2D g = (Graphics2D) raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        double bob = Math.sin(elapsed * 7.5) * 2.0;

        // Cute forest-green hiking backpack slung at the pet's back/side
        int bpX = 76, bpY = (int) Math.round(118 + bob);
        g.setColor(new Color(62, 118, 82));
        g.fillRoundRect(bpX, bpY, 22, 24, 8, 8);
        g.setColor(new Color(44, 84, 58));
        g.setStroke(new BasicStroke(1.3f));
        g.drawRoundRect(bpX, bpY, 22, 24, 8, 8);
        // Top flap + golden buckle + rolled sleeping mat
        g.setColor(new Color(218, 168, 84));
        g.fillRoundRect(bpX + 2, bpY - 5, 18, 6, 4, 4);
        g.setColor(new Color(78, 142, 98));
        g.fillRoundRect(bpX + 2, bpY + 2, 18, 9, 4, 4);
        g.setColor(new Color(242, 206, 112));
        g.fillRect(bpX + 9, bpY + 9, 4, 4);

        // Wooden trekking pole in front
        double poleSwing = Math.sin(elapsed * 7.5) * 4.0;
        g.setColor(new Color(146, 98, 56));
        g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(154 + poleSwing * 0.4, 122 + bob, 160 - poleSwing, 166));
        g.setColor(new Color(224, 92, 68));
        g.draw(new Line2D.Double(151 + poleSwing * 0.4, 122 + bob, 157 + poleSwing * 0.4, 122 + bob));

        // Nighttime warm hanging lantern on the pole
        int h = time.getHour();
        if (h >= 19 || h < 5) {
            int lx = 158, ly = (int) Math.round(129 + bob);
            g.setPaint(new RadialGradientPaint(lx, ly + 4, 24f,
                    new float[]{0f, 1f},
                    new Color[]{new Color(255, 222, 124, 150), new Color(255, 222, 124, 0)}));
            g.fill(new Ellipse2D.Double(lx - 24, ly - 20, 48, 48));
            g.setColor(new Color(255, 226, 126));
            g.fillRoundRect(lx - 4, ly, 8, 10, 3, 3);
            g.setColor(new Color(74, 56, 42));
            g.drawRoundRect(lx - 4, ly, 8, 10, 3, 3);
        }

        // Special tourist moments: snapping a photo or reading a trail map!
        if (hikeMoment == HikeMoment.PHOTO) {
            int cx = 148, cy = (int) Math.round(108 + bob);
            g.setColor(new Color(52, 56, 62));
            g.fillRoundRect(cx, cy, 18, 13, 4, 4);
            g.setColor(new Color(168, 212, 232));
            g.fillOval(cx + 5, cy + 3, 8, 8);
            g.setColor(Color.WHITE);
            g.drawOval(cx + 5, cy + 3, 8, 8);
            double flashAge = (nowNs - photoFlashAt) / 1e9;
            if (flashAge >= 0 && flashAge < 0.35) {
                int a = (int) (230 * (1.0 - flashAge / 0.35));
                g.setColor(new Color(255, 255, 240, Math.max(0, a)));
                g.fill(new Ellipse2D.Double(cx - 10, cy - 10, 38, 34));
            }
        } else if (hikeMoment == HikeMoment.MAP) {
            int mx = 144, my = (int) Math.round(114 + bob);
            g.setColor(new Color(248, 238, 210));
            g.fillRoundRect(mx, my, 22, 16, 3, 3);
            g.setColor(new Color(172, 146, 104));
            g.drawRoundRect(mx, my, 22, 16, 3, 3);
            g.drawLine(mx + 7, my + 1, mx + 7, my + 15);
            g.drawLine(mx + 14, my + 1, mx + 14, my + 15);
            g.setColor(new Color(214, 78, 62));
            g.drawLine(mx + 4, my + 11, mx + 11, my + 6);
            g.drawLine(mx + 11, my + 6, mx + 18, my + 9);
        }
        g.dispose();
    }

    private static void paintPeak(Graphics2D g, double cx, double baseY, double w, double h, Color rock, Color snow) {
        Polygon p = new Polygon(
                new int[]{(int) (cx - w / 2), (int) cx, (int) (cx + w / 2)},
                new int[]{(int) baseY, (int) (baseY - h), (int) baseY}, 3);
        g.setColor(rock);
        g.fillPolygon(p);
        Polygon cap = new Polygon(
                new int[]{(int) (cx - w * 0.19), (int) cx, (int) (cx + w * 0.19)},
                new int[]{(int) (baseY - h * 0.62), (int) (baseY - h), (int) (baseY - h * 0.62)}, 3);
        g.setColor(snow);
        g.fillPolygon(cap);
    }

    private static void paintPine(Graphics2D g, double cx, double baseY, double w, double h, Color color) {
        g.setColor(new Color(98, 68, 44));
        g.fillRect((int) (cx - 2), (int) (baseY - 7), 4, 8);
        g.setColor(color);
        for (int tier = 0; tier < 2; tier++) {
            double ty = baseY - 6 - tier * (h * 0.34);
            double tw = w * (1.0 - tier * 0.22);
            double th = h * 0.56;
            Polygon tri = new Polygon(
                    new int[]{(int) (cx - tw / 2), (int) cx, (int) (cx + tw / 2)},
                    new int[]{(int) ty, (int) (ty - th), (int) ty}, 3);
            g.fillPolygon(tri);
        }
    }
}
