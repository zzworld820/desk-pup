import java.io.*;
import java.nio.file.*;
import java.util.Properties;
import java.nio.charset.StandardCharsets;

final class LifeStore {
    static void read(Path file,Properties data)throws IOException{
        try(var reader=Files.newBufferedReader(file)){data.load(reader);}
    }
    static void write(Path home,Properties data)throws IOException{
        var text=new StringWriter();data.store(text,"Desk Pup");
        PetUpdates.replace(home.resolve("life.properties"),text.toString().getBytes(StandardCharsets.UTF_8));
    }
}
