import java.io.*;
import java.nio.file.*;
import java.util.jar.JarInputStream;

// Run with the freshly compiled verifier and bundled public key, never the downloaded JAR.
public class SeedInstaller {
    public static void main(String[] args) throws Exception {
        var seed = PetUpdates.read(Path.of(args[0]), PetUpdates.Kind.APP);
        String version = Files.readString(Path.of("VERSION")).strip();
        try (var jar = new JarInputStream(new ByteArrayInputStream(seed.payload()))) {
            if (seed.version()!=PetUpdates.BASE_VERSION ||
                    !version.equals(jar.getManifest().getMainAttributes().getValue("Implementation-Version")))
                throw new IOException("Signed installer seed does not match release "+version);
        }
        Files.write(Path.of(args[1]),seed.payload());
    }
}
