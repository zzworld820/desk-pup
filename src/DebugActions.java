import java.util.*;
import java.util.function.BooleanSupplier;

/** Actions exposed to the local developer console. All callbacks run on Swing's event thread. */
final class DebugActions {
    record Button(String id,String group,String label) {}
    private record Command(Button button,BooleanSupplier action) {}
    private final Map<String,Command> commands=new LinkedHashMap<>();

    DebugActions(Pup pet){
        add("pet",I18n.t("互动"),I18n.t("摸头"),()->{pet.pet();return true;});
        add("fetch",I18n.t("互动"),I18n.t("玩球"),pet::startFetch);
        add("throw-hat",I18n.t("互动"),I18n.t("丢帽子"),()->pet.previewAccessory(BallGame.Accessory.HAT));
        add("throw-scarf",I18n.t("互动"),I18n.t("丢围巾"),()->pet.previewAccessory(BallGame.Accessory.SCARF));
        add("five",I18n.t("互动"),I18n.t("击掌"),()->preview(pet.moments()::highFive));
        add("bubbles",I18n.t("互动"),I18n.t("吹泡泡"),()->preview(()->{
            pet.act(Action.GUARD,null,1);
            pet.moments().blow();
        }));
        add("hide",I18n.t("互动"),I18n.t("躲猫猫"),pet::previewHide);
        add("rail-hide",I18n.t("互动"),I18n.t("躲栏杆"),()->pet.previewRail(false));
        add("rail-hop",I18n.t("互动"),I18n.t("沿栏跳跃"),()->pet.previewRail(true));
        add("menu-hang",I18n.t("互动"),I18n.t("吊菜单栏"),pet::previewMenuBar);
        add("leaf",I18n.t("互动"),I18n.t("追落叶"),()->pet.previewDrift(false));
        add("snow",I18n.t("互动"),I18n.t("接雪花"),()->pet.previewDrift(true));
        add("join",I18n.t("互动"),I18n.t("参与当前玩法（点破、找到或捉住）"),()->pet.moments().interact(System.nanoTime()));
        add("letter",I18n.t("互动"),I18n.t("打开写信小窗"),()->preview(pet::writeLetter));
        add("office",I18n.t("长时剧场"),I18n.t("陪你搬砖（模仿键鼠）"),()->{pet.longActivity.startOfficeWork(pet,pet.roaming.owner);return true;});
        for(LongActivities.HikeScene sc:LongActivities.HikeScene.values()){
            add("hike_"+sc.name().toLowerCase(),I18n.t("长时剧场"),I18n.t("森林徒步 · ")+I18n.t(sc.label),
                    ()->{pet.longActivity.startHiking(pet,sc,java.time.LocalTime.now(),pet.weather);return true;});
        }

        addPoses(pet,I18n.t("日常"),List.of(Action.GUARD,Action.WALK,Action.RUN,Action.NAP,Action.SUNBATHE,Action.STRETCH,
                Action.TILT,Action.WATCH_AROUND,Action.PEEK,Action.HOP,Action.SWIM,Action.PUSHUP,Action.DEBUG,
                Action.GREET,Action.NUZZLE,Action.BELLY,Action.BEG,Action.FORAGE,Action.SHIVER,Action.PANT,
                Action.BEACH_SHADE,Action.WARM_STOVE));
        addPoses(pet,I18n.t("细分动作"),List.of(Action.WATCH_BALL,Action.CHASE_BALL,Action.PICK_BALL,Action.TRAP_BALL,
                Action.LEAP_BALL,Action.NUDGE_BALL,Action.VICTORY_BALL,Action.RETURN_BALL,Action.DROP_BALL,
                Action.MARK_ICON,Action.HIGH_FIVE_LEFT,Action.HIGH_FIVE_RIGHT,Action.HIGH_FIVE_BOTH,
                Action.BLOW_BUBBLE,Action.CATCH_BUBBLE,Action.WATCH_LEAF,Action.CATCH_LEAF,
                Action.WATCH_SNOW,Action.CATCH_SNOW));
        addPoses(pet,I18n.t("进食动画"),List.of(Action.SNIFF_FOOD,Action.WAIT_FOOD,Action.HOP_FOOD,Action.REFUSE_FOOD,
                Action.EAT_RICE,Action.EAT_SKEWER,Action.EAT_NOODLE,Action.EAT_WRAP,Action.EAT_SALAD,Action.EAT_TREAT));

        var parts=DogDrag.Part.values();
        var partNames=List.of(I18n.t("头"),I18n.t("身体"),I18n.t("爪子"),I18n.t("尾巴"));
        var names=List.of(I18n.t("左"),I18n.t("右"),I18n.t("上"),I18n.t("下"),I18n.t("左上"),I18n.t("右上"),I18n.t("左下"),I18n.t("右下"));
        int[][] directions={{-1,0},{1,0},{0,-1},{0,1},{-1,-1},{1,-1},{-1,1},{1,1}};
        for(int i=0;i<parts.length;i++){
            DogDrag.Part part=parts[i];
            String group=I18n.t("拖")+partNames.get(i);
            for(int j=0;j<directions.length;j++){
                int[] direction=directions[j];
                add("drag-"+i+"-"+j,group,names.get(j),()->pet.previewDrag(part,direction[0],direction[1]));
            }
        }
    }

    private static boolean preview(Runnable animation){
        animation.run();
        return true;
    }

    private void addPoses(Pup pet,String group,List<Action> poses){
        for(Action pose:poses){
            BooleanSupplier action=switch(pose){
                case WALK -> ()->pet.roaming.previewWalk(false);
                case RUN -> ()->pet.roaming.previewWalk(true);
                case FORAGE -> ()->DesktopShell.MAC || DesktopShell.WINDOWS
                        ?pet.moments().beginForage(System.nanoTime(),true):preview(()->pet.act(pose,null,5));
                default -> ()->preview(()->pet.act(pose,null,5));
            };
            add("pose-"+commands.size(),group,pose.label,action);
        }
    }

    private void add(String id,String group,String label,BooleanSupplier action){
        commands.put(id,new Command(new Button(id,group,label),action));
    }

    List<Button> buttons(){return commands.values().stream().map(Command::button).toList();}

    boolean contains(String id){return commands.containsKey(id);}

    boolean run(String id){return commands.get(id).action().getAsBoolean();}
}
