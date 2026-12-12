import java.util.*;

/** Strongly-typed dog actions replacing raw Chinese pose strings across rendering, behavior, and tests. */
enum Action {
    GUARD("值班"),
    STAND("站稳"),
    HELD("被抱起来"),
    BELLY("翻肚皮"),
    WALK("散步"),
    RUN("跑步"),
    NAP("打盹"),
    SUNBATHE("晒太阳"),
    STRETCH("伸懒腰"),
    TILT("歪头"),
    WATCH_AROUND("围观"),
    PEEK("探头"),
    HOP("蹦跶"),
    SWIM("游泳"),
    PUSHUP("健身"),
    DEBUG("调试"),
    GREET("迎客"),
    NUZZLE("蹭手"),
    BEG("讨饭"),
    FORAGE("翻找"),
    SHIVER("哆嗦"),
    PANT("出汗"),
    BEACH_SHADE("沙滩乘凉"),
    WARM_STOVE("烤火炉"),
    OFFICE_WORK("陪你搬砖"),
    HIKING_TRIP("森林徒步"),
    WATCH_BALL("盯着球"),
    CHASE_BALL("追球"),
    PICK_BALL("捡球"),
    TRAP_BALL("用爪按球"),
    LEAP_BALL("跳起来接球"),
    NUDGE_BALL("用鼻子推球"),
    VICTORY_BALL("捡到球蹦跶"),
    RETURN_BALL("叼球回来"),
    DROP_BALL("放球摇尾巴"),
    CHASE_HAT("追帽子"),
    CHASE_SCARF("追围巾"),
    PICK_HAT("捡帽子"),
    PICK_SCARF("捡围巾"),
    WEAR_HAT("戴帽子"),
    WEAR_SCARF("系围巾"),
    MARK_ICON("抬腿做记号"),
    HIGH_FIVE_LEFT("左爪击掌"),
    HIGH_FIVE_RIGHT("右爪击掌"),
    HIGH_FIVE_BOTH("双爪击掌"),
    BLOW_BUBBLE("吹泡泡"),
    CATCH_BUBBLE("扑泡泡"),
    WATCH_LEAF("盯落叶"),
    CATCH_LEAF("扑落叶"),
    WATCH_SNOW("看雪花"),
    CATCH_SNOW("接雪花"),
    FLIP_RAIL("翻过栏杆"),
    DROP_RAIL("松爪跳下"),
    HANG("吊单杠"),
    FORAGE_TRASH("翻找回收站"),
    SNIFF_ICON("嗅嗅图标"),
    LEAN_ICON("扶着图标"),
    NAP_ICON("靠着图标打盹"),
    SNIFF_FOOD("闻闻食物"),
    WAIT_FOOD("摇尾巴等饭"),
    HOP_FOOD("蹦跶迎饭"),
    REFUSE_FOOD("摇头拒餐"),
    EAT_RICE("干饭"),
    EAT_SKEWER("啃串"),
    EAT_NOODLE("拉面"),
    EAT_WRAP("卷饼"),
    EAT_SALAD("拌菜"),
    EAT_TREAT("舔点心");

    final String label;

    private static final Map<String, Action> BY_LABEL = new HashMap<>();
    static {
        for (Action a : values()) BY_LABEL.put(a.label, a);
    }

    Action(String label) { this.label = label; }

    static Action fromLabel(String label) {
        Action action = BY_LABEL.get(label);
        if (action == null) throw new IllegalArgumentException("未知动作：" + label);
        return action;
    }

    static Action tryLabel(String label) { return BY_LABEL.get(label); }

    boolean isResting() { return this == NAP || this == SUNBATHE; }

    boolean isMoving() { return this == WALK || this == RUN; }
}
