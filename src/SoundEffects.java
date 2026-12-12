import java.util.*;
import java.util.concurrent.*;
import javax.sound.sampled.*;

/**
 * Lightweight, default-muted procedural sound effects (no bundled audio assets needed).
 * Fails silently in headless or audio-less environments.
 */
final class SoundEffects {
    enum Clip { POP, WOOD_FISH, CLAP, BONK, STAMP, CHIME, HORN, KNOCK }

    private static final float SAMPLE_RATE = 16000f;
    private static final AudioFormat FORMAT = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
    private static final Map<Clip, byte[]> CACHE = new EnumMap<>(Clip.class);
    private static final ExecutorService PLAYER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "pup-sound");
        t.setDaemon(true);
        return t;
    });

    private static volatile boolean enabled;

    static boolean enabled() { return enabled; }

    static void setEnabled(boolean on) { enabled = on; }

    static void play(Clip clip) {
        if (!enabled || clip == null) return;
        byte[] pcm = CACHE.computeIfAbsent(clip, SoundEffects::synthesize);
        PLAYER.execute(() -> {
            try (SourceDataLine line = AudioSystem.getSourceDataLine(FORMAT)) {
                line.open(FORMAT, pcm.length);
                line.start();
                line.write(pcm, 0, pcm.length);
                line.drain();
            } catch (Exception | LinkageError unavailable) {
                /* Silent fallback on headless or audio-less systems */
            }
        });
    }

    private static byte[] synthesize(Clip clip) {
        int ms = switch (clip) {
            case POP -> 45;
            case CLAP -> 55;
            case STAMP -> 75;
            case WOOD_FISH -> 115;
            case BONK -> 120;
            case CHIME -> 200;
            case HORN -> 240;
            case KNOCK -> 260;
        };
        int samples = Math.round(SAMPLE_RATE * ms / 1000f);
        byte[] buf = new byte[samples * 2];
        Random rng = new Random(clip.ordinal() * 31L + 7);
        double phase = 0;
        for (int i = 0; i < samples; i++) {
            double t = i / SAMPLE_RATE;
            double u = i / (double) samples;
            double env = Math.pow(1 - u, clip == Clip.CHIME ? 1.4 : 2.2) * Math.min(1.0, i / 40.0);
            double wave = switch (clip) {
                case POP -> {
                    double freq = 420 + 380 * u;
                    phase += 2 * Math.PI * freq / SAMPLE_RATE;
                    yield Math.sin(phase) * 0.35;
                }
                case WOOD_FISH -> {
                    double freq = 290 - 80 * Math.min(1, u * 2.5);
                    phase += 2 * Math.PI * freq / SAMPLE_RATE;
                    yield (Math.sin(phase) * 0.42 + Math.sin(phase * 2.1) * 0.14);
                }
                case CLAP -> (rng.nextDouble() * 2 - 1) * 0.25 + Math.sin(2 * Math.PI * 220 * t) * 0.22;
                case BONK -> {
                    double freq = 175 - 75 * u;
                    phase += 2 * Math.PI * freq / SAMPLE_RATE;
                    yield Math.sin(phase) * 0.45;
                }
                case STAMP -> {
                    double freq = 240 - 110 * u;
                    phase += 2 * Math.PI * freq / SAMPLE_RATE;
                    yield Math.sin(phase) * 0.36;
                }
                case HORN -> .28*Math.sin(2*Math.PI*392*t)+.19*Math.sin(2*Math.PI*494*t)+.08*Math.sin(2*Math.PI*784*t);
                case KNOCK -> {
                    // Two warm wooden cabin door knocks ("tok-tok") at 0ms and 130ms
                    double localT = t < 0.13 ? t : (t - 0.13);
                    if (localT > 0.095) yield 0.0;
                    double kEnv = Math.exp(-localT * 42.0) * Math.min(1.0, localT * 320.0);
                    double wood = Math.sin(2 * Math.PI * 175 * localT) * 0.52
                            + Math.sin(2 * Math.PI * 330 * localT) * 0.26
                            + (rng.nextDouble() * 2 - 1) * 0.08;
                    yield wood * kEnv / Math.max(0.15, env);
                }
                case CHIME -> {
                    double f = u < 0.45 ? 659.25 : 783.99;
                    phase += 2 * Math.PI * f / SAMPLE_RATE;
                    yield Math.sin(phase) * 0.24;
                }
            };
            short s = (short) Math.max(-32767, Math.min(32767, Math.round(wave * env * 22000)));
            buf[i * 2] = (byte) (s & 0xff);
            buf[i * 2 + 1] = (byte) ((s >> 8) & 0xff);
        }
        return buf;
    }
}
