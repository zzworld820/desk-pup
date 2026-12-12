import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.List;
import static java.nio.file.StandardCopyOption.*;

public class Pup {
    static final int DOG_X=38,DOG_Y=38;
    static final int MAX_ENERGY=200;
    static final boolean HOME_ENABLED=false;
    private static final String COMPANIONSHIP_START="companionshipStart";
    static final String VERSION=readVersion();
    static final Path home=Path.of(System.getProperty("desk.home",System.getProperty("user.home")+"/.desk-pup"));
    static FileChannel channel;
    static FileLock lock;
    Roaming roaming;
    private BallGame ballGame;
    private PlayMoments moments;
    private final DogDrag drag=new DogDrag();
    private final DayTransition dayTransition=new DayTransition();
    final ShiftChange shiftChange=new ShiftChange();
    final FriendVisit friendVisit=new FriendVisit();
    private SantaSleigh sleigh;
    private FestivalTheme festival=FestivalTheme.NONE;
    private final PetHome petHome=new PetHome(home);
    private MacFinderHome finderHome;
    private FestivalTheme requestedHomeTheme;
    private boolean updatingHome;
    private int nextHomeRepair;
    private int nextHomeReminder=180;
    final Weather weather=new Weather();
    final WorkdayRhythm rhythm=new WorkdayRhythm();
    String title,uid,activePetId; long touched=System.currentTimeMillis();
    final Properties data=new Properties();
    private final Map<String,String> lastLines=new HashMap<>();
    private Action nextMealPose;
    final List<Properties> packs=new ArrayList<>();
    Properties pack;
    Dog dog;
    JFrame frame;
    JPanel canvas;
    Services services;
    LetterDesk letterDesk;
    private MailDirectory mailDirectory;
    private PetRosterDialog rosterDialog;
    private CloudSettingsDialog cloudDialog;
    private Boolean windowHasSpeech;
    private DesktopEdges.Side windowBarSide;
    private int shapedWidth, shapedHeight;
    private Rectangle hikeAnchorBounds, hikeScreen;
    private Point hikeCorner, hikeHover;
    private boolean opaqueDesktop;
    private boolean directDesktopPaint;
    int food=75,energy=MAX_ENERGY,mood=75,affection=0,minutes=0,ticks=0,look=0;
    long until, speechUntil, started=System.nanoTime();
    private long ambientSpeechAfter;
    Action action=Action.GUARD;
    String speech="",last=I18n.t("刚刚上班");
    final LongActivities longActivity=new LongActivities();
    final Random rng=new Random();
    private static String readVersion(){
        try(var resource=Pup.class.getResourceAsStream("/desk-pup-version.txt")){
            if(resource!=null)return new String(resource.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).strip();
        }catch(IOException error){System.err.println("读取应用版本失败："+error.getMessage());}
        return I18n.t("开发版");
    }
    public static void main(String[] args)throws Exception {
        Files.createDirectories(home);
        if(PetUpdates.launchActive())return;
        channel=FileChannel.open(home.resolve("instance.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE);
        lock=Boolean.getBoolean("desk.wait.lock")?channel.lock():channel.tryLock();if(lock==null)return;
        SwingUtilities.invokeLater(()->{try{new Pup().open();}catch(Exception e){JOptionPane.showMessageDialog(null,e.toString());System.exit(1);}});
    }
    static List<Properties> builtInDogs()throws IOException{
        Properties original=loadDog("/dog.properties",new Properties());
        return List.of(original);
    }
    private static Properties loadDog(String resource,Properties base)throws IOException{
        var dog=new Properties();
        dog.putAll(base);
        try(var r=new InputStreamReader(Objects.requireNonNull(Pup.class.getResourceAsStream(resource)),
                java.nio.charset.StandardCharsets.UTF_8)){
            dog.load(r);
        }
        return dog;
    }
    void open()throws Exception{
        packs.addAll(builtInDogs());
        Properties builtin=packs.get(0);
        Path dir=Files.createDirectories(home.resolve("packs"));
        try(var files=Files.list(dir)){for(Path f:files.filter(p->p.toString().endsWith(".properties")).sorted().toList()){
            Properties p=new Properties();p.putAll(builtin);p.remove("art");
            try(var r=Files.newBufferedReader(f)){p.load(r);new Dog(p);if(packs.stream().noneMatch(k->k.getProperty("id").equals(p.getProperty("id"))))packs.add(p);}catch(Exception ignored){}
        }}
        for(Properties pp:PetdexArt.discoverPacks(builtin)){
            if(packs.stream().noneMatch(k->k.getProperty("id").equals(pp.getProperty("id"))))packs.add(pp);
        }
        Path save=home.resolve("life.properties");
        if(Files.exists(save)){LifeStore.read(save,data);
            I18n.init(home,data);
            data.setProperty("language",I18n.language().code);
            data.remove("christmas");
            initializeCompanionship(LocalDate.now());
            PetRoster.PetRecord active=PetRoster.ensureActiveRecord(data,builtin.getProperty("id"),builtin.getProperty("name"),LocalDate.now());
            PetRoster.applyToLiveProperties(data,active);
            activePetId=active.petId;
            pack=findPack(active.packId);
            weather.setLastCity(data.getProperty("lastWeatherCity",""));
            weather.setOnCityResolved((newCity,moved)->{
                data.setProperty("lastWeatherCity",newCity);
                save();
                if(moved){
                    String[] travelLines={
                        I18n.t("咦？换新地方啦，出来旅游了吗？"),
                        I18n.t("窗外风景变啦！旅游还是出差呀？"),
                        I18n.t("换城市打卡啦！不管在哪我都陪你～"),
                        I18n.t("空气都不一样了！带我出来玩真好～")
                    };
                    act(Action.GREET,travelLines[rng.nextInt(travelLines.length)],6);
                }
            });
            title=active.name;uid=data.getProperty("uuid",UUID.randomUUID().toString());food=active.food;energy=active.energy;mood=active.mood;affection=active.affection;minutes=active.minutes;data.putIfAbsent("lastMealMinute",""+minutes);if(Boolean.parseBoolean(data.getProperty("weatherEnabled")))weather.toggle();SoundEffects.setEnabled(Boolean.parseBoolean(data.getProperty("soundEnabled")));save();desktop();
        }else{
            I18n.init(home,data);
            adopt();
        }
    }
    String today(){return LocalDate.now().toString();}
    String accountName(){
        return data.getProperty("accountName","").strip();
    }
    /** Display name sent to friends & letters: "<accountName> 的 <petName>" when accountName is set, else "<petName>". */
    String networkDisplayName(){
        String petName=(title==null||title.isBlank())?(pack==null?I18n.t("小伙伴"):pack.getProperty("name",I18n.t("小伙伴"))):title.strip();
        String acc=accountName();
        return acc.isEmpty()?petName:acc+I18n.t(" 的 ")+petName;
    }
    /** Art identifier sent over LAN & cloud so remote friends render the exact Petdex avatar when applicable. */
    String networkArt(){
        if(pack!=null){
            String id=pack.getProperty("id","");
            if(id.startsWith("petdex:"))return id;
            return pack.getProperty("art","classic");
        }
        return "classic";
    }
    void initializeCompanionship(LocalDate today){
        if(savedDate(COMPANIONSHIP_START)!=null)return;
        LocalDate start=today;
        for(String key:List.of("mealDay","forageDay")){
            LocalDate activity=savedDate(key);
            if(activity!=null && activity.isBefore(start))start=activity;
        }
        data.setProperty(COMPANIONSHIP_START,start.toString());
    }
    long companionshipDay(LocalDate today){
        LocalDate start=savedDate(COMPANIONSHIP_START);
        return start==null?1:Math.max(1,ChronoUnit.DAYS.between(start,today)+1);
    }
    private LocalDate savedDate(String key){
        try{return LocalDate.parse(data.getProperty(key,""));}
        catch(DateTimeParseException invalid){return null;}
    }
    int meals(){return today().equals(data.getProperty("mealDay"))?num("mealCount",0):0;}
    boolean shouldForage(){return meals()==0 && minutes-num("lastMealMinute",0)>=1440 && !today().equals(data.getProperty("forageDay"));}
    void acceptFile(String name,long size){
        acceptMeal(Cuisine.from(name),filePortion(size));
    }
    void acceptFolder(){
        acceptMeal(Cuisine.FOLDER,12);
    }
    void acceptBatchMeal(int files,int folders,double bytes,int categories){
        long fileFood=files==0?0:filePortion(bytes)+3L*(files-1);
        int varietyBonus=3*Math.min(4,categories-1);
        int portion=(int)Math.min(40,fileFood+12L*folders+varietyBonus);
        acceptMeal(Cuisine.MIXED,portion);
    }
    private static int filePortion(double bytes){
        return 6+(int)(2*Math.log1p(bytes/1024.0));
    }
    private void acceptMeal(Cuisine meal,int portion){
        int count=meals()+1;
        data.setProperty("mealDay",today());data.setProperty("mealCount",""+count);
        data.setProperty("lastMealMinute",""+minutes);
        touched=System.currentTimeMillis();
        if(roaming!=null)roaming.target=null;
        if(count>=8 || food>=120)act(Action.REFUSE_FOOD,line("mealFull"),4);
        else{
            food=Math.min(120,food+portion);
            data.setProperty("lastDish",meal.dish());
            String key="mealMemory."+meal.category();
            switch(data.getProperty(key,"0")){
                case "1" -> {
                    act(Action.WAIT_FOOD,I18n.tf("%s！%s",I18n.t(meal.dish()),line("mealKnown")),1);
                    data.setProperty(key,"2");
                }
                case "2" -> act(Action.HOP_FOOD,I18n.tf("%s！%s",I18n.t(meal.dish()),line("mealFavorite")),1);
                default -> {
                    act(Action.SNIFF_FOOD,I18n.tf("%s！%s",I18n.t(meal.dish()),I18n.t(meal.line())),1);
                    data.setProperty(key,"1");
                }
            }
            nextMealPose=meal.pose();
        }
        save();
    }
    int num(String key,int fallback){return Integer.parseInt(data.getProperty(key,""+fallback));}
    private int loadEnergy(){
        int savedMax=Math.max(1,num("energyMax",100));
        int savedEnergy=Math.max(0,Math.min(savedMax,num("energy",savedMax)));
        return (int)Math.round(savedEnergy*(double)MAX_ENERGY/savedMax);
    }
    boolean save(){
        synchronized(data){
            for(var e:snapshot().entrySet())data.setProperty(e.getKey(),String.valueOf(e.getValue()));
            data.setProperty("id",pack.getProperty("id"));
            syncActiveRecord();
            try{LifeStore.write(home,data);return true;}
            catch(IOException e){System.err.println(e);say("存档写入失败，请检查目录权限。");return false;}
        }
    }
    Properties findPack(String packId){
        if(packs.isEmpty()){
            try{packs.addAll(builtInDogs());}catch(IOException ignored){}
        }
        return packs.stream().filter(p->p.getProperty("id").equals(packId)).findFirst()
                .orElse(packs.isEmpty()?pack:packs.get(0));
    }
    void syncActiveRecord(){
        if(pack==null)return;
        synchronized(data){
            if(activePetId==null||activePetId.isBlank()){
                PetRoster.PetRecord rec=PetRoster.ensureActiveRecord(data,pack.getProperty("id"),
                        title==null?pack.getProperty("name"):title,LocalDate.now());
                activePetId=rec.petId;
            }
            PetRoster.PetRecord existing=PetRoster.find(data,activePetId);
            long adoptedAt=existing!=null&&existing.adoptedAt>0?existing.adoptedAt:System.currentTimeMillis();
            String start=data.getProperty(COMPANIONSHIP_START,
                    existing!=null&&existing.companionshipStart!=null?existing.companionshipStart:today());
            PetRoster.PetRecord updated=new PetRoster.PetRecord(
                    activePetId,
                    pack.getProperty("id"),
                    title==null?pack.getProperty("name"):title,
                    start,
                    minutes,
                    food,
                    energy,
                    mood,
                    affection,
                    data.getProperty("lastDish",""),
                    data.getProperty("mealDay",""),
                    num("mealCount",0),
                    num("lastMealMinute",minutes),
                    data.getProperty("forageDay",""),
                    PetRoster.readMealMemory(data),
                    adoptedAt,
                    System.currentTimeMillis()
            );
            PetRoster.put(data,updated);
            data.setProperty(PetRoster.ACTIVE_KEY,activePetId);
        }
    }
    List<PetRoster.PetRecord> ownedPets(){
        syncActiveRecord();
        synchronized(data){
            return PetRoster.loadAll(data);
        }
    }
    Map<String,Object> snapshot(){var state=new java.util.LinkedHashMap<String,Object>(Map.of("name",title,"food",food,"energy",energy,"mood",mood,"affection",affection,"minutes",minutes,"action",action.label,"last",last,"speech",speech));state.put("energyMax",MAX_ENERGY);state.put("inputScope",roaming==null?I18n.t("初始化中"):roaming.owner.coverage);state.put("lastDish",data.getProperty("lastDish",I18n.t("暂无")));state.put("ownerActivity",roaming==null?I18n.t("观察中"):roaming.owner.busy?I18n.t("忙碌"):roaming.owner.idle?I18n.t("空闲"):I18n.t("平常"));state.put("mealsToday",meals());state.put("weatherEnabled",weather.enabled);state.put("uuid",uid);if(activePetId!=null)state.put("activePetId",activePetId);state.put("hunger",Math.max(0,100-food));state.put("localTime",java.time.LocalTime.now().withNano(0).toString());state.put("weather",weather.current()?weather.city+" "+weather.condition+" "+weather.temperature+"°C":I18n.t("暂无"));return state;}
    private static void setAppIcon(JFrame window){
        var icon=Pup.class.getResource("/desk-pup-icon.png");
        if(icon==null)return;
        Image image=new ImageIcon(icon).getImage();
        if(System.getProperty("os.name").startsWith("Windows"))window.setIconImage(image);
        if(Taskbar.isTaskbarSupported()){
            Taskbar bar=Taskbar.getTaskbar();
            if(bar.isSupported(Taskbar.Feature.ICON_IMAGE))bar.setIconImage(image);
        }
    }
    void adopt(){
        festival=FestivalTheme.forDate(java.time.LocalDate.now());
        Cabin.theme(festival);
        JFrame f=new JFrame(I18n.t("领养流浪宠物"));f.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setAppIcon(f);
        Adoption view=new Adoption(packs,(choice,nickname)->{
            title=nickname;uid=UUID.randomUUID().toString();pack=choice;
            data.setProperty("language",I18n.language().code);
            PetRoster.PetRecord first=PetRoster.createNew(choice.getProperty("id"),nickname,LocalDate.now());
            activePetId=first.petId;
            PetRoster.put(data,first);
            PetRoster.applyToLiveProperties(data,first);
            save();f.dispose();desktop();
        });
        JButton restore=new JButton(I18n.t("从迁移包接回小狗"));
        Cabin.styleButton(restore);
        Runnable onLang=()->{
            f.setTitle(I18n.t("领养流浪宠物"));
            restore.setText(I18n.t("从迁移包接回小狗"));
            restore.setFont(Cabin.font(Font.BOLD,13f));
            f.pack();
        };
        I18n.addListener(onLang);
        f.addWindowListener(new WindowAdapter(){@Override public void windowClosed(WindowEvent e){I18n.removeListener(onLang);}});
        restore.addActionListener(e->{if(PetMigration.choose(f,true)){f.dispose();try{new Pup().open();}catch(Exception failure){JOptionPane.showMessageDialog(null,I18n.t("请重启小狗"));}}});
        JPanel adoption=new JPanel(new BorderLayout());adoption.add(view);adoption.add(restore,BorderLayout.SOUTH);
        f.setContentPane(adoption);f.getRootPane().setDefaultButton(view.adopt);
        f.pack();f.setMinimumSize(f.getSize());f.setLocationRelativeTo(null);f.setVisible(true);view.name.requestFocusInWindow();
    }
    void openRoster(){
        if(rosterDialog==null||!rosterDialog.isDisplayable()){
            rosterDialog=new PetRosterDialog(this);
            rosterDialog.setVisible(true);
        }else{
            rosterDialog.refreshView();
            rosterDialog.toFront();
        }
    }

    void openCloudSettings(){
        if(cloudDialog==null||!cloudDialog.isDisplayable()){
            cloudDialog=new CloudSettingsDialog(this);
            cloudDialog.setVisible(true);
        }else{
            cloudDialog.refreshState();
            cloudDialog.toFront();
        }
    }

    boolean canSwitchPet(){
        if(!upgrading&&!(canvas!=null&&canvas.getTransferHandler() instanceof FileMeal foodDrop&&foodDrop.busy()))return true;
        JOptionPane.showMessageDialog(frame,I18n.t("请等当前喂食或升级完成后再换班或领养。"));
        return false;
    }

    PetRoster.PetRecord adoptAdditionalPet(Properties choice,String nickname,boolean animate)throws IOException{
        syncActiveRecord();
        List<PetRoster.PetRecord> current=ownedPets();
        if(current.size()>=PetRoster.MAX_PETS){
            throw new IllegalStateException(I18n.t("目前最多可以养 ")+PetRoster.MAX_PETS+I18n.t(" 只宠物。"));
        }
        PetRoster.PetRecord newcomer=PetRoster.createNew(choice.getProperty("id"),nickname,LocalDate.now());
        synchronized(data){
            PetRoster.put(data,newcomer);
        }
        switchToPet(newcomer.petId,animate);
        return newcomer;
    }

    void switchToPet(String targetPetId,boolean animate)throws IOException{
        if(targetPetId==null||targetPetId.equals(activePetId))return;
        syncActiveRecord();
        PetRoster.PetRecord target;
        synchronized(data){
            target=PetRoster.find(data,targetPetId);
            if(target==null)throw new IOException(I18n.t("找不到目标宠物档案"));
        }
        Properties nextPack=findPack(target.packId);
        Dog previousDog=dog;
        Dog nextDog=new Dog(nextPack);
        synchronized(data){
            target.lastActiveAt=System.currentTimeMillis();
            PetRoster.put(data,target);
            PetRoster.applyToLiveProperties(data,target);
            LifeStore.write(home,data);
        }
        activePetId=target.petId;
        pack=nextPack;
        title=target.name;
        dog=nextDog;
        food=target.food;
        energy=target.energy;
        mood=target.mood;
        affection=target.affection;
        minutes=target.minutes;
        lastLines.clear();
        if(roaming!=null)roaming.target=null;
        touched=System.currentTimeMillis();
        if(animate&&previousDog!=null&&frame!=null){
            action=Action.GUARD;
            until=0;
            shiftChange.start(this,previousDog,nextDog,title,System.nanoTime());
        }else{
            act(Action.GREET,title+I18n.t(" 上班打卡！接下来换我陪你~"),4);
        }
        if(services!=null&&services.network!=null){
            services.network.updateAppearance();
            services.network.announce();
        }
        if(canvas!=null)canvas.repaint();
    }

    boolean renamePet(String targetPetId,String newName){
        if(targetPetId==null||newName==null||newName.isBlank()||newName.length()>24)return false;
        syncActiveRecord();
        synchronized(data){
            PetRoster.PetRecord rec=PetRoster.find(data,targetPetId);
            if(rec==null)return false;
            rec.name=newName;
            PetRoster.put(data,rec);
            if(targetPetId.equals(activePetId)){
                title=newName;
                data.setProperty("name",newName);
            }
        }
        boolean ok=save();
        if(ok&&targetPetId.equals(activePetId)&&services!=null&&services.network!=null){
            services.network.updateAppearance();
            services.network.announce();
        }
        return ok;
    }

    void writeLetter(){
        if(letterDesk==null || !letterDesk.isDisplayable()){
            letterDesk=new LetterDesk(this);
            letterDesk.setVisible(true);
        }else letterDesk.toFront();
    }
    ClipboardHistory clipHistory;
    void openMailDirectory(){
        if(services.mailbox==null){say(I18n.t("暂时打不开邮件目录。"));return;}
        if(mailDirectory==null || !mailDirectory.isDisplayable()){
            mailDirectory=new MailDirectory(this);
            mailDirectory.setVisible(true);
        }else mailDirectory.toFront();
    }

    boolean hasHome(){return petHome.exists();}

    boolean canGoHome(){return finderHome!=null && hasHome();}

    void goHome(){if(finderHome!=null)finderHome.goHome();}

    void createHome(){updateHome(true,true);}

    void maintainHome(boolean homeExists){
        if(!homeExists || upgrading || updatingHome)return;
        boolean pending=!Boolean.parseBoolean(data.getProperty("homeShortcutReady"));
        if(pending ? ticks>=nextHomeRepair : requestedHomeTheme!=festival)updateHome(pending,false);
    }

    void openHome(){
        if(!HOME_ENABLED)return;
        try{
            if(!hasHome())throw new IOException(I18n.t("找不到小狗的家"));
            if(Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN))
                Desktop.getDesktop().open(petHome.directory().toFile());
            else if(System.getProperty("os.name").equals("Linux"))
                new ProcessBuilder("xdg-open",petHome.directory().toString()).start();
            else throw new IOException(I18n.t("系统没有提供打开文件夹的操作"));
        }catch(IOException | UnsupportedOperationException failure){
            say(I18n.t("暂时打不开小屋，试试桌面快捷方式。"));
        }
    }

    private void updateHome(boolean create,boolean userRequested){
        if(!HOME_ENABLED || updatingHome)return;
        updatingHome=true;
        if(create){
            nextHomeRepair=ticks+5*60;
            data.remove("homeShortcutReady");
        }
        FestivalTheme theme=festival;
        requestedHomeTheme=theme;
        new SwingWorker<PetHome.Result,Void>(){
            @Override protected PetHome.Result doInBackground()throws Exception{
                return petHome.update(title,theme,create);
            }
            @Override protected void done(){
                try{
                    var result=get();
                    if(create && result!=PetHome.Result.DIRECTORY_ONLY){
                        data.setProperty("homeShortcutReady","true");
                        save();
                    }
                    if(userRequested || create && result!=PetHome.Result.DIRECTORY_ONLY && !showSpeech())say(switch(result){
                        case READY -> I18n.t("我有家啦，门牌就在桌面！");
                        case DEFAULT_ICON -> I18n.t("桌面门牌已建好，先用普通图标。");
                        case DIRECTORY_ONLY -> I18n.t("家建好啦，在状态里打开吧。");
                    });
                }catch(InterruptedException interrupted){
                    Thread.currentThread().interrupt();
                }catch(java.util.concurrent.ExecutionException failure){
                    Throwable cause=failure.getCause();
                    System.err.println("小狗的家："+cause);
                    if(userRequested)say(cause instanceof AccessDeniedException?I18n.t("桌面写入失败，请检查权限。")
                            :hasHome()?I18n.t("家在，桌面门牌暂时没建好。"):I18n.t("暂时没能建好小屋。"));
                }finally{
                    updatingHome=false;
                }
            }
        }.execute();
    }

    void say(String line){speech=I18n.t(line);speechUntil=System.currentTimeMillis()+5200;}
    void act(Action pose,String line,int seconds){
        if(ballGame!=null)ballGame.cancel();
        if(moments!=null)moments.cancel();
        drag.cancel();
        setPose(pose,line,seconds);
    }
    void setPose(Action pose,String line,int seconds){
        if(dog!=null && dog.isPetdex()) pose=PetdexArt.adaptAction(pose);
        nextMealPose=null;action=pose;last=pose.label;until=System.currentTimeMillis()+seconds*1000L;if(line!=null)say(line);
    }
    boolean continueMeal(long now){
        if(nextMealPose==null || now<until)return false;
        setPose(nextMealPose,null,5);
        return true;
    }
    String line(String key){
        var lines=Arrays.stream(pack.getProperty(key).split("\\|")).map(String::strip).filter(s->!s.isEmpty()).distinct().toList();
        if(lines.isEmpty())return "...";
        int previous=lines.indexOf(lastLines.getOrDefault(key,""));
        int choice=previous>=0 && lines.size()>1
                ?(previous+1+rng.nextInt(lines.size()-1))%lines.size():rng.nextInt(lines.size());
        String selected=lines.get(choice);
        lastLines.put(key,selected);
        return I18n.t(selected);
    }
    private String ambientLine(String key){
        long now=System.currentTimeMillis();
        if(showSpeech() || now<ambientSpeechAfter)return null;
        ambientSpeechAfter=now+45_000;
        return line(key);
    }
    void desktop(){
        festival=FestivalTheme.forDate(java.time.LocalDate.now());
        Cabin.theme(festival);
        moments=new PlayMoments(this);
        dog=new Dog(pack);services=new Services(this);if(clipHistory==null)clipHistory=new ClipboardHistory(this);windowHasSpeech=null;
        directDesktopPaint=MacFinderHome.supported() || "wayland".equalsIgnoreCase(System.getenv("XDG_SESSION_TYPE"))
                || (System.getenv("WAYLAND_DISPLAY")!=null && !System.getenv("WAYLAND_DISPLAY").isBlank());
        opaqueDesktop=Boolean.getBoolean("desk.opaque");
        frame=new JFrame(){
            @Override public void paint(Graphics graphics){
                if(directDesktopPaint && !opaqueDesktop && getRootPane().getWidth()>0){
                    // Window.paint clears the native surface before painting its children.
                    // The desktop panel can replace it in a single ARGB blit.
                    getRootPane().paint(graphics);
                }else{
                    super.paint(graphics);
                }
            }
        };
        setAppIcon(frame);
        boolean isLinux=System.getProperty("os.name","").toLowerCase(Locale.ROOT).contains("linux");
        frame.setUndecorated(true);frame.setAlwaysOnTop(true);
        // On Linux (Ubuntu GNOME/Mutter XWayland), UTILITY windows get a WM shadow/border outline; POPUP stays truly borderless.
        frame.setType(isLinux?Window.Type.POPUP:Window.Type.UTILITY);
        if(!frame.getGraphicsConfiguration().getDevice().isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT)){
            opaqueDesktop=true;
        }
        Color background=opaqueDesktop?Adoption.paper:new Color(0,0,0,0);
        frame.setBackground(background);
        frame.getRootPane().setOpaque(opaqueDesktop);
        frame.getRootPane().setBorder(null);
        frame.getRootPane().putClientProperty("Window.shadow",Boolean.FALSE);
        canvas=new JPanel(){
            private BufferedImage surface;

            @Override protected void paintComponent(Graphics raw){
                if(opaqueDesktop){
                    super.paintComponent(raw);
                    paintPet((Graphics2D)raw);
                    return;
                }
                if(getWidth()<=0 || getHeight()<=0)return;
                AffineTransform transform=((Graphics2D)raw).getTransform();
                double scaleX=transform.getScaleX(), scaleY=transform.getScaleY();
                int width=(int)Math.ceil(getWidth()*scaleX), height=(int)Math.ceil(getHeight()*scaleY);
                if(surface==null || surface.getWidth()!=width || surface.getHeight()!=height){
                    surface=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB_PRE);
                }
                Graphics2D offscreen=surface.createGraphics();
                offscreen.setComposite(AlphaComposite.Clear);
                offscreen.fillRect(0,0,width,height);
                offscreen.setComposite(AlphaComposite.SrcOver);
                offscreen.scale(scaleX,scaleY);
                paintPet(offscreen);
                offscreen.dispose();

                Graphics2D output=(Graphics2D)raw.create();
                output.setComposite(AlphaComposite.Src);
                output.drawImage(surface,0,0,getWidth(),getHeight(),null);
                output.dispose();
            }
        };
        if(directDesktopPaint && !opaqueDesktop){
            // The ARGB image supplies its own buffer. Swing's final SrcOver copy
            // would leave the previous pixels in parts of the window now transparent.
            frame.getRootPane().setDoubleBuffered(false);
            canvas.setDoubleBuffered(false);
        }
        canvas.setTransferHandler(new FileMeal(this));canvas.setBackground(background);canvas.setOpaque(opaqueDesktop);frame.setContentPane(canvas);frame.setSize(244,193);
        Rectangle screen=GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();frame.setLocation(screen.x+screen.width-270,screen.y+screen.height-215);
        MouseAdapter mouse=new MouseAdapter(){
            boolean hikePress;
            Point press,origin;DogDrag.Grip grip;BallGame.Accessory accessory;boolean dragging;long stroked;double travel;int prevX;
            int rubStart,rubTurn,rubDirection;long rubTime;
            javax.swing.Timer pendingGesture;
            void cancelGesture(){
                if(pendingGesture!=null)pendingGesture.stop();
            }
            public void mousePressed(MouseEvent e){
                roaming.owner.press();
                touched=System.currentTimeMillis();
                roaming.target=null;
                if(e.isPopupTrigger()||SwingUtilities.isRightMouseButton(e)){
                    cancelGesture();
                    if(ballGame.active()||moments.active()||drag.active())act(Action.GUARD,null,5);
                    press=null;
                    if(longActivity.isHiking()){longActivity.requestSmoothExit();return;}
                    menu(e);
                    return;
                }
                if(longActivity.mode()==LongActivities.Mode.OFFICE_WORK){longActivity.interrupt(Pup.this,true);act(Action.GUARD,null,4);}
                if(!SwingUtilities.isLeftMouseButton(e)||upgrading)return;
                hikePress=longActivity.isHiking();
                dragging=false;
                press=e.getLocationOnScreen();
                origin=frame.getLocation();
                if(hikePress){
                    longActivity.scenePressed();
                    return;
                }
                int x=e.getX()-DOG_X,y=e.getY()-DOG_Y;
                accessory=ballGame.active()||moments.active()?null:dog.accessoryAt(x,y);
                grip=dog.gripAt(x,y);
            }

            public void mouseDragged(MouseEvent e){
                if(press==null||upgrading)return;
                Point pointer=e.getLocationOnScreen();
                if(hikePress){
                    if(!longActivity.isHiking() || hikeCorner==null || (!dragging && pointer.distance(press)<=5))return;
                    dragging=true;
                    cancelGesture();
                    hikeHover=null;
                    hikeCorner.setLocation(origin.x+pointer.x-press.x+frame.getWidth(),
                            origin.y+pointer.y-press.y+frame.getHeight());
                    canvas.repaint();
                    return;
                }
                long now=System.nanoTime();
                if(dragging){
                    if(ballGame.holding())ballGame.moveHeld(pointer);
                    else drag.move(pointer,now);
                    return;
                }
                if(pointer.distance(press)<=5)return;
                dragging=true;
                cancelGesture();
                if(accessory!=null&&ballGame.hold(accessory,festival,pointer)){
                    setPose(Action.TILT,null,3);
                    return;
                }
                act(Action.HELD,null,2);
                drag.start(grip,origin,pointer,press,now);
            }

            public void mouseReleased(MouseEvent e){
                if(!SwingUtilities.isLeftMouseButton(e))return;
                press=null;
                if(hikePress){
                    if(longActivity.isHiking())hikeHover=e.getPoint();
                    return;
                }
                if(ballGame.holding()){
                    ballGame.throwHeld(e.getLocationOnScreen(),System.nanoTime());
                    return;
                }
                if(!drag.held())return;
                long now=System.nanoTime();
                if(moments.hangFromMenu(e.getLocationOnScreen(),now))return;
                drag.release(now);
                setPose(Action.STAND,null,2);
            }
            @Override public void mouseClicked(MouseEvent e){
                if(!SwingUtilities.isLeftMouseButton(e)||dragging||upgrading)return;
                if(hikePress!=longActivity.isHiking())return;
                if(hikePress){
                    if(LongActivities.closeBounds(canvas.getWidth()).contains(e.getPoint())){
                        cancelGesture();
                        longActivity.requestSmoothExit();
                    }else if(e.getClickCount()>=2){
                        cancelGesture();
                        longActivity.jumpAndExit(Pup.this);
                    }else if(e.getClickCount()==1){
                        cancelGesture();
                        var target=longActivity.targetAt(e.getX(),e.getY(),canvas.getWidth(),canvas.getHeight());
                        // Moving sprites may leave the scene before the system double-click delay.
                        if(target.target()!=LongActivities.TrailTarget.PATH){
                            longActivity.clickTarget(Pup.this,target,e.getX(),e.getY());
                            return;
                        }
                        pendingGesture=new javax.swing.Timer(Toolkit.getDefaultToolkit().getDesktopProperty("awt.multiClickInterval") instanceof Integer ms ? ms+20 : 520,ev->{
                            if(longActivity.isHiking()){
                                longActivity.clickTarget(Pup.this,target,e.getX(),e.getY());
                            }
                        });
                        pendingGesture.setRepeats(false);
                        pendingGesture.start();
                    }
                    return;
                }
                if(moments.onBar() && moments.click(e.getX(),e.getY(),System.nanoTime()))return;
                int x=e.getX()-DOG_X,y=e.getY()-DOG_Y;
                if(e.getClickCount()==2){
                    cancelGesture();
                    if(dog.hitsHead(x,y))pet();
                    else if(dog.hitsBody(x,y))play();
                    return;
                }
                if(e.getClickCount()!=1||ballGame.active())return;
                if(moments.click(e.getX(),e.getY(),System.nanoTime()))return;
                if(moments.active())return;
                Runnable gesture=dog.hitsPaw(x,y)?moments::highFive:dog.hitsNose(x,y)?moments::blow:null;
                if(gesture==null)return;
                cancelGesture();
                Object interval=Toolkit.getDefaultToolkit().getDesktopProperty("awt.multiClickInterval");
                int delay=interval instanceof Integer millis?Math.max(1,millis):500;
                pendingGesture=new javax.swing.Timer(delay+20,event->{
                    if(!ballGame.active()&&!moments.active()&&!upgrading)gesture.run();
                });
                pendingGesture.setRepeats(false);
                pendingGesture.start();
            }
            @Override public void mouseExited(MouseEvent e){hikeHover=null;}
            @Override public void mouseMoved(MouseEvent e){
                if(longActivity.isHiking()){hikeHover=e.getPoint();return;}
                if(ballGame.active()||moments.active()||drag.active())return;
                int bx=e.getX()-DOG_X,by=e.getY()-DOG_Y;
                long now=System.currentTimeMillis();
                if(upgrading)return;
                if(action==Action.BELLY){
                    if(dog.hitsBody(bx,by)&&now<until-650)until=now+2400;
                    return;
                }
                if(dog.hitsBody(bx,by)&&!dog.hitsHead(bx,by)){
                    if(now-rubTime>650){rubStart=bx;rubTurn=bx;rubDirection=0;}
                    rubTime=now;
                    if(rubDirection==0&&Math.abs(bx-rubStart)>=9){rubDirection=Integer.signum(bx-rubStart);rubTurn=bx;}
                    if((bx-rubTurn)*rubDirection>0)rubTurn=bx;
                    if((rubTurn-bx)*rubDirection>=8){
                        rubTime=0;travel=0;roaming.target=null;touched=now;
                        mood=Math.min(100,mood+2);act(Action.BELLY,I18n.t("再揉一下！"),4);
                    }
                    return;
                }
                rubTime=0;
                look=Integer.compare(e.getX(),122);
                int delta=Math.abs(e.getX()-prevX);
                prevX=e.getX();
                if(!dog.hitsHead(e.getX()-DOG_X,e.getY()-DOG_Y)){travel=0;return;}
                travel+=Math.min(24,delta);
                if(travel>80&&System.currentTimeMillis()-stroked>2200){
                    pet();stroked=System.currentTimeMillis();travel=0;
                }
            }
            public void mouseEntered(MouseEvent e){long now=System.currentTimeMillis();boolean greet=now-touched>15000;touched=now;if(longActivity.mode()==LongActivities.Mode.OFFICE_WORK){longActivity.interrupt(Pup.this,true);act(Action.TILT,null,4);return;}if(longActivity.isHiking()){hikeHover=e.getPoint();return;}if(greet&&!ballGame.active()&&!moments.active()&&!drag.active()&&!upgrading){roaming.target=null;act(Action.TILT,line(roaming.owner.busy?"greetBusy":affection>=16?"greetClose":"greet"),4);}}
            public void mouseWheelMoved(MouseWheelEvent e){if(longActivity.isHiking())return;cancelGesture();if(longActivity.active())longActivity.interrupt(Pup.this,false);act(Action.HOP,line("wheel"),3);}
        };
        canvas.addMouseListener(mouse);canvas.addMouseMotionListener(mouse);canvas.addMouseWheelListener(mouse);
        int hour=LocalTime.now().getHour();
        say(line(hour<6?"lateNight":hour<11?"morning":hour<14?"noon":hour<18?"afternoon":"evening"));
        shape();frame.setVisible(true);
        roaming=new Roaming(this);
        ballGame=new BallGame(this);
        sleigh=new SantaSleigh(new Random());
        if(HOME_ENABLED && MacFinderHome.supported()){
            finderHome=new MacFinderHome(this,petHome.directory());
            finderHome.registerDock();
        }
        new javax.swing.Timer(40,e->{
            long now=System.nanoTime();
            if(finderHome!=null && finderHome.step(now,festival)){
                sleigh.step(this,now,false,false);
                return;
            }
            if(shiftChange.active(now)){
                shiftChange.step(this,now);
            }else if(friendVisit.outboundActive(now)){
                friendVisit.stepOutbound(this,now);
            }else if(drag.active()){
                Point destination=roaming.clamp(drag.destination());
                frame.setLocation(roaming.clamp(drag.step(now,destination)));
            }else if(ballGame.active())ballGame.step(now);
            else if(!moments.active())roaming.step();
            moments.step(now);
            sleigh.step(this,now,festival==FestivalTheme.CHRISTMAS,action.isResting());
            shape();
            if(directDesktopPaint && !opaqueDesktop)frame.repaint();
            else canvas.repaint();
        }).start();
        dayTransition.update(LocalTime.now(),System.nanoTime());
        new javax.swing.Timer(1000,e->{
            dayTransition.update(LocalTime.now(),System.nanoTime());
            tick();
        }).start();
        if(services.network!=null){refreshStyle();services.network.start();}
        if(services.cloud!=null)services.cloud.start();
        services.startDebug();
    }
    int appliedStyleVersion;
    void refreshStyle(){
        var b=services.network.updates.get(PetUpdates.Kind.STYLE);
        if(b==null)return;
        try {
            Properties styled=new Properties();
            styled.putAll(packs.stream().filter(x->x.getProperty("id").equals(pack.getProperty("id"))).findFirst().orElseThrow());
            styled.putAll(PetUpdates.style(b.payload()));
            dog=new Dog(styled);pack=styled;appliedStyleVersion=b.version();
            services.network.updateAppearance();canvas.repaint();
        } catch(IOException invalid){say(I18n.t("这件新衣暂时穿不了。"));}
    }
    boolean upgrading;
    long leavingAt;
    void applyUpdate(){
        var updates=services.network.updates;
        var b=updates.get(PetUpdates.Kind.APP);
        if(upgrading || b==null || b.version()<=updates.active || !save())return;
        upgrading=true;leavingAt=System.nanoTime();
        act(Action.STRETCH,I18n.t("我去学个新本领，一会儿见！"),4);
        javax.swing.Timer leave=new javax.swing.Timer(1700,e->{
            try {
                Path launcher=PetUpdates.launcher();
                updates.activate(b);
                frame.setVisible(false);
                // Keep the life lock until the replacement process has started.
                PetUpdates.launch(launcher,"-Ddesk.wait.lock=true");
                System.exit(0);
            } catch(Exception failed){updates.undoActivation(b.version());upgrading=false;frame.setVisible(true);say(I18n.t("升级稍后再试，我先陪你。"));}
        });
        leave.setRepeats(false);leave.start();
    }
    PlayMoments moments(){return moments;}

    boolean previewHide(){
        act(Action.GUARD,null,1);
        return moments.beginHide(System.nanoTime());
    }

    boolean previewDrift(boolean snow){
        act(Action.GUARD,null,1);
        return moments.beginDrift(System.nanoTime(),snow);
    }

    boolean previewRail(boolean hop){
        act(Action.GUARD,null,1);
        return moments.beginRail(System.nanoTime(),hop);
    }

    boolean previewMenuBar(){
        GraphicsConfiguration screen=frame.getGraphicsConfiguration();
        Rectangle bounds=screen.getBounds();
        return moments.hangFromMenu(new Point(frame.getX()+frame.getWidth()/2,bounds.y+10),System.nanoTime());
    }

    boolean previewAccessory(BallGame.Accessory accessory){
        if(accessory==BallGame.Accessory.HAT&&festival==FestivalTheme.NONE)return false;
        act(Action.TILT,null,2);
        Point from=dog.accessoryPoint(accessory);
        from.translate(frame.getX()+DOG_X,frame.getY()+DOG_Y);
        if(!ballGame.hold(accessory,festival,from))return false;
        Point to=new Point(from.x-115,from.y-50);
        return ballGame.throwHeld(to,System.nanoTime());
    }

    boolean previewDrag(DogDrag.Part part,int dx,int dy){
        DogDrag.Grip grip=dog.previewGrip(part);
        if(grip==null)return false;
        act(Action.HELD,null,2);
        Point frameAt=frame.getLocation();
        Point press=new Point(frameAt.x+DOG_X+grip.pivot().x,frameAt.y+DOG_Y+grip.pivot().y);
        drag.start(grip,frameAt,new Point(press.x+dx*38,press.y+dy*32),press,System.nanoTime());
        javax.swing.Timer release=new javax.swing.Timer(330,e->{
            if(drag.held()&&drag.pose(System.nanoTime()).grip()==grip){
                drag.release(System.nanoTime());
                setPose(Action.STAND,null,2);
            }
        });
        release.setRepeats(false);
        release.start();
        return true;
    }

    static Rectangle hikeBounds(Rectangle screen,Point corner,int width,int height){
        width=Math.min(width,screen.width-8);
        height=Math.min(height,screen.height-8);
        int x=Math.max(screen.x+4,Math.min(screen.x+screen.width-4,corner.x)-width);
        int y=Math.max(screen.y+4,Math.min(screen.y+screen.height-4,corner.y)-height);
        return new Rectangle(x,y,width,height);
    }

    private void syncHikeWindowBounds(long now){
        boolean exited=longActivity.stepFrame(now);
        if(longActivity.isHiking()){
            if(hikeAnchorBounds==null){
                hikeAnchorBounds=frame.getBounds();
                GraphicsConfiguration config=frame.getGraphicsConfiguration();
                hikeScreen=config.getBounds();
                Insets insets=Toolkit.getDefaultToolkit().getScreenInsets(config);
                hikeScreen.x+=insets.left;
                hikeScreen.y+=insets.top;
                hikeScreen.width-=insets.left+insets.right;
                hikeScreen.height-=insets.top+insets.bottom;
                hikeCorner=new Point(hikeScreen.x+hikeScreen.width-4,hikeScreen.y+hikeScreen.height-4);
            }
            double prog=longActivity.hikeTransition(now);
            int targetW=(int)Math.round(LongActivities.NORMAL_W+(LongActivities.HIKE_W-LongActivities.NORMAL_W)*prog);
            int targetH=(int)Math.round(LongActivities.NORMAL_H+(LongActivities.HIKE_H-LongActivities.NORMAL_H)*prog);
            Rectangle bounds=hikeBounds(hikeScreen,hikeCorner,targetW,targetH);
            int tx=bounds.x,ty=bounds.y;
            targetW=bounds.width;
            targetH=bounds.height;
            if(frame.getWidth()!=targetW||frame.getHeight()!=targetH||frame.getX()!=tx||frame.getY()!=ty){
                frame.setBounds(tx,ty,targetW,targetH);
                shape();
            }
        }else if(hikeAnchorBounds!=null||exited){
            Rectangle restore=hikeAnchorBounds!=null?hikeAnchorBounds:new Rectangle(frame.getX(),frame.getY(),LongActivities.NORMAL_W,LongActivities.NORMAL_H);
            hikeAnchorBounds=hikeScreen=null;
            hikeCorner=hikeHover=null;
            frame.setBounds(restore);
            windowHasSpeech=null;
            shape();
        }
    }

    private void paintPet(Graphics2D raw){
        long now=System.nanoTime();
        syncHikeWindowBounds(now);
        int cw=canvas.getWidth(), ch=canvas.getHeight();
        Graphics2D g=(Graphics2D)raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        if(!longActivity.isHiking() && showSpeech()){
            boolean christmas=festival==FestivalTheme.CHRISTMAS;
            int bw=Math.max(238,cw-6);
            g.setColor(christmas?new Color(252,246,234,252):new Color(246,252,244,250));
            g.fillRoundRect(3,3,bw,35,20,20);
            if(christmas){
                g.setColor(Christmas.CRIMSON);
                g.setStroke(new BasicStroke(1.5f));
                g.drawRoundRect(4,4,bw-2,33,19,19);
                Christmas.paintHolly(g,15,12,0.52);
            }
            g.setColor(christmas?Christmas.CRIMSON_DARK:Dog.ink);
            FontMetrics metrics=g.getFontMetrics();
            String message=speech;
            int maxTextW=bw-24;
            while(message.length()>1 && metrics.stringWidth(message)>maxTextW){
                message=message.substring(0,message.offsetByCodePoints(message.length(),-1));
            }
            g.drawString(message,(bw+6-metrics.stringWidth(message))/2,25);
        }
        float opacity=1f;
        if(upgrading)opacity=(float)Math.max(0,Math.min(1,(1.7-(now-leavingAt)/1e9)/.8));
        else if(Boolean.getBoolean("desk.wait.lock"))opacity=(float)Math.min(1,(now-started)/8e8);
        if(finderHome!=null)opacity*=finderHome.desktopOpacity(now);
        g.setComposite(AlphaComposite.SrcOver.derive(opacity));
        double elapsed=(now-started)/1e9;
        ChristmasSnow.paint(g,festival,elapsed);
        if(action==Action.SUNBATHE)Sunlight.paint(g,elapsed);
        WeatherProps.paintBehind(g,action,elapsed);
        longActivity.paintBehind(g,cw,ch,elapsed,now,LocalTime.now(),roaming==null?null:roaming.owner);
        Graphics2D body=(Graphics2D)g.create();
        double hikeProg=longActivity.hikeTransition(now);
        if(hikeProg>0.001){
            // Smoothly shrink & place the pet onto the scenic footpath inside the widescreen frame
            double scale=1.0-0.54*hikeProg;
            double normalFootX=DOG_X+Dog.DISPLAY_WIDTH*0.5;
            double normalFootY=DOG_Y+Dog.DISPLAY_HEIGHT*0.84;
            double targetFootX=10+(cw-20)*0.33;
            double targetFootY=42+(ch-50)*longActivity.pathHeight();
            double fx=normalFootX+(targetFootX-normalFootX)*hikeProg;
            double fy=normalFootY+(targetFootY-normalFootY)*hikeProg-longActivity.exitHop(now)-longActivity.trailHop(now);
            body.translate(fx-Dog.DISPLAY_WIDTH*0.5*scale,fy-Dog.DISPLAY_HEIGHT*0.84*scale);
            body.scale(scale,scale);
            if(longActivity.facingHiker(now)){body.translate(Dog.DISPLAY_WIDTH,0);body.scale(-1,1);}
        }else{
            moments.positionBody(body,now);
        }
        if(shiftChange.active(now)){
            shiftChange.paint(body,now,elapsed,festival);
        }else if(friendVisit.outboundActive(now)){
            friendVisit.paintOutbound(body,dog,now,elapsed,festival);
        }else{
            dog.bellyRemaining=(until-System.currentTimeMillis())/1000.0;
            int drawLook=look;
            if(longActivity.mode()==LongActivities.Mode.OFFICE_WORK&&roaming!=null){
                drawLook=roaming.owner.mouseNormX<0.42?-1:roaming.owner.mouseNormX>0.58?1:0;
            }else if(longActivity.isHiking()){
                drawLook=1;
            }
            Point focus=longActivity.critterFocusPoint()!=null?longActivity.critterFocusPoint()
                    :(ballGame!=null&&ballGame.active()?ballGame.gazeTarget():moments.focus());
            dog.draw(body,longActivity.enjoyingPat(now)?Action.NUZZLE:action,elapsed,drawLook,focus,
                    Ambience.forWeather(weather),festival,drag.pose(now),ballGame==null?null:ballGame.accessory());
            if(hikeProg<=0.01)dayTransition.paint(body,now);
        }
        body.dispose();
        WeatherProps.paintFront(g,action,elapsed);
        longActivity.paintFront(g,cw,ch,elapsed,now,LocalTime.now(),roaming==null?null:roaming.owner);
        moments.paint(g,now);
        longActivity.paintControls(g,cw,ch,hikeHover);
        g.dispose();
    }
    boolean showSpeech(){return System.currentTimeMillis()<speechUntil;}
    void shape(){
        boolean hasSpeech=!opaqueDesktop && (directDesktopPaint || showSpeech());
        var barSide=moments.barSide();
        int fw=frame.getWidth(), fh=frame.getHeight();
        boolean hiking=longActivity.isHiking();
        if(!hiking && windowHasSpeech!=null && windowHasSpeech==hasSpeech && windowBarSide==barSide
                && shapedWidth==fw && shapedHeight==fh)return;
        if(hiking && shapedWidth==fw && shapedHeight==fh && windowHasSpeech!=null && windowHasSpeech==hasSpeech)return;
        if(!frame.getGraphicsConfiguration().getDevice().isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSPARENT))return;
        Area region;
        if(opaqueDesktop){
            region=new Area(new RoundRectangle2D.Double(0,0,fw,fh,24,24));
        }else if(hiking){
            region=new Area(new RoundRectangle2D.Double(8,40,Math.max(120,fw-16),Math.max(120,fh-46),24,24));
        }else{
            region=new Area(new RoundRectangle2D.Double(34,38,172,149,18,18));
            if(barSide!=null){
                Rectangle extension=switch(barSide){
                    case LEFT -> new Rectangle(0,38,60,149);
                    case RIGHT -> new Rectangle(184,38,fw-184,149);
                    case TOP -> new Rectangle(34,0,172,62);
                    case BOTTOM -> new Rectangle(34,160,172,fh-160);
                };
                region.add(new Area(extension));
            }
            if(hasSpeech)region.add(new Area(new RoundRectangle2D.Double(3,3,238,35,20,20)));
        }
        frame.setShape(region);
        windowHasSpeech=hasSpeech;
        windowBarSide=barSide;
        shapedWidth=fw;
        shapedHeight=fh;
    }
    void pet(){if(longActivity.active())longActivity.interrupt(this,false);enjoyPat();}
    void enjoyPat(){touched=System.currentTimeMillis();affection=Math.min(100,affection+1);mood=Math.min(100,mood+2);act(Action.NUZZLE,line(affection>15?"petClose":"pet"),4);}
    void play(){
        touched=System.currentTimeMillis();
        if(!startFetch()&&!ballGame.active())say(I18n.t("这儿有点挤，找块空地再扔吧。"));
    }
    boolean startFetch(){
        if(!ballGame.start())return false;
        drag.cancel();
        if(moments!=null)moments.cancel();
        energy=Math.max(0,energy-1);
        mood=Math.min(100,mood+5);
        return true;
    }
    private void updateEnergy(){
        if(ticks%60==0 && minutes%5==0)energy=Math.max(0,energy-1);
        if(ticks%4==0 && action.isResting()){
            energy=Math.min(MAX_ENERGY,energy+4);
        }
    }
    boolean freeForWalk(){
        long now=System.nanoTime();
        return !upgrading && !longActivity.active() && !drag.active() && nextMealPose==null
                && (ballGame==null || !ballGame.active()) && (moments==null || !moments.active())
                && !shiftChange.active(now) && !friendVisit.outboundActive(now)
                && (finderHome==null || !finderHome.active()) && (roaming==null || !roaming.owner.busy)
                && System.currentTimeMillis()-touched>6000 && MenuSelectionManager.defaultManager().getSelectedPath().length==0
                && switch(action){case GUARD,STAND,WALK,WATCH_AROUND,TILT,NAP,SUNBATHE -> true; default -> false;};
    }
    void tick(){festival=FestivalTheme.forDate(java.time.LocalDate.now());Cabin.theme(festival);ticks++;roaming.second();longActivity.party.tick(System.currentTimeMillis());if(ticks%1200==0)weather.refresh();
        boolean hasHome=HOME_ENABLED && hasHome();
        if(HOME_ENABLED)maintainHome(hasHome);
        boolean minuteElapsed=ticks%60==0;
        if(minuteElapsed)minutes++;
        updateEnergy();
        if(minuteElapsed){
            if(minutes%30==0)food=Math.max(0,food-1);
            int target=82-Math.max(0,40-food)-Math.max(0,food-90)-Math.max(0,30-energy)/2;
            mood+=Integer.compare(target,mood);
            save();
        }
        boolean busyScene=ballGame.active()||moments.active()||drag.active()||upgrading || finderHome!=null && finderHome.active();
        if(rhythm.second(this,LocalDate.now(),LocalTime.now(),!roaming.owner.idle,busyScene))return;
        if(busyScene||longActivity.party.waiting())return;
        if(continueMeal(System.currentTimeMillis()))return;
        if(longActivity.tick(this,LocalTime.now(),roaming.owner,weather))return;
        boolean resting=roaming.owner.busy && System.currentTimeMillis()-touched>6000;
        if(HOME_ENABLED && !hasHome && !updatingHome && !roaming.owner.busy && !showSpeech() && ticks>=nextHomeReminder
                && MenuSelectionManager.defaultManager().getSelectedPath().length==0){
            say(line("askForHome"));
            nextHomeReminder=ticks+15*60;
            ambientSpeechAfter=System.currentTimeMillis()+45_000;
        }
        if(resting && (roaming.target!=null || System.currentTimeMillis()>=until)){
            roaming.target=null;int hour=java.time.LocalTime.now().getHour();
            boolean sun=weather.current() && weather.condition.equals(I18n.t("晴")) && hour>=7 && hour<18;
            String sunTip=sun&&rng.nextInt(4)==0?weatherSpeech("sun"):null;
            act(sun?Action.SUNBATHE:Action.NAP,sunTip,14);
        }
        else if(System.currentTimeMillis()>=until){
            if(shouldForage()){
                if(moments.beginForage(System.nanoTime(),false))return;
                if(!DesktopShell.MAC && !DesktopShell.WINDOWS){
                    data.setProperty("forageDay",today());food=Math.min(120,food+8);
                    save();act(Action.FORAGE,ambientLine("forage"),8);return;
                }
            }
            if(food<30 && meals()==0)act(Action.BEG,ambientLine("hungry"),12);
            else if(energy<35)act(Action.NAP,ambientLine("tired"),18);
            else if(weather.current()&&ticks%5==0&&(weather.temperature<=8||weather.temperature>=28||weather.raining()||weather.snowing())){
                boolean cold=weather.temperature<=8;
                boolean hot=weather.temperature>=28;
                if(hot){
                    boolean beach=rng.nextBoolean();
                    act(beach?Action.BEACH_SHADE:Action.PANT,weatherSpeech(beach?"beach":"hot"),beach?14:8);
                }else if(cold){
                    boolean stove=rng.nextBoolean();
                    act(stove?Action.WARM_STOVE:Action.SHIVER,weatherSpeech(stove?"stove":"cold"),stove?14:8);
                }else if(weather.snowing()){
                    act(Action.WATCH_SNOW,weatherSpeech("snow"),8);
                }else{
                    act(Action.TILT,weatherSpeech("rain"),8);
                }
            }
            else if(!moments.maybeStart(System.nanoTime()) && !roaming.start() && ticks%3==0){
                Action[] poses=(dog!=null && dog.isPetdex())
                        ? new Action[]{Action.GUARD,Action.NAP,Action.CHASE_BALL,Action.DEBUG,Action.GREET}
                        : (roaming.owner.idle?new Action[]{Action.SWIM,Action.PUSHUP,Action.CHASE_BALL,Action.DEBUG,Action.STRETCH}:new Action[]{Action.GUARD,Action.STRETCH,Action.NAP,Action.TILT});
                Action pose=poses[rng.nextInt(poses.length)];if(pose==Action.CHASE_BALL){if(!startFetch())act(Action.GUARD,null,5);}else act(pose,rng.nextInt(3)==0?ambientLine("idle"):null,10);
            }
        }
        if(ticks%90==0&&!resting)services.think();
    }
    /** Dynamic temperature & weather commentary (shares temperature & weather condition, never exposes location address). */
    private String weatherSpeech(String kind){
        long now=System.currentTimeMillis();
        if(now<ambientSpeechAfter)return null;
        ambientSpeechAfter=now+45_000;
        int temp=(int)Math.round(weather.temperature);
        String cond=(weather.condition==null||weather.condition.isBlank())?I18n.t("多云"):weather.condition;
        String[] pool=switch(kind){
            case "beach" -> new String[]{
                I18n.tf("今天 %d°C 啦，撑伞趴沙滩散热～",temp),
                I18n.tf("%d°C 太晒了，赖在伞下凉快会！",temp),
                I18n.tf("外面 %d°C %s天，沙滩遮阳最爽！",temp,cond)
            };
            case "hot" -> new String[]{
                I18n.tf("今天都 %d°C 了，热得吐舌头啦！",temp),
                I18n.tf("外面 %d°C %s天，记得多喝水哦～",temp,cond)
            };
            case "stove" -> new String[]{
                I18n.tf("今天才 %d°C，点个火炉烤烤爪！",temp),
                I18n.tf("%d°C 好冷呀，快来炉边暖和下～",temp),
                I18n.tf("外面 %d°C %s天，烤着炭火真暖！",temp,cond)
            };
            case "cold" -> new String[]{
                I18n.tf("降温到 %d°C 啦，记得多穿点哦！",temp),
                I18n.tf("外面 %d°C %s天，冻得直哆嗦～",temp,cond)
            };
            case "snow" -> new String[]{
                I18n.tf("下雪啦！现在 %d°C，注意保暖呀～",temp),
                I18n.tf("%d°C 飘雪花啦，窝在屋里真暖！",temp)
            };
            case "rain" -> new String[]{
                I18n.tf("外面 %d°C 下%s啦，出门带伞哦～",temp,cond),
                I18n.tf("%d°C 的%s天，听雨声好惬意～",temp,cond)
            };
            default -> new String[]{
                I18n.tf("今天 %d°C 大晴天，晒太阳真暖～",temp)
            };
        };
        return pool[rng.nextInt(pool.length)];
    }

    void menu(MouseEvent e){
        new PetMenu(this).show(canvas,e.getX(),e.getY());
    }
}
