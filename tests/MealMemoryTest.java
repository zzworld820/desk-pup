import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Properties;

public class MealMemoryTest {
    public static void main(String[] args)throws Exception{
        Properties pack=new Properties();
        try(var reader=new InputStreamReader(Pup.class.getResourceAsStream("/dog.properties"),StandardCharsets.UTF_8)){
            pack.load(reader);
        }
        Pup pet=pet(pack);
        pet.food=20;
        pet.acceptFile("test.c",1024);
        check(pet.action.equals("闻闻食物"),"new food should get sniffed");
        check(!pet.continueMeal(pet.until-1),"sniff should play before eating");
        check(pet.continueMeal(pet.until) && pet.action.equals("啃串"),"new food should use its dish animation");

        Pup reopened=pet(pack);
        try(var reader=Files.newBufferedReader(Pup.home.resolve("life.properties"))){
            reopened.data.load(reader);
        }
        reopened.food=reopened.num("food",75);
        reopened.data.setProperty("mealDay","2000-01-01");
        reopened.acceptFile("test.CPP",1024);
        check(reopened.action.equals("摇尾巴等饭"),"reloaded memory should recognize another code file");
        check(reopened.meals()==1,"daily count should reset independently of memory");
        check(reopened.continueMeal(reopened.until) && reopened.action.equals("拉面"),"category should preserve the new dish");

        reopened.acceptFile("test.py",1024);
        check(reopened.action.equals("蹦跶迎饭"),"repeated food should get an excited reaction");
        reopened.pet();
        check(!reopened.continueMeal(Long.MAX_VALUE) && reopened.action.equals("蹭手"),"petting should cancel the pending meal animation");
        reopened.acceptFile("new.txt",1024);
        check(reopened.action.equals("闻闻食物"),"a new category should start with a sniff");

        Pup folderPet=pet(pack);
        folderPet.food=20;
        folderPet.acceptFolder();
        check(folderPet.food==32 && folderPet.meals()==1,"a folder should count as one fixed-size meal");
        check("什锦火锅".equals(folderPet.data.getProperty("lastDish")),"a folder should have its own dish");
        check(folderPet.continueMeal(folderPet.until) && folderPet.action.equals("干饭"),"a folder should play the eating animation");
        folderPet.acceptFolder();
        check(folderPet.action.equals("摇尾巴等饭"),"folders should share meal memory");

        reopened.food=120;
        reopened.acceptFile("full.png",1024);
        check(reopened.action.equals("摇头拒餐"),"a full pet should refuse food");
        check(!reopened.data.containsKey("mealMemory.png"),"refusal should not learn the dish");

        reopened.food=20;
        reopened.data.setProperty("mealCount","7");
        reopened.acceptFile("extra.png",1024);
        check(reopened.food==20 && reopened.meals()==8 && reopened.action.equals("摇头拒餐"),"daily limit should stop feeding");
        String previous=reopened.line("idle");
        for(int i=0;i<25;i++){
            String next=reopened.line("idle");
            check(!next.equals(previous),"dialogue should avoid immediate repeats");
            previous=next;
        }
        System.out.println("MealMemoryTest passed");
    }

    private static Pup pet(Properties pack){
        Pup pet=new Pup();
        pet.pack=pack;
        pet.title="馒头";
        pet.uid="test";
        return pet;
    }

    private static void check(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
    }
}
