import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight thread-safe fixed-window rate limiter for IP & account abuse protection.
 */
final class RateLimiter {
    private static final class Bucket {
        long windowStart;
        int count;
    }

    private final long windowMs;
    private final int maxPerWindow;
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    RateLimiter(long windowMs, int maxPerWindow) {
        this.windowMs = windowMs;
        this.maxPerWindow = maxPerWindow;
    }

    boolean allow(String key) {
        if (maxPerWindow <= 0) return true;
        long now = System.currentTimeMillis();
        Bucket b = buckets.computeIfAbsent(key, k -> {
            Bucket fresh = new Bucket();
            fresh.windowStart = now;
            return fresh;
        });
        synchronized (b) {
            if (now - b.windowStart >= windowMs) {
                b.windowStart = now;
                b.count = 1;
                return true;
            }
            if (b.count >= maxPerWindow) {
                return false;
            }
            b.count++;
            return true;
        }
    }

    void prune() {
        long cutoff = System.currentTimeMillis() - windowMs * 2L;
        buckets.entrySet().removeIf(e -> {
            synchronized (e.getValue()) {
                return e.getValue().windowStart < cutoff;
            }
        });
    }
}
