import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/** Run on Linux with XDG_CONFIG_HOME pointing at an isolated desktop directory configuration. */
public class PetHomeTest {
    public static void main(String[] args)throws Exception{
        Path desktop=Path.of(args[0]).toAbsolutePath();
        check(desktop.equals(Roaming.directory()),"the test needs an isolated desktop");
        Path data=Files.createTempDirectory(desktop.getParent(),"pet-data-");
        var home=new PetHome(data);
        check(!home.exists(),"no home before the user clicks create");

        String name=PetHome.shortcutName("馒头");
        Path occupied=Files.writeString(desktop.resolve(name),"user file");
        Path link=desktop.resolve(name+" (2)");
        var ordinary=FestivalTheme.forDate(LocalDate.of(2026,12,4));
        var christmas=FestivalTheme.forDate(LocalDate.of(2026,12,5));
        var january=FestivalTheme.forDate(LocalDate.of(2027,1,5));
        check(christmas==FestivalTheme.CHRISTMAS && ordinary==FestivalTheme.NONE && january==ordinary,
                "icons should use the same period as the pet");

        home.update("馒头",ordinary,true);
        check(Files.isSameFile(link,home.directory()),"desktop link should open the data folder");
        Files.writeString(link.resolve("笔记.txt"),"keep me");
        Path renamed=Files.move(link,desktop.resolve("小窝"));
        home.update("馒头",christmas,false);
        check(Files.isSameFile(renamed,home.directory()) && Files.notExists(link),"refresh should preserve the renamed link");
        Path settings=home.directory().resolve(".directory");
        check(Files.readString(settings).contains("christmas-cabin.png"),"Christmas icon should be selected");
        byte[] winter=Files.readAllBytes(data.resolve("home-icons/christmas-cabin.png"));
        home.update("馒头",january,false);
        check(Files.readString(settings).contains("ordinary-cabin.png"),"ordinary icon should be restored");
        check(!Arrays.equals(winter,Files.readAllBytes(data.resolve("home-icons/ordinary-cabin.png"))),
                "the holiday icon should differ");
        check(Files.readString(occupied).equals("user file") &&
                Files.readString(renamed.resolve("笔记.txt")).equals("keep me"),"user files should survive refresh");
        Files.delete(renamed);
        check(home.update("馒头",ordinary,false)==PetHome.Result.DIRECTORY_ONLY && Files.notExists(link),
                "automatic refresh should respect a removed shortcut");
        home.update("馒头",ordinary,true);
        check(Files.isSameFile(link,home.directory()),"repair should restore the shortcut");

        Path plainData=Files.createTempDirectory(desktop.getParent(),"pet-plain-");
        Files.writeString(plainData.resolve("home-icons"),"icon directory unavailable");
        var plainHome=new PetHome(plainData);
        check(plainHome.update("普通小狗",ordinary,true)==PetHome.Result.DEFAULT_ICON
                && Files.isSameFile(desktop.resolve("普通小狗的家"),plainHome.directory()),
                "icon failure should leave a usable shortcut");

        checkStartupRepair(desktop);
        System.out.println("PetHomeTest passed");
    }

    private static void checkStartupRepair(Path desktop)throws Exception{
        Path oldData=Files.createTempDirectory(desktop.getParent(),"pet-before-upgrade-");
        System.setProperty("desk.home",oldData.toString());
        var migrated=new CompletableFuture<Void>();
        SwingUtilities.invokeAndWait(()->{
            var pet=new Pup();
            pet.title="升级小狗";
            pet.uid="test";
            pet.pack=new Properties();
            pet.pack.setProperty("id","mantou");
            pet.maintainHome(pet.hasHome());
            check(!pet.hasHome(),"startup should not adopt a home before the owner asks");
            try{
                Files.createDirectory(oldData.resolve("小狗的家"));
            }catch(java.io.IOException failure){
                throw new java.io.UncheckedIOException(failure);
            }
            pet.maintainHome(pet.hasHome());
            if(!Pup.HOME_ENABLED){
                check(pet.hasHome(),"disabling the feature should preserve the existing home");
                check(Files.notExists(desktop.resolve("升级小狗的家")),"disabled startup should leave the desktop alone");
                migrated.complete(null);
                return;
            }
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
            new Timer(25,event->{
                if("true".equals(pet.data.getProperty("homeShortcutReady")))migrated.complete(null);
                else if(System.nanoTime()>=deadline)migrated.completeExceptionally(
                        new AssertionError("startup did not repair the missing shortcut"));
                if(migrated.isDone())((Timer)event.getSource()).stop();
            }).start();
        });
        migrated.get(12,TimeUnit.SECONDS);
        if(!Pup.HOME_ENABLED)return;
        check(Files.isSameFile(desktop.resolve("升级小狗的家"),oldData.resolve("小狗的家")),
                "first launch after upgrade should create the old home's missing shortcut");
        var saved=new Properties();
        try(var reader=Files.newBufferedReader(oldData.resolve("life.properties"))){saved.load(reader);}
        check("true".equals(saved.getProperty("homeShortcutReady")),"successful repair should persist");
    }

    private static void check(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
    }
}
