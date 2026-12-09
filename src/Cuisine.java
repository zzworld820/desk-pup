import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

record Cuisine(String category,String dish,Action pose,String line){
    static final Cuisine FOLDER=new Cuisine("folder","什锦火锅",Action.EAT_RICE,"热腾腾的一锅，开吃啦！");
    static final Cuisine MIXED=new Cuisine("mixed","大杂烩",Action.EAT_RICE,"这一锅有好多料！");
    private static final Cuisine DEFAULT=new Cuisine("other","家常杂粮饭",Action.EAT_RICE,"尝尝这份家常饭。");
    private static final Map<String,Cuisine> menu=new HashMap<>();
    static{
        try(var r=new BufferedReader(new InputStreamReader(Objects.requireNonNull(Cuisine.class.getResourceAsStream("/meals.tsv")),StandardCharsets.UTF_8))){
            for(String row:r.lines().filter(s->!s.startsWith("#")&&!s.isBlank()).toList()){
                String[] fields=row.split("\\|");
                String[] extensions=fields[0].split(" ");
                String category=fields.length>4?fields[4]:extensions[0];
                var meal=new Cuisine(category,fields[1],Action.fromLabel(fields[2]),fields[3]);
                for(String ext:extensions)menu.put(ext,meal);
            }
        }catch(IOException e){throw new ExceptionInInitializerError(e);}
    }
    static Cuisine from(String name){int dot=name.lastIndexOf('.');String ext=dot<=0?"":name.substring(dot+1).toLowerCase(Locale.ROOT);
        return menu.getOrDefault(ext,DEFAULT);}
}
