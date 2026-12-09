import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Properties;
import java.util.function.BooleanSupplier;
import javax.swing.SwingUtilities;

public class MealMemoryTest {
    public static void main(String[] args)throws Exception{
        Properties pack=new Properties();
        try(var reader=new InputStreamReader(Pup.class.getResourceAsStream("/dog.properties"),StandardCharsets.UTF_8)){
            pack.load(reader);
        }
        Pup pet=pet(pack);
        pet.food=20;
        pet.acceptFile("test.c",1024);
        check(pet.action==Action.SNIFF_FOOD,"new food should get sniffed");
        check(!pet.continueMeal(pet.until-1),"sniff should play before eating");
        check(pet.continueMeal(pet.until) && pet.action==Action.EAT_SKEWER,"new food should use its dish animation");

        Pup reopened=pet(pack);
        try(var reader=Files.newBufferedReader(Pup.home.resolve("life.properties"))){
            reopened.data.load(reader);
        }
        reopened.food=reopened.num("food",75);
        reopened.data.setProperty("mealDay","2000-01-01");
        reopened.acceptFile("test.CPP",1024);
        check(reopened.action==Action.WAIT_FOOD,"reloaded memory should recognize another code file");
        check(reopened.meals()==1,"daily count should reset independently of memory");
        check(reopened.continueMeal(reopened.until) && reopened.action==Action.EAT_NOODLE,"category should preserve the new dish");

        reopened.acceptFile("test.py",1024);
        check(reopened.action==Action.HOP_FOOD,"repeated food should get an excited reaction");
        reopened.pet();
        check(!reopened.continueMeal(Long.MAX_VALUE) && reopened.action==Action.NUZZLE,"petting should cancel the pending meal animation");
        reopened.acceptFile("new.txt",1024);
        check(reopened.action==Action.SNIFF_FOOD,"a new category should start with a sniff");

        Pup folderPet=pet(pack);
        folderPet.food=20;
        folderPet.acceptFolder();
        check(folderPet.food==32 && folderPet.meals()==1,"a folder should count as one fixed-size meal");
        check("什锦火锅".equals(folderPet.data.getProperty("lastDish")),"a folder should have its own dish");
        check(folderPet.continueMeal(folderPet.until) && folderPet.action==Action.EAT_RICE,"a folder should play the eating animation");
        folderPet.acceptFolder();
        check(folderPet.action==Action.WAIT_FOOD,"folders should share meal memory");

        reopened.food=120;
        reopened.acceptFile("full.png",1024);
        check(reopened.action==Action.REFUSE_FOOD,"a full pet should refuse food");
        check(!reopened.data.containsKey("mealMemory.png"),"refusal should not learn the dish");

        reopened.food=20;
        reopened.data.setProperty("mealCount","7");
        reopened.acceptFile("extra.png",1024);
        check(reopened.food==20 && reopened.meals()==8 && reopened.action==Action.REFUSE_FOOD,"daily limit should stop feeding");
        String previous=reopened.line("idle");
        for(int i=0;i<25;i++){
            String next=reopened.line("idle");
            check(!next.equals(previous),"dialogue should avoid immediate repeats");
            previous=next;
        }
        batchMeals(pack);
        System.out.println("MealMemoryTest passed");
    }

    private static void batchMeals(Properties pack)throws Exception{
        Pup batchPet=pet(pack);
        batchPet.data.setProperty("feedingNotice","seen");
        batchPet.food=20;
        var kitchen=Files.createDirectory(Pup.home.resolve("kitchen"));
        var trash=Files.createDirectory(Pup.home.resolve("trash"));
        var folder=Files.createDirectory(kitchen.resolve("folder"));
        Files.writeString(folder.resolve("inside.txt"),"keep the folder whole");
        var text=Files.createFile(kitchen.resolve("one.txt"));
        var image=Files.write(kitchen.resolve("two.png"),new byte[2048]);
        var update=Files.createFile(kitchen.resolve("update.pup"));
        var blocked=Files.createFile(kitchen.resolve("blocked.pdf"));
        var handler=new FileMeal(batchPet){
            @Override boolean moveToTrash(File file)throws IOException{
                if(file.toPath().equals(blocked))return false;
                Files.move(file.toPath(),trash.resolve(file.getName()));
                return true;
            }
        };

        SwingUtilities.invokeAndWait(()->check(handler.handleBatchDrop(
                List.of(folder.toFile(),text.toFile(),image.toFile(),update.toFile(),blocked.toFile())),
                "a mixed selection should be accepted"));
        awaitMeal(()->batchPet.speech.contains("有 2 项"));
        check(batchPet.meals()==1 && batchPet.food==49,"only moved items should contribute to one meal");
        check("大杂烩".equals(batchPet.data.getProperty("lastDish")),"a batch should use its own dish");
        check(Files.exists(trash.resolve("folder/inside.txt")) && !Files.exists(text) && !Files.exists(image),
                "the folder and regular files should move to trash");
        check(Files.exists(update) && Files.exists(blocked),"updates and failed items should stay in place");

        SwingUtilities.invokeAndWait(()->check(handler.handleBatchDrop(List.of(update.toFile(),blocked.toFile())),
                "a second drop should be checked"));
        awaitMeal(()->batchPet.speech.contains("没有项目移入"));
        check(batchPet.meals()==1 && batchPet.food==49,"a batch with no moves should give no meal");

        Pup same=pet(pack), varied=pet(pack), larger=pet(pack);
        same.food=varied.food=larger.food=20;
        same.acceptBatchMeal(2,0,2048,1);
        varied.acceptBatchMeal(2,0,2048,2);
        larger.acceptBatchMeal(2,0,65536,2);
        check(same.food<varied.food && varied.food<larger.food,"size and variety should increase fullness");
        Pup capped=pet(pack);
        capped.food=20;
        capped.acceptBatchMeal(1,200,1e12,5);
        check(capped.food==60,"a batch meal should add at most 40 fullness points");
    }

    private static void awaitMeal(BooleanSupplier condition)throws Exception{
        for(int attempt=0;attempt<100;attempt++){
            boolean[] done={false};
            SwingUtilities.invokeAndWait(()->done[0]=condition.getAsBoolean());
            if(done[0])return;
            Thread.sleep(20);
        }
        throw new AssertionError("timed out waiting for the meal");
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
