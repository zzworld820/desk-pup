import java.util.*;
import java.util.function.BooleanSupplier;

/** Actions exposed to the local developer console. All callbacks run on Swing's event thread. */
final class DebugActions {
    record Button(String id,String group,String label) {}
    private record Command(Button button,BooleanSupplier action) {}
    private final Map<String,Command> commands=new LinkedHashMap<>();

    DebugActions(Pup pet){
        add("pet","互动","摸头",()->{pet.pet();return true;});
        add("fetch","互动","玩球",pet::startFetch);
        add("throw-hat","互动","丢帽子",()->pet.previewAccessory(BallGame.Accessory.HAT));
        add("throw-scarf","互动","丢围巾",()->pet.previewAccessory(BallGame.Accessory.SCARF));
        add("five","互动","击掌",()->preview(pet.moments()::highFive));
        add("bubbles","互动","吹泡泡",()->preview(()->{
            pet.act("值班",null,1);
            pet.moments().blow();
        }));
        add("hide","互动","躲猫猫",()->pet.previewMoment("躲猫猫"));
        add("rail-hide","互动","躲栏杆",()->pet.previewRail(false));
        add("rail-hop","互动","沿栏跳跃",()->pet.previewRail(true));
        add("menu-hang","互动","吊菜单栏",pet::previewMenuBar);
        add("leaf","互动","追落叶",()->pet.previewMoment("追落叶"));
        add("snow","互动","接雪花",()->pet.previewMoment("接雪花"));
        add("join","互动","参与当前玩法（点破、找到或捉住）",()->pet.moments().interact(System.nanoTime()));
        add("letter","互动","打开写信小窗",()->preview(pet::writeLetter));

        addPoses(pet,"日常",List.of("值班","散步","跑步","打盹","晒太阳","伸懒腰","歪头","围观","探头","蹦跶",
                "游泳","健身","调试","迎客","蹭手","讨饭","翻找","哆嗦","出汗"));
        addPoses(pet,"细分动作",List.of("盯着球","追球","捡球","用爪按球","跳起来接球","用鼻子推球","捡到球蹦跶",
                "叼球回来","放球摇尾巴",Dog.MARK_ICON,"左爪击掌","右爪击掌","双爪击掌","吹泡泡","扑泡泡","盯落叶","扑落叶","看雪花","接雪花"));
        addPoses(pet,"进食动画",List.of("闻闻食物","摇尾巴等饭","蹦跶迎饭","摇头拒餐","干饭","啃串","拉面","卷饼","拌菜","舔点心"));

        var parts=DogDrag.Part.values();
        var partNames=List.of("头","身体","爪子","尾巴");
        var names=List.of("左","右","上","下","左上","右上","左下","右下");
        int[][] directions={{-1,0},{1,0},{0,-1},{0,1},{-1,-1},{1,-1},{-1,1},{1,1}};
        for(int i=0;i<parts.length;i++){
            DogDrag.Part part=parts[i];
            String group="拖"+partNames.get(i);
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

    private void addPoses(Pup pet,String group,List<String> poses){
        for(String pose:poses){
            BooleanSupplier action=switch(pose){
                case "散步" -> ()->pet.roaming.previewWalk(false);
                case "跑步" -> ()->pet.roaming.previewWalk(true);
                case "翻找" -> ()->DesktopShell.MAC || DesktopShell.WINDOWS
                        ?pet.moments().beginForage(System.nanoTime(),true):preview(()->pet.act(pose,null,5));
                default -> ()->preview(()->pet.act(pose,null,5));
            };
            add("pose-"+commands.size(),group,pose,action);
        }
    }

    private void add(String id,String group,String label,BooleanSupplier action){
        commands.put(id,new Command(new Button(id,group,label),action));
    }

    List<Button> buttons(){return commands.values().stream().map(Command::button).toList();}

    boolean contains(String id){return commands.containsKey(id);}

    boolean run(String id){return commands.get(id).action().getAsBoolean();}
}
