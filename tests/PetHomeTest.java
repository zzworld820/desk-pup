import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;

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
        check(Files.readString(settings).contains("christmas.png"),"Christmas icon should be selected");
        byte[] winter=Files.readAllBytes(data.resolve("home-icons/christmas.png"));
        home.update("馒头",january,false);
        check(Files.readString(settings).contains("ordinary.png"),"ordinary icon should be restored");
        check(!Arrays.equals(winter,Files.readAllBytes(data.resolve("home-icons/ordinary.png"))),
                "the holiday icon should differ");
        check(Files.readString(occupied).equals("user file") &&
                Files.readString(renamed.resolve("笔记.txt")).equals("keep me"),"user files should survive refresh");
        Files.delete(renamed);
        check(home.update("馒头",ordinary,false)==PetHome.Result.DIRECTORY_ONLY && Files.notExists(link),
                "automatic refresh should respect a removed shortcut");
        home.update("馒头",ordinary,true);
        check(Files.isSameFile(link,home.directory()),"repair should restore the shortcut");
        System.out.println("PetHomeTest passed");
    }

    private static void check(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
    }
}
