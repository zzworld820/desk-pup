import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermission;
import java.security.SecureRandom;
import java.util.*;

/**
 * Environment-driven configuration for the Desk Pup central relay server.
 */
final class RelayConfig {
    enum AuthMode {
        /** Accepts v0.1.27 clients without Bearer tokens, while enforcing token validation whenever supplied. */
        COMPAT,
        /** Requires valid X25519 Challenge-Response Bearer Token matching accountId on all account/mail/sync endpoints. */
        STRICT
    }

    final String bindHost;
    final int port;
    final Path dataDir;
    final Path dbPath;
    final Path releasesDir;
    final Path downloadsDir;
    final Path releaseKeyPath;
    final AuthMode authMode;
    final String adminToken;
    final long onlineWindowMs;
    final long mailTtlMs;
    final long burnedDedupTtlMs;
    final int maxMailBytes;
    final int maxRecipientQueue;
    final int maxPairQueue;
    final int maxMailPerMinute;
    final int maxPairMailPerMinute;
    final int maxSameLetterPerMinute;
    final int maxRequestsPerMinute;
    final int diskWarnPercent;
    final int diskProtectPercent;
    final long startedAt;

    private RelayConfig(
            String bindHost,
            int port,
            Path dataDir,
            Path releaseKeyPath,
            AuthMode authMode,
            String adminToken,
            long onlineWindowMs,
            long mailTtlMs,
            long burnedDedupTtlMs,
            int maxMailBytes,
            int maxRecipientQueue,
            int maxPairQueue,
            int maxMailPerMinute,
            int maxPairMailPerMinute,
            int maxSameLetterPerMinute,
            int maxRequestsPerMinute,
            int diskWarnPercent,
            int diskProtectPercent
    ) {
        this.bindHost = bindHost;
        this.port = port;
        this.dataDir = dataDir;
        this.dbPath = dataDir.resolve("relay.db");
        this.releasesDir = dataDir.resolve("releases");
        this.downloadsDir = dataDir.resolve("downloads");
        this.releaseKeyPath = releaseKeyPath;
        this.authMode = authMode;
        this.adminToken = adminToken;
        this.onlineWindowMs = onlineWindowMs;
        this.mailTtlMs = mailTtlMs;
        this.burnedDedupTtlMs = burnedDedupTtlMs;
        this.maxMailBytes = maxMailBytes;
        this.maxRecipientQueue = maxRecipientQueue;
        this.maxPairQueue = maxPairQueue;
        this.maxMailPerMinute = maxMailPerMinute;
        this.maxPairMailPerMinute = maxPairMailPerMinute;
        this.maxSameLetterPerMinute = maxSameLetterPerMinute;
        this.maxRequestsPerMinute = maxRequestsPerMinute;
        this.diskWarnPercent = diskWarnPercent;
        this.diskProtectPercent = diskProtectPercent;
        this.startedAt = System.currentTimeMillis();
    }

    static RelayConfig load() throws IOException {
        String host = env("DESK_PUP_HOST", "0.0.0.0");
        int port = envInt("DESK_PUP_PORT", 42735);
        Path dataDir = Path.of(env("DESK_PUP_DATA_DIR", "./data")).toAbsolutePath().normalize();
        Files.createDirectories(dataDir);
        Files.createDirectories(dataDir.resolve("releases"));
        Files.createDirectories(dataDir.resolve("downloads"));

        String keyEnv = env("DESK_PUP_RELEASE_KEY", "");
        Path releaseKey = keyEnv.isBlank() ? null : Path.of(keyEnv).toAbsolutePath().normalize();

        String modeRaw = env("DESK_PUP_AUTH_MODE", "compat").trim().toLowerCase(Locale.ROOT);
        AuthMode authMode = "strict".equals(modeRaw) ? AuthMode.STRICT : AuthMode.COMPAT;

        String adminToken = resolveAdminToken(dataDir, env("DESK_PUP_ADMIN_TOKEN", ""));
        long onlineWindowMs = envLong("DESK_PUP_ONLINE_WINDOW_SEC", 45) * 1000L;
        long mailTtlMs = envLong("DESK_PUP_MAIL_TTL_DAYS", 14) * 24L * 3600L * 1000L;
        long burnedDedupTtlMs = envLong("DESK_PUP_BURNED_DEDUP_HOURS", 72) * 3600L * 1000L;
        int maxMailBytes = envInt("DESK_PUP_MAX_MAIL_BYTES", 64 * 1024);
        int maxQueue = envInt("DESK_PUP_MAX_QUEUE_PER_RECIPIENT", 50);
        int maxPairQueue = envInt("DESK_PUP_MAX_QUEUE_PER_PAIR", 10);
        int maxMailPerMin = envInt("DESK_PUP_MAIL_RATE_PER_MIN", 30);
        int maxPairMailPerMin = envInt("DESK_PUP_PAIR_MAIL_RATE_PER_MIN", 8);
        int maxSameLetterPerMin = envInt("DESK_PUP_SAME_LETTER_RATE_PER_MIN", 3);
        int maxReqPerMin = envInt("DESK_PUP_REQ_RATE_PER_MIN", 240);
        int diskWarn = clampPercent(envInt("DESK_PUP_DISK_WARN_PERCENT", 70), 70);
        int diskProtect = clampPercent(envInt("DESK_PUP_DISK_PROTECT_PERCENT", 85), 85);
        if (diskProtect <= diskWarn) diskProtect = Math.min(98, diskWarn + 10);

        return new RelayConfig(
                host, port, dataDir, releaseKey, authMode, adminToken,
                onlineWindowMs, mailTtlMs, burnedDedupTtlMs, maxMailBytes,
                maxQueue, maxPairQueue, maxMailPerMin, maxPairMailPerMin,
                maxSameLetterPerMin, maxReqPerMin, diskWarn, diskProtect
        );
    }

    private static int clampPercent(int val, int fallback) {
        return (val >= 1 && val <= 99) ? val : fallback;
    }

    private static String resolveAdminToken(Path dataDir, String fromEnv) throws IOException {
        if (fromEnv != null && !fromEnv.isBlank()) {
            return fromEnv.trim();
        }
        Path tokenFile = dataDir.resolve("admin-token");
        if (Files.exists(tokenFile)) {
            String existing = Files.readString(tokenFile, StandardCharsets.UTF_8).trim();
            if (!existing.isEmpty()) return existing;
        }
        byte[] raw = new byte[24];
        new SecureRandom().nextBytes(raw);
        String generated = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        Files.writeString(tokenFile, generated + "\n", StandardCharsets.UTF_8);
        restrictOwnerOnly(tokenFile);
        return generated;
    }

    static void restrictOwnerOnly(Path path) {
        try {
            Files.setPosixFilePermissions(path, EnumSet.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE
            ));
        } catch (UnsupportedOperationException | IOException ignored) {}
    }

    private static String env(String key, String fallback) {
        String val = System.getenv(key);
        if (val == null || val.isBlank()) val = System.getProperty(key);
        return (val == null || val.isBlank()) ? fallback : val.trim();
    }

    private static int envInt(String key, int fallback) {
        String val = env(key, "");
        if (val.isEmpty()) return fallback;
        try { return Integer.parseInt(val); } catch (NumberFormatException ignored) { return fallback; }
    }

    private static long envLong(String key, long fallback) {
        String val = env(key, "");
        if (val.isEmpty()) return fallback;
        try { return Long.parseLong(val); } catch (NumberFormatException ignored) { return fallback; }
    }
}
