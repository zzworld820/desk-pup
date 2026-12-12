import java.io.IOException;
import java.nio.file.*;
import java.sql.*;
import java.util.*;

/**
 * SQLite-backed persistence layer for the Desk Pup central relay server.
 *
 * Security & privacy guarantees:
 * - TOFU public-key pinning: once an accountId registers a publicKey, silent overwrites are rejected (HTTP 409).
 * - Zero plaintext storage: mail_queue holds opaque E2E ciphertext only, burned atomically upon recipient ACK.
 * - Safe receipt delivery: receipts survive 1 transient response drop (auto-deleted on explicit ackReceipts or 2nd sync).
 */
final class RelayStore implements AutoCloseable {
    enum HeartbeatOutcome { REGISTERED, UPDATED, KEY_MISMATCH }
    enum RelayOutcome { STORED, DUPLICATE, ALREADY_BURNED, PAIR_QUEUE_FULL, QUEUE_FULL, FRIENDS_ONLY }
    enum SessionOutcome { OK, TAKEN_OVER, REPLACED, MULTI_IP_WARN }

    private final RelayConfig config;
    private final Connection conn;
    private final Map<String, Long> lastMultiIpAuditAt = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, Long> multiDeviceFlagUntil = new java.util.concurrent.ConcurrentHashMap<>();

    RelayStore(RelayConfig config) throws SQLException {
        this.config = config;
        this.conn = DriverManager.getConnection("jdbc:sqlite:" + config.dbPath.toAbsolutePath());
        initSchema();
    }

    private void initSchema() throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.execute("PRAGMA auto_vacuum=INCREMENTAL;");
            st.execute("PRAGMA journal_mode=WAL;");
            st.execute("PRAGMA synchronous=NORMAL;");
            st.execute("PRAGMA busy_timeout=5000;");
            st.execute("PRAGMA foreign_keys=ON;");

            st.execute("""
                CREATE TABLE IF NOT EXISTS accounts (
                    account_id TEXT PRIMARY KEY,
                    public_key TEXT NOT NULL,
                    pet_name TEXT NOT NULL,
                    art TEXT NOT NULL,
                    coat TEXT NOT NULL,
                    cream TEXT NOT NULL,
                    signature TEXT NOT NULL DEFAULT '',
                    app_version INTEGER NOT NULL DEFAULT 0,
                    discoverable INTEGER NOT NULL DEFAULT 1,
                    friends_only_mail INTEGER NOT NULL DEFAULT 0,
                    active_device_id TEXT NOT NULL DEFAULT '',
                    active_ip TEXT NOT NULL DEFAULT '',
                    device_updated_at INTEGER NOT NULL DEFAULT 0,
                    created_at INTEGER NOT NULL,
                    last_seen INTEGER NOT NULL
                )
            """);
            ensureColumn(st, "accounts", "active_device_id", "TEXT NOT NULL DEFAULT ''");
            ensureColumn(st, "accounts", "active_ip", "TEXT NOT NULL DEFAULT ''");
            ensureColumn(st, "accounts", "device_updated_at", "INTEGER NOT NULL DEFAULT 0");
            ensureColumn(st, "accounts", "device_os", "TEXT NOT NULL DEFAULT ''");
            ensureColumn(st, "accounts", "device_arch", "TEXT NOT NULL DEFAULT ''");
            ensureColumn(st, "accounts", "client_lang", "TEXT NOT NULL DEFAULT ''");
            ensureColumn(st, "accounts", "product_version", "TEXT NOT NULL DEFAULT ''");
            ensureColumn(st, "accounts", "region_code", "TEXT NOT NULL DEFAULT ''");

            st.execute("""
                CREATE TABLE IF NOT EXISTS friendships (
                    account_a TEXT NOT NULL,
                    account_b TEXT NOT NULL,
                    status TEXT NOT NULL,
                    initiator TEXT NOT NULL,
                    updated_at INTEGER NOT NULL,
                    PRIMARY KEY (account_a, account_b)
                )
            """);

            st.execute("""
                CREATE TABLE IF NOT EXISTS friend_events (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    from_id TEXT NOT NULL,
                    to_id TEXT NOT NULL,
                    action TEXT NOT NULL,
                    created_at INTEGER NOT NULL
                )
            """);
            st.execute("CREATE INDEX IF NOT EXISTS idx_friend_events_to ON friend_events(to_id, id)");

            st.execute("""
                CREATE TABLE IF NOT EXISTS mail_queue (
                    letter_id TEXT PRIMARY KEY,
                    sender_id TEXT NOT NULL,
                    recipient_id TEXT NOT NULL,
                    sent_at INTEGER NOT NULL,
                    ciphertext TEXT NOT NULL,
                    byte_size INTEGER NOT NULL,
                    created_at INTEGER NOT NULL,
                    expires_at INTEGER NOT NULL
                )
            """);
            st.execute("CREATE INDEX IF NOT EXISTS idx_mail_recipient ON mail_queue(recipient_id, sent_at)");
            st.execute("CREATE INDEX IF NOT EXISTS idx_mail_pair ON mail_queue(sender_id, recipient_id)");
            st.execute("CREATE INDEX IF NOT EXISTS idx_mail_expires ON mail_queue(expires_at)");

            st.execute("""
                CREATE TABLE IF NOT EXISTS burned_letters (
                    letter_id TEXT PRIMARY KEY,
                    sender_id TEXT NOT NULL,
                    recipient_id TEXT NOT NULL,
                    burned_at INTEGER NOT NULL,
                    expires_at INTEGER NOT NULL
                )
            """);
            st.execute("CREATE INDEX IF NOT EXISTS idx_burned_expires ON burned_letters(expires_at)");

            st.execute("""
                CREATE TABLE IF NOT EXISTS receipt_queue (
                    letter_id TEXT PRIMARY KEY,
                    sender_id TEXT NOT NULL,
                    recipient_id TEXT NOT NULL,
                    encrypted_receipt TEXT NOT NULL,
                    created_at INTEGER NOT NULL,
                    fetch_count INTEGER NOT NULL DEFAULT 0,
                    last_fetched_at INTEGER NOT NULL DEFAULT 0
                )
            """);
            st.execute("CREATE INDEX IF NOT EXISTS idx_receipt_sender ON receipt_queue(sender_id, created_at)");

            st.execute("""
                CREATE TABLE IF NOT EXISTS releases (
                    version INTEGER PRIMARY KEY,
                    label TEXT NOT NULL,
                    changelog TEXT NOT NULL,
                    file_name TEXT NOT NULL,
                    download_url TEXT NOT NULL,
                    sha256 TEXT NOT NULL,
                    size_bytes INTEGER NOT NULL,
                    active INTEGER NOT NULL DEFAULT 0,
                    published_at INTEGER NOT NULL,
                    impl_version TEXT NOT NULL DEFAULT '',
                    jar_entries INTEGER NOT NULL DEFAULT 0
                )
            """);
            ensureColumn(st, "releases", "impl_version", "TEXT NOT NULL DEFAULT ''");
            ensureColumn(st, "releases", "jar_entries", "INTEGER NOT NULL DEFAULT 0");

            st.execute("""
                CREATE TABLE IF NOT EXISTS downloads (
                    platform TEXT PRIMARY KEY,
                    display_name TEXT NOT NULL,
                    version TEXT NOT NULL,
                    file_name TEXT NOT NULL DEFAULT '',
                    download_url TEXT NOT NULL,
                    sha256 TEXT NOT NULL DEFAULT '',
                    size_bytes INTEGER NOT NULL DEFAULT 0,
                    notes TEXT NOT NULL DEFAULT '',
                    download_count INTEGER NOT NULL DEFAULT 0,
                    updated_at INTEGER NOT NULL
                )
            """);

            st.execute("""
                CREATE TABLE IF NOT EXISTS feedbacks (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    account_id TEXT NOT NULL DEFAULT '',
                    pet_name TEXT NOT NULL DEFAULT '',
                    app_version TEXT NOT NULL DEFAULT '',
                    os_name TEXT NOT NULL DEFAULT '',
                    category TEXT NOT NULL DEFAULT '体验吐槽',
                    content TEXT NOT NULL,
                    contact TEXT NOT NULL DEFAULT '',
                    client_ip TEXT NOT NULL DEFAULT '',
                    status TEXT NOT NULL DEFAULT 'OPEN',
                    admin_note TEXT NOT NULL DEFAULT '',
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL
                )
            """);
            st.execute("CREATE INDEX IF NOT EXISTS idx_feedback_status ON feedbacks(status, id)");

            st.execute("""
                CREATE TABLE IF NOT EXISTS meta_stats (
                    key TEXT PRIMARY KEY,
                    value INTEGER NOT NULL
                )
            """);

            st.execute("""
                CREATE TABLE IF NOT EXISTS audit_log (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    ts INTEGER NOT NULL,
                    event_type TEXT NOT NULL,
                    actor TEXT NOT NULL,
                    detail TEXT NOT NULL
                )
            """);
        }
    }

    private static void ensureColumn(Statement st, String table, String column, String definition) {
        try {
            st.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
        } catch (SQLException ignored) {
            // Column already exists on existing databases.
        }
    }

    /**
     * Enforces single-active-device cloud session per accountId:
     * - When X-Device-Id is provided:
     *   - If no active device, or same device, or previous device timed out (> onlineWindowMs): bind/refresh -> OK.
     *   - If different device and forceTakeover == true: atomically take over -> TAKEN_OVER (logs audit).
     *   - If different device and forceTakeover == false: reject old/competing device -> REPLACED (HTTP 409).
     * - When X-Device-Id is absent (legacy v0.1.27 clients):
     *   - Never blocks, but detects concurrent requests from different IPs within 30s -> MULTI_IP_WARN (audit + UI flag).
     */
    synchronized SessionOutcome verifyOrClaimSession(
            String accountId, String deviceId, String clientIp, boolean forceTakeover) throws SQLException {
        long now = System.currentTimeMillis();
        String cleanDev = deviceId == null ? "" : deviceId.trim();
        if (cleanDev.length() > 64) cleanDev = cleanDev.substring(0, 64);
        String cleanIp = clientIp == null ? "" : clientIp.trim();

        String curDev = "";
        String curIp = "";
        long devUpdated = 0L;
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT active_device_id, active_ip, device_updated_at FROM accounts WHERE account_id=?")) {
            ps.setString(1, accountId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return SessionOutcome.OK; // Not registered yet; heartbeat will create it.
                curDev = rs.getString(1) == null ? "" : rs.getString(1);
                curIp = rs.getString(2) == null ? "" : rs.getString(2);
                devUpdated = rs.getLong(3);
            }
        }

        if (!cleanDev.isEmpty()) {
            boolean stale = (now - devUpdated) > config.onlineWindowMs;
            if (curDev.isEmpty() || curDev.equals(cleanDev) || stale) {
                updateActiveDevice(accountId, cleanDev, cleanIp, now);
                return SessionOutcome.OK;
            }
            if (forceTakeover) {
                updateActiveDevice(accountId, cleanDev, cleanIp, now);
                bumpStat("total_session_conflicts", 1);
                multiDeviceFlagUntil.put(accountId, now + 10 * 60_000L);
                audit("SESSION_TAKEOVER", shortId(accountId),
                        "新设备 " + shortId(cleanDev) + " (" + cleanIp + ") 接管云端联机，旧设备 " + shortId(curDev) + " 已下线");
                return SessionOutcome.TAKEN_OVER;
            }
            bumpStat("total_session_conflicts", 1);
            multiDeviceFlagUntil.put(accountId, now + 10 * 60_000L);
            return SessionOutcome.REPLACED;
        }

        // Legacy client without X-Device-Id: detect rapid dual-IP concurrency within 30s
        boolean multiIp = !curIp.isEmpty() && !curIp.equals(cleanIp) && (now - devUpdated) <= 30_000L;
        updateActiveDevice(accountId, curDev, cleanIp, now);
        if (multiIp) {
            multiDeviceFlagUntil.put(accountId, now + 10 * 60_000L);
            long lastAudit = lastMultiIpAuditAt.getOrDefault(accountId, 0L);
            if (now - lastAudit > 60_000L) {
                lastMultiIpAuditAt.put(accountId, now);
                bumpStat("total_session_conflicts", 1);
                audit("MULTI_DEVICE_DETECTED", shortId(accountId),
                        "30 秒内检测到多 IP 并发在线：" + curIp + " 与 " + cleanIp + "（疑似复制存档双开）");
            }
            return SessionOutcome.MULTI_IP_WARN;
        }
        return SessionOutcome.OK;
    }

    synchronized void updateDeviceTelemetry(
            String accountId, String deviceOs, String deviceArch, String clientLang, String productVersion, String regionCode)
            throws SQLException {
        if (accountId == null || accountId.isBlank()) return;
        String os = trimMax(deviceOs, 48);
        String arch = trimMax(deviceArch, 24);
        String lang = trimMax(clientLang, 16);
        String prodVer = trimMax(productVersion, 24);
        String region = trimMax(regionCode, 12);
        if (os.isEmpty() && arch.isEmpty() && lang.isEmpty() && prodVer.isEmpty() && region.isEmpty()) return;
        try (PreparedStatement ps = conn.prepareStatement("""
            UPDATE accounts SET
                device_os = CASE WHEN ? <> '' THEN ? ELSE device_os END,
                device_arch = CASE WHEN ? <> '' THEN ? ELSE device_arch END,
                client_lang = CASE WHEN ? <> '' THEN ? ELSE client_lang END,
                product_version = CASE WHEN ? <> '' THEN ? ELSE product_version END,
                region_code = CASE WHEN ? <> '' THEN ? ELSE region_code END
            WHERE account_id=?
        """)) {
            ps.setString(1, os); ps.setString(2, os);
            ps.setString(3, arch); ps.setString(4, arch);
            ps.setString(5, lang); ps.setString(6, lang);
            ps.setString(7, prodVer); ps.setString(8, prodVer);
            ps.setString(9, region); ps.setString(10, region);
            ps.setString(11, accountId);
            ps.executeUpdate();
        }
    }

    private static String trimMax(String s, int max) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() <= max ? t : t.substring(0, max);
    }

    private void updateActiveDevice(String accountId, String deviceId, String ip, long now) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE accounts SET active_device_id=?, active_ip=?, device_updated_at=? WHERE account_id=?")) {
            ps.setString(1, deviceId);
            ps.setString(2, ip);
            ps.setLong(3, now);
            ps.setString(4, accountId);
            ps.executeUpdate();
        }
    }

    // --- Account management & TOFU public-key pinning ---

    synchronized HeartbeatOutcome upsertAccount(Models.AccountCard card) throws SQLException {
        long now = System.currentTimeMillis();
        String id = card.accountId().toString();
        String existingKey = findPublicKey(id);
        if (existingKey != null) {
            if (!existingKey.equals(card.publicKey())) {
                bumpStat("total_key_pin_blocks", 1);
                audit("KEY_PIN_REJECT", shortId(id), "拒绝覆盖已锁定的账号公钥");
                return HeartbeatOutcome.KEY_MISMATCH;
            }
            try (PreparedStatement ps = conn.prepareStatement("""
                UPDATE accounts
                   SET pet_name=?, art=?, coat=?, cream=?, signature=?, app_version=?, last_seen=?
                 WHERE account_id=?
            """)) {
                ps.setString(1, sanitizePetName(card.petName()));
                ps.setString(2, sanitizeArt(card.art()));
                ps.setString(3, sanitizeColor(card.coat(), "#E6A154"));
                ps.setString(4, sanitizeColor(card.cream(), "#FFF1D5"));
                ps.setString(5, sanitizeSignature(card.signature()));
                ps.setInt(6, Math.max(0, card.appVersion()));
                ps.setLong(7, now);
                ps.setString(8, id);
                ps.executeUpdate();
            }
            return HeartbeatOutcome.UPDATED;
        }

        try (PreparedStatement ps = conn.prepareStatement("""
            INSERT INTO accounts(account_id, public_key, pet_name, art, coat, cream, signature,
                                 app_version, discoverable, friends_only_mail, created_at, last_seen)
            VALUES(?, ?, ?, ?, ?, ?, ?, ?, 1, 0, ?, ?)
        """)) {
            ps.setString(1, id);
            ps.setString(2, card.publicKey());
            ps.setString(3, sanitizePetName(card.petName()));
            ps.setString(4, sanitizeArt(card.art()));
            ps.setString(5, sanitizeColor(card.coat(), "#E6A154"));
            ps.setString(6, sanitizeColor(card.cream(), "#FFF1D5"));
            ps.setString(7, sanitizeSignature(card.signature()));
            ps.setInt(8, Math.max(0, card.appVersion()));
            ps.setLong(9, now);
            ps.setLong(10, now);
            ps.executeUpdate();
        }
        audit("ACCOUNT_REGISTER", shortId(id), "新账号首次上线并锁定公钥：" + sanitizePetName(card.petName()));
        return HeartbeatOutcome.REGISTERED;
    }

    synchronized String findPublicKey(String accountId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT public_key FROM accounts WHERE account_id=?")) {
            ps.setString(1, accountId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    synchronized Models.AccountCard lookupAccount(UUID accountId) throws SQLException {
        long now = System.currentTimeMillis();
        try (PreparedStatement ps = conn.prepareStatement("""
            SELECT account_id, public_key, pet_name, art, coat, cream, signature, app_version, last_seen
              FROM accounts WHERE account_id=?
        """)) {
            ps.setString(1, accountId.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapAccountCard(rs, now) : null;
            }
        }
    }

    synchronized List<Models.AccountCard> searchDirectory(String query, int limit) throws SQLException {
        long now = System.currentTimeMillis();
        String clean = query == null ? "" : query.trim();
        List<Models.AccountCard> out = new ArrayList<>();
        String sql;
        if (clean.isEmpty()) {
            sql = """
                SELECT account_id, public_key, pet_name, art, coat, cream, signature, app_version, last_seen
                  FROM accounts
                 WHERE discoverable = 1
                 ORDER BY last_seen DESC
                 LIMIT ?
            """;
        } else {
            sql = """
                SELECT account_id, public_key, pet_name, art, coat, cream, signature, app_version, last_seen
                  FROM accounts
                 WHERE (discoverable = 1 AND (LOWER(pet_name) LIKE ? OR LOWER(signature) LIKE ? OR LOWER(account_id) LIKE ?))
                    OR LOWER(account_id) = ?
                 ORDER BY last_seen DESC
                 LIMIT ?
            """;
        }
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            if (clean.isEmpty()) {
                ps.setInt(1, limit);
            } else {
                String pattern = "%" + clean.toLowerCase(Locale.ROOT) + "%";
                ps.setString(1, pattern);
                ps.setString(2, pattern);
                ps.setString(3, pattern);
                ps.setString(4, clean.toLowerCase(Locale.ROOT));
                ps.setInt(5, limit);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(mapAccountCard(rs, now));
            }
        }
        return out;
    }

    synchronized boolean updatePrivacy(String accountId, Boolean discoverable, Boolean friendsOnlyMail) throws SQLException {
        if (findPublicKey(accountId) == null) return false;
        if (discoverable != null) {
            try (PreparedStatement ps = conn.prepareStatement("UPDATE accounts SET discoverable=? WHERE account_id=?")) {
                ps.setInt(1, discoverable ? 1 : 0);
                ps.setString(2, accountId);
                ps.executeUpdate();
            }
        }
        if (friendsOnlyMail != null) {
            try (PreparedStatement ps = conn.prepareStatement("UPDATE accounts SET friends_only_mail=? WHERE account_id=?")) {
                ps.setInt(1, friendsOnlyMail ? 1 : 0);
                ps.setString(2, accountId);
                ps.executeUpdate();
            }
        }
        return true;
    }

    synchronized boolean deleteAccount(String accountId) throws SQLException {
        conn.setAutoCommit(false);
        try {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM friend_events WHERE from_id=? OR to_id=?")) {
                ps.setString(1, accountId);
                ps.setString(2, accountId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM friendships WHERE account_a=? OR account_b=?")) {
                ps.setString(1, accountId);
                ps.setString(2, accountId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM mail_queue WHERE sender_id=? OR recipient_id=?")) {
                ps.setString(1, accountId);
                ps.setString(2, accountId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM receipt_queue WHERE sender_id=? OR recipient_id=?")) {
                ps.setString(1, accountId);
                ps.setString(2, accountId);
                ps.executeUpdate();
            }
            int affected;
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM accounts WHERE account_id=?")) {
                ps.setString(1, accountId);
                affected = ps.executeUpdate();
            }
            conn.commit();
            if (affected > 0) audit("ACCOUNT_DELETE", "admin", "管理员移除账号 " + shortId(accountId));
            return affected > 0;
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    // --- Friendships & Friend Events ---

    synchronized void recordFriendAction(UUID fromId, UUID targetId, String action) throws SQLException {
        long now = System.currentTimeMillis();
        String a = fromId.toString().compareTo(targetId.toString()) < 0 ? fromId.toString() : targetId.toString();
        String b = a.equals(fromId.toString()) ? targetId.toString() : fromId.toString();
        String status = "accepted".equals(action) ? "accepted" : "pending";

        conn.setAutoCommit(false);
        try {
            try (PreparedStatement ps = conn.prepareStatement("""
                INSERT INTO friendships(account_a, account_b, status, initiator, updated_at)
                VALUES(?, ?, ?, ?, ?)
                ON CONFLICT(account_a, account_b) DO UPDATE SET
                    status = CASE WHEN friendships.status='accepted' THEN 'accepted' ELSE excluded.status END,
                    updated_at = excluded.updated_at
            """)) {
                ps.setString(1, a);
                ps.setString(2, b);
                ps.setString(3, status);
                ps.setString(4, fromId.toString());
                ps.setLong(5, now);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement("""
                INSERT INTO friend_events(from_id, to_id, action, created_at)
                VALUES(?, ?, ?, ?)
            """)) {
                ps.setString(1, fromId.toString());
                ps.setString(2, targetId.toString());
                ps.setString(3, action);
                ps.setLong(4, now);
                ps.executeUpdate();
            }
            conn.commit();
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    synchronized boolean recordWalk(UUID from,UUID to,String action)throws SQLException{
        String f=from.toString(),t=to.toString();
        if(!areFriends(f,t))return false;
        long now=System.currentTimeMillis();
        try(var q=conn.prepareStatement("SELECT 1 FROM accounts WHERE account_id=? AND last_seen>=?")){
            q.setString(1,t);q.setLong(2,now-config.onlineWindowMs);
            try(var rows=q.executeQuery()){if(!rows.next())return false;}
        }
        // Keep at most one pending message per direction and verb, independent of session count.
        try(var del=conn.prepareStatement("DELETE FROM friend_events WHERE from_id=? AND to_id=? AND action LIKE ?")){
            del.setString(1,f);del.setString(2,t);
            del.setString(3,action.substring(0,action.indexOf(':',5)+1)+"%");
            del.executeUpdate();
        }
        try(var add=conn.prepareStatement("INSERT INTO friend_events(from_id,to_id,action,created_at) VALUES(?,?,?,?)")){
            add.setString(1,f);add.setString(2,t);add.setString(3,action);add.setLong(4,now);
            add.executeUpdate();
        }
        return true;
    }

    synchronized boolean recordFriendKnock(UUID fromId, UUID targetId) throws SQLException {
        String f = fromId.toString();
        String t = targetId.toString();
        if (!areFriends(f, t)) return false;
        long now = System.currentTimeMillis();
        // Deduplicate rapid knocks within 8 seconds so recipient isn't spammed
        try (PreparedStatement check = conn.prepareStatement(
                "SELECT 1 FROM friend_events WHERE from_id=? AND to_id=? AND action='knock' AND created_at>?")) {
            check.setString(1, f);
            check.setString(2, t);
            check.setLong(3, now - 8_000L);
            try (ResultSet rs = check.executeQuery()) {
                if (rs.next()) return true;
            }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO friend_events(from_id, to_id, action, created_at) VALUES(?, ?, 'knock', ?)")) {
            ps.setString(1, f);
            ps.setString(2, t);
            ps.setLong(3, now);
            ps.executeUpdate();
        }
        return true;
    }

    private boolean areFriends(String id1, String id2) throws SQLException {
        String a = id1.compareTo(id2) < 0 ? id1 : id2;
        String b = a.equals(id1) ? id2 : id1;
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT 1 FROM friendships WHERE account_a=? AND account_b=? AND status='accepted'")) {
            ps.setString(1, a);
            ps.setString(2, b);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    // --- Encrypted Mail Relay (Zero-Plaintext, Burn-After-ACK) ---

    synchronized RelayOutcome storeEncryptedMail(
            UUID letterId, UUID senderId, UUID recipientId, long sentAt, String ciphertext) throws SQLException {
        String lid = letterId.toString();
        String sid = senderId.toString();
        String rid = recipientId.toString();
        long now = System.currentTimeMillis();

        // 1. Reject replay of already delivered & burned letterId (protects against buggy resend loops)
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT 1 FROM burned_letters WHERE letter_id=? AND expires_at > ?")) {
            ps.setString(1, lid);
            ps.setLong(2, now);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    bumpStat("total_dup_blocks", 1);
                    return RelayOutcome.ALREADY_BURNED;
                }
            }
        }

        // 2. Check recipient privacy preference (friends-only mail)
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT friends_only_mail FROM accounts WHERE account_id=?")) {
            ps.setString(1, rid);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && rs.getInt(1) == 1 && !areFriends(sid, rid)) {
                    return RelayOutcome.FRIENDS_ONLY;
                }
            }
        }

        // 3. Idempotent duplicate check (letter still waiting in queue)
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT sender_id FROM mail_queue WHERE letter_id=?")) {
            ps.setString(1, lid);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && sid.equals(rs.getString(1))) {
                    return RelayOutcome.DUPLICATE;
                }
            }
        }

        // 4. Per-pair queue cap (prevents one sender from filling all slots of a recipient)
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM mail_queue WHERE sender_id=? AND recipient_id=? AND expires_at > ?")) {
            ps.setString(1, sid);
            ps.setString(2, rid);
            ps.setLong(3, now);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && rs.getInt(1) >= config.maxPairQueue) {
                    return RelayOutcome.PAIR_QUEUE_FULL;
                }
            }
        }

        // 5. Recipient total queue cap
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM mail_queue WHERE recipient_id=? AND expires_at > ?")) {
            ps.setString(1, rid);
            ps.setLong(2, now);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && rs.getInt(1) >= config.maxRecipientQueue) {
                    return RelayOutcome.QUEUE_FULL;
                }
            }
        }

        long effectiveSentAt = sentAt > 0 ? sentAt : now;
        long expiresAt = now + config.mailTtlMs;
        try (PreparedStatement ps = conn.prepareStatement("""
            INSERT INTO mail_queue(letter_id, sender_id, recipient_id, sent_at, ciphertext, byte_size, created_at, expires_at)
            VALUES(?, ?, ?, ?, ?, ?, ?, ?)
        """)) {
            ps.setString(1, lid);
            ps.setString(2, sid);
            ps.setString(3, rid);
            ps.setLong(4, effectiveSentAt);
            ps.setString(5, ciphertext);
            ps.setInt(6, ciphertext.length());
            ps.setLong(7, now);
            ps.setLong(8, expiresAt);
            ps.executeUpdate();
        }
        bumpStat("total_relayed", 1);
        return RelayOutcome.STORED;
    }

    synchronized boolean cancelMail(UUID letterId, UUID senderId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM mail_queue WHERE letter_id=? AND sender_id=?")) {
            ps.setString(1, letterId.toString());
            ps.setString(2, senderId.toString());
            int affected = ps.executeUpdate();
            if (affected > 0) bumpStat("total_cancelled", 1);
            return affected > 0;
        }
    }

    /**
     * Atomically verifies recipient ownership, physically deletes ciphertext, and queues encrypted receipt for sender.
     */
    synchronized boolean ackAndBurnMail(UUID letterId, UUID recipientId, String encryptedReceipt) throws SQLException {
        String lid = letterId.toString();
        String rid = recipientId.toString();
        long now = System.currentTimeMillis();

        conn.setAutoCommit(false);
        try {
            String senderId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT sender_id FROM mail_queue WHERE letter_id=? AND recipient_id=?")) {
                ps.setString(1, lid);
                ps.setString(2, rid);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        conn.rollback();
                        return false;
                    }
                    senderId = rs.getString(1);
                }
            }

            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM mail_queue WHERE letter_id=? AND recipient_id=?")) {
                ps.setString(1, lid);
                ps.setString(2, rid);
                ps.executeUpdate();
            }

            try (PreparedStatement ps = conn.prepareStatement("""
                INSERT INTO burned_letters(letter_id, sender_id, recipient_id, burned_at, expires_at)
                VALUES(?, ?, ?, ?, ?)
                ON CONFLICT(letter_id) DO UPDATE SET burned_at=excluded.burned_at, expires_at=excluded.expires_at
            """)) {
                ps.setString(1, lid);
                ps.setString(2, senderId);
                ps.setString(3, rid);
                ps.setLong(4, now);
                ps.setLong(5, now + config.burnedDedupTtlMs);
                ps.executeUpdate();
            }

            try (PreparedStatement ps = conn.prepareStatement("""
                INSERT INTO receipt_queue(letter_id, sender_id, recipient_id, encrypted_receipt, created_at, fetch_count, last_fetched_at)
                VALUES(?, ?, ?, ?, ?, 0, 0)
                ON CONFLICT(letter_id) DO UPDATE SET
                    encrypted_receipt=excluded.encrypted_receipt,
                    fetch_count=0,
                    last_fetched_at=0
            """)) {
                ps.setString(1, lid);
                ps.setString(2, senderId);
                ps.setString(3, rid);
                ps.setString(4, encryptedReceipt);
                ps.setLong(5, now);
                ps.executeUpdate();
            }

            conn.commit();
            bumpStat("total_burned", 1);
            return true;
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    // --- Sync Payload ---

    synchronized Models.SyncPayload buildSyncPayload(
            UUID selfId, int activeAppVersion, Set<String> ackReceiptIds) throws SQLException {
        long now = System.currentTimeMillis();
        String sid = selfId.toString();

        // 1. Delete explicitly acknowledged receipts
        if (ackReceiptIds != null && !ackReceiptIds.isEmpty()) {
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM receipt_queue WHERE sender_id=? AND letter_id=?")) {
                for (String rid : ackReceiptIds) {
                    ps.setString(1, sid);
                    ps.setString(2, rid);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }

        // 2. Contacts: ONLY friends / pending-friend relationships (never auto-dump random cloud strangers into nearby!)
        List<Models.AccountCard> contacts = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement("""
            SELECT a.account_id, a.public_key, a.pet_name, a.art, a.coat, a.cream, a.signature, a.app_version, a.last_seen
              FROM accounts a
             WHERE a.account_id <> ?
               AND EXISTS (
                   SELECT 1 FROM friendships f
                    WHERE (f.account_a = ? AND f.account_b = a.account_id)
                       OR (f.account_b = ? AND f.account_a = a.account_id)
               )
             ORDER BY a.last_seen DESC
             LIMIT 100
        """)) {
            ps.setString(1, sid);
            ps.setString(2, sid);
            ps.setString(3, sid);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) contacts.add(mapAccountCard(rs, now));
            }
        }

        // 3. Pending incoming encrypted letters (oldest sentAt first)
        List<Models.IncomingRelay> letters = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement("""
            SELECT letter_id, sender_id, sent_at, ciphertext
              FROM mail_queue
             WHERE recipient_id=? AND expires_at > ?
             ORDER BY sent_at ASC
        """)) {
            ps.setString(1, sid);
            ps.setLong(2, now);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    letters.add(new Models.IncomingRelay(
                            UUID.fromString(rs.getString(1)),
                            UUID.fromString(rs.getString(2)),
                            rs.getLong(3),
                            rs.getString(4)
                    ));
                }
            }
        }

        // 4. Encrypted receipts for sender (resilient 2-fetch delivery for v0.1.27 compatibility; immediate burn via ackReceipts)
        List<Models.ReceiptRelay> receipts = new ArrayList<>();
        List<String> toBump = new ArrayList<>();
        List<String> toBurnAfterRetry = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement("""
            SELECT letter_id, recipient_id, encrypted_receipt, fetch_count
              FROM receipt_queue
             WHERE sender_id=?
             ORDER BY created_at ASC
        """)) {
            ps.setString(1, sid);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String lid = rs.getString(1);
                    int fetchCount = rs.getInt(4);
                    receipts.add(new Models.ReceiptRelay(
                            UUID.fromString(lid),
                            UUID.fromString(rs.getString(2)),
                            rs.getString(3)
                    ));
                    if (fetchCount >= 1) {
                        toBurnAfterRetry.add(lid);
                    } else {
                        toBump.add(lid);
                    }
                }
            }
        }
        if (!toBump.isEmpty()) {
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE receipt_queue SET fetch_count = fetch_count + 1, last_fetched_at=? WHERE letter_id=?")) {
                for (String lid : toBump) {
                    ps.setLong(1, now);
                    ps.setString(2, lid);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }
        if (!toBurnAfterRetry.isEmpty()) {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM receipt_queue WHERE letter_id=?")) {
                for (String lid : toBurnAfterRetry) {
                    ps.setString(1, lid);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }

        // 5. Friend events for recipient (pop on delivery)
        List<Models.FriendEvent> friendEvents = new ArrayList<>();
        List<Long> eventIds = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement("""
            SELECT e.id, e.from_id, e.action,
                   a.account_id, a.public_key, a.pet_name, a.art, a.coat, a.cream, a.signature, a.app_version, a.last_seen,
                   e.created_at
              FROM friend_events e
              JOIN accounts a ON a.account_id = e.from_id
             WHERE e.to_id=?
             ORDER BY e.id ASC
        """)) {
            ps.setString(1, sid);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    eventIds.add(rs.getLong(1));
                    String evAction = rs.getString(3);
                    long evCreatedAt = rs.getLong(13);
                    if(evAction.startsWith("walk:") && now-evCreatedAt>20000)continue;
                    if ("knock".equals(evAction) && (now - evCreatedAt) > 180_000L) {
                        continue; // Expire stale knocks if recipient was offline
                    }
                    Models.AccountCard card = new Models.AccountCard(
                            UUID.fromString(rs.getString(4)),
                            rs.getString(5),
                            rs.getString(6),
                            rs.getString(7),
                            rs.getString(8),
                            rs.getString(9),
                            rs.getString(10),
                            rs.getInt(11),
                            (now - rs.getLong(12)) <= config.onlineWindowMs,
                            rs.getLong(12)
                    );
                    friendEvents.add(new Models.FriendEvent(
                            UUID.fromString(rs.getString(2)),
                            evAction,
                            card
                    ));
                }
            }
        }
        if (!eventIds.isEmpty()) {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM friend_events WHERE id=?")) {
                for (Long eid : eventIds) {
                    ps.setLong(1, eid);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }

        // 6. Active update notice if newer than client's activeAppVersion
        Models.UpdateNotice notice = latestUpdateNoticeAbove(activeAppVersion);

        return new Models.SyncPayload(contacts, letters, receipts, friendEvents, notice);
    }

    // --- Releases & Signed .pup Distribution (Two-stage: Upload/Verify -> Admin Confirm -> Push) ---

    synchronized Models.ReleaseRow saveStagedRelease(
            int version, String label, String changelog, String fileName,
            String downloadUrl, String sha256, long sizeBytes,
            String implVersion, int jarEntries) throws SQLException {
        long now = System.currentTimeMillis();
        try (PreparedStatement ps = conn.prepareStatement("""
            INSERT INTO releases(version, label, changelog, file_name, download_url, sha256, size_bytes, active, published_at, impl_version, jar_entries)
            VALUES(?, ?, ?, ?, ?, ?, ?, 0, ?, ?, ?)
            ON CONFLICT(version) DO UPDATE SET
                label=excluded.label,
                changelog=excluded.changelog,
                file_name=excluded.file_name,
                download_url=excluded.download_url,
                sha256=excluded.sha256,
                size_bytes=excluded.size_bytes,
                active=0,
                published_at=excluded.published_at,
                impl_version=excluded.impl_version,
                jar_entries=excluded.jar_entries
        """)) {
            ps.setInt(1, version);
            ps.setString(2, label);
            ps.setString(3, changelog);
            ps.setString(4, fileName);
            ps.setString(5, downloadUrl);
            ps.setString(6, sha256);
            ps.setLong(7, sizeBytes);
            ps.setLong(8, now);
            ps.setString(9, implVersion == null ? "" : implVersion);
            ps.setInt(10, jarEntries);
            ps.executeUpdate();
        }
        audit("RELEASE_STAGED", "admin",
                "上传并预检通过 APP v" + version + " (" + label + ")，等待管理员确认后推送");
        return new Models.ReleaseRow(version, label, changelog, downloadUrl, sha256, sizeBytes, false, now,
                implVersion == null ? "" : implVersion, jarEntries);
    }

    synchronized int highestActiveReleaseVersion() throws SQLException {
        return queryInt("SELECT COALESCE(MAX(version), 0) FROM releases WHERE active=1");
    }

    synchronized boolean setReleaseActive(int version, boolean active) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE releases SET active=? WHERE version=?")) {
            ps.setInt(1, active ? 1 : 0);
            ps.setInt(2, version);
            int affected = ps.executeUpdate();
            if (affected > 0) {
                audit(active ? "RELEASE_PUBLISH" : "RELEASE_PAUSE", "admin",
                        (active ? "确认检查无误，开始向在线宠物推送 APP v" : "暂停推送版本 APP v") + version);
            }
            return affected > 0;
        }
    }

    synchronized boolean deleteRelease(int version) throws SQLException {
        String fileName = null;
        try (PreparedStatement ps = conn.prepareStatement("SELECT file_name FROM releases WHERE version=?")) {
            ps.setInt(1, version);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) fileName = rs.getString(1);
            }
        }
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM releases WHERE version=?")) {
            ps.setInt(1, version);
            int affected = ps.executeUpdate();
            if (affected > 0) {
                if (fileName != null && !fileName.isBlank()) {
                    try { Files.deleteIfExists(config.releasesDir.resolve(fileName)); } catch (IOException ignored) {}
                }
                audit("RELEASE_DELETE", "admin", "删除版本 APP v" + version);
                return true;
            }
            return false;
        }
    }

    synchronized Path releaseFilePath(int version) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT file_name FROM releases WHERE version=?")) {
            ps.setInt(1, version);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                String name = rs.getString(1);
                if (name == null || name.isBlank()) return null;
                Path resolved = config.releasesDir.resolve(name).normalize();
                return resolved.startsWith(config.releasesDir) && Files.exists(resolved) ? resolved : null;
            }
        }
    }

    synchronized Models.ReleaseRow findRelease(int version) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("""
            SELECT version, label, changelog, download_url, sha256, size_bytes, active, published_at, impl_version, jar_entries
              FROM releases WHERE version=?
        """)) {
            ps.setInt(1, version);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapReleaseRow(rs) : null;
            }
        }
    }

    synchronized Models.UpdateNotice latestUpdateNoticeAbove(int activeAppVersion) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("""
            SELECT version, label, changelog, download_url, sha256
              FROM releases
             WHERE active = 1 AND version > ?
             ORDER BY version DESC
             LIMIT 1
        """)) {
            ps.setInt(1, activeAppVersion);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return new Models.UpdateNotice(
                        rs.getInt(1),
                        rs.getString(2),
                        rs.getString(3),
                        rs.getString(4),
                        rs.getString(5)
                );
            }
        }
    }

    synchronized List<Models.ReleaseRow> listReleases() throws SQLException {
        List<Models.ReleaseRow> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement("""
            SELECT version, label, changelog, download_url, sha256, size_bytes, active, published_at, impl_version, jar_entries
              FROM releases ORDER BY version DESC
        """); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) out.add(mapReleaseRow(rs));
        }
        return out;
    }

    // --- Official Website Installer Downloads ---

    synchronized Models.DownloadRow saveDownload(
            String platform, String displayName, String version, String fileName,
            String downloadUrl, String sha256, long sizeBytes, String notes) throws SQLException {
        long now = System.currentTimeMillis();
        // Clean up previous local file if replaced by a different filename
        Models.DownloadRow existing = findDownload(platform);
        if (existing != null && existing.fileName() != null && !existing.fileName().isBlank()
                && !existing.fileName().equals(fileName)) {
            try { Files.deleteIfExists(config.downloadsDir.resolve(existing.fileName())); } catch (IOException ignored) {}
        }
        try (PreparedStatement ps = conn.prepareStatement("""
            INSERT INTO downloads(platform, display_name, version, file_name, download_url, sha256, size_bytes, notes, download_count, updated_at)
            VALUES(?, ?, ?, ?, ?, ?, ?, ?, 0, ?)
            ON CONFLICT(platform) DO UPDATE SET
                display_name=excluded.display_name,
                version=excluded.version,
                file_name=excluded.file_name,
                download_url=excluded.download_url,
                sha256=excluded.sha256,
                size_bytes=excluded.size_bytes,
                notes=excluded.notes,
                updated_at=excluded.updated_at
        """)) {
            ps.setString(1, platform);
            ps.setString(2, displayName);
            ps.setString(3, version);
            ps.setString(4, fileName == null ? "" : fileName);
            ps.setString(5, downloadUrl);
            ps.setString(6, sha256 == null ? "" : sha256);
            ps.setLong(7, Math.max(0, sizeBytes));
            ps.setString(8, notes == null ? "" : notes);
            ps.setLong(9, now);
            ps.executeUpdate();
        }
        audit("DOWNLOAD_UPDATE", "admin", "更新官网下载包 [" + platform + "] " + version);
        return findDownload(platform);
    }

    synchronized Models.DownloadRow findDownload(String platform) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("""
            SELECT platform, display_name, version, file_name, download_url, sha256, size_bytes, notes, download_count, updated_at
              FROM downloads WHERE platform=?
        """)) {
            ps.setString(1, platform);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapDownloadRow(rs) : null;
            }
        }
    }

    synchronized List<Models.DownloadRow> listDownloads() throws SQLException {
        List<Models.DownloadRow> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement("""
            SELECT platform, display_name, version, file_name, download_url, sha256, size_bytes, notes, download_count, updated_at
              FROM downloads
             ORDER BY CASE platform WHEN 'windows' THEN 1 WHEN 'macos' THEN 2 WHEN 'linux' THEN 3 WHEN 'jar' THEN 4 ELSE 5 END
        """); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) out.add(mapDownloadRow(rs));
        }
        return out;
    }

    synchronized Path downloadFilePath(String platform) throws SQLException {
        Models.DownloadRow row = findDownload(platform);
        if (row == null || row.fileName() == null || row.fileName().isBlank()) return null;
        Path resolved = config.downloadsDir.resolve(row.fileName()).normalize();
        return resolved.startsWith(config.downloadsDir) && Files.exists(resolved) ? resolved : null;
    }

    synchronized void recordDownloadHit(String platform) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE downloads SET download_count = download_count + 1 WHERE platform=?")) {
            ps.setString(1, platform);
            ps.executeUpdate();
        }
    }

    synchronized boolean deleteDownload(String platform) throws SQLException {
        Models.DownloadRow existing = findDownload(platform);
        if (existing == null) return false;
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM downloads WHERE platform=?")) {
            ps.setString(1, platform);
            int affected = ps.executeUpdate();
            if (affected > 0) {
                if (existing.fileName() != null && !existing.fileName().isBlank()) {
                    try { Files.deleteIfExists(config.downloadsDir.resolve(existing.fileName())); } catch (IOException ignored) {}
                }
                audit("DOWNLOAD_DELETE", "admin", "移除官网下载包 [" + platform + "]");
                return true;
            }
            return false;
        }
    }

    // --- Client Feedback / 吐槽信箱 ---

    synchronized Models.FeedbackRow createFeedback(
            String accountId, String petName, String appVersion, String osName,
            String category, String content, String contact, String clientIp) throws SQLException {
        long now = System.currentTimeMillis();
        String cleanAcc = accountId == null ? "" : accountId.trim();
        if (cleanAcc.length() > 64) cleanAcc = cleanAcc.substring(0, 64);
        String cleanPet = sanitizePetName(petName);
        String cleanVer = capText(appVersion, 40);
        String cleanOs = capText(osName, 60);
        String cleanCat = capText(category == null || category.isBlank() ? "体验吐槽" : category, 24);
        String cleanContent = capText(content, 2000);
        String cleanContact = capText(contact, 120);
        String cleanIp = capText(clientIp, 64);

        long id;
        try (PreparedStatement ps = conn.prepareStatement("""
            INSERT INTO feedbacks(account_id, pet_name, app_version, os_name, category, content, contact, client_ip, status, admin_note, created_at, updated_at)
            VALUES(?, ?, ?, ?, ?, ?, ?, ?, 'OPEN', '', ?, ?)
        """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, cleanAcc);
            ps.setString(2, cleanPet);
            ps.setString(3, cleanVer);
            ps.setString(4, cleanOs);
            ps.setString(5, cleanCat);
            ps.setString(6, cleanContent);
            ps.setString(7, cleanContact);
            ps.setString(8, cleanIp);
            ps.setLong(9, now);
            ps.setLong(10, now);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                id = keys.next() ? keys.getLong(1) : 0L;
            }
        }
        String snippet = cleanContent.length() > 36 ? cleanContent.substring(0, 36) + "…" : cleanContent;
        audit("FEEDBACK_SUBMIT", cleanPet + (cleanAcc.isEmpty() ? "" : "(" + shortId(cleanAcc) + ")"),
                "[" + cleanCat + "] " + snippet);
        return new Models.FeedbackRow(id, cleanAcc, cleanAcc.isEmpty() ? "-" : shortId(cleanAcc),
                cleanPet, cleanVer, cleanOs, cleanCat, cleanContent, cleanContact, cleanIp,
                "OPEN", "", now, now);
    }

    synchronized List<Models.FeedbackRow> listFeedbacks(String statusFilter, int limit) throws SQLException {
        List<Models.FeedbackRow> out = new ArrayList<>();
        boolean filter = statusFilter != null && !statusFilter.isBlank() && !"ALL".equalsIgnoreCase(statusFilter);
        String sql = filter
                ? "SELECT id, account_id, pet_name, app_version, os_name, category, content, contact, client_ip, status, admin_note, created_at, updated_at FROM feedbacks WHERE status=? ORDER BY id DESC LIMIT ?"
                : "SELECT id, account_id, pet_name, app_version, os_name, category, content, contact, client_ip, status, admin_note, created_at, updated_at FROM feedbacks ORDER BY id DESC LIMIT ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            if (filter) {
                ps.setString(1, statusFilter.toUpperCase(Locale.ROOT));
                ps.setInt(2, limit);
            } else {
                ps.setInt(1, limit);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String acc = rs.getString(2);
                    out.add(new Models.FeedbackRow(
                            rs.getLong(1), acc, acc == null || acc.isBlank() ? "-" : shortId(acc),
                            rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                            rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10),
                            rs.getString(11), rs.getLong(12), rs.getLong(13)
                    ));
                }
            }
        }
        return out;
    }

    synchronized List<Models.FeedbackRow> listFeedbacksByAccount(String accountId, int limit) throws SQLException {
        List<Models.FeedbackRow> out = new ArrayList<>();
        if (accountId == null || accountId.isBlank()) return out;
        try (PreparedStatement ps = conn.prepareStatement("""
            SELECT id, account_id, pet_name, app_version, os_name, category, content, contact, client_ip, status, admin_note, created_at, updated_at
              FROM feedbacks
             WHERE account_id=?
             ORDER BY id DESC
             LIMIT ?
        """)) {
            ps.setString(1, accountId.trim());
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String acc = rs.getString(2);
                    out.add(new Models.FeedbackRow(
                            rs.getLong(1), acc, shortId(acc),
                            rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                            rs.getString(7), "", "", rs.getString(10),
                            rs.getString(11), rs.getLong(12), rs.getLong(13)
                    ));
                }
            }
        }
        return out;
    }

    synchronized boolean updateFeedback(long id, String status, String adminNote) throws SQLException {
        String cleanStatus = (status == null || status.isBlank()) ? "REVIEWED" : status.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("OPEN", "REVIEWED", "RESOLVED").contains(cleanStatus)) {
            throw new IllegalArgumentException("无效状态：" + status);
        }
        String cleanNote = capText(adminNote, 500);
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE feedbacks SET status=?, admin_note=?, updated_at=? WHERE id=?")) {
            ps.setString(1, cleanStatus);
            ps.setString(2, cleanNote);
            ps.setLong(3, System.currentTimeMillis());
            ps.setLong(4, id);
            return ps.executeUpdate() > 0;
        }
    }

    synchronized boolean deleteFeedback(long id) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM feedbacks WHERE id=?")) {
            ps.setLong(1, id);
            return ps.executeUpdate() > 0;
        }
    }

    synchronized Models.PublicSiteSnapshot publicSiteSnapshot() throws SQLException {
        long now = System.currentTimeMillis();
        long onlineCutoff = now - config.onlineWindowMs;
        int totalAccounts = queryInt("SELECT COUNT(*) FROM accounts");
        int onlineAccounts = queryInt("SELECT COUNT(*) FROM accounts WHERE last_seen >= ?", onlineCutoff);
        Integer latestVer = null;
        String latestLabel = "v0.1.27";
        String latestLog = "多宠轮班小窝、窗顶圣诞雪景、云端联机与独立轮询邮局";
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT version, label, changelog FROM releases WHERE active=1 ORDER BY version DESC LIMIT 1");
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                latestVer = rs.getInt(1);
                latestLabel = rs.getString(2);
                latestLog = rs.getString(3);
            }
        }
        return new Models.PublicSiteSnapshot(
                "工位小狗 Desk Pup", latestLabel, latestVer, latestLog,
                onlineAccounts, totalAccounts, listDownloads()
        );
    }

    // --- Admin Overview & Metadata-Only Monitoring ---

    synchronized Models.OverviewSnapshot overviewSnapshot(String serverVersion, String serverPublicKey) throws SQLException {
        long now = System.currentTimeMillis();
        long onlineCutoff = now - config.onlineWindowMs;

        int totalAccounts = queryInt("SELECT COUNT(*) FROM accounts");
        int onlineAccounts = queryInt("SELECT COUNT(*) FROM accounts WHERE last_seen >= ?", onlineCutoff);
        int queuedLetters = queryInt("SELECT COUNT(*) FROM mail_queue WHERE expires_at > ?", now);
        int pendingReceipts = queryInt("SELECT COUNT(*) FROM receipt_queue");
        int openFeedbacks = queryInt("SELECT COUNT(*) FROM feedbacks WHERE status='OPEN'");

        Integer latestVer = null;
        String latestLabel = null;
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT version, label FROM releases WHERE active=1 ORDER BY version DESC LIMIT 1");
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                latestVer = rs.getInt(1);
                latestLabel = rs.getString(2);
            }
        }

        return new Models.OverviewSnapshot(
                "desk-pup-relay",
                serverVersion,
                config.authMode.name().toLowerCase(Locale.ROOT),
                serverPublicKey,
                (now - config.startedAt) / 1000L,
                totalAccounts,
                onlineAccounts,
                queuedLetters,
                pendingReceipts,
                openFeedbacks,
                getStat("total_relayed"),
                getStat("total_burned"),
                getStat("total_cancelled"),
                getStat("total_expired"),
                getStat("total_key_pin_blocks"),
                getStat("total_rate_limits"),
                getStat("total_dup_blocks"),
                getStat("total_session_conflicts"),
                latestVer,
                latestLabel,
                storageSnapshot()
        );
    }

    synchronized Models.StorageSnapshot storageSnapshot() throws SQLException {
        long diskTotal = 0;
        long diskFree = 0;
        try {
            FileStore fs = Files.getFileStore(config.dataDir);
            diskTotal = fs.getTotalSpace();
            diskFree = fs.getUsableSpace();
        } catch (IOException ignored) {}
        long diskUsed = Math.max(0, diskTotal - diskFree);
        double pct = diskTotal > 0 ? Math.round((diskUsed * 1000.0) / diskTotal) / 10.0 : 0.0;
        String level = pct >= config.diskProtectPercent ? "PROTECT"
                : (pct >= config.diskWarnPercent ? "WARNING" : "OK");

        long dbBytes = fileSize(config.dbPath)
                + fileSize(Path.of(config.dbPath.toString() + "-wal"))
                + fileSize(Path.of(config.dbPath.toString() + "-shm"));
        long mailPayloadBytes = queryLong("SELECT COALESCE(SUM(byte_size), 0) FROM mail_queue");
        long releasesBytes = dirSize(config.releasesDir);
        long downloadsBytes = dirSize(config.downloadsDir);
        int auditRows = queryInt("SELECT COUNT(*) FROM audit_log");
        int burnedRows = queryInt("SELECT COUNT(*) FROM burned_letters");

        return new Models.StorageSnapshot(
                diskTotal, diskUsed, diskFree, pct,
                config.diskWarnPercent, config.diskProtectPercent, level,
                dbBytes, mailPayloadBytes, releasesBytes, downloadsBytes, auditRows, burnedRows
        );
    }

    synchronized List<Models.MailPairBucket> listMailPairBuckets() throws SQLException {
        long now = System.currentTimeMillis();
        List<Models.MailPairBucket> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement("""
            SELECT m.sender_id,
                   COALESCE(sa.pet_name, '未注册账号') AS sender_name,
                   m.recipient_id,
                   COALESCE(ra.pet_name, '未注册账号') AS recipient_name,
                   COUNT(*) AS cnt,
                   SUM(m.byte_size) AS total_bytes,
                   MIN(m.sent_at) AS oldest_sent,
                   MAX(m.sent_at) AS newest_sent,
                   MIN(m.expires_at) AS nearest_expiry
              FROM mail_queue m
         LEFT JOIN accounts sa ON sa.account_id = m.sender_id
         LEFT JOIN accounts ra ON ra.account_id = m.recipient_id
             WHERE m.expires_at > ?
          GROUP BY m.sender_id, m.recipient_id
          ORDER BY total_bytes DESC, cnt DESC
        """)) {
            ps.setLong(1, now);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String sid = rs.getString(1);
                    String rid = rs.getString(3);
                    out.add(new Models.MailPairBucket(
                            sid, shortId(sid), rs.getString(2),
                            rid, shortId(rid), rs.getString(4),
                            rs.getInt(5), rs.getLong(6), rs.getLong(7), rs.getLong(8), rs.getLong(9)
                    ));
                }
            }
        }
        return out;
    }

    synchronized int deleteMailPairQueue(String senderId, String recipientId) throws SQLException {
        int affected;
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM mail_queue WHERE sender_id=? AND recipient_id=?")) {
            ps.setString(1, senderId);
            ps.setString(2, recipientId);
            affected = ps.executeUpdate();
        }
        if (affected > 0) {
            audit("ADMIN_MAIL_PURGE", "admin",
                    "清理异常积压队列 " + shortId(senderId) + " -> " + shortId(recipientId) + "（共 " + affected + " 封）");
        }
        return affected;
    }

    synchronized int clearAuditLogs() throws SQLException {
        int count = queryInt("SELECT COUNT(*) FROM audit_log");
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM audit_log");
        }
        return count;
    }

    synchronized Map<String, Object> compactStorage() throws SQLException {
        int expiredMail = purgeExpired();
        try (Statement st = conn.createStatement()) {
            st.execute("PRAGMA wal_checkpoint(TRUNCATE);");
            st.execute("PRAGMA incremental_vacuum;");
        }
        Models.StorageSnapshot snap = storageSnapshot();
        audit("STORAGE_COMPACT", "admin",
                "执行存储清理与 SQLite 空间回收（清理过期信 " + expiredMail + " 封，当前磁盘 " + snap.diskUsagePercent() + "%）");
        return Map.of(
                "ok", true,
                "purgedExpiredMail", expiredMail,
                "storage", snap
        );
    }

    synchronized List<Models.AdminAccountRow> listAdminAccounts() throws SQLException {
        long now = System.currentTimeMillis();
        List<Models.AdminAccountRow> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement("""
            SELECT a.account_id, a.pet_name, a.art, a.coat, a.cream, a.signature,
                   a.app_version, a.discoverable, a.friends_only_mail, a.last_seen, a.created_at,
                   (SELECT COUNT(*) FROM mail_queue m WHERE m.recipient_id = a.account_id AND m.expires_at > ?) AS q_cnt,
                   (SELECT COUNT(*) FROM friendships f WHERE f.status='accepted' AND (f.account_a = a.account_id OR f.account_b = a.account_id)) AS f_cnt,
                   a.active_device_id, a.active_ip,
                   a.device_os, a.device_arch, a.client_lang, a.product_version, a.region_code
              FROM accounts a
             ORDER BY a.last_seen DESC
        """)) {
            ps.setLong(1, now);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String id = rs.getString(1);
                    long lastSeen = rs.getLong(10);
                    String dev = rs.getString(14);
                    String ip = rs.getString(15);
                    String devOs = rs.getString(16);
                    String devArch = rs.getString(17);
                    String cLang = rs.getString(18);
                    String prodVer = rs.getString(19);
                    String regCode = rs.getString(20);
                    boolean warn = multiDeviceFlagUntil.getOrDefault(id, 0L) > now;
                    out.add(new Models.AdminAccountRow(
                            id,
                            shortId(id),
                            rs.getString(2),
                            rs.getString(3),
                            rs.getString(4),
                            rs.getString(5),
                            rs.getString(6),
                            rs.getInt(7),
                            (now - lastSeen) <= config.onlineWindowMs,
                            rs.getInt(8) == 1,
                            rs.getInt(9) == 1,
                            lastSeen,
                            rs.getLong(11),
                            rs.getInt(12),
                            rs.getInt(13),
                            dev == null || dev.isBlank() ? "-" : shortId(dev),
                            ip == null || ip.isBlank() ? "-" : ip,
                            warn,
                            devOs == null ? "" : devOs,
                            devArch == null ? "" : devArch,
                            cLang == null ? "" : cLang,
                            prodVer == null ? "" : prodVer,
                            regCode == null ? "" : regCode
                    ));
                }
            }
        }
        return out;
    }

    synchronized List<Models.MailQueueBucket> listMailQueueBuckets() throws SQLException {
        long now = System.currentTimeMillis();
        List<Models.MailQueueBucket> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement("""
            SELECT m.recipient_id,
                   COALESCE(a.pet_name, '未注册账号') AS pet_name,
                   COUNT(*) AS cnt,
                   SUM(m.byte_size) AS total_bytes,
                   MIN(m.sent_at) AS oldest_sent,
                   MIN(m.expires_at) AS nearest_expiry
              FROM mail_queue m
         LEFT JOIN accounts a ON a.account_id = m.recipient_id
             WHERE m.expires_at > ?
          GROUP BY m.recipient_id
          ORDER BY cnt DESC, oldest_sent ASC
        """)) {
            ps.setLong(1, now);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String rid = rs.getString(1);
                    out.add(new Models.MailQueueBucket(
                            rid,
                            shortId(rid),
                            rs.getString(2),
                            rs.getInt(3),
                            rs.getLong(4),
                            rs.getLong(5),
                            rs.getLong(6)
                    ));
                }
            }
        }
        return out;
    }

    synchronized List<Models.AuditRow> listAuditLogs(int limit) throws SQLException {
        List<Models.AuditRow> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT id, ts, event_type, actor, detail FROM audit_log ORDER BY id DESC LIMIT ?")) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new Models.AuditRow(
                            rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5)));
                }
            }
        }
        return out;
    }

    // --- Janitor & Stats ---

    synchronized int purgeExpired() throws SQLException {
        long now = System.currentTimeMillis();
        int expiredMail;
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM mail_queue WHERE expires_at <= ?")) {
            ps.setLong(1, now);
            expiredMail = ps.executeUpdate();
        }
        if (expiredMail > 0) {
            bumpStat("total_expired", expiredMail);
            audit("MAIL_TTL_PURGE", "janitor", "自动清理到期密文 " + expiredMail + " 封");
        }
        // Clean up receipts older than 14 days OR already fetched > 60s ago
        long receiptCutoff = now - config.mailTtlMs;
        long staleFetchedCutoff = now - 60_000L;
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM receipt_queue WHERE created_at <= ? OR (fetch_count >= 1 AND last_fetched_at > 0 AND last_fetched_at <= ?)")) {
            ps.setLong(1, receiptCutoff);
            ps.setLong(2, staleFetchedCutoff);
            ps.executeUpdate();
        }
        // Clean up expired burned-letter dedup markers
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM burned_letters WHERE expires_at <= ?")) {
            ps.setLong(1, now);
            ps.executeUpdate();
        }
        // Clean up old friend events (> 30 days)
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM friend_events WHERE created_at <= ?")) {
            ps.setLong(1, now - 30L * 24L * 3600L * 1000L);
            ps.executeUpdate();
        }
        return expiredMail;
    }

    synchronized void recordDupBlock(String actor, String detail) {
        try {
            bumpStat("total_dup_blocks", 1);
            audit("DUP_MAIL_BLOCK", actor, detail);
        } catch (SQLException ignored) {}
    }

    synchronized void recordRateLimitHit(String actor, String path) {
        try {
            bumpStat("total_rate_limits", 1);
            audit("RATE_LIMIT", actor, "触发频控：" + path);
        } catch (SQLException ignored) {}
    }

    synchronized void audit(String eventType, String actor, String detail) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO audit_log(ts, event_type, actor, detail) VALUES(?, ?, ?, ?)")) {
            ps.setLong(1, System.currentTimeMillis());
            ps.setString(2, eventType);
            ps.setString(3, actor);
            ps.setString(4, detail);
            ps.executeUpdate();
        }
        try (Statement st = conn.createStatement()) {
            st.execute("DELETE FROM audit_log WHERE id NOT IN (SELECT id FROM audit_log ORDER BY id DESC LIMIT 200)");
        }
    }

    private void bumpStat(String key, long delta) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("""
            INSERT INTO meta_stats(key, value) VALUES(?, ?)
            ON CONFLICT(key) DO UPDATE SET value = value + excluded.value
        """)) {
            ps.setString(1, key);
            ps.setLong(2, delta);
            ps.executeUpdate();
        }
    }

    private long getStat(String key) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT value FROM meta_stats WHERE key=?")) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        }
    }

    private int queryInt(String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    private long queryLong(String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        }
    }

    private static long fileSize(Path p) {
        try { return Files.exists(p) ? Files.size(p) : 0L; } catch (IOException e) { return 0L; }
    }

    private static long dirSize(Path dir) {
        if (!Files.isDirectory(dir)) return 0L;
        long sum = 0L;
        try (var stream = Files.list(dir)) {
            for (Path p : stream.toList()) {
                if (Files.isRegularFile(p)) sum += fileSize(p);
            }
        } catch (IOException ignored) {}
        return sum;
    }

    private Models.AccountCard mapAccountCard(ResultSet rs, long now) throws SQLException {
        long lastSeen = rs.getLong(9);
        return new Models.AccountCard(
                UUID.fromString(rs.getString(1)),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getString(6),
                rs.getString(7),
                rs.getInt(8),
                (now - lastSeen) <= config.onlineWindowMs,
                lastSeen
        );
    }

    private Models.ReleaseRow mapReleaseRow(ResultSet rs) throws SQLException {
        return new Models.ReleaseRow(
                rs.getInt(1),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getLong(6),
                rs.getInt(7) == 1,
                rs.getLong(8),
                rs.getString(9),
                rs.getInt(10)
        );
    }

    private Models.DownloadRow mapDownloadRow(ResultSet rs) throws SQLException {
        return new Models.DownloadRow(
                rs.getString(1),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getString(6),
                rs.getLong(7),
                rs.getString(8),
                rs.getLong(9),
                rs.getLong(10)
        );
    }

    private static String capText(String raw, int maxLen) {
        if (raw == null) return "";
        String clean = raw.strip();
        return clean.length() > maxLen ? clean.substring(0, maxLen) : clean;
    }

    static String shortId(String uuid) {
        if (uuid == null) return "unknown";
        return uuid.length() >= 8 ? uuid.substring(0, 8) : uuid;
    }

    private static String sanitizePetName(String name) {
        if (name == null || name.isBlank()) return "远方伙伴";
        String clean = name.strip().replaceAll("[\\r\\n\\t]+", " ");
        return clean.length() > 32 ? clean.substring(0, 32) : clean;
    }

    private static String sanitizeArt(String art) {
        if (art == null) return "classic";
        String trimmed = art.trim();
        if (trimmed.matches("petdex:[a-zA-Z0-9._-]{1,80}")) {
            return trimmed;
        }
        return switch (trimmed) {
            case "terrier", "classic", "chestnut", "sesame" -> trimmed;
            default -> "classic";
        };
    }

    private static String sanitizeColor(String color, String fallback) {
        return (color != null && color.matches("#[a-fA-F0-9]{6}")) ? color : fallback;
    }

    private static String sanitizeSignature(String sig) {
        if (sig == null) return "";
        String clean = sig.strip().replaceAll("[\\r\\n\\t]+", " ");
        return clean.length() > 120 ? clean.substring(0, 120) : clean;
    }

    @Override public synchronized void close() throws SQLException {
        if (!conn.isClosed()) conn.close();
    }
}
