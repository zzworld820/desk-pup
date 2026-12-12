import java.util.Locale;
import java.util.Random;
import java.util.Set;

/** Reuse the opt-in weather lookup. A city label is only a coarse hint, never a precise address. */
final class TravelRoutes {
    enum Area { URBAN, RURAL, UNKNOWN }
    private static final Set<String> CITIES=Set.of((
        "beijing shanghai tianjin chongqing guangzhou shenzhen dongguan foshan xiamen hangzhou suzhou nanjing ningbo "+
        "wuhan chengdu xian changsha zhengzhou qingdao dalian jinan kunming harbin changchun shenyang haikou "+
        "guilin nanning fuzhou hefei lanzhou nanchang wuxi wenzhou changzhou taiyuan guiyang shijiazhuang zhuhai "+
        "hongkong macau taipei tokyo singapore seoul sydney newyork london berlin paris toronto sanfrancisco "+
        "北京 上海 天津 重庆 广州 深圳 东莞 佛山 厦门 杭州 苏州 南京 宁波 武汉 成都 西安 长沙 郑州 青岛 大连 济南 昆明 哈尔滨 "+
        "长春 沈阳 海口 桂林 南宁 福州 合肥 兰州 南昌 无锡 温州 常州 太原 贵阳 石家庄 珠海 香港 澳门 台北").split(" "));

    static Area area(String city){
        if(city==null || city.isBlank())return Area.UNKNOWN;
        String s=city.strip().toLowerCase(Locale.ROOT);
        if(s.matches(".*(村|乡|镇|县|牧场|林场| township| village| county| rural| xian| zhen| xiang)$"))return Area.RURAL;
        if(s.endsWith("市") || s.endsWith(" city") || CITIES.contains(s.replaceAll("[ ’'-]","")))return Area.URBAN;
        return Area.UNKNOWN;
    }

    // The original five mountain variants share one slot, so they don't crowd out the new routes.
    private static final LongActivities.HikeScene[] ROUTES=java.util.Arrays.stream(LongActivities.HikeScene.values())
        .filter(s->s.number>0 || s==LongActivities.HikeScene.FOREST || s==LongActivities.HikeScene.VILLAGE)
        .toArray(LongActivities.HikeScene[]::new);
    static LongActivities.HikeScene choose(Random random,Area area){
        boolean city=area!=Area.UNKNOWN && random.nextInt(10)<(area==Area.URBAN?3:7);
        LongActivities.HikeScene pick;
        do {pick=ROUTES[random.nextInt(ROUTES.length)];} while(area!=Area.UNKNOWN && pick.city()!=city);
        if(pick==LongActivities.HikeScene.FOREST){
            var original=LongActivities.HikeScene.values();
            return original[random.nextInt(LongActivities.HikeScene.VILLAGE.ordinal())];
        }
        return pick;
    }
}
