import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;

/**
 * Renders 100% authentic animation sprite sheets directly using the real desktop Dog.draw(...) engine.
 * Output layout per pet:
 *   Width  = 16 frames * 160px = 2560px
 *   Height = 2 rows * 150px   = 300px
 *   Row 0 (y=0):   16 frames of idle GUARD animation (tail wag, breathing, blinking)
 *   Row 1 (y=150): 16 frames of happy GREET / JUMP animation (excited bounce, smile, fast wag)
 */
public final class RenderPetSprites {
    private static final int FRAMES = 16;
    private static final int FW = Dog.DISPLAY_WIDTH;   // 160
    private static final int FH = Dog.DISPLAY_HEIGHT;  // 150

    public static void main(String[] args) throws Exception {
        Path outDir = Path.of("server/web/pets");
        Files.createDirectories(outDir);

        Map<String, String> packs = new LinkedHashMap<>();
        packs.put("terrier",  "assets/dog.properties");
        packs.put("chestnut", "assets/dog-chestnut.properties");
        packs.put("sesame",   "assets/dog-sesame.properties");

        for (var entry : packs.entrySet()) {
            String key = entry.getKey();
            Properties props = new Properties();
            try (var in = Files.newBufferedReader(Path.of(entry.getValue()), java.nio.charset.StandardCharsets.UTF_8)) {
                props.load(in);
            }
            BufferedImage sheet = new BufferedImage(FRAMES * FW, 2 * FH, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = sheet.createGraphics();
            g.setComposite(AlphaComposite.SrcOver);

            // Row 0: Idle GUARD loop (full blink + smooth tail wag cycle over ~3.6s)
            Dog idleDog = new Dog(props);
            // Warm up pose transition
            for (int w = 0; w < 10; w++) {
                BufferedImage dummy = new BufferedImage(FW, FH, BufferedImage.TYPE_INT_ARGB);
                Graphics2D dg = dummy.createGraphics();
                idleDog.draw(dg, Action.GUARD, w * 0.08, 0, null, null, FestivalTheme.NONE);
                dg.dispose();
            }
            for (int i = 0; i < FRAMES; i++) {
                double t = 1.0 + i * (3.6 / FRAMES);
                Graphics2D fg = (Graphics2D) g.create();
                fg.translate(i * FW, 0);
                fg.clipRect(0, 0, FW, FH);
                idleDog.draw(fg, Action.GUARD, t, 0, null, null, FestivalTheme.NONE);
                fg.dispose();
            }

            // Row 1: Happy GREET + JUMP loop
            Dog happyDog = new Dog(props);
            for (int w = 0; w < 12; w++) {
                BufferedImage dummy = new BufferedImage(FW, FH, BufferedImage.TYPE_INT_ARGB);
                Graphics2D dg = dummy.createGraphics();
                happyDog.draw(dg, Action.GREET, w * 0.08, 0, null, null, FestivalTheme.NONE);
                dg.dispose();
            }
            for (int i = 0; i < FRAMES; i++) {
                double t = 1.0 + i * (1.8 / FRAMES);
                Graphics2D fg = (Graphics2D) g.create();
                fg.translate(i * FW, FH);
                fg.clipRect(0, 0, FW, FH);
                happyDog.draw(fg, Action.GREET, t, 0, null, null, FestivalTheme.NONE);
                fg.dispose();
            }

            g.dispose();
            File outFile = outDir.resolve(key + "-anim.png").toFile();
            ImageIO.write(sheet, "PNG", outFile);
            System.out.println("Rendered " + outFile + " (" + outFile.length() + " bytes)");
        }
    }
}
