import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

record Cuisine(String dish,String pose,String line){
    static final Map<String,Cuisine> menu=new HashMap<>();
    static{
        try(var r=new BufferedReader(new InputStreamReader(Objects.requireNonNull(Cuisine.class.getResourceAsStream("/meals.tsv")),StandardCharsets.UTF_8))){
            for(String row:r.lines().filter(s->!s.startsWith("#")&&!s.isBlank()).toList()){
                String[] f=row.split("\\|");var meal=new Cuisine(f[1],f[2],f[3]);for(String ext:f[0].split(" "))menu.put(ext,meal);
            }
        }catch(IOException e){throw new ExceptionInInitializerError(e);}
    }
    static Cuisine from(String name){int dot=name.lastIndexOf('.');String ext=dot<=0?"":name.substring(dot+1).toLowerCase(Locale.ROOT);
        return menu.getOrDefault(ext,new Cuisine("家常杂粮饭","干饭","尝尝今天的新口味。"));}
}
