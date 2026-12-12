import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.GeneralSecurityException;
import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.*;

/**
 * Lightweight central relay & update-push server for Desk Pup.
 *
 * Implements the complete /api/v1/* contract for src/CloudClient.java + /api/v1/auth/* X25519 challenge-response
 * authentication + /admin embedded web console.
 */
public final class RelayServer implements AutoCloseable {
    static final String SERVER_VERSION = "0.1.52-relay.10";
    private static final int MAX_JSON_BYTES = 128 * 1024;
    private static final int MAX_INSTALLER_BYTES = 160 * 1024 * 1024;

    private final RelayConfig config;
    private final RelayStore store;
    private final RelayAuth auth;
    private final PupVerifier pupVerifier;
    private final Gson gson = new GsonBuilder().serializeNulls().create();
    private final RateLimiter globalLimiter;
    private final RateLimiter mailLimiter;
    private final RateLimiter pairMailLimiter;
    private final RateLimiter letterDupLimiter;
    private final RateLimiter feedbackLimiter = new RateLimiter(10 * 60_000L, 10);
    private final RateLimiter adminLoginLimiter = new RateLimiter(60_000L, 15);
    private final Map<String,byte[]> travelPreviews = new HashMap<>();
    private final byte[] forestTrail;
    private final byte[] siteHtml;
    private final byte[] adminHtml;
    private final byte[] appIconPng;
    private final byte[] terrierPng;
    private final byte[] chestnutPng;
    private final byte[] sesamePng;
    private final byte[] cabinWindowJpg;
    private final HttpServer http;
    private final ExecutorService workers;
    private final ScheduledExecutorService janitor;
    private volatile List<Map<String, Object>> petdexCatalogCache;
    private volatile long petdexCatalogFetchedAt;

    RelayServer(RelayConfig config) throws Exception {
        this.config = config;
        this.store = new RelayStore(config);
        this.auth = new RelayAuth(config.dataDir, config.adminToken);
        this.pupVerifier = new PupVerifier(config.releaseKeyPath);
        this.globalLimiter = new RateLimiter(60_000L, config.maxRequestsPerMinute);
        this.mailLimiter = new RateLimiter(60_000L, config.maxMailPerMinute);
        this.pairMailLimiter = new RateLimiter(60_000L, config.maxPairMailPerMinute);
        this.letterDupLimiter = new RateLimiter(60_000L, config.maxSameLetterPerMinute);
        for (int i=1;i<=12;i++) {
            String name = "/travel/" + i + ".jpg";
            byte[] preview = loadResource(name, List.of("web"+name, "server/web"+name), new byte[0]);
            if (preview.length>0) travelPreviews.put("/assets"+name, preview);
        }
        this.forestTrail = loadResource("/forest-trail.png", List.of("web/forest-trail.png", "server/web/forest-trail.png"), new byte[0]);
        this.siteHtml = loadResource("/site.html", List.of("web/site.html", "server/web/site.html"),
                "<h1>Desk Pup Official Site</h1>".getBytes(StandardCharsets.UTF_8));
        this.adminHtml = loadResource("/admin.html", List.of("web/admin.html", "server/web/admin.html"),
                "<h1>Desk Pup Relay Admin</h1>".getBytes(StandardCharsets.UTF_8));
        this.appIconPng = loadResource("/desk-pup-icon.png",
                List.of("../assets/desk-pup-icon.png", "assets/desk-pup-icon.png"), new byte[0]);
        this.terrierPng = loadResource("/terrier-anim.png",
                List.of("web/pets/terrier-anim.png", "server/web/pets/terrier-anim.png"), new byte[0]);
        this.chestnutPng = loadResource("/chestnut-anim.png",
                List.of("web/pets/chestnut-anim.png", "server/web/pets/chestnut-anim.png"), new byte[0]);
        this.sesamePng = loadResource("/sesame-anim.png",
                List.of("web/pets/sesame-anim.png", "server/web/pets/sesame-anim.png"), new byte[0]);
        this.cabinWindowJpg = loadResource("/cabin-window.jpg",
                List.of("../assets/cabin-window.jpg", "assets/cabin-window.jpg"), new byte[0]);

        this.http = HttpServer.create(new InetSocketAddress(config.bindHost, config.port), 128);
        this.workers = Executors.newVirtualThreadPerTaskExecutor();
        this.http.setExecutor(this.workers);
        this.http.createContext("/", this::route);

        this.janitor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "desk-pup-janitor");
            t.setDaemon(true);
            return t;
        });
    }

    public void start() {
        http.start();
        janitor.scheduleAtFixedRate(() -> {
            try {
                store.purgeExpired();
                Models.StorageSnapshot disk = store.storageSnapshot();
                if (!"OK".equals(disk.level())) {
                    store.compactStorage();
                    log("Disk watermark " + disk.level() + " (" + disk.diskUsagePercent() + "%): auto-compacted storage");
                }
                auth.pruneExpired();
                globalLimiter.prune();
                mailLimiter.prune();
                pairMailLimiter.prune();
                letterDupLimiter.prune();
                feedbackLimiter.prune();
                adminLoginLimiter.prune();
            } catch (Exception e) {
                log("janitor error: " + e.getMessage());
            }
        }, 60, 300, TimeUnit.SECONDS);

        log("Desk Pup Relay Server " + SERVER_VERSION + " listening on http://" + config.bindHost + ":" + boundPort());
        log("Auth mode: " + config.authMode.name().toLowerCase(Locale.ROOT)
                + " | SQLite DB: " + config.dbPath
                + " | Online window: " + (config.onlineWindowMs / 1000) + "s"
                + " | Mail TTL: " + (config.mailTtlMs / 86_400_000L) + "d");
        log("Server X25519 Public Key: " + auth.serverPublicKeyText());
        String displayHost = "0.0.0.0".equals(config.bindHost) ? "127.0.0.1" : config.bindHost;
        log("Official Website: http://" + displayHost + ":" + boundPort() + "/");
        log("Admin Console:    http://" + displayHost + ":" + boundPort() + "/admin (token stored in " + config.dataDir.resolve("admin-token") + ")");
    }

    int boundPort() {
        return http.getAddress().getPort();
    }

    RelayAuth auth() { return auth; }
    RelayStore store() { return store; }

    @Override public void close() {
        http.stop(1);
        janitor.shutdownNow();
        workers.shutdownNow();
        try { store.close(); } catch (SQLException ignored) {}
    }

    private void route(HttpExchange ex) throws IOException {
        addSecurityHeaders(ex);
        String method = ex.getRequestMethod().toUpperCase(Locale.ROOT);
        String path = ex.getRequestURI().getRawPath();
        if (path == null || path.isEmpty()) path = "/";
        String clientIp = clientIp(ex);

        try {
            if ("OPTIONS".equals(method)) {
                ex.sendResponseHeaders(204, -1);
                return;
            }

            if (!path.startsWith("/admin") && !path.startsWith("/api/admin/") && !globalLimiter.allow("ip:" + clientIp)) {
                store.recordRateLimitHit(clientIp, path);
                sendError(ex, 429, "请求过于频繁，请稍后再试");
                return;
            }

            // Web UI #1: Official Website (/) + static app icon + installer downloads
            if ("GET".equals(method) && ("/".equals(path) || "/index.html".equals(path) || "/site".equals(path) || "/site/".equals(path))) {
                sendBytes(ex, 200, "text/html; charset=utf-8", siteHtml);
                return;
            }
            if ("GET".equals(method) && "/assets/desk-pup-icon.png".equals(path) && appIconPng.length > 0) {
                ex.getResponseHeaders().set("Cache-Control", "public, max-age=86400");
                sendBytes(ex, 200, "image/png", appIconPng);
                return;
            }
            if ("GET".equals(method) && travelPreviews.containsKey(path)) {
                ex.getResponseHeaders().set("Cache-Control", "public, max-age=86400");
                sendBytes(ex, 200, "image/jpeg", travelPreviews.get(path));
                return;
            }
            if ("GET".equals(method) && "/assets/forest-trail.png".equals(path) && forestTrail.length > 0) {
                ex.getResponseHeaders().set("Cache-Control", "public, max-age=86400");
                sendBytes(ex, 200, "image/png", forestTrail);
                return;
            }
            if ("GET".equals(method) && "/assets/terrier-anim.png".equals(path) && terrierPng.length > 0) {
                ex.getResponseHeaders().set("Cache-Control", "public, max-age=86400");
                sendBytes(ex, 200, "image/png", terrierPng);
                return;
            }
            if ("GET".equals(method) && "/assets/chestnut-anim.png".equals(path) && chestnutPng.length > 0) {
                ex.getResponseHeaders().set("Cache-Control", "public, max-age=86400");
                sendBytes(ex, 200, "image/png", chestnutPng);
                return;
            }
            if ("GET".equals(method) && "/assets/sesame-anim.png".equals(path) && sesamePng.length > 0) {
                ex.getResponseHeaders().set("Cache-Control", "public, max-age=86400");
                sendBytes(ex, 200, "image/png", sesamePng);
                return;
            }
            if ("GET".equals(method) && "/assets/cabin-window.jpg".equals(path) && cabinWindowJpg.length > 0) {
                ex.getResponseHeaders().set("Cache-Control", "public, max-age=86400");
                sendBytes(ex, 200, "image/jpeg", cabinWindowJpg);
                return;
            }
            if ("GET".equals(method) && path.startsWith("/downloads/")) {
                String rest = path.substring("/downloads/".length());
                String platform = rest.contains("/") ? rest.substring(0, rest.indexOf('/')) : rest;
                handlePublicDownload(ex, platform);
                return;
            }
            // Web UI #2: Admin Console (/admin)
            if ("GET".equals(method) && ("/admin".equals(path) || "/admin/".equals(path))) {
                sendBytes(ex, 200, "text/html; charset=utf-8", adminHtml);
                return;
            }

            // Public / Client API (/api/v1/*)
            if ("GET".equals(method) && "/api/v1/health".equals(path)) {
                handleHealth(ex);
                return;
            }
            if ("GET".equals(method) && "/api/v1/public/site".equals(path)) {
                sendJson(ex, 200, store.publicSiteSnapshot());
                return;
            }
            if ("GET".equals(method) && "/api/v1/petdex/png".equals(path)) {
                handlePetdexPngProxy(ex);
                return;
            }
            if ("GET".equals(method) && "/api/v1/petdex/catalog".equals(path)) {
                handlePetdexCatalog(ex);
                return;
            }
            if ("GET".equals(method) && "/api/v1/petdex/pack".equals(path)) {
                handlePetdexPackDownload(ex);
                return;
            }
            if ("POST".equals(method) && "/api/v1/feedback".equals(path)) {
                handleSubmitFeedback(ex, clientIp);
                return;
            }
            if ("GET".equals(method) && "/api/v1/feedback/mine".equals(path)) {
                Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
                UUID accountId = parseUuid(q.get("account"), "account");
                sendJson(ex, 200, store.listFeedbacksByAccount(accountId.toString(), 30));
                return;
            }
            if ("POST".equals(method) && "/api/v1/auth/challenge".equals(path)) {
                handleAuthChallenge(ex);
                return;
            }
            if ("POST".equals(method) && "/api/v1/auth/token".equals(path)) {
                handleAuthToken(ex);
                return;
            }
            if ("POST".equals(method) && "/api/v1/accounts/heartbeat".equals(path)) {
                handleHeartbeat(ex, clientIp);
                return;
            }
            if ("POST".equals(method) && "/api/v1/session/takeover".equals(path)) {
                handleSessionTakeover(ex, clientIp);
                return;
            }
            if ("POST".equals(method) && "/api/v1/accounts/privacy".equals(path)) {
                handleAccountPrivacy(ex);
                return;
            }
            if ("GET".equals(method) && "/api/v1/accounts".equals(path)) {
                handleListAccounts(ex);
                return;
            }
            if ("GET".equals(method) && path.startsWith("/api/v1/accounts/")) {
                handleLookupAccount(ex, path.substring("/api/v1/accounts/".length()));
                return;
            }
            if ("POST".equals(method) && "/api/v1/friends/action".equals(path)) {
                handleFriendAction(ex, clientIp);
                return;
            }
            if ("POST".equals(method) && "/api/v1/mail/relay".equals(path)) {
                handleMailRelay(ex, clientIp);
                return;
            }
            if ("DELETE".equals(method) && path.startsWith("/api/v1/mail/")) {
                handleCancelMail(ex, path.substring("/api/v1/mail/".length()), clientIp);
                return;
            }
            if ("POST".equals(method) && path.startsWith("/api/v1/mail/") && path.endsWith("/ack")) {
                String letterPart = path.substring("/api/v1/mail/".length(), path.length() - "/ack".length());
                handleAckMail(ex, letterPart, clientIp);
                return;
            }
            if ("GET".equals(method) && "/api/v1/sync".equals(path)) {
                handleSync(ex, clientIp);
                return;
            }
            if ("GET".equals(method) && path.startsWith("/api/v1/updates/") && path.endsWith(".pup")) {
                String verPart = path.substring("/api/v1/updates/".length(), path.length() - ".pup".length());
                handleDownloadUpdate(ex, verPart);
                return;
            }

            // Admin API (/api/admin/*)
            if (path.startsWith("/api/admin/")) {
                handleAdminRoutes(ex, method, path, clientIp);
                return;
            }

            sendError(ex, 404, "未找到接口：" + path);
        } catch (JsonSyntaxException badJson) {
            sendError(ex, 400, "JSON 格式错误");
        } catch (IllegalArgumentException badArg) {
            sendError(ex, 400, badArg.getMessage() == null ? "参数无效" : badArg.getMessage());
        } catch (SQLException dbErr) {
            log("DB error on " + path + ": " + dbErr.getMessage());
            sendError(ex, 500, "数据库错误");
        } catch (Exception err) {
            log("Error on " + path + ": " + err.getMessage());
            sendError(ex, 500, "服务器内部错误");
        } finally {
            ex.close();
        }
    }

    // ==================== Client /api/v1/* Handlers ====================

    private void handleHealth(HttpExchange ex) throws IOException, SQLException {
        Models.OverviewSnapshot snap = store.overviewSnapshot(SERVER_VERSION, auth.serverPublicKeyText());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "ok");
        body.put("service", snap.service());
        body.put("version", snap.serverVersion());
        body.put("authMode", snap.authMode());
        body.put("serverPublicKey", snap.serverPublicKey());
        body.put("uptimeSec", snap.uptimeSec());
        body.put("onlineCount", snap.onlineAccounts());
        body.put("queuedLetters", snap.queuedLetters());
        body.put("latestAppVersion", snap.latestAppVersion());
        body.put("diskUsagePercent", snap.storage().diskUsagePercent());
        body.put("diskLevel", snap.storage().level());
        sendJson(ex, 200, body);
    }

    private void handleAuthChallenge(HttpExchange ex) throws IOException, SQLException {
        Models.AuthChallengeReq req = readJson(ex, Models.AuthChallengeReq.class);
        UUID accountId = parseUuid(req == null ? null : req.accountId(), "accountId");
        if (store.findPublicKey(accountId.toString()) == null) {
            sendError(ex, 404, "账号尚未注册，请先发送一次 heartbeat 注册公钥");
            return;
        }
        sendJson(ex, 200, auth.issueChallenge(accountId.toString()));
    }

    private void handleAuthToken(HttpExchange ex) throws IOException, SQLException {
        Models.AuthTokenReq req = readJson(ex, Models.AuthTokenReq.class);
        UUID accountId = parseUuid(req == null ? null : req.accountId(), "accountId");
        String registeredKey = store.findPublicKey(accountId.toString());
        if (registeredKey == null) {
            sendError(ex, 404, "账号未注册");
            return;
        }
        Models.AuthTokenRes res = auth.exchangeToken(accountId.toString(), req.nonce(), req.proof(), registeredKey);
        if (res == null) {
            sendError(ex, 401, "X25519 挑战签名验证失败或已过期");
            return;
        }
        sendJson(ex, 200, res);
    }

    private void handleHeartbeat(HttpExchange ex, String clientIp) throws IOException, SQLException {
        Models.AccountCard card = readJson(ex, Models.AccountCard.class);
        if (card == null || card.accountId() == null) {
            sendError(ex, 400, "缺少 accountId");
            return;
        }
        if (!RelayAuth.isValidX25519PublicKey(card.publicKey())) {
            sendError(ex, 400, "无效的 X25519 公钥");
            return;
        }
        String accountId = card.accountId().toString();
        // In STRICT mode, allow first-time registration without token, require Bearer token for subsequent heartbeats.
        boolean alreadyExists = store.findPublicKey(accountId) != null;
        if (alreadyExists && !enforceAccountAuth(ex, accountId)) return;
        if (alreadyExists && !enforceDeviceSession(ex, accountId, clientIp, true)) return;

        RelayStore.HeartbeatOutcome outcome = store.upsertAccount(card);
        if (outcome == RelayStore.HeartbeatOutcome.KEY_MISMATCH) {
            sendError(ex, 409, "账号公钥已锁定，禁止覆盖（TOFU 公钥保护）");
            return;
        }
        if (!alreadyExists) {
            store.verifyOrClaimSession(accountId, ex.getRequestHeaders().getFirst("X-Device-Id"), clientIp, true);
        }
        recordRequestTelemetry(ex, accountId, clientIp);
        sendJson(ex, 200, Map.of(
                "ok", true,
                "status", outcome.name(),
                "serverTime", System.currentTimeMillis()
        ));
    }

    private void handleSessionTakeover(HttpExchange ex, String clientIp) throws IOException, SQLException {
        Models.AuthChallengeReq req = readJson(ex, Models.AuthChallengeReq.class);
        UUID accountId = parseUuid(req == null ? null : req.accountId(), "accountId");
        String deviceId = ex.getRequestHeaders().getFirst("X-Device-Id");
        if (deviceId == null || deviceId.isBlank()) {
            sendError(ex, 400, "缺少 X-Device-Id 请求头");
            return;
        }
        if (!enforceAccountAuth(ex, accountId.toString())) return;
        if (store.findPublicKey(accountId.toString()) == null) {
            sendError(ex, 404, "账号尚未注册");
            return;
        }
        RelayStore.SessionOutcome outcome = store.verifyOrClaimSession(accountId.toString(), deviceId, clientIp, true);
        sendJson(ex, 200, Map.of("ok", true, "session", outcome.name()));
    }

    private void handleAccountPrivacy(HttpExchange ex) throws IOException, SQLException {
        Models.PrivacyReq req = readJson(ex, Models.PrivacyReq.class);
        UUID accountId = parseUuid(req == null ? null : req.accountId(), "accountId");
        if (!enforceAccountAuth(ex, accountId.toString())) return;
        boolean updated = store.updatePrivacy(accountId.toString(), req.discoverable(), req.friendsOnlyMail());
        if (!updated) {
            sendError(ex, 404, "账号不存在");
            return;
        }
        sendJson(ex, 200, Map.of("ok", true));
    }

    private void handleLookupAccount(HttpExchange ex, String rawUuid) throws IOException, SQLException {
        UUID accountId = parseUuid(rawUuid, "accountId");
        Models.AccountCard card = store.lookupAccount(accountId);
        if (card == null) {
            sendError(ex, 404, "未找到该云端账号");
            return;
        }
        sendJson(ex, 200, card);
    }

    private void handleListAccounts(HttpExchange ex) throws IOException, SQLException {
        Map<String, String> query = parseQuery(ex.getRequestURI().getRawQuery());
        String q = query.getOrDefault("q", "");
        sendJson(ex, 200, store.searchDirectory(q, 50));
    }

    private void handleFriendAction(HttpExchange ex, String clientIp) throws IOException, SQLException {
        Models.FriendActionReq req = readJson(ex, Models.FriendActionReq.class);
        if (req == null) { sendError(ex, 400, "请求体为空"); return; }
        UUID fromId = parseUuid(req.fromId(), "fromId");
        UUID targetId = parseUuid(req.targetId(), "targetId");
        if (fromId.equals(targetId)) { sendError(ex, 400, "不能向自己发送好友操作"); return; }
        String action = req.action() == null ? "" : req.action().trim();
        boolean walk=action.matches("walk:(invite|join|ok|leave|end):[0-9a-f-]{36}:[A-Z_]{1,24}:[0-9]{1,3}") ||
                action.matches("walk:(join|ok):[0-9a-f-]{36}:[A-Z_]{1,24}:[0-9]{1,3}:[A-Za-z0-9_-]{1,1600}");
        if (!walk && !"request".equals(action) && !"accepted".equals(action) && !"knock".equals(action)) {
            sendError(ex, 400, "不支持的好友动作：" + action);
            return;
        }
        if (!enforceAccountAuth(ex, fromId.toString())) return;
        if (!enforceDeviceSession(ex, fromId.toString(), clientIp, false)) return;
        if(walk){
            if(!store.recordWalk(fromId,targetId,action)){
                sendError(ex,403,"只有在线好友可以结伴散步");return;
            }
            sendJson(ex,200,Map.of("ok",true));
            return;
        }
        if ("knock".equals(action)) {
            if (!store.recordFriendKnock(fromId, targetId)) {
                sendError(ex, 403, "只有互为好友后才能上门敲门打招呼");
                return;
            }
            sendJson(ex, 200, Map.of("ok", true));
            return;
        }
        store.recordFriendAction(fromId, targetId, action);
        sendJson(ex, 200, Map.of("ok", true));
    }

    private void handleMailRelay(HttpExchange ex, String clientIp) throws IOException, SQLException {
        Models.RelayLetterReq req = readJson(ex, Models.RelayLetterReq.class);
        if (req == null) { sendError(ex, 400, "请求体为空"); return; }
        UUID letterId = parseUuid(req.letterId(), "letterId");
        UUID senderId = parseUuid(req.senderId(), "senderId");
        UUID recipientId = parseUuid(req.recipientId(), "recipientId");
        if (senderId.equals(recipientId)) { sendError(ex, 400, "不能给自己寄云端信件"); return; }
        if (!enforceAccountAuth(ex, senderId.toString())) return;
        if (!enforceDeviceSession(ex, senderId.toString(), clientIp, false)) return;

        // Disk protect watermark (>= 85%): reject new offline mail writes while keeping sync/ack/delete open
        Models.StorageSnapshot disk = store.storageSnapshot();
        if ("PROTECT".equals(disk.level())) {
            ex.getResponseHeaders().set("Retry-After", "300");
            sendJson(ex, 507, new Models.RelayResult("UNAVAILABLE", null,
                    "服务器磁盘处于保护水位（" + disk.diskUsagePercent() + "%），暂缓接收新离线信件"));
            return;
        }

        // Same letterId spam protection (catches buggy clients stuck in a resend loop)
        if (!letterDupLimiter.allow("dup:" + letterId)) {
            store.recordDupBlock(RelayStore.shortId(senderId.toString()),
                    "同一封信短时间内重复发送过频：" + RelayStore.shortId(letterId.toString()));
            ex.getResponseHeaders().set("Retry-After", "60");
            sendJson(ex, 429, new Models.RelayResult("UNAVAILABLE", null, "同一封信重复发送过频，已触发退避限流"));
            return;
        }

        // Pairwise sender->recipient burst limit (prevents A from spamming B)
        if (!pairMailLimiter.allow("pair:" + senderId + ":" + recipientId)) {
            store.recordRateLimitHit(RelayStore.shortId(senderId.toString()),
                    "单对单发信限流 -> " + RelayStore.shortId(recipientId.toString()));
            ex.getResponseHeaders().set("Retry-After", "60");
            sendJson(ex, 429, new Models.RelayResult("UNAVAILABLE", null,
                    "向同一伙伴发信过于频繁（上限 " + config.maxPairMailPerMinute + " 封/分钟），请稍后再试"));
            return;
        }

        if (!mailLimiter.allow("mail:" + senderId) || !mailLimiter.allow("mail-ip:" + clientIp)) {
            store.recordRateLimitHit(RelayStore.shortId(senderId.toString()), "/api/v1/mail/relay");
            ex.getResponseHeaders().set("Retry-After", "60");
            sendJson(ex, 429, new Models.RelayResult("UNAVAILABLE", null, "发信频率过高，请稍后再试"));
            return;
        }

        String envelope = req.encryptedEnvelope();
        if (envelope == null || envelope.isBlank()) {
            sendError(ex, 400, "缺少加密信件载荷");
            return;
        }
        if (envelope.length() > config.maxMailBytes) {
            sendError(ex, 413, "密文超过上限（" + (config.maxMailBytes / 1024) + " KB）");
            return;
        }

        RelayStore.RelayOutcome outcome = store.storeEncryptedMail(
                letterId, senderId, recipientId, req.sentAt(), envelope);
        switch (outcome) {
            case STORED -> sendJson(ex, 200, new Models.RelayResult("STORED_OFFLINE", null, "已端到端加密暂存云端邮局"));
            case DUPLICATE -> sendJson(ex, 200, new Models.RelayResult("STORED_OFFLINE", null, "信件已在云端队列中"));
            case ALREADY_BURNED -> sendJson(ex, 409, new Models.RelayResult("UNAVAILABLE", null, "该信件已签收完成，拒绝重复投递"));
            case PAIR_QUEUE_FULL -> sendJson(ex, 429, new Models.RelayResult("UNAVAILABLE", null,
                    "发给该伙伴的未签收信件已达上限（" + config.maxPairQueue + " 封）"));
            case QUEUE_FULL -> sendJson(ex, 429, new Models.RelayResult("UNAVAILABLE", null, "收件人云端暂存队列已满"));
            case FRIENDS_ONLY -> sendJson(ex, 403, new Models.RelayResult("UNAVAILABLE", null, "对方仅接收好友的云端来信"));
        }
    }

    private void handleCancelMail(HttpExchange ex, String rawLetterId, String clientIp) throws IOException, SQLException {
        UUID letterId = parseUuid(rawLetterId, "letterId");
        Map<String, String> query = parseQuery(ex.getRequestURI().getRawQuery());
        UUID senderId = parseUuid(query.get("sender"), "sender");
        if (!enforceAccountAuth(ex, senderId.toString())) return;
        if (!enforceDeviceSession(ex, senderId.toString(), clientIp, false)) return;

        boolean deleted = store.cancelMail(letterId, senderId);
        if (!deleted) {
            sendError(ex, 404, "未找到可撤回的暂存信件（可能已被签收）");
            return;
        }
        sendJson(ex, 200, Map.of("ok", true, "deleted", true));
    }

    private void handleAckMail(HttpExchange ex, String rawLetterId, String clientIp) throws IOException, SQLException {
        UUID letterId = parseUuid(rawLetterId, "letterId");
        Models.AckReq req = readJson(ex, Models.AckReq.class);
        if (req == null) { sendError(ex, 400, "请求体为空"); return; }
        UUID recipientId = parseUuid(req.recipientId(), "recipientId");
        if (!enforceAccountAuth(ex, recipientId.toString())) return;
        if (!enforceDeviceSession(ex, recipientId.toString(), clientIp, false)) return;
        if (req.encryptedReceipt() == null || req.encryptedReceipt().isBlank() || req.encryptedReceipt().length() > 4096) {
            sendError(ex, 400, "加密回执无效");
            return;
        }
        boolean burned = store.ackAndBurnMail(letterId, recipientId, req.encryptedReceipt());
        sendJson(ex, 200, Map.of("ok", true, "burned", burned));
    }

    private void handleSync(HttpExchange ex, String clientIp) throws IOException, SQLException {
        Map<String, String> query = parseQuery(ex.getRequestURI().getRawQuery());
        UUID accountId = parseUuid(query.get("account"), "account");
        if (!enforceAccountAuth(ex, accountId.toString())) return;
        if (!enforceDeviceSession(ex, accountId.toString(), clientIp, false)) return;

        int appVersion = 0;
        String verRaw = query.get("appVersion");
        if (verRaw != null && !verRaw.isBlank()) {
            try { appVersion = Math.max(0, Integer.parseInt(verRaw)); } catch (NumberFormatException ignored) {}
        }

        Set<String> ackReceipts = new HashSet<>();
        String ackRaw = query.get("ackReceipts");
        if (ackRaw != null && !ackRaw.isBlank()) {
            for (String part : ackRaw.split(",")) {
                String trimmed = part.trim();
                if (!trimmed.isEmpty()) ackReceipts.add(trimmed);
            }
        }

        Models.SyncPayload payload = store.buildSyncPayload(accountId, appVersion, ackReceipts);
        sendJson(ex, 200, payload);
    }

    private void handleDownloadUpdate(HttpExchange ex, String rawVersion) throws IOException, SQLException {
        int version;
        try {
            version = Integer.parseInt(rawVersion);
        } catch (NumberFormatException e) {
            sendError(ex, 400, "版本号无效");
            return;
        }
        Models.ReleaseRow release = store.findRelease(version);
        Path file = store.releaseFilePath(version);
        if (release == null || file == null) {
            sendError(ex, 404, "未找到该版本的 .pup 更新包");
            return;
        }
        byte[] bytes = Files.readAllBytes(file);
        ex.getResponseHeaders().set("Content-Type", "application/octet-stream");
        ex.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"APP-v" + version + ".pup\"");
        ex.getResponseHeaders().set("X-Content-SHA256", release.sha256());
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    private void handlePetdexPngProxy(HttpExchange ex) throws IOException {
        Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
        String url = q.getOrDefault("url", "").trim();
        boolean thumb = "1".equals(q.get("thumb"));
        // Strict allowlist: ONLY proxy official Petdex sprite assets (zero SSRF risk)
        if (!url.startsWith("https://assets.petdex.dev/") || url.length() > 300 || url.contains("..")) {
            sendError(ex, 400, "仅允许转换 https://assets.petdex.dev/ 下的宠物图片");
            return;
        }
        Path cacheDir = Files.createDirectories(config.dataDir.resolve("petdex-proxy-cache"));
        String key = Integer.toHexString(url.hashCode()) + (thumb ? "-th.png" : "-full.png");
        Path cached = cacheDir.resolve(key);
        if (!Files.isRegularFile(cached) || Files.size(cached) == 0) {
            Path tmpIn = Files.createTempFile(cacheDir, "in-", ".webp");
            Path tmpOut = Files.createTempFile(cacheDir, "out-", ".png");
            try {
                var client = java.net.http.HttpClient.newBuilder()
                        .connectTimeout(java.time.Duration.ofSeconds(6))
                        .followRedirects(java.net.http.HttpClient.Redirect.NORMAL).build();
                var req = java.net.http.HttpRequest.newBuilder(java.net.URI.create(url))
                        .timeout(java.time.Duration.ofSeconds(20)).GET().build();
                var res = client.send(req, java.net.http.HttpResponse.BodyHandlers.ofByteArray());
                if (res.statusCode() < 200 || res.statusCode() >= 300 || res.body().length == 0 || res.body().length > 10 * 1024 * 1024) {
                    sendError(ex, 502, "拉取 Petdex 图片失败");
                    return;
                }
                Files.write(tmpIn, res.body());
                String py = thumb
                        ? "import sys; from PIL import Image; im=Image.open(sys.argv[1]).convert('RGBA'); w,h=im.size; c=max(1,round(w/192)); r=max(1,round(h/208)); cell=im.crop((0,0,w//c,h//r)); cell.thumbnail((124,124), Image.LANCZOS); cell.save(sys.argv[2],'PNG')"
                        : "import sys; from PIL import Image; Image.open(sys.argv[1]).convert('RGBA').save(sys.argv[2],'PNG')";
                Process proc = new ProcessBuilder("python3", "-c", py, tmpIn.toString(), tmpOut.toString())
                        .redirectErrorStream(true).start();
                if (proc.waitFor() != 0 || Files.size(tmpOut) == 0) {
                    sendError(ex, 500, "图片格式转换失败");
                    return;
                }
                Files.move(tmpOut, cached, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                sendError(ex, 500, "转换被中断");
                return;
            } finally {
                Files.deleteIfExists(tmpIn);
                Files.deleteIfExists(tmpOut);
            }
        }
        ex.getResponseHeaders().set("Cache-Control", "public, max-age=604800");
        sendBytes(ex, 200, "image/png", Files.readAllBytes(cached));
    }

    private synchronized List<Map<String, Object>> loadPetdexManifest() throws IOException {
        long now = System.currentTimeMillis();
        if (petdexCatalogCache != null && !petdexCatalogCache.isEmpty() && now - petdexCatalogFetchedAt < 30 * 60_000L) {
            return petdexCatalogCache;
        }
        try {
            var client = java.net.http.HttpClient.newBuilder()
                    .connectTimeout(java.time.Duration.ofSeconds(8))
                    .followRedirects(java.net.http.HttpClient.Redirect.NORMAL).build();
            var req = java.net.http.HttpRequest.newBuilder(java.net.URI.create("https://petdex.dev/api/manifest"))
                    .header("User-Agent", "DeskPup-Relay/" + SERVER_VERSION)
                    .timeout(java.time.Duration.ofSeconds(20)).GET().build();
            var res = client.send(req, java.net.http.HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                throw new IOException("manifest HTTP " + res.statusCode());
            }
            com.google.gson.JsonElement root = com.google.gson.JsonParser.parseString(res.body());
            com.google.gson.JsonArray arr = root.isJsonObject() && root.getAsJsonObject().has("pets")
                    ? root.getAsJsonObject().getAsJsonArray("pets")
                    : (root.isJsonArray() ? root.getAsJsonArray() : new com.google.gson.JsonArray());
            List<Map<String, Object>> list = new ArrayList<>(arr.size());
            for (com.google.gson.JsonElement el : arr) {
                if (!el.isJsonObject()) continue;
                var o = el.getAsJsonObject();
                String slug = o.has("slug") && !o.get("slug").isJsonNull() ? o.get("slug").getAsString().trim() : "";
                String sprite = o.has("spritesheetUrl") && !o.get("spritesheetUrl").isJsonNull() ? o.get("spritesheetUrl").getAsString().trim() : "";
                if (slug.isEmpty() || !sprite.startsWith("https://assets.petdex.dev/")) continue;
                String name = o.has("displayName") && !o.get("displayName").isJsonNull() ? o.get("displayName").getAsString().trim() : slug;
                String by = o.has("submittedBy") && !o.get("submittedBy").isJsonNull() ? o.get("submittedBy").getAsString().trim() : "";
                String kind = o.has("kind") && !o.get("kind").isJsonNull() ? o.get("kind").getAsString().trim() : "";
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("slug", slug);
                item.put("displayName", name.isEmpty() ? slug : name);
                item.put("submittedBy", by);
                item.put("kind", kind);
                item.put("spritesheetUrl", sprite);
                list.add(item);
            }
            if (!list.isEmpty()) {
                petdexCatalogCache = List.copyOf(list);
                petdexCatalogFetchedAt = now;
            }
            return petdexCatalogCache == null ? List.of() : petdexCatalogCache;
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", ie);
        }
    }

    private void handlePetdexCatalog(HttpExchange ex) throws IOException {
        Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
        String mode = q.getOrDefault("mode", "popular").trim().toLowerCase(Locale.ROOT);
        String rawQuery = q.getOrDefault("q", "").trim();
        int offset = Math.max(0, parseIntSafe(q.get("offset"), 0));
        int limit = Math.max(1, Math.min(48, parseIntSafe(q.get("limit"), 12)));

        List<Map<String, Object>> all;
        try {
            all = loadPetdexManifest();
        } catch (IOException err) {
            sendError(ex, 502, "暂时无法连接 Petdex 社区图鉴：" + err.getMessage());
            return;
        }

        List<Map<String, Object>> ordered;
        if (!rawQuery.isEmpty() || "search".equals(mode)) {
            String needle = rawQuery.toLowerCase(Locale.ROOT);
            int idx = needle.indexOf("/pets/");
            if (idx >= 0) needle = needle.substring(idx + 6).replaceAll("[/?#].*$", "").trim();
            needle = needle.replace("npx petdex@latest install", "").trim();
            List<Map<String, Object>> exact = new ArrayList<>();
            List<Map<String, Object>> prefix = new ArrayList<>();
            List<Map<String, Object>> contains = new ArrayList<>();
            for (var item : all) {
                String s = String.valueOf(item.get("slug")).toLowerCase(Locale.ROOT);
                String n = String.valueOf(item.get("displayName")).toLowerCase(Locale.ROOT);
                String b = String.valueOf(item.get("submittedBy")).toLowerCase(Locale.ROOT);
                if (s.equals(needle) || n.equals(needle)) exact.add(item);
                else if (s.startsWith(needle) || n.startsWith(needle)) prefix.add(item);
                else if (s.contains(needle) || n.contains(needle) || b.contains(needle)) contains.add(item);
            }
            ordered = new ArrayList<>(exact.size() + prefix.size() + contains.size());
            ordered.addAll(exact);
            ordered.addAll(prefix);
            ordered.addAll(contains);
        } else if ("newest".equals(mode)) {
            ordered = new ArrayList<>(all);
            Collections.reverse(ordered);
        } else if ("random".equals(mode)) {
            ordered = new ArrayList<>(all);
            Collections.shuffle(ordered, new Random());
        } else {
            List<String> featured = List.of("lulu-capybara-2", "eve", "wall-e", "tiko", "totoro", "kirby", "shiba-4", "yueya-moon-fox", "cat", "ghost", "frog", "slime");
            Map<String, Map<String, Object>> bySlug = new HashMap<>();
            for (var item : all) bySlug.put(String.valueOf(item.get("slug")), item);
            ordered = new ArrayList<>(all.size());
            Set<String> picked = new HashSet<>();
            for (String fs : featured) {
                var hit = bySlug.get(fs);
                if (hit != null && picked.add(fs)) ordered.add(hit);
            }
            for (var item : all) {
                if (picked.add(String.valueOf(item.get("slug")))) ordered.add(item);
            }
        }

        int total = ordered.size();
        int from = Math.min(offset, total);
        int to = Math.min(from + limit, total);
        List<Map<String, Object>> slice = ordered.subList(from, to);
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("total", total);
        resp.put("catalogTotal", all.size());
        resp.put("offset", from);
        resp.put("hasMore", "random".equals(mode) || to < total);
        resp.put("items", slice);
        sendJson(ex, 200, resp);
    }

    private void handlePetdexPackDownload(HttpExchange ex) throws IOException {
        Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
        String slug = q.getOrDefault("slug", "").trim();
        if (slug.isEmpty() || !slug.matches("[a-zA-Z0-9._-]{1,80}")) {
            sendError(ex, 400, "无效的宠物 ID");
            return;
        }
        List<Map<String, Object>> all;
        try {
            all = loadPetdexManifest();
        } catch (IOException err) {
            sendError(ex, 502, "暂时无法连接 Petdex 社区图鉴");
            return;
        }
        Map<String, Object> target = null;
        for (var item : all) {
            if (slug.equals(item.get("slug"))) { target = item; break; }
        }
        if (target == null) {
            sendError(ex, 404, "未找到该宠物：" + slug);
            return;
        }
        String spriteUrl = String.valueOf(target.get("spritesheetUrl"));
        String displayName = String.valueOf(target.get("displayName"));
        String submittedBy = String.valueOf(target.getOrDefault("submittedBy", ""));
        String safeSlug = slug.replaceAll("[^a-zA-Z0-9._-]", "-");

        Path packCacheDir = Files.createDirectories(config.dataDir.resolve("petdex-pack-cache"));
        Path zipFile = packCacheDir.resolve(safeSlug + ".pet.zip");
        if (!Files.isRegularFile(zipFile) || Files.size(zipFile) == 0) {
            Path tmpIn = Files.createTempFile(packCacheDir, "in-", ".webp");
            Path tmpPng = Files.createTempFile(packCacheDir, "out-", ".png");
            Path tmpZip = Files.createTempFile(packCacheDir, "pkg-", ".zip");
            try {
                var client = java.net.http.HttpClient.newBuilder()
                        .connectTimeout(java.time.Duration.ofSeconds(8))
                        .followRedirects(java.net.http.HttpClient.Redirect.NORMAL).build();
                var req = java.net.http.HttpRequest.newBuilder(java.net.URI.create(spriteUrl))
                        .timeout(java.time.Duration.ofSeconds(25)).GET().build();
                var res = client.send(req, java.net.http.HttpResponse.BodyHandlers.ofByteArray());
                if (res.statusCode() < 200 || res.statusCode() >= 300 || res.body().length == 0 || res.body().length > 12 * 1024 * 1024) {
                    sendError(ex, 502, "下载宠物原图失败");
                    return;
                }
                Files.write(tmpIn, res.body());
                String py = "import sys; from PIL import Image; Image.open(sys.argv[1]).convert('RGBA').save(sys.argv[2],'PNG')";
                Process proc = new ProcessBuilder("python3", "-c", py, tmpIn.toString(), tmpPng.toString())
                        .redirectErrorStream(true).start();
                if (proc.waitFor() != 0 || Files.size(tmpPng) == 0) {
                    sendError(ex, 500, "转换离线 PNG 失败");
                    return;
                }
                Map<String, Object> meta = new LinkedHashMap<>();
                meta.put("slug", safeSlug);
                meta.put("displayName", displayName);
                meta.put("description", submittedBy.isEmpty() ? "来自 Petdex 社区的离线宠物包。" : "来自 Petdex 社区创作者 " + submittedBy + "。");
                meta.put("spritesheetPath", "spritesheet.png");
                meta.put("source", "petdex.dev");
                byte[] metaBytes = gson.toJson(meta).getBytes(StandardCharsets.UTF_8);
                byte[] pngBytes = Files.readAllBytes(tmpPng);

                try (var zos = new java.util.zip.ZipOutputStream(Files.newOutputStream(tmpZip))) {
                    zos.putNextEntry(new java.util.zip.ZipEntry("pet.json"));
                    zos.write(metaBytes);
                    zos.closeEntry();
                    zos.putNextEntry(new java.util.zip.ZipEntry("spritesheet.png"));
                    zos.write(pngBytes);
                    zos.closeEntry();
                }
                Files.move(tmpZip, zipFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                sendError(ex, 500, "打包被中断");
                return;
            } finally {
                Files.deleteIfExists(tmpIn);
                Files.deleteIfExists(tmpPng);
                Files.deleteIfExists(tmpZip);
            }
        }
        ex.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"DeskPup-Pet-" + safeSlug + ".pet.zip\"");
        ex.getResponseHeaders().set("Cache-Control", "public, max-age=86400");
        sendBytes(ex, 200, "application/zip", Files.readAllBytes(zipFile));
    }

    private static int parseIntSafe(String raw, int fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try { return Integer.parseInt(raw.trim()); } catch (NumberFormatException e) { return fallback; }
    }

    private void handlePublicDownload(HttpExchange ex, String rawPlatform) throws IOException, SQLException {
        String platform = normalizePlatform(rawPlatform);
        if (platform == null) {
            sendError(ex, 404, "未找到对应平台的安装包");
            return;
        }
        Models.DownloadRow row = store.findDownload(platform);
        if (row == null) {
            sendError(ex, 404, "该平台暂未上传安装包");
            return;
        }
        Path file = store.downloadFilePath(platform);
        store.recordDownloadHit(platform);
        if (file != null) {
            long len = Files.size(file);
            ex.getResponseHeaders().set("Content-Type", "application/octet-stream");
            ex.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"" + row.fileName() + "\"");
            if (row.sha256() != null && !row.sha256().isBlank()) {
                ex.getResponseHeaders().set("X-Content-SHA256", row.sha256());
            }
            ex.sendResponseHeaders(200, len);
            try (InputStream in = Files.newInputStream(file); OutputStream out = ex.getResponseBody()) {
                in.transferTo(out);
            }
            return;
        }
        if (row.downloadUrl() != null && (row.downloadUrl().startsWith("http://") || row.downloadUrl().startsWith("https://"))) {
            ex.getResponseHeaders().set("Location", row.downloadUrl());
            ex.sendResponseHeaders(302, -1);
            return;
        }
        sendError(ex, 404, "下载文件不存在");
    }

    private void handleSubmitFeedback(HttpExchange ex, String clientIp) throws IOException, SQLException {
        if (!feedbackLimiter.allow("fb-ip:" + clientIp)) {
            ex.getResponseHeaders().set("Retry-After", "600");
            sendError(ex, 429, "吐槽提交过于频繁，请稍后再试～");
            return;
        }
        Models.FeedbackReq req = readJson(ex, Models.FeedbackReq.class);
        if (req == null || req.content() == null || req.content().isBlank()) {
            sendError(ex, 400, "吐槽内容不能为空哦");
            return;
        }
        if (req.content().strip().length() > 2000) {
            sendError(ex, 400, "吐槽内容最多 2000 字");
            return;
        }
        Models.FeedbackRow saved = store.createFeedback(
                req.accountId(), req.petName(), req.appVersion(), req.osName(),
                req.category(), req.content(), req.contact(), clientIp);
        sendJson(ex, 200, Map.of(
                "ok", true,
                "id", saved.id(),
                "message", "收到你的吐槽啦，管理员已经放进小本本！"
        ));
    }

    // ==================== Admin /api/admin/* Handlers ====================

    private void handleAdminRoutes(HttpExchange ex, String method, String path, String clientIp)
            throws IOException, SQLException {
        if ("POST".equals(method) && "/api/admin/login".equals(path)) {
            if (!adminLoginLimiter.allow("admin-login:" + clientIp)) {
                sendError(ex, 429, "管理员登录尝试过于频繁，请 1 分钟后再试");
                return;
            }
            @SuppressWarnings("unchecked")
            Map<String, String> body = readJson(ex, Map.class);
            String token = body == null ? null : body.get("token");
            if (!auth.verifyAdminToken(token)) {
                sendError(ex, 401, "管理员口令错误");
                return;
            }
            ex.getResponseHeaders().add("Set-Cookie",
                    "dp_admin=" + token + "; Path=/; HttpOnly; SameSite=Strict; Max-Age=86400");
            sendJson(ex, 200, Map.of("ok", true));
            return;
        }

        if ("POST".equals(method) && "/api/admin/logout".equals(path)) {
            ex.getResponseHeaders().add("Set-Cookie",
                    "dp_admin=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0");
            sendJson(ex, 200, Map.of("ok", true));
            return;
        }

        if (!isAdminAuthenticated(ex)) {
            sendError(ex, 401, "需要管理员权限");
            return;
        }

        if ("GET".equals(method) && "/api/admin/overview".equals(path)) {
            sendJson(ex, 200, store.overviewSnapshot(SERVER_VERSION, auth.serverPublicKeyText()));
            return;
        }
        if ("GET".equals(method) && "/api/admin/accounts".equals(path)) {
            sendJson(ex, 200, store.listAdminAccounts());
            return;
        }
        if ("POST".equals(method) && path.startsWith("/api/admin/accounts/") && path.endsWith("/privacy")) {
            String uuid = path.substring("/api/admin/accounts/".length(), path.length() - "/privacy".length());
            Models.PrivacyReq req = readJson(ex, Models.PrivacyReq.class);
            boolean ok = store.updatePrivacy(parseUuid(uuid, "accountId").toString(),
                    req == null ? null : req.discoverable(),
                    req == null ? null : req.friendsOnlyMail());
            if (!ok) { sendError(ex, 404, "账号不存在"); return; }
            sendJson(ex, 200, Map.of("ok", true));
            return;
        }
        if ("DELETE".equals(method) && path.startsWith("/api/admin/accounts/")) {
            String uuid = path.substring("/api/admin/accounts/".length());
            boolean deleted = store.deleteAccount(parseUuid(uuid, "accountId").toString());
            if (!deleted) { sendError(ex, 404, "账号不存在"); return; }
            sendJson(ex, 200, Map.of("ok", true));
            return;
        }
        if ("GET".equals(method) && "/api/admin/mail-queue".equals(path)) {
            sendJson(ex, 200, store.listMailQueueBuckets());
            return;
        }
        if ("GET".equals(method) && "/api/admin/mail-pairs".equals(path)) {
            sendJson(ex, 200, store.listMailPairBuckets());
            return;
        }
        if ("DELETE".equals(method) && "/api/admin/mail-pairs".equals(path)) {
            Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
            UUID senderId = parseUuid(q.get("sender"), "sender");
            UUID recipientId = parseUuid(q.get("recipient"), "recipient");
            int deleted = store.deleteMailPairQueue(senderId.toString(), recipientId.toString());
            sendJson(ex, 200, Map.of("ok", true, "deleted", deleted));
            return;
        }
        if ("GET".equals(method) && "/api/admin/releases".equals(path)) {
            sendJson(ex, 200, store.listReleases());
            return;
        }
        if ("POST".equals(method) && "/api/admin/releases/upload".equals(path)) {
            handleAdminUploadRelease(ex);
            return;
        }
        if ("POST".equals(method) && path.startsWith("/api/admin/releases/") && path.endsWith("/toggle")) {
            String verStr = path.substring("/api/admin/releases/".length(), path.length() - "/toggle".length());
            int ver = Integer.parseInt(verStr);
            @SuppressWarnings("unchecked")
            Map<String, Object> body = readJson(ex, Map.class);
            boolean active = body != null && Boolean.TRUE.equals(body.get("active"));
            if (!store.setReleaseActive(ver, active)) { sendError(ex, 404, "版本不存在"); return; }
            sendJson(ex, 200, Map.of("ok", true, "active", active));
            return;
        }
        if ("DELETE".equals(method) && path.startsWith("/api/admin/releases/")) {
            int ver = Integer.parseInt(path.substring("/api/admin/releases/".length()));
            if (!store.deleteRelease(ver)) { sendError(ex, 404, "版本不存在"); return; }
            sendJson(ex, 200, Map.of("ok", true));
            return;
        }
        if ("GET".equals(method) && "/api/admin/audit".equals(path)) {
            sendJson(ex, 200, store.listAuditLogs(80));
            return;
        }
        if ("POST".equals(method) && "/api/admin/audit/clear".equals(path)) {
            int cleared = store.clearAuditLogs();
            sendJson(ex, 200, Map.of("ok", true, "cleared", cleared));
            return;
        }
        if ("POST".equals(method) && "/api/admin/purge".equals(path)) {
            int expired = store.purgeExpired();
            sendJson(ex, 200, Map.of("ok", true, "purgedExpiredMail", expired));
            return;
        }
        if ("POST".equals(method) && "/api/admin/storage/compact".equals(path)) {
            sendJson(ex, 200, store.compactStorage());
            return;
        }
        if ("GET".equals(method) && "/api/admin/downloads".equals(path)) {
            sendJson(ex, 200, store.listDownloads());
            return;
        }
        if ("POST".equals(method) && "/api/admin/downloads/upload".equals(path)) {
            handleAdminUploadDownload(ex);
            return;
        }
        if ("POST".equals(method) && "/api/admin/downloads/link".equals(path)) {
            handleAdminLinkDownload(ex);
            return;
        }
        if ("DELETE".equals(method) && path.startsWith("/api/admin/downloads/")) {
            String platform = normalizePlatform(path.substring("/api/admin/downloads/".length()));
            if (platform == null || !store.deleteDownload(platform)) {
                sendError(ex, 404, "未找到该平台下载包");
                return;
            }
            sendJson(ex, 200, Map.of("ok", true));
            return;
        }
        if ("GET".equals(method) && "/api/admin/feedback".equals(path)) {
            Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
            sendJson(ex, 200, store.listFeedbacks(q.getOrDefault("status", "ALL"), 200));
            return;
        }
        if ("POST".equals(method) && path.startsWith("/api/admin/feedback/")) {
            long id = Long.parseLong(path.substring("/api/admin/feedback/".length()));
            Models.FeedbackUpdateReq req = readJson(ex, Models.FeedbackUpdateReq.class);
            boolean ok = store.updateFeedback(id,
                    req == null ? "REVIEWED" : req.status(),
                    req == null ? "" : req.adminNote());
            if (!ok) { sendError(ex, 404, "吐槽记录不存在"); return; }
            sendJson(ex, 200, Map.of("ok", true));
            return;
        }
        if ("DELETE".equals(method) && path.startsWith("/api/admin/feedback/")) {
            long id = Long.parseLong(path.substring("/api/admin/feedback/".length()));
            if (!store.deleteFeedback(id)) { sendError(ex, 404, "吐槽记录不存在"); return; }
            sendJson(ex, 200, Map.of("ok", true));
            return;
        }

        sendError(ex, 404, "未知管理接口：" + path);
    }

    private void handleAdminUploadRelease(HttpExchange ex) throws IOException, SQLException {
        Models.StorageSnapshot disk = store.storageSnapshot();
        if ("PROTECT".equals(disk.level())) {
            sendError(ex, 507, "磁盘占用已达保护水位（" + disk.diskUsagePercent() + "%），请先清理旧版本或释放磁盘后再上传");
            return;
        }
        byte[] wire = readBoundedBytes(ex.getRequestBody(), PupVerifier.MAX_WIRE_BYTES);
        PupVerifier.VerifiedBundle verified;
        try {
            verified = pupVerifier.verifyAppBundle(wire);
        } catch (GeneralSecurityException | IOException invalid) {
            sendError(ex, 400, "预检失败（已拦截，未入库）：" + invalid.getMessage());
            return;
        }

        String defaultLabel = verified.implVersion().isBlank() ? "v" + verified.version() : "v" + verified.implVersion();
        String label = decodeHeader(ex, "X-Release-Label", defaultLabel);
        String changelog = decodeHeader(ex, "X-Release-Changelog", "服务端预检通过的新版本更新");
        String customUrl = decodeHeader(ex, "X-Download-Url", "");

        String fileName = "APP-v" + verified.version() + ".pup";
        Path target = config.releasesDir.resolve(fileName);
        Path tmp = Files.createTempFile(config.releasesDir, "upload-", ".tmp");
        try {
            Files.write(tmp, wire);
            Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }

        int currentHighest = store.highestActiveReleaseVersion();
        String downloadUrl = customUrl.isBlank() ? "/api/v1/updates/" + verified.version() + ".pup" : customUrl;
        // Stage as active=false so admin reviews pre-flight report before pushing to live pets!
        Models.ReleaseRow row = store.saveStagedRelease(
                verified.version(), label, changelog, fileName, downloadUrl,
                verified.sha256(), verified.wireSize(), verified.implVersion(), verified.jarEntries());

        Map<String, Object> checkReport = new LinkedHashMap<>();
        checkReport.put("passed", true);
        checkReport.put("signatureValid", verified.signatureValid());
        checkReport.put("mainClass", verified.mainClass());
        checkReport.put("implVersion", verified.implVersion());
        checkReport.put("jarEntries", verified.jarEntries());
        checkReport.put("version", verified.version());
        checkReport.put("sha256", verified.sha256());
        checkReport.put("wireSize", verified.wireSize());
        checkReport.put("currentHighestActive", currentHighest);
        checkReport.put("higherThanActive", verified.version() > currentHighest);

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("ok", true);
        resp.put("staged", true);
        resp.put("release", row);
        resp.put("check", checkReport);
        sendJson(ex, 200, resp);
    }

    private void handleAdminUploadDownload(HttpExchange ex) throws IOException, SQLException {
        Models.StorageSnapshot disk = store.storageSnapshot();
        if ("PROTECT".equals(disk.level())) {
            sendError(ex, 507, "磁盘占用已达保护水位，请先清理空间后再上传安装包");
            return;
        }
        String platform = normalizePlatform(decodeHeader(ex, "X-Platform", ""));
        if (platform == null) {
            sendError(ex, 400, "无效的平台类型（支持 windows / macos / linux / jar）");
            return;
        }
        String rawName = decodeHeader(ex, "X-File-Name", "DeskPup-" + platform);
        String safeFileName = rawName.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (safeFileName.isBlank() || safeFileName.startsWith(".")) safeFileName = "DeskPup-" + platform + ".bin";
        String storedName = platform + "-" + safeFileName;
        String displayName = decodeHeader(ex, "X-Display-Name", defaultPlatformLabel(platform));
        String version = decodeHeader(ex, "X-Version", "v0.1.27");
        String notes = decodeHeader(ex, "X-Notes", "");

        Path tmp = Files.createTempFile(config.downloadsDir, "dl-", ".tmp");
        long total = 0L;
        String sha256;
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            try (InputStream in = ex.getRequestBody(); OutputStream out = Files.newOutputStream(tmp)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) != -1) {
                    total += n;
                    if (total > MAX_INSTALLER_BYTES) {
                        throw new IllegalArgumentException("安装包超出最大限制（160 MiB）");
                    }
                    digest.update(buf, 0, n);
                    out.write(buf, 0, n);
                }
            }
            if (total == 0) {
                sendError(ex, 400, "上传的文件为空");
                return;
            }
            sha256 = java.util.HexFormat.of().formatHex(digest.digest());
            Path target = config.downloadsDir.resolve(storedName);
            Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        } finally {
            Files.deleteIfExists(tmp);
        }

        String downloadUrl = "/downloads/" + platform + "/" + storedName;
        Models.DownloadRow saved = store.saveDownload(platform, displayName, version, storedName, downloadUrl, sha256, total, notes);
        sendJson(ex, 200, saved);
    }

    private void handleAdminLinkDownload(HttpExchange ex) throws IOException, SQLException {
        Models.DownloadLinkReq req = readJson(ex, Models.DownloadLinkReq.class);
        if (req == null) { sendError(ex, 400, "请求体为空"); return; }
        String platform = normalizePlatform(req.platform());
        if (platform == null) { sendError(ex, 400, "无效的平台类型（支持 windows / macos / linux / jar）"); return; }
        String url = req.downloadUrl() == null ? "" : req.downloadUrl().trim();
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            sendError(ex, 400, "外部下载地址必须以 http:// 或 https:// 开头");
            return;
        }
        String displayName = (req.displayName() == null || req.displayName().isBlank())
                ? defaultPlatformLabel(platform) : req.displayName().trim();
        String version = (req.version() == null || req.version().isBlank()) ? "latest" : req.version().trim();
        Models.DownloadRow saved = store.saveDownload(
                platform, displayName, version, "", url,
                req.sha256() == null ? "" : req.sha256().trim(), 0L,
                req.notes() == null ? "" : req.notes().trim());
        sendJson(ex, 200, saved);
    }

    private static String normalizePlatform(String raw) {
        if (raw == null) return null;
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "windows", "win" -> "windows";
            case "macos", "mac", "darwin" -> "macos";
            case "linux", "ubuntu", "debian" -> "linux";
            case "jar", "universal" -> "jar";
            default -> null;
        };
    }

    private static String defaultPlatformLabel(String platform) {
        return switch (platform) {
            case "windows" -> "Windows x64 安装包 (.exe)";
            case "macos" -> "macOS Apple Silicon (.dmg)";
            case "linux" -> "Linux Ubuntu/Debian (.deb)";
            case "jar" -> "跨平台通用包 (.jar)";
            default -> platform;
        };
    }

    // ==================== Auth & Utility Helpers ====================

    private boolean enforceAccountAuth(HttpExchange ex, String targetAccountId) throws IOException {
        String authHeader = ex.getRequestHeaders().getFirst("Authorization");
        if (authHeader != null && authHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
            String token = authHeader.substring(7).trim();
            String tokenAccount = auth.verifyBearerToken(token);
            if (tokenAccount == null || !tokenAccount.equals(targetAccountId)) {
                sendError(ex, 401, "Bearer Token 无效、已过期或与账号 ID 不匹配");
                return false;
            }
            return true;
        }
        if (config.authMode == RelayConfig.AuthMode.STRICT) {
            sendError(ex, 401, "当前服务器已开启严格鉴权模式，请先通过 /api/v1/auth/challenge 获取 Bearer Token");
            return false;
        }
        return true;
    }

    private boolean enforceDeviceSession(
            HttpExchange ex, String accountId, String clientIp, boolean allowTakeoverHeader) throws IOException, SQLException {
        String deviceId = ex.getRequestHeaders().getFirst("X-Device-Id");
        boolean forceTakeover = allowTakeoverHeader
                && "true".equalsIgnoreCase(String.valueOf(ex.getRequestHeaders().getFirst("X-Session-Takeover")).trim());
        RelayStore.SessionOutcome outcome = store.verifyOrClaimSession(accountId, deviceId, clientIp, forceTakeover);
        if (outcome == RelayStore.SessionOutcome.REPLACED) {
            sendJson(ex, 409, Map.of(
                    "code", "SESSION_REPLACED",
                    "error", "该账号已在另一台设备接管云端联机，本机云端已自动暂停（单机玩法不受影响）",
                    "status", 409
            ));
            return false;
        }
        recordRequestTelemetry(ex, accountId, clientIp);
        return true;
    }

    private void recordRequestTelemetry(HttpExchange ex, String accountId, String clientIp) throws SQLException {
        String os = ex.getRequestHeaders().getFirst("X-Device-OS");
        String arch = ex.getRequestHeaders().getFirst("X-Device-Arch");
        String lang = ex.getRequestHeaders().getFirst("X-Client-Lang");
        String ver = ex.getRequestHeaders().getFirst("X-Client-Version");
        String region = ex.getRequestHeaders().getFirst("CF-IPCountry");
        if ((region == null || region.isBlank()) && clientIp != null
                && (clientIp.startsWith("127.") || clientIp.startsWith("192.168.") || clientIp.startsWith("10."))) {
            region = "LAN";
        }
        store.updateDeviceTelemetry(accountId, os, arch, lang, ver, region);
    }

    private boolean isAdminAuthenticated(HttpExchange ex) {
        String headerToken = ex.getRequestHeaders().getFirst("X-Admin-Token");
        if (headerToken != null && auth.verifyAdminToken(headerToken.trim())) return true;
        String authHeader = ex.getRequestHeaders().getFirst("Authorization");
        if (authHeader != null && authHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
            if (auth.verifyAdminToken(authHeader.substring(7).trim())) return true;
        }
        List<String> cookies = ex.getRequestHeaders().get("Cookie");
        if (cookies != null) {
            for (String line : cookies) {
                for (String part : line.split(";")) {
                    String trimmed = part.trim();
                    if (trimmed.startsWith("dp_admin=")) {
                        if (auth.verifyAdminToken(trimmed.substring("dp_admin=".length()))) return true;
                    }
                }
            }
        }
        return false;
    }

    private <T> T readJson(HttpExchange ex, Class<T> type) throws IOException {
        byte[] raw = readBoundedBytes(ex.getRequestBody(), MAX_JSON_BYTES);
        if (raw.length == 0) return null;
        return gson.fromJson(new String(raw, StandardCharsets.UTF_8), type);
    }

    private static byte[] readBoundedBytes(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int total = 0;
        int n;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > maxBytes) {
                throw new IllegalArgumentException("请求体超过大小限制（" + maxBytes + " 字节）");
            }
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private void sendJson(HttpExchange ex, int status, Object payload) throws IOException {
        byte[] bytes = gson.toJson(payload).getBytes(StandardCharsets.UTF_8);
        sendBytes(ex, status, "application/json; charset=utf-8", bytes);
    }

    private void sendError(HttpExchange ex, int status, String message) throws IOException {
        sendJson(ex, status, Map.of("error", message == null ? "请求失败" : message, "status", status));
    }

    private void sendBytes(HttpExchange ex, int status, String contentType, byte[] body) throws IOException {
        ex.getResponseHeaders().set("Content-Type", contentType);
        ex.sendResponseHeaders(status, body.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(body);
        }
    }

    private static void addSecurityHeaders(HttpExchange ex) {
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        ex.getResponseHeaders().set("X-Frame-Options", "DENY");
        ex.getResponseHeaders().set("Referrer-Policy", "no-referrer");
    }

    private static UUID parseUuid(String raw, String fieldName) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("缺少 " + fieldName);
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(fieldName + " 不是合法的 UUID");
        }
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> map = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) return map;
        for (String pair : rawQuery.split("&")) {
            int eq = pair.indexOf('=');
            if (eq < 0) {
                map.put(URLDecoder.decode(pair, StandardCharsets.UTF_8), "");
            } else {
                String k = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8);
                String v = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
                map.put(k, v);
            }
        }
        return map;
    }

    private static String decodeHeader(HttpExchange ex, String name, String fallback) {
        String val = ex.getRequestHeaders().getFirst(name);
        if (val == null || val.isBlank()) return fallback;
        try {
            String decoded = URLDecoder.decode(val, StandardCharsets.UTF_8).trim();
            return decoded.isEmpty() ? fallback : decoded;
        } catch (IllegalArgumentException e) {
            return val.trim();
        }
    }

    private static String clientIp(HttpExchange ex) {
        String remote = ex.getRemoteAddress() == null ? "unknown" : ex.getRemoteAddress().getAddress().getHostAddress();
        if ("127.0.0.1".equals(remote) || "::1".equals(remote)) {
            String cfIp = ex.getRequestHeaders().getFirst("CF-Connecting-IP");
            if (cfIp != null && !cfIp.isBlank()) return cfIp.trim();
            String realIp = ex.getRequestHeaders().getFirst("X-Real-IP");
            if (realIp != null && !realIp.isBlank()) return realIp.trim();
            String fwd = ex.getRequestHeaders().getFirst("X-Forwarded-For");
            if (fwd != null && !fwd.isBlank()) return fwd.split(",")[0].trim();
        }
        return remote;
    }

    private static byte[] loadResource(String classpathPath, List<String> fallbackFiles, byte[] fallbackBytes) throws IOException {
        try (InputStream res = RelayServer.class.getResourceAsStream(classpathPath)) {
            if (res != null) return res.readAllBytes();
        }
        for (String candidate : fallbackFiles) {
            Path p = Path.of(candidate);
            if (Files.exists(p)) return Files.readAllBytes(p);
        }
        return fallbackBytes;
    }

    private static void log(String msg) {
        System.out.println("[" + java.time.Instant.now() + "] " + msg);
    }

    public static void main(String[] args) throws Exception {
        RelayConfig cfg = RelayConfig.load();
        RelayServer server = new RelayServer(cfg);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            log("Shutting down Desk Pup Relay Server...");
            server.close();
        }, "desk-pup-shutdown"));
        server.start();
        // Keep main thread alive cleanly until interrupted
        new CountDownLatch(1).await();
    }
}
