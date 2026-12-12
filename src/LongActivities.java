import java.awt.*;
import java.awt.geom.*;
import java.time.LocalTime;
import java.util.Random;

/**
 * Long-running immersive desktop scenes for Desk Pup:
 * 1. OFFICE_WORK ("陪你搬砖"): Mirrors the user's real-time keyboard rhythm & mouse movement with a mini desk,
 *    glowing monitor, keyboard, and mouse while muttering relatable office buzzwords.
 * 2. HIKING_TRIP ("森林徒步"): Widescreen cinematic hiking theater (720x366) with smooth zoom-out/in transition,
 *    with procedural alpine terrain, sprint interaction and optional hopping exit.
 */
final class LongActivities {
    enum Mode { NONE, OFFICE_WORK, HIKING_TRIP }

    enum HikeScene {
        FOREST("幽静森林"),
        RIVER_STREAM("溪水河流"),
        SNOW_PEAK("云端雪山"),
        MEADOW("微风草原"),
        CAMP_HIKE("湖畔露营"),
        VILLAGE("春日晚归"),
        GUILIN(1,"桂林·漓江晨雾"),
        HUASHAN(2,"华山·云海日出"),
        GLACIER(3,"雪山·日照金山"),
        DUNHUANG(4,"敦煌·大漠落日"),
        JUNGLE(5,"西双版纳·雨林"),
        PRAIRIE(6,"草原·风吹草低"),
        GUANGZHOU(7,"广州·珠江晚霞"),
        SHENZHEN(8,"深圳·海湾晨光"),
        SHANGHAI(9,"上海·外滩夜色"),
        XIAN(10,"西安·长安灯火"),
        BEIJING(11,"北京·天坛初雪"),
        CHENGDU(12,"成都·竹影茶香");
        final String label;
        final int number;
        HikeScene(String label){this(0,label);}
        HikeScene(int number,String label){this.number=number;this.label=label;}
        boolean city(){return number>=7;}
        boolean traffic(){return number==0 || this==GUANGZHOU || this==SHENZHEN || this==SHANGHAI || this==XIAN;}
    }

    private enum SkyMood { CLEAR, CLOUDY, RAIN, SNOW }
    private enum CritterKind { NONE, BUTTERFLY, BEE, CRICKET }

    static final int NORMAL_W = 244, NORMAL_H = 193;
    static final int HIKE_W = 720, HIKE_H = 366;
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
    final WalkParty party=new WalkParty();
    private final TrailGuests guests=new TrailGuests(rng);
    private final VillageEncounters encounters=new VillageEncounters(rng);
    private long hopStartNs, lastScenePressNs;
    void scenePressed(){ lastScenePressNs=System.nanoTime(); }

    double trailHop(long now){
        if(!isHiking() || exitingHike || hopStartNs==0)return 0;
        double t=(now-hopStartNs)/520_000_000.0;
        return t<=0 || t>=1 ? 0 : 36*4*t*(1-t);
    }
    private HikeScene hikeScene = HikeScene.SNOW_PEAK;
    private SkyMood hikeSky = SkyMood.CLEAR;
    private boolean exitingHike;
    private boolean manualHike;
    private java.awt.image.BufferedImage hikeBuf;
    private java.awt.image.BufferedImage featherMask;
    private int maskW, maskH;
    private boolean jumpExit;

    void jumpAndExit(Pup pet) {
        if (!isHiking() || exitingHike) return;
        jumpExit = true;
        requestSmoothExit();
    }

    double pathHeight(){return 160/(double)AlpineTrail.H;}

    double exitHop(long now) {
        if (!jumpExit || !exitingHike) return 0;
        double t = Math.min(1, (now - transitionStartNs) / (1e9 * TRANSITION_SEC));
        return 26 * 4 * t * (1 - t);
    }

    private final AlpineTrail trail = new AlpineTrail();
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

    // Encountered critter state (butterfly / bee / cricket)
    private CritterKind critter = CritterKind.NONE;
    private double critterX, critterY, critterPhase;
    private long critterEndMs;
    private long nextCarNs;
    private double carX, carSpeed;
    private AlpineTrail.CarFinish carFinish=AlpineTrail.CarFinish.BRICK;
    private AlpineTrail.Vehicle vehicle=AlpineTrail.Vehicle.WAGON;
    private AlpineTrail.Traveler traveler=AlpineTrail.Traveler.HIKER;

    // Passing pixel backpacker / hiker along the trail
    private long nextHikerNs;
    private double hikerX, hikerSpeed;
    private AlpineTrail.Outfit outfit=AlpineTrail.Outfit.DENIM;
    private AlpineTrail.Pose scenicPose = AlpineTrail.Pose.WALK;
    private double stopAtX;
    private boolean stoppedOnce;
    private long poseUntil, waveUntil, petUntil;
    private boolean willPet;
    boolean facingHiker(long now){return enjoyingPat(now) && poseAt(now)==AlpineTrail.Pose.PAT;}
    boolean enjoyingPat(long now){return isHiking() && !exitingHike && now<petUntil;}

    private AlpineTrail.Pose poseAt(long now){
        if(now<waveUntil)return AlpineTrail.Pose.WAVE;
        if(now<poseUntil)return scenicPose;
        return AlpineTrail.Pose.WALK;
    }
    enum TrailTarget { PATH, DOG, HIKER, CAR, GROUP, GUEST, FRIEND, FLOCK, INSECT }

    record TrailHit(TrailTarget target,int walker){
        TrailHit(TrailTarget target){this(target,-1);}
    }

    TrailHit targetAt(int x,int y,int w,int h){
        var bounds=hikeFrameRect(w,h);
        double px=(x-bounds.getX())*AlpineTrail.W/bounds.getWidth();
        double py=(y-bounds.getY())*AlpineTrail.H/bounds.getHeight();
        if(critter!=CritterKind.NONE && Math.abs(x-critterX)<13 && Math.abs(y-critterScreenY())<12)
            return new TrailHit(TrailTarget.INSECT);
        double dogY=py+trailHop(System.nanoTime())*AlpineTrail.H/bounds.getHeight();
        if(Math.abs(px-AlpineTrail.W*.33)<21 && dogY>=127 && dogY<=163)return new TrailHit(TrailTarget.DOG);
        if(hikeScene==HikeScene.VILLAGE){
            if(encounters.companionAt(px,py))return new TrailHit(TrailTarget.FRIEND);
            if(encounters.birdsAt(px,py))return new TrailHit(TrailTarget.FLOCK);
            int walker=encounters.walkerAt(px,py);
            if(walker>=0)return new TrailHit(TrailTarget.GROUP,walker);
        }
        if(guests.contains(px,py))return new TrailHit(TrailTarget.GUEST);
        int height=poseAt(System.nanoTime())==AlpineTrail.Pose.FLOWERS?38:47;
        if(hikerSpeed>0 && Math.abs(px-hikerX)<=14 && py>=158-height && py<=159)return new TrailHit(TrailTarget.HIKER);
        if(hikeScene.number>0)py-=7;
        if(carSpeed!=0 && px>=carX && px<carX+AlpineTrail.CAR_WIDTH && py>=(vehicle==AlpineTrail.Vehicle.WAGON?112:108) && py<=148)return new TrailHit(TrailTarget.CAR);
        return new TrailHit(TrailTarget.PATH);
    }

    void clickTarget(Pup pet,TrailHit hit,int x,int y){
        if(!isHiking()||exitingHike)return;
        switch(hit.target()){
            case DOG -> {
                if(party.following()){jumpAndExit(pet);return;}
                petUntil=0;
                hopStartNs=System.nanoTime();
            }
            case GROUP -> encounters.greet(hit.walker());
            case HIKER -> waveUntil=System.nanoTime()+2_200_000_000L;
            case CAR -> SoundEffects.play(SoundEffects.Clip.HORN);
            case GUEST -> guests.react();
            case FRIEND,FLOCK -> encounters.cheer();
            case INSECT -> critterPhase+=Math.PI/2;
            case PATH -> onHikeSingleClick(pet);
        }
    }

    private void scheduleHiker(long nowNs) {
        hikerSpeed = 0;
        nextHikerNs = nowNs + (14 + rng.nextInt(24)) * 1_000_000_000L;
    }

    private void advanceHiker(long nowNs, double dt, double speedMul) {
        if (hikerSpeed == 0) {
            if (nowNs < nextHikerNs) return;
            hikerX = AlpineTrail.W + 15;
            stoppedOnce=false;
            willPet=rng.nextBoolean();
            poseUntil=waveUntil=0;
            stopAtX=225+rng.nextInt(105);
            scenicPose=rng.nextBoolean()?AlpineTrail.Pose.PHOTO:AlpineTrail.Pose.FLOWERS;
            hikerSpeed = 16.0 + rng.nextDouble() * 10.0;
            var styles=AlpineTrail.Traveler.values();
            traveler=styles[rng.nextInt(styles.length)];
            var outfits=AlpineTrail.Outfit.values();
            outfit=outfits[rng.nextInt(outfits.length)];
        }
        if(!stoppedOnce && hikerX<=stopAtX){
            stoppedOnce=true;
            poseUntil=nowNs+3_000_000_000L;
        }
        if(willPet && hikerX<=162 && hikerX>=155 && nowNs>=waveUntil && !exitingHike){
            willPet=false;
            scenicPose=AlpineTrail.Pose.PAT;
            poseUntil=petUntil=nowNs+1_700_000_000L;
            sprintUntilMs=0;
        }
        if(poseAt(nowNs)==AlpineTrail.Pose.PAT)return;
        double walking=poseAt(nowNs)==AlpineTrail.Pose.WALK?hikerSpeed:0;
        hikerX -= dt * (walking + 34.0 * speedMul * 0.72);
        if (hikerX < -18) scheduleHiker(nowNs);
    }

    private void scheduleCar(long nowNs) {
        carSpeed = 0;
        nextCarNs = nowNs + (8 + rng.nextInt(22)) * 1_000_000_000L;
    }

    private void advanceCar(long nowNs, double dt, double speedMul) {
        if (carSpeed == 0) {
            if (nowNs < nextCarNs) return;
            boolean fromLeft = rng.nextBoolean();
            carX = fromLeft ? -AlpineTrail.CAR_WIDTH : AlpineTrail.W + 2;
            carSpeed = (fromLeft ? 1 : -1) * (48 + rng.nextInt(24));
            var models=AlpineTrail.Vehicle.values();
            vehicle=models[rng.nextInt(models.length)];
            var finishes=AlpineTrail.CarFinish.values();
            carFinish=finishes[rng.nextInt(finishes.length)];
        }
        carX += dt * (carSpeed - 34 * speedMul * .47);
        if (carX < -AlpineTrail.CAR_WIDTH - 2 || carX > AlpineTrail.W + 4) scheduleCar(nowNs);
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
            double speedMul = enjoyingPat(nowNs) ? 0 : isSprinting() ? 2.35 : 1.0;
            boolean quiet=false;
            if(hikeScene==HikeScene.VILLAGE){
                boolean previous=encounters.active();
                encounters.advance(dt,speedMul,guests.active()==null && carSpeed==0 && hikerSpeed==0 && critter==CritterKind.NONE && !exitingHike);
                if(previous && !encounters.active()){scheduleHiker(nowNs);scheduleCar(nowNs);}
                quiet=encounters.active()||encounters.due();
            }
            guests.advance(dt,speedMul,!quiet && !exitingHike && hikerSpeed==0 && carSpeed==0);
            quiet |= guests.active()!=null;
            if(hikeScene.traffic() && (!quiet || carSpeed!=0))advanceCar(nowNs,dt,speedMul);
            if(!quiet || hikerSpeed!=0)advanceHiker(nowNs,dt,speedMul);
            travelDist += dt * 34.0 * speedMul;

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
    }

    private double critterScreenY(){
        return critterY+switch(critter){
            case BUTTERFLY -> Math.sin(critterPhase*1.1)*14;
            case BEE -> Math.sin(critterPhase*1.8)*10;
            case CRICKET -> -Math.abs(Math.sin(critterPhase*1.4))*16;
            case NONE -> 0;
        };
    }
    /** Double-click during hiking smoothly zooms back to the normal desk corner. */
    void requestSmoothExit() {
        if (mode != Mode.HIKING_TRIP || exitingHike) return;
        long nowNs = System.nanoTime();
        transitionFrom = hikeTransition(nowNs);
        transitionStartNs = nowNs;
        exitingHike = true;
        party.stop();
        sprintUntilMs = 0L;
        cooldownUntil = System.currentTimeMillis() + 120_000L;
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
                // If auto-triggered while user was idle and the user starts working again, retreat politely!
                // The global mouse hook also reports clicks inside our own window.
                if (!manualHike && party.size()==0 && owner != null && owner.busy &&
                        (owner.lastPress > lastScenePressNs+250_000_000L || owner.lastKeyPress > lastScenePressNs)) {
                    requestSmoothExit();
                    return true;
                }
                // Keep walking or sprinting action alive
                pet.action = enjoyingPat(nowNs) ? Action.NUZZLE : isSprinting() ? Action.RUN : Action.HIKING_TRIP;
                pet.until = nowMs + 5_000;

                if (hikeScene!=HikeScene.BEIJING && hikeScene!=HikeScene.GLACIER && critter == CritterKind.NONE && (hikeScene!=HikeScene.VILLAGE || (!encounters.active() && !encounters.due())) && rng.nextInt(12) == 0) {
                    CritterKind[] pool = { CritterKind.BUTTERFLY, CritterKind.BEE, CritterKind.CRICKET };
                    critter = pool[rng.nextInt(pool.length)];
                    critterX = HIKE_W - 24;
                    critterY = critter == CritterKind.CRICKET ? HIKE_H-44 : (HIKE_H*.53 + rng.nextDouble()*55);
                    critterPhase = rng.nextDouble() * 6.0;
                    critterEndMs = nowMs + 35_000L;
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

        // 2. Only auto-trigger the large widescreen hike when the user is truly idle (not using the computer),
        //    so it never gets in the way of active work!
        if (owner != null && owner.idle && rng.nextInt(45) == 0) {
            startHiking(pet, chooseSceneForContext(weather), time, weather, false);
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
        startHiking(pet, scene, time, weather, true);
    }

    void startHiking(Pup pet, HikeScene scene, LocalTime time, Weather weather, boolean manual) {
        long nowMs = System.currentTimeMillis();
        long nowNs = System.nanoTime();
        mode = Mode.HIKING_TRIP;
        exitingHike = false;
        manualHike = manual;
        lastScenePressNs=hopStartNs=0;
        transitionFrom = 0.0;
        transitionStartNs = nowNs;
        lastFrameNs = nowNs;
        hikeScene = scene == null ? HikeScene.SNOW_PEAK : scene;
        guests.reset(hikeScene);
        hikeSky = switch(hikeScene){
            case BEIJING -> SkyMood.SNOW;
            case DUNHUANG -> SkyMood.CLEAR;
            default -> chooseSkyMood(weather);
        };
        if(hikeScene.number>0 && hikeScene!=HikeScene.GLACIER && hikeScene!=HikeScene.BEIJING && hikeSky==SkyMood.SNOW)hikeSky=SkyMood.CLEAR;
        if(hikeScene==HikeScene.VILLAGE)encounters.reset(pet.pack==null?"terrier":pet.pack.getProperty("art"));
        critter = CritterKind.NONE;
        jumpExit = false;
        petUntil=0;
        travelDist = rng.nextInt(8000);
        scheduleCar(nowNs);
        scheduleHiker(nowNs);
        sprintUntilMs = 0L;
        endsAt = nowMs + 120_000L;
        if(pet.roaming!=null)pet.roaming.target=null;
        pet.act(Action.HIKING_TRIP,null,15);
        party.host(pet,hikeScene,endsAt);
        travelDist=party.initialOffset((int)travelDist);
    }

    void joinWalk(Pup pet,HikeScene scene,long end){
        startHiking(pet,scene,LocalTime.now(),pet.weather,true);
        endsAt=end;
    }

    /** Immediately interrupts office mode, or triggers smooth zoom-back for hiking. */
    void interrupt(Pup pet, boolean speak) {
        if (mode == Mode.NONE) return;
        if (mode == Mode.HIKING_TRIP) {
            requestSmoothExit();
            return;
        }
        mode = Mode.NONE;
        cooldownUntil = System.currentTimeMillis() + 90_000L;
        if (speak) pet.say(I18n.t("不卷啦！收起电脑陪你玩～"));
    }

    private void finishNaturally(Pup pet) {
        if (mode == Mode.HIKING_TRIP) {
            requestSmoothExit();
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
            if (weather.condition != null && (weather.condition.equals(I18n.t("多云")) || weather.condition.equals(I18n.t("雾")))) {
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

    private HikeScene chooseSceneForContext(Weather weather) {
        return TravelRoutes.choose(rng,weather!=null && weather.current()
                ? TravelRoutes.area(weather.city) : TravelRoutes.Area.UNKNOWN);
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

    // ==================== Pixel-art hiking cutscene ====================

    static Rectangle closeBounds(int w){
        return new Rectangle(w-48,50,30,30);
    }

    void paintControls(Graphics2D raw,int w,int h,Point hover){
        if(!isHiking() || exitingHike)return;
        Graphics2D g=(Graphics2D)raw.create();
        Rectangle close=closeBounds(w);
        boolean hot=hover!=null && close.contains(hover);
        Color pine=new Color(19,45,43,207);
        g.setColor(hot?new Color(184,65,57):pine);
        g.fillOval(close.x,close.y,30,30);
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(2.3f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.drawLine(close.x+10,60,close.x+20,70);
        g.drawLine(close.x+20,60,close.x+10,70);
        if(!hot && hover!=null && hikeFrameRect(w,h).contains(hover)){
            String hint=party.following()?I18n.t("点击自家宠物，叫它回家"):I18n.t("点击路人，和他们互动");
            g.setFont(g.getFont().deriveFont(Font.BOLD,13f));
            int width=g.getFontMetrics().stringWidth(hint)+24;
            g.setColor(pine);
            g.fillRoundRect(18,51,width,28,22,22);
            g.setColor(Color.WHITE);
            g.drawString(hint,30,70);
        }
        g.dispose();
    }

    private RoundRectangle2D hikeFrameRect(int w, int h) {
        return new RoundRectangle2D.Double(10, 42, Math.max(120, w - 20), Math.max(120, h - 50), 24, 24);
    }

    private java.awt.image.BufferedImage ensureFeatherMask(int w, int h) {
        if (featherMask != null && maskW == w && maskH == h) return featherMask;
        maskW = w;
        maskH = h;
        java.awt.image.BufferedImage mask = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        double fadeX = Math.min(26.0, w * 0.12);
        double fadeY = Math.min(22.0, h * 0.14);
        for (int y = 0; y < h; y++) {
            double ty = Math.min(1.0, y / fadeY);
            double sy = ty * ty * (3.0 - 2.0 * ty);
            for (int x = 0; x < w; x++) {
                double tx = Math.min(1.0, Math.min(x / fadeX, (w - 1 - x) / fadeX));
                double sx = tx * tx * (3.0 - 2.0 * tx);
                int a = (int) Math.round(255.0 * sx * sy);
                mask.setRGB(x, y, (a << 24) | 0x00FFFFFF);
            }
        }
        featherMask = mask;
        return mask;
    }

    private void paintHikeBackdrop(Graphics2D raw, int w, int h, double elapsed, LocalTime time, double prog) {
        Graphics2D g = (Graphics2D) raw.create();
        AlphaComposite baseComp = (AlphaComposite) g.getComposite();
        g.setComposite(baseComp.derive((float) Math.max(0.0, Math.min(1.0, baseComp.getAlpha() * prog))));

        RoundRectangle2D frame = hikeFrameRect(w, h);
        int fx = (int) frame.getX(), fy = (int) frame.getY();
        int fw = (int) frame.getWidth(), fh = (int) frame.getHeight();
        if (fw <= 0 || fh <= 0) { g.dispose(); return; }

        if (hikeBuf == null || hikeBuf.getWidth() != fw || hikeBuf.getHeight() != fh) {
            hikeBuf = new java.awt.image.BufferedImage(fw, fh, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        }
        Graphics2D bg = hikeBuf.createGraphics();
        bg.setComposite(AlphaComposite.Src);
        bg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        bg.drawImage(trail.render(travelDist, elapsed, time.getHour(), hikeSky != SkyMood.CLEAR, hikeScene, carSpeed == 0 ? -AlpineTrail.CAR_WIDTH : (int)carX, carFinish, carSpeed >= 0, vehicle),
                0, 0, fw, fh, null);
        bg.setComposite(AlphaComposite.SrcOver);
        if (hikerSpeed > 0 && hikerX > -16 && hikerX < AlpineTrail.W + 16) {
            Graphics2D hg = (Graphics2D) bg.create();
            hg.scale(fw / (double) AlpineTrail.W, fh / (double) AlpineTrail.H);
            hg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
            int hour = time.getHour();
            int light = hour >= 19 || hour < 5 ? 2 : hour >= 17 || hour < 8 ? 1 : 0;
            int hy = 158;
            long now=System.nanoTime();
            AlpineTrail.Pose pose=poseAt(now);
            if(pose==AlpineTrail.Pose.WALK && Math.abs(hikerX-AlpineTrail.W*.33)<32)pose=AlpineTrail.Pose.WAVE;
            long remaining=poseUntil-now;
            boolean shutter=remaining>1_400_000_000L && remaining<1_580_000_000L;
            AlpineTrail.hiker(hg, (int) Math.round(hikerX), hy, elapsed, light, outfit, pose, shutter, traveler);
            hg.dispose();
        }
        guests.paint(bg,fw,fh);
        if(hikeScene==HikeScene.VILLAGE)encounters.paint(bg,fw,fh,time.getHour());
        party.paint(bg,fw,fh,elapsed,isSprinting());
        // Feather the sky and sides; keep the lower edge solid.
        bg.setComposite(AlphaComposite.DstIn);
        bg.drawImage(ensureFeatherMask(fw, fh), 0, 0, null);
        bg.dispose();

        g.drawImage(hikeBuf, fx, fy, null);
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

        Graphics2D grass = (Graphics2D)g.create();
        grass.translate(fx,fy);
        grass.scale(fw/(double)AlpineTrail.W,fh/(double)AlpineTrail.H);
        grass.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        int hour=time.getHour();
        if(hikeScene.number==0 && hikeScene!=HikeScene.VILLAGE) AlpineTrail.grass(grass,travelDist,elapsed,hour>=19||hour<5?2:hour>=17||hour<8?1:0,true);
        grass.dispose();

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

        Graphics2D names=(Graphics2D)g.create();
        names.translate(fx,fy);
        party.paintNames(names,fw,fh,trailHop(System.nanoTime()));
        names.dispose();
        g.setClip(oldClip);
        g.setColor(new Color(61, 78, 55));
        g.fillRect(fx, fy+fh-1, fw, 1);
        g.dispose();
    }

    private void paintCritter(Graphics2D g, double elapsed) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        double cx = critterX;
        double cy = critterScreenY();
        switch (critter) {
            case BUTTERFLY -> {
                double flap = Math.abs(Math.sin(elapsed * 18.0));
                int bx = (int) Math.round(cx), by = (int) Math.round(cy);
                g.setColor(new Color(248, 168, 84));
                g.fill(new Ellipse2D.Double(bx - 7, by - 5 * flap, 7, Math.max(2, 9 * flap)));
                g.setColor(new Color(252, 206, 118));
                g.fill(new Ellipse2D.Double(bx, by - 5 * flap, 7, Math.max(2, 9 * flap)));
                g.setColor(new Color(62, 44, 34));
                g.fillOval(bx - 1, by - 3, 2, 7);
            }
            case BEE -> {
                int bx = (int) Math.round(cx), by = (int) Math.round(cy);
                g.setColor(new Color(255, 255, 255, 190));
                g.fillOval(bx + 1, by - 5, 5, 5);
                g.setColor(new Color(250, 208, 62));
                g.fillOval(bx - 5, by - 3, 10, 7);
                g.setColor(new Color(44, 38, 34));
                g.drawLine(bx - 1, by - 3, bx - 1, by + 3);
                g.drawLine(bx + 2, by - 3, bx + 2, by + 3);
            }
            case CRICKET -> {
                int bx = (int) Math.round(cx), by = (int) Math.round(cy);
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
