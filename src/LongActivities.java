import java.awt.*;
import java.awt.geom.*;
import java.time.LocalTime;
import java.util.Random;

/**
 * Long-running immersive desktop scenes for Desk Pup:
 * 1. OFFICE_WORK ("陪你搬砖"): Mirrors the user's real-time keyboard rhythm & mouse movement with a mini desk,
 *    glowing monitor, keyboard, and mouse while muttering relatable office buzzwords.
 * 2. HIKING_TRIP ("森林徒步"): Widescreen cinematic hiking theater (480x268) with smooth zoom-out/in transition,
 *    procedural 3-layer parallax:
 *      - Far: multi-ridge mountains with sunlit pink (sunset/sunrise), snow-white (day), or deep-blue (night) peaks;
 *        sky synced to local weather (or randomized when weather is off).
 *      - Mid: rolling hills, layered pines & broadleaf trees, cozy chimney houses (lit at night), sparkling stream,
 *        and occasional passing vintage cars along a country lane.
 *      - Near: individually rendered swaying grass blades (behind & in front of paws) + wildflowers.
 *      - Critters: interactive fluttering butterflies, buzzing bees, and hopping crickets with pet dialogue.
 *      - Controls: single-click to sprint faster; double-click to smoothly zoom back to normal desk mode.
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

    private enum SkyMood { CLEAR, CLOUDY, RAIN, SNOW }
    private enum CritterKind { NONE, BUTTERFLY, BEE, CRICKET }

    static final int NORMAL_W = 244, NORMAL_H = 193;
    static final int HIKE_W = 480, HIKE_H = 268;
    private static final double TRANSITION_SEC = 0.85;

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
    private HikeScene hikeScene = HikeScene.SNOW_PEAK;
    private SkyMood hikeSky = SkyMood.CLEAR;
    private boolean exitingHike;
    private long transitionStartNs;
    private double transitionFrom;

    private long endsAt;
    private long cooldownUntil;
    private long nextLineAt;
    private long sprintUntilMs;
    private int lastKeyCount;
    private int recentKeyBurst;

    // Continuous travel distance so speed-ups (single-click sprint) stay silky smooth without jumps
    private double travelDist = 0.0;
    private long lastFrameNs = 0L;

    // Passing mid-ground car state
    private boolean carActive;
    private double carX;
    private double carSpeed;
    private Color carColor = new Color(214, 92, 74);

    // Encountered critter state (butterfly / bee / cricket)
    private CritterKind critter = CritterKind.NONE;
    private double critterX, critterY, critterPhase;
    private long critterEndMs;

    // Pre-seeded deterministic grass blades for crisp, jitter-free individual-blade rendering
    private static final int GRASS_COUNT = 64;
    private final double[] grassX = new double[GRASS_COUNT];
    private final double[] grassH = new double[GRASS_COUNT];
    private final double[] grassLean = new double[GRASS_COUNT];
    private final int[] grassShade = new int[GRASS_COUNT];
    private final boolean[] grassFront = new boolean[GRASS_COUNT];
    private final boolean[] grassFlower = new boolean[GRASS_COUNT];

    LongActivities() {
        Random r = new Random(42734L);
        for (int i = 0; i < GRASS_COUNT; i++) {
            grassX[i] = r.nextDouble() * 520.0;
            grassH[i] = 7.0 + r.nextDouble() * 11.0;
            grassLean[i] = -3.5 + r.nextDouble() * 7.0;
            grassShade[i] = r.nextInt(3);
            grassFront[i] = i % 3 == 0;
            grassFlower[i] = i % 11 == 0;
        }
    }

    boolean active() { return mode != Mode.NONE; }
    boolean isHiking() { return mode == Mode.HIKING_TRIP; }
    boolean isSprinting() { return mode == Mode.HIKING_TRIP && !exitingHike && System.currentTimeMillis() < sprintUntilMs; }
    Mode mode() { return mode; }
    HikeScene hikeScene() { return hikeScene; }

    /** Returns 0..1 smoothstep progress of the widescreen hike canvas transition. */
    double hikeTransition(long nowNs) {
        if (mode != Mode.HIKING_TRIP) return 0.0;
        double dt = Math.max(0.0, (nowNs - transitionStartNs) / 1e9);
        double t = Math.min(1.0, dt / TRANSITION_SEC);
        double eased = t * t * (3.0 - 2.0 * t);
        if (exitingHike) {
            return Math.max(0.0, transitionFrom * (1.0 - eased));
        }
        return transitionFrom + (1.0 - transitionFrom) * eased;
    }

    /** Advances smooth scroll distance & checks if exit transition finished. Returns true when hike just completed exit. */
    boolean stepFrame(long nowNs) {
        if (lastFrameNs == 0L) lastFrameNs = nowNs;
        double dt = Math.min(0.08, Math.max(0.0, (nowNs - lastFrameNs) / 1e9));
        lastFrameNs = nowNs;

        if (mode == Mode.HIKING_TRIP) {
            double speedMul = isSprinting() ? 2.35 : 1.0;
            travelDist += dt * 34.0 * speedMul;

            if (carActive) {
                carX -= dt * carSpeed;
                if (carX < -70) carActive = false;
            }
            if (critter != CritterKind.NONE) {
                long nowMs = System.currentTimeMillis();
                if (nowMs >= critterEndMs || critterX < -30) {
                    critter = CritterKind.NONE;
                } else {
                    critterPhase += dt * 6.5;
                    double cSpd = critter == CritterKind.CRICKET ? 24.0 * speedMul : (critter == CritterKind.BEE ? 34.0 : 28.0);
                    critterX -= dt * cSpd;
                }
            }
            if (exitingHike && hikeTransition(nowNs) <= 0.001) {
                mode = Mode.NONE;
                exitingHike = false;
                critter = CritterKind.NONE;
                carActive = false;
                return true;
            }
        }
        return false;
    }

    /** Single-click during hiking makes the pet burst into a joyful sprint! */
    void onHikeSingleClick(Pup pet) {
        if (mode != Mode.HIKING_TRIP || exitingHike) return;
        sprintUntilMs = System.currentTimeMillis() + 6_000L;
        pet.action = Action.RUN;
        String[] sprintLines = {
                I18n.t("冲呀！迎着风跑起来真爽！"),
                I18n.t("加速小跑！前面肯定更好看～"),
                I18n.t("哒哒哒！追风小能手上线！")
        };
        pet.say(sprintLines[rng.nextInt(sprintLines.length)]);
    }

    /** Double-click during hiking smoothly zooms back to the normal desk corner. */
    void requestSmoothExit(Pup pet, String farewell) {
        if (mode != Mode.HIKING_TRIP || exitingHike) return;
        long nowNs = System.nanoTime();
        transitionFrom = hikeTransition(nowNs);
        transitionStartNs = nowNs;
        exitingHike = true;
        sprintUntilMs = 0L;
        cooldownUntil = System.currentTimeMillis() + 120_000L;
        if (farewell != null && !farewell.isBlank()) {
            pet.say(farewell);
        }
    }

    /** Called every second from Pup.tick() to manage random starts, chatter, critters, cars, and graceful finish. */
    boolean tick(Pup pet, LocalTime time, OwnerActivity owner, Weather weather) {
        long nowMs = System.currentTimeMillis();
        long nowNs = System.nanoTime();
        if (owner != null) owner.pollPointer();

        if (mode != Mode.NONE) {
            if (mode == Mode.HIKING_TRIP && exitingHike) {
                return true;
            }
            if (nowMs >= endsAt) {
                finishNaturally(pet);
                return mode != Mode.NONE;
            }
            if (mode == Mode.OFFICE_WORK) {
                if (owner != null && !owner.busy && !owner.recentlyMovedMouse(nowNs, 25_000) && !owner.recentlyTyped(nowNs, 25_000)) {
                    finishNaturally(pet);
                    return false;
                }
                if (owner != null) {
                    int deltaKeys = owner.keyStrokeCount - lastKeyCount;
                    lastKeyCount = owner.keyStrokeCount;
                    recentKeyBurst = Math.max(0, deltaKeys);
                }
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
                // Keep walking or sprinting action alive
                pet.action = isSprinting() ? Action.RUN : Action.HIKING_TRIP;
                pet.until = nowMs + 5_000;

                // Spawn occasional passing country car in midground
                if (!carActive && rng.nextInt(14) == 0) {
                    carActive = true;
                    carX = HIKE_W + 40;
                    carSpeed = 48.0 + rng.nextDouble() * 28.0;
                    Color[] carColors = {
                            new Color(214, 92, 74), new Color(78, 146, 178),
                            new Color(232, 184, 72), new Color(96, 152, 108)
                    };
                    carColor = carColors[rng.nextInt(carColors.length)];
                }

                // Spawn occasional interactive critter (butterfly / bee / cricket) + pet chat!
                if (critter == CritterKind.NONE && rng.nextInt(12) == 0) {
                    CritterKind[] pool = { CritterKind.BUTTERFLY, CritterKind.BEE, CritterKind.CRICKET };
                    critter = pool[rng.nextInt(pool.length)];
                    critterX = HIKE_W - 24;
                    critterY = critter == CritterKind.CRICKET ? 228.0 : (146.0 + rng.nextDouble() * 44.0);
                    critterPhase = rng.nextDouble() * 6.0;
                    critterEndMs = nowMs + 14_000L;
                    String chat = switch (critter) {
                        case BUTTERFLY -> I18n.t("小蝴蝶你好呀！要去哪儿玩？");
                        case BEE -> I18n.t("小蜜蜂嗡嗡采蜜辛苦啦～");
                        case CRICKET -> I18n.t("草丛里有小蟋蟀在唱歌耶！");
                        case NONE -> null;
                    };
                    if (chat != null) {
                        pet.say(chat);
                        nextLineAt = nowMs + 18_000;
                    }
                }

                if (nowMs >= nextLineAt) {
                    pet.say(pickHikeLine(hikeScene, time));
                    nextLineAt = nowMs + 22_000 + rng.nextInt(14_000);
                }
            }
            return true;
        }

        if (nowMs < cooldownUntil) return false;

        // 1. Busy working -> occasional office mirror mode
        if (owner != null && owner.busy && rng.nextInt(55) == 0) {
            startOfficeWork(pet, owner);
            return true;
        }

        // 2. Relaxed / not busy -> occasional scenic forest hike!
        if (owner != null && !owner.busy && rng.nextInt(75) == 0) {
            startHiking(pet, chooseSceneForContext(time, weather), time, weather);
            return true;
        }

        return false;
    }

    void startOfficeWork(Pup pet, OwnerActivity owner) {
        long nowMs = System.currentTimeMillis();
        mode = Mode.OFFICE_WORK;
        exitingHike = false;
        endsAt = nowMs + (120_000L + rng.nextInt(120_000));
        nextLineAt = nowMs + 16_000 + rng.nextInt(10_000);
        lastKeyCount = owner == null ? 0 : owner.keyStrokeCount;
        recentKeyBurst = 0;
        pet.roaming.target = null;
        pet.act(Action.OFFICE_WORK, I18n.t("搬出小电脑，陪你一起卷！"), 15);
    }

    void startHiking(Pup pet, HikeScene scene, LocalTime time, Weather weather) {
        long nowMs = System.currentTimeMillis();
        long nowNs = System.nanoTime();
        mode = Mode.HIKING_TRIP;
        exitingHike = false;
        transitionFrom = 0.0;
        transitionStartNs = nowNs;
        lastFrameNs = nowNs;
        hikeScene = scene == null ? HikeScene.SNOW_PEAK : scene;
        hikeSky = chooseSkyMood(weather);
        critter = CritterKind.NONE;
        carActive = false;
        sprintUntilMs = 0L;
        endsAt = nowMs + (120_000L + rng.nextInt(100_000)); // 2 ~ 3.6 min cinematic walk
        nextLineAt = nowMs + 16_000 + rng.nextInt(10_000);
        pet.roaming.target = null;
        pet.act(Action.HIKING_TRIP, pickHikeIntro(hikeScene, time), 15);
    }

    /** Immediately interrupts office mode, or triggers smooth zoom-back for hiking. */
    void interrupt(Pup pet, boolean speak) {
        if (mode == Mode.NONE) return;
        if (mode == Mode.HIKING_TRIP) {
            requestSmoothExit(pet, speak ? I18n.t("徒步回来啦！陪你聊会儿～") : null);
            return;
        }
        mode = Mode.NONE;
        cooldownUntil = System.currentTimeMillis() + 90_000L;
        if (speak) pet.say(I18n.t("不卷啦！收起电脑陪你玩～"));
    }

    private void finishNaturally(Pup pet) {
        if (mode == Mode.HIKING_TRIP) {
            requestSmoothExit(pet, I18n.t("徒步回来啦，风景超美的！"));
            return;
        }
        mode = Mode.NONE;
        cooldownUntil = System.currentTimeMillis() + 180_000L;
        pet.act(Action.STRETCH, I18n.t("收工伸个懒腰，我去玩会啦～"), 6);
    }

    private SkyMood chooseSkyMood(Weather weather) {
        if (weather != null && weather.current()) {
            if (weather.snowing()) return SkyMood.SNOW;
            if (weather.raining()) return SkyMood.RAIN;
            if (weather.condition != null && (weather.condition.contains("云") || weather.condition.contains("雾"))) {
                return SkyMood.CLOUDY;
            }
            return SkyMood.CLEAR;
        }
        // When user has weather disabled, randomly pick a lively sky mood!
        int pick = rng.nextInt(10);
        if (pick < 5) return SkyMood.CLEAR;
        if (pick < 8) return SkyMood.CLOUDY;
        return pick == 8 ? SkyMood.RAIN : SkyMood.SNOW;
    }

    private HikeScene chooseSceneForContext(LocalTime time, Weather weather) {
        int hour = time.getHour();
        if (weather != null && weather.current() && (weather.snowing() || weather.temperature <= 6)) {
            return HikeScene.SNOW_PEAK;
        }
        if (hour >= 19 || hour < 5) return rng.nextBoolean() ? HikeScene.CAMP_HIKE : HikeScene.SNOW_PEAK;
        HikeScene[] all = HikeScene.values();
        return all[rng.nextInt(all.length)];
    }

    private String pickHikeIntro(HikeScene scene, LocalTime time) {
        int h = time.getHour();
        boolean night = h >= 19 || h < 5;
        return switch (scene) {
            case SNOW_PEAK -> I18n.t("背上小包去雪山徒步啦！单击加速、双击回来");
            case RIVER_STREAM -> I18n.t("去溪水山谷散步啦！单击小跑、双击回来");
            case MEADOW -> I18n.t("去风吹草低的草原撒欢！单击小跑、双击回来");
            case CAMP_HIKE -> night ? I18n.t("夜游雪山湖畔露营去！双击可以随时回来") : I18n.t("去林间小屋湖畔徒步！单击小跑、双击回来");
            case FOREST -> I18n.t("森林漫游出发！单击让我跑起来、双击回来");
        };
    }

    private String pickHikeLine(HikeScene scene, LocalTime time) {
        int h = time.getHour();
        boolean night = h >= 19 || h < 5;
        boolean sunset = (h >= 17 && h < 19) || (h >= 5 && h < 7);
        if (sunset && rng.nextBoolean()) return I18n.t("快看！夕阳把雪山顶染成粉红色啦～");
        if (night && rng.nextBoolean()) return I18n.t("夜晚深蓝色的雪山和星空真美呀！");
        if (hikeSky == SkyMood.RAIN && rng.nextBoolean()) return I18n.t("细雨蒙蒙的森林，空气好清新呀～");
        if (hikeSky == SkyMood.SNOW && rng.nextBoolean()) return I18n.t("飘雪花啦，踩在软绵绵的草地上真好玩！");
        return switch (scene) {
            case SNOW_PEAK -> I18n.t("远处的雪山顶白茫茫的，真壮观！");
            case RIVER_STREAM -> I18n.t("溪水叮咚响，路边还有小木屋呢～");
            case MEADOW -> I18n.t("风吹得小碎草沙沙响，好舒服呀！");
            case CAMP_HIKE -> I18n.t("小木屋亮起暖灯啦，真像童话世界～");
            case FOREST -> I18n.t("森林里的大树和小花都在跟我们招手！");
        };
    }

    /** Returns where the pet should gaze when a critter is nearby during hiking. */
    Point critterFocusPoint() {
        if (mode != Mode.HIKING_TRIP || critter == CritterKind.NONE) return null;
        return new Point((int) Math.round(critterX), (int) Math.round(critterY));
    }

    // ==================== Painting ====================

    void paintBehind(Graphics2D raw, int canvasW, int canvasH, double elapsed, long nowNs, LocalTime time, OwnerActivity owner) {
        if (mode == Mode.HIKING_TRIP) {
            double prog = hikeTransition(nowNs);
            if (prog > 0.01) paintHikeBackdrop(raw, canvasW, canvasH, elapsed, time, prog);
        } else if (mode == Mode.OFFICE_WORK) {
            paintOfficeGlow(raw, elapsed, time);
        }
    }

    void paintFront(Graphics2D raw, int canvasW, int canvasH, double elapsed, long nowNs, LocalTime time, OwnerActivity owner) {
        if (mode == Mode.OFFICE_WORK) {
            paintOfficeDesk(raw, elapsed, nowNs, owner);
        } else if (mode == Mode.HIKING_TRIP) {
            double prog = hikeTransition(nowNs);
            if (prog > 0.01) paintHikeForeground(raw, canvasW, canvasH, elapsed, time, prog);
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

        g.setColor(new Color(74, 52, 34, 55));
        g.fill(new Ellipse2D.Double(46, 171, 152, 12));
        g.setPaint(new GradientPaint(120, 152, new Color(214, 174, 124), 120, 174, new Color(176, 132, 84)));
        g.fillRoundRect(48, 153, 148, 21, 9, 9);
        g.setColor(new Color(122, 84, 48));
        g.setStroke(new BasicStroke(1.4f));
        g.drawRoundRect(48, 153, 148, 21, 9, 9);

        int monX = 56, monY = 114;
        g.setColor(new Color(62, 68, 76));
        g.fillRoundRect(monX + 14, monY + 34, 12, 8, 3, 3);
        g.fillRoundRect(monX + 8, monY + 39, 24, 4, 2, 2);
        g.setColor(new Color(44, 50, 58));
        g.fillRoundRect(monX, monY, 42, 35, 6, 6);
        g.setColor(new Color(28, 42, 56));
        g.fillRoundRect(monX + 3, monY + 3, 36, 27, 4, 4);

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
        if (typing) {
            double sp = (elapsed * 6.0) % 1.0;
            g.setColor(new Color(255, 210, 96, (int) (220 * (1 - sp))));
            g.setFont(Cabin.font(Font.BOLD, 10f));
            g.drawString("✦", kbX + 18 + (int) (Math.sin(elapsed * 12) * 8), (int) (kbY - 4 - sp * 10));
        }

        int padX = 154, padY = 155;
        g.setColor(new Color(86, 114, 98, 210));
        g.fillRoundRect(padX, padY, 34, 16, 5, 5);
        int mDrawX = padX + 4 + (int) Math.round(mx * 18.0);
        int mDrawY = padY + 2 + (int) Math.round(my * 6.0);
        g.setColor(new Color(94, 94, 98, 170));
        g.setStroke(new BasicStroke(1.1f));
        g.draw(new QuadCurve2D.Double(mDrawX + 5, mDrawY, padX + 6, padY - 4, monX + 40, monY + 34));
        g.setColor(new Color(250, 248, 244));
        g.fill(new Ellipse2D.Double(mDrawX, mDrawY, 10, 12));
        g.setColor(new Color(102, 100, 96));
        g.draw(new Ellipse2D.Double(mDrawX, mDrawY, 10, 12));
        g.drawLine(mDrawX + 5, mDrawY + 1, mDrawX + 5, mDrawY + 5);

        g.setColor(new Color(232, 128, 86));
        g.fillRoundRect(monX + 43, 146, 8, 9, 3, 3);
        g.dispose();
    }

    // ==================== Widescreen Procedural 3-Layer Hiking Theater ====================

    private RoundRectangle2D hikeFrameRect(int w, int h) {
        return new RoundRectangle2D.Double(10, 42, Math.max(120, w - 20), Math.max(120, h - 50), 24, 24);
    }

    private void paintHikeBackdrop(Graphics2D raw, int w, int h, double elapsed, LocalTime time, double prog) {
        Graphics2D g = (Graphics2D) raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        AlphaComposite baseComp = (AlphaComposite) g.getComposite();
        g.setComposite(baseComp.derive((float) Math.max(0.0, Math.min(1.0, baseComp.getAlpha() * prog))));

        RoundRectangle2D frame = hikeFrameRect(w, h);
        int fx = (int) frame.getX(), fy = (int) frame.getY();
        int fw = (int) frame.getWidth(), fh = (int) frame.getHeight();
        int groundY = fy + fh - 44;

        Shape oldClip = g.getClip();
        g.setClip(frame);

        int hour = time.getHour();
        boolean sunrise = hour >= 5 && hour < 8;
        boolean sunset = hour >= 17 && hour < 19;
        boolean night = hour >= 19 || hour < 5;

        // 1. Sky gradient (tinted by both time-of-day AND skyMood)
        Color skyTop, skyBot;
        if (night) {
            skyTop = new Color(18, 26, 56);
            skyBot = hikeSky == SkyMood.SNOW ? new Color(56, 70, 104) : new Color(46, 62, 104);
        } else if (sunrise || sunset) {
            skyTop = new Color(118, 112, 168);
            skyBot = new Color(252, 168, 148); // rosy sunset sky
        } else if (hikeSky == SkyMood.RAIN) {
            skyTop = new Color(102, 124, 144);
            skyBot = new Color(168, 184, 196);
        } else if (hikeSky == SkyMood.SNOW) {
            skyTop = new Color(148, 174, 198);
            skyBot = new Color(224, 234, 242);
        } else if (hikeSky == SkyMood.CLOUDY) {
            skyTop = new Color(128, 178, 214);
            skyBot = new Color(216, 232, 242);
        } else {
            skyTop = new Color(96, 176, 232);
            skyBot = new Color(214, 242, 252);
        }
        g.setPaint(new GradientPaint(fx, fy, skyTop, fx, groundY, skyBot));
        g.fill(frame);

        // Sun / Moon / Stars / Drifting Clouds
        if (night) {
            g.setColor(new Color(252, 244, 200));
            Area moon = new Area(new Ellipse2D.Double(fx + fw - 72, fy + 16, 22, 22));
            moon.subtract(new Area(new Ellipse2D.Double(fx + fw - 65, fy + 13, 19, 19)));
            g.fill(moon);
            for (int i = 0; i < 18; i++) {
                int sx = fx + 18 + (i * 37) % Math.max(20, fw - 36);
                int sy = fy + 12 + (i * 19) % 62;
                int a = 90 + (int) (145 * Math.abs(Math.sin(elapsed * 2.0 + i * 0.9)));
                g.setColor(new Color(255, 252, 228, a));
                g.fillOval(sx, sy, (i % 4 == 0) ? 3 : 2, (i % 4 == 0) ? 3 : 2);
            }
        } else if (hikeSky != SkyMood.RAIN) {
            Color sunCol = (sunset || sunrise) ? new Color(255, 138, 108) : new Color(255, 236, 148);
            int sunY = (sunset || sunrise) ? fy + 48 : fy + 18;
            g.setPaint(new RadialGradientPaint(fx + fw - 68, sunY + 12, 34f,
                    new float[]{0f, 1f}, new Color[]{new Color(sunCol.getRed(), sunCol.getGreen(), sunCol.getBlue(), 140), new Color(255, 220, 160, 0)}));
            g.fillOval(fx + fw - 102, sunY - 22, 68, 68);
            g.setColor(sunCol);
            g.fillOval(fx + fw - 80, sunY, 24, 24);
        }
        int cloudCount = (hikeSky == SkyMood.CLOUDY || hikeSky == SkyMood.RAIN) ? 5 : 3;
        Color cloudCol = night ? new Color(112, 128, 162, 75)
                : (sunset || sunrise) ? new Color(255, 214, 196, 155)
                : hikeSky == SkyMood.RAIN ? new Color(142, 156, 168, 175)
                : new Color(255, 255, 255, 190);
        g.setColor(cloudCol);
        for (int i = 0; i < cloudCount; i++) {
            double cx = fx + fw + 40 - ((travelDist * 0.14 + i * 115) % (fw + 120));
            double cy = fy + 16 + (i % 3) * 18;
            g.fill(new Ellipse2D.Double(cx, cy, 42, 14));
            g.fill(new Ellipse2D.Double(cx + 12, cy - 7, 30, 16));
            g.fill(new Ellipse2D.Double(cx + 26, cy - 2, 24, 13));
        }

        // 2. FAR LAYER (slow parallax): True multi-ridge alpine mountains with time-of-day snow peaks!
        //    - Sunset / Sunrise: Pink sunlit snow caps!
        //    - Day: Crisp snow-white caps!
        //    - Night: Deep-blue moonlight snow caps!
        Color peakLit, peakShade, rockLit, rockShade;
        if (night) {
            peakLit = new Color(76, 108, 164);      // deep blue night snow peak
            peakShade = new Color(46, 68, 114);
            rockLit = new Color(42, 54, 84);
            rockShade = new Color(28, 38, 64);
        } else if (sunset || sunrise) {
            peakLit = new Color(255, 186, 196);     // rosy pink sunset snow peak!
            peakShade = new Color(224, 142, 162);
            rockLit = new Color(128, 102, 134);
            rockShade = new Color(92, 76, 108);
        } else {
            peakLit = new Color(250, 253, 255);     // pure snow-white daytime peak
            peakShade = new Color(214, 228, 242);
            rockLit = new Color(124, 148, 174);
            rockShade = new Color(94, 116, 144);
        }

        double farSpan = 560.0;
        double farScroll = (travelDist * 0.22) % farSpan;
        for (int rep = -1; rep <= 1; rep++) {
            double ox = fx - farScroll + rep * farSpan;
            paintAlpineMountain(g, ox + 70,  groundY - 6, 155, 118, rockLit, rockShade, peakLit, peakShade);
            paintAlpineMountain(g, ox + 210, groundY - 4, 190, 134, rockLit, rockShade, peakLit, peakShade);
            paintAlpineMountain(g, ox + 365, groundY - 6, 168, 112, rockLit, rockShade, peakLit, peakShade);
            paintAlpineMountain(g, ox + 495, groundY - 5, 150, 124, rockLit, rockShade, peakLit, peakShade);
        }

        // 3. MID LAYER (medium parallax): Rolling hills, sparkling stream, cozy houses, trees, passing car!
        double midSpan = 620.0;
        double midScroll = (travelDist * 0.55) % midSpan;
        Color hillBack = night ? new Color(36, 62, 62) : (sunset || sunrise) ? new Color(118, 142, 112) : new Color(116, 176, 118);
        Color hillFront = night ? new Color(30, 54, 50) : (sunset || sunrise) ? new Color(102, 136, 94) : new Color(96, 162, 98);
        for (int rep = -1; rep <= 1; rep++) {
            double mx = fx - midScroll + rep * midSpan;
            // Rolling hill silhouettes
            g.setColor(hillBack);
            g.fill(new Ellipse2D.Double(mx - 20, groundY - 52, 230, 92));
            g.fill(new Ellipse2D.Double(mx + 250, groundY - 58, 250, 102));
            g.fill(new Ellipse2D.Double(mx + 470, groundY - 46, 210, 86));

            // Winding sparkling stream segment in midground valley
            paintStream(g, mx + 170, groundY - 22, 130, 22, elapsed, night);

            // Midground trees (pines + lush broadleaf trees)
            paintPineTree(g, mx + 36,  groundY - 12, 26, 46, night);
            paintBroadTree(g, mx + 92, groundY - 10, 28, 44, night, sunset || sunrise);
            paintPineTree(g, mx + 318, groundY - 14, 24, 42, night);
            paintBroadTree(g, mx + 528, groundY - 10, 30, 48, night, sunset || sunrise);
            paintPineTree(g, mx + 575, groundY - 12, 22, 38, night);

            // Cozy countryside houses with warm lit windows & drifting chimney smoke
            paintCountryHouse(g, mx + 118, groundY - 12, 42, 30, new Color(224, 126, 86), night, elapsed);
            paintCountryHouse(g, mx + 365, groundY - 14, 48, 34, new Color(188, 92, 78), night, elapsed + 1.5);
            paintCountryHouse(g, mx + 422, groundY - 11, 36, 26, new Color(112, 146, 174), night, elapsed + 3.0);
        }

        // Subtle mid-ground country lane where passing cars travel
        g.setColor(night ? new Color(56, 62, 68) : new Color(168, 162, 148));
        g.fillRect(fx, groundY - 9, fw, 9);
        g.setColor(new Color(235, 228, 206, 140));
        for (int i = 0; i < 14; i++) {
            double dashX = fx + fw - ((travelDist * 0.65 + i * 38) % (fw + 40));
            g.fillRect((int) dashX, groundY - 5, 14, 2);
        }

        // Passing miniature car along the midground lane!
        if (carActive) {
            paintPassingCar(g, fx + carX, groundY - 10, carColor, night);
        }

        // 4. NEAR LAYER (ground + individual grass blades behind the pet!)
        g.setPaint(new GradientPaint(fx, groundY, hillFront, fx, fy + fh,
                night ? new Color(22, 42, 36) : new Color(76, 134, 76)));
        g.fillRect(fx, groundY, fw, fy + fh - groundY);

        // Soft sandy/earthen footpath under the pet
        g.setColor(night ? new Color(84, 74, 62) : new Color(214, 190, 146));
        g.fillRect(fx, groundY + 14, fw, 18);
        g.setColor(night ? new Color(66, 58, 48) : new Color(184, 158, 114));
        for (int i = 0; i < 10; i++) {
            double px = fx + fw + 20 - ((travelDist * 1.15 + i * 54) % (fw + 40));
            g.fill(new Ellipse2D.Double(px, groundY + 20 + (i % 3) * 3, 7, 2.5));
        }

        // Individual procedural grass blades BEHIND the pet's paws
        paintGrassLayer(g, fx, fw, groundY + 14, elapsed, night, false);

        g.setClip(oldClip);
        // Subtle soft postcard frame border
        g.setColor(new Color(255, 252, 244, 180));
        g.setStroke(new BasicStroke(2.0f));
        g.draw(frame);
        g.dispose();
    }

    private void paintHikeForeground(Graphics2D raw, int w, int h, double elapsed, LocalTime time, double prog) {
        Graphics2D g = (Graphics2D) raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        AlphaComposite baseComp = (AlphaComposite) g.getComposite();
        g.setComposite(baseComp.derive((float) Math.max(0.0, Math.min(1.0, baseComp.getAlpha() * prog))));

        RoundRectangle2D frame = hikeFrameRect(w, h);
        int fx = (int) frame.getX(), fy = (int) frame.getY();
        int fw = (int) frame.getWidth(), fh = (int) frame.getHeight();
        int groundY = fy + fh - 44;

        Shape oldClip = g.getClip();
        g.setClip(frame);

        int hour = time.getHour();
        boolean night = hour >= 19 || hour < 5;

        // Cute miniature backpack fitted to the scaled pet (no cane/pole!)
        double bob = Math.sin(elapsed * (isSprinting() ? 13.0 : 8.0)) * 1.8;
        int bpX = (int) Math.round(fx + fw * 0.27);
        int bpY = (int) Math.round(groundY - 12 + bob);
        g.setColor(new Color(62, 122, 84));
        g.fillRoundRect(bpX, bpY, 15, 16, 6, 6);
        g.setColor(new Color(42, 86, 58));
        g.setStroke(new BasicStroke(1.1f));
        g.drawRoundRect(bpX, bpY, 15, 16, 6, 6);
        g.setColor(new Color(234, 184, 88));
        g.fillRoundRect(bpX + 2, bpY - 4, 11, 5, 3, 3);
        g.fillRect(bpX + 6, bpY + 6, 3, 3);

        // Individual procedural grass blades IN FRONT of the pet's paws for true depth!
        paintGrassLayer(g, fx, fw, groundY + 34, elapsed, night, true);

        // Encountered interactive critters (butterfly / bee / cricket)
        if (critter != CritterKind.NONE) {
            paintCritter(g, elapsed);
        }

        // Weather overlay (rain streaks or gentle snow inside the scenic frame)
        if (hikeSky == SkyMood.RAIN) {
            g.setColor(new Color(214, 232, 248, 135));
            g.setStroke(new BasicStroke(1.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (int i = 0; i < 24; i++) {
                double rx = fx + ((i * 23 + elapsed * 70) % fw);
                double ry = fy + ((i * 31 + elapsed * 210) % fh);
                g.draw(new Line2D.Double(rx, ry, rx - 4, ry + 11));
            }
        } else if (hikeSky == SkyMood.SNOW) {
            g.setColor(new Color(255, 255, 255, 210));
            for (int i = 0; i < 22; i++) {
                double sx = fx + ((i * 29 + Math.sin(elapsed * 2 + i) * 12 + elapsed * 14) % fw);
                double sy = fy + ((i * 27 + elapsed * 42) % fh);
                g.fill(new Ellipse2D.Double(sx, sy, 3.2, 3.2));
            }
        }

        g.setClip(oldClip);
        g.dispose();
    }

    private void paintAlpineMountain(Graphics2D g, double cx, double baseY, double w, double h,
                                     Color rockLit, Color rockShade, Color peakLit, Color peakShade) {
        int xL = (int) (cx - w / 2), xC = (int) cx, xR = (int) (cx + w / 2);
        int yB = (int) baseY, yT = (int) (baseY - h);
        // Sunlit left slope
        g.setColor(rockLit);
        g.fillPolygon(new int[]{xL, xC, xC + 6}, new int[]{yB, yT, yB}, 3);
        // Shaded right slope
        g.setColor(rockShade);
        g.fillPolygon(new int[]{xC, xR, xC + 4}, new int[]{yT, yB, yB}, 3);

        // Snow cap (jagged snowline, sunlit & shaded halves)
        int snowY = (int) (baseY - h * 0.62);
        int sL = (int) (cx - w * 0.19);
        int sR = (int) (cx + w * 0.19);
        g.setColor(peakLit);
        g.fillPolygon(new int[]{sL, xC, xC + 2, (sL + xC) / 2}, new int[]{snowY, yT, snowY + 5, snowY - 4}, 4);
        g.setColor(peakShade);
        g.fillPolygon(new int[]{xC, sR, (sR + xC) / 2, xC + 2}, new int[]{yT, snowY, snowY - 3, snowY + 5}, 4);
    }

    private void paintStream(Graphics2D g, double x, double y, double w, double h, double elapsed, boolean night) {
        Path2D river = new Path2D.Double();
        river.moveTo(x, y + h);
        river.quadTo(x + w * 0.35, y - 4, x + w * 0.7, y + h * 0.4);
        river.lineTo(x + w, y + h);
        river.closePath();
        g.setColor(night ? new Color(46, 86, 128) : new Color(96, 186, 228));
        g.fill(river);
        g.setColor(new Color(236, 250, 255, 175));
        g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0; i < 4; i++) {
            double rx = x + 16 + ((elapsed * 18 + i * 26) % (w - 28));
            double ry = y + 8 + (i % 2) * 6;
            g.draw(new Line2D.Double(rx, ry, rx + 9, ry));
        }
    }

    private void paintPineTree(Graphics2D g, double cx, double baseY, double w, double h, boolean night) {
        g.setColor(night ? new Color(64, 46, 34) : new Color(108, 74, 46));
        g.fillRect((int) (cx - 2.5), (int) (baseY - 9), 5, 10);
        Color col = night ? new Color(30, 62, 52) : new Color(56, 118, 76);
        g.setColor(col);
        for (int t = 0; t < 3; t++) {
            double ty = baseY - 7 - t * (h * 0.25);
            double tw = w * (1.0 - t * 0.22);
            double th = h * 0.44;
            g.fillPolygon(
                    new int[]{(int) (cx - tw / 2), (int) cx, (int) (cx + tw / 2)},
                    new int[]{(int) ty, (int) (ty - th), (int) ty}, 3);
        }
    }

    private void paintBroadTree(Graphics2D g, double cx, double baseY, double w, double h, boolean night, boolean sunset) {
        g.setColor(night ? new Color(68, 48, 36) : new Color(118, 82, 52));
        g.fillRoundRect((int) (cx - 3), (int) (baseY - 18), 6, 19, 2, 2);
        Color foliage = night ? new Color(36, 72, 56) : sunset ? new Color(138, 152, 86) : new Color(82, 156, 86);
        g.setColor(foliage);
        g.fill(new Ellipse2D.Double(cx - w * 0.55, baseY - h * 0.85, w * 0.8, w * 0.72));
        g.fill(new Ellipse2D.Double(cx - w * 0.15, baseY - h * 0.82, w * 0.72, w * 0.68));
        g.setColor(foliage.brighter());
        g.fill(new Ellipse2D.Double(cx - w * 0.35, baseY - h, w * 0.75, w * 0.68));
    }

    private void paintCountryHouse(Graphics2D g, double x, double baseY, double w, double h, Color roof, boolean night, double elapsed) {
        int ix = (int) x, iy = (int) (baseY - h), iw = (int) w, ih = (int) h;
        // Chimney + gentle rising smoke puffs
        g.setColor(new Color(128, 102, 92));
        g.fillRect(ix + iw - 11, iy - 12, 6, 14);
        for (int i = 0; i < 3; i++) {
            double ph = (elapsed * 0.45 + i * 0.33) % 1.0;
            g.setColor(new Color(242, 244, 248, (int) (140 * (1 - ph))));
            g.fill(new Ellipse2D.Double(ix + iw - 9 + Math.sin(elapsed + i) * 3, iy - 15 - ph * 18, 5 + ph * 5, 4 + ph * 4));
        }
        // Wall
        g.setColor(night ? new Color(142, 134, 126) : new Color(246, 238, 222));
        g.fillRect(ix + 3, iy + 8, iw - 6, ih - 8);
        // Pitched roof
        g.setColor(night ? roof.darker() : roof);
        g.fillPolygon(new int[]{ix - 2, ix + iw / 2, ix + iw + 2}, new int[]{iy + 10, iy - 5, iy + 10}, 3);
        // Door & warm glowing windows
        g.setColor(new Color(122, 84, 56));
        g.fillRoundRect(ix + iw / 2 - 4, iy + ih - 12, 8, 12, 2, 2);
        g.setColor(night ? new Color(255, 224, 124) : new Color(172, 212, 232));
        g.fillRect(ix + 8, iy + 14, 7, 7);
        g.fillRect(ix + iw - 15, iy + 14, 7, 7);
    }

    private void paintPassingCar(Graphics2D g, double x, double baseY, Color body, boolean night) {
        int ix = (int) Math.round(x), iy = (int) Math.round(baseY);
        if (night) {
            g.setPaint(new RadialGradientPaint(ix - 12, iy - 5, 24f,
                    new float[]{0f, 1f}, new Color[]{new Color(255, 238, 160, 145), new Color(255, 238, 160, 0)}));
            g.fillOval(ix - 36, iy - 18, 34, 22);
        }
        g.setColor(body);
        g.fillRoundRect(ix, iy - 10, 28, 9, 5, 5);
        g.fillRoundRect(ix + 6, iy - 16, 15, 8, 5, 5);
        g.setColor(new Color(214, 236, 248));
        g.fillRoundRect(ix + 8, iy - 14, 11, 5, 2, 2);
        g.setColor(new Color(44, 44, 48));
        g.fillOval(ix + 4, iy - 4, 6, 6);
        g.fillOval(ix + 18, iy - 4, 6, 6);
    }

    /** Renders dozens of individual curved grass blades swaying gently in the wind. */
    private void paintGrassLayer(Graphics2D g, int fx, int fw, int baseY, double elapsed, boolean night, boolean frontOnly) {
        Color[] palette = night
                ? new Color[]{ new Color(36, 74, 54), new Color(48, 92, 64), new Color(60, 108, 72) }
                : new Color[]{ new Color(66, 134, 66), new Color(86, 158, 74), new Color(114, 178, 86) };
        Color[] flowers = { new Color(255, 222, 106), new Color(255, 168, 182), new Color(252, 250, 242) };
        double parallax = frontOnly ? 1.35 : 1.05;
        g.setStroke(new BasicStroke(frontOnly ? 1.55f : 1.25f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0; i < GRASS_COUNT; i++) {
            if (grassFront[i] != frontOnly) continue;
            double gx = fx + fw + 14 - ((grassX[i] + travelDist * parallax) % (fw + 28));
            double gy = baseY + (i % 4) * 2.2;
            double sway = Math.sin(elapsed * 3.2 + i * 0.7) * 2.2;
            double tipX = gx + grassLean[i] + sway;
            double tipY = gy - grassH[i];
            g.setColor(palette[grassShade[i]]);
            g.draw(new QuadCurve2D.Double(gx, gy, gx + grassLean[i] * 0.35, gy - grassH[i] * 0.55, tipX, tipY));
            if (grassFlower[i]) {
                g.setColor(flowers[i % flowers.length]);
                g.fill(new Ellipse2D.Double(tipX - 2, tipY - 2, 4, 4));
            }
        }
    }

    private void paintCritter(Graphics2D g, double elapsed) {
        double cx = critterX;
        double cy = critterY;
        switch (critter) {
            case BUTTERFLY -> {
                double wy = Math.sin(critterPhase * 1.1) * 14.0;
                double flap = Math.abs(Math.sin(elapsed * 18.0));
                int bx = (int) Math.round(cx), by = (int) Math.round(cy + wy);
                g.setColor(new Color(248, 168, 84));
                g.fill(new Ellipse2D.Double(bx - 7, by - 5 * flap, 7, Math.max(2, 9 * flap)));
                g.setColor(new Color(252, 206, 118));
                g.fill(new Ellipse2D.Double(bx, by - 5 * flap, 7, Math.max(2, 9 * flap)));
                g.setColor(new Color(62, 44, 34));
                g.fillOval(bx - 1, by - 3, 2, 7);
            }
            case BEE -> {
                double wy = Math.sin(critterPhase * 1.8) * 10.0;
                int bx = (int) Math.round(cx), by = (int) Math.round(cy + wy);
                g.setColor(new Color(255, 255, 255, 190));
                g.fillOval(bx + 1, by - 5, 5, 5);
                g.setColor(new Color(250, 208, 62));
                g.fillOval(bx - 5, by - 3, 10, 7);
                g.setColor(new Color(44, 38, 34));
                g.drawLine(bx - 1, by - 3, bx - 1, by + 3);
                g.drawLine(bx + 2, by - 3, bx + 2, by + 3);
            }
            case CRICKET -> {
                double hop = Math.abs(Math.sin(critterPhase * 1.4)) * 16.0;
                int bx = (int) Math.round(cx), by = (int) Math.round(cy - hop);
                g.setColor(new Color(98, 152, 72));
                g.fillOval(bx - 5, by - 3, 11, 5);
                g.setStroke(new BasicStroke(1.2f));
                g.drawLine(bx + 2, by, bx + 7, by - 5);
                g.drawLine(bx + 7, by - 5, bx + 9, by + 2);
                g.drawLine(bx - 4, by - 2, bx - 8, by - 6);
            }
            case NONE -> {}
        }
    }
}
