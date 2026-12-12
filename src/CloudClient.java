import com.google.gson.Gson;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

/**
 * Client-side contract for the optional central Desk Pup server.
 *
 * Security invariants:
 * - Letters are end-to-end encrypted with MailCipher before leaving the client; the server only sees envelope metadata.
 * - Once the recipient ACKs delivery with an encrypted receipt, the server deletes the relayed ciphertext immediately.
 * - Update pushes carry metadata only; the client verifies Ed25519 signatures on downloaded .pup bundles and only upgrades on user confirmation.
 */
interface CloudClient {
    /** Thrown when another device has taken over this account's active cloud session (HTTP 409 SESSION_REPLACED). */
    final class SessionReplacedException extends IOException {
        SessionReplacedException(String message) { super(message); }
    }

    enum ConnectionState {
        DISABLED("已关闭"),
        CONNECTING("连接中"),
        ONLINE("已连接"),
        ERROR("连接失败");
        final String label;
        ConnectionState(String label) { this.label = label; }
    }

    enum Channel {
        NONE("离线"),
        LAN("仅局域网"),
        CLOUD("仅云端"),
        BOTH("局域网 + 云端");
        final String label;
        Channel(String label) { this.label = label; }
    }

    enum RelayStatus {
        DELIVERED_DIRECT,
        STORED_OFFLINE,
        UNAVAILABLE
    }

    record AccountCard(
            UUID accountId,
            String publicKey,
            String petName,
            String art,
            String coat,
            String cream,
            String signature,
            int appVersion,
            boolean online,
            long lastSeen
    ) {
        PetNetwork.Profile toProfile() {
            return new PetNetwork.Profile(
                    accountId,
                    petName == null || petName.isBlank() ? I18n.t("远方伙伴") : petName,
                    art == null || art.isBlank() ? "classic" : art,
                    coat != null && coat.matches("#[a-fA-F0-9]{6}") ? coat : "#E6A154",
                    cream != null && cream.matches("#[a-fA-F0-9]{6}") ? cream : "#FFF1D5",
                    lastSeen > 0 ? lastSeen : System.currentTimeMillis()
            );
        }
    }

    record UpdateNotice(int version, String label, String changelog, String downloadUrl, String sha256) {}

    record IncomingRelay(UUID letterId, UUID senderId, long sentAt, String encryptedEnvelope) {}

    record ReceiptRelay(UUID letterId, UUID recipientId, String encryptedReceipt) {}

    record FriendEvent(UUID accountId, String action, AccountCard card) {}

    record SyncPayload(
            List<AccountCard> contacts,
            List<IncomingRelay> letters,
            List<ReceiptRelay> receipts,
            List<FriendEvent> friendEvents,
            UpdateNotice update
    ) {
        static SyncPayload empty() {
            return new SyncPayload(List.of(), List.of(), List.of(), List.of(), null);
        }
    }

    record RelayResult(RelayStatus status, String encryptedReceipt, String message) {}

    boolean ping() throws IOException;

    void heartbeat(AccountCard self) throws IOException;

    default void heartbeat(AccountCard self, boolean takeover) throws IOException {
        heartbeat(self);
    }

    AccountCard lookupAccount(UUID accountId) throws IOException;

    List<AccountCard> listDirectory(String query) throws IOException;

    void sendFriendAction(UUID fromId, UUID targetId, String action) throws IOException;

    RelayResult relayLetter(UUID letterId, UUID senderId, UUID recipientId, long sentAt, String encryptedEnvelope) throws IOException;

    boolean cancelRelayedLetter(UUID letterId, UUID senderId) throws IOException;

    void ackDelivered(UUID letterId, UUID recipientId, String encryptedReceipt) throws IOException;

    SyncPayload sync(UUID selfId, int activeAppVersion) throws IOException;

    byte[] downloadUpdate(UpdateNotice notice) throws IOException;

    record FeedbackItem(long id, String content, String status, String adminNote, long createdAt, long updatedAt) {}

    /** Fetches the user's own submitted feedback and any admin replies from GET /api/v1/feedback/mine. */
    static List<FeedbackItem> fetchMyFeedback(String rawBaseUrl, String accountId) throws IOException {
        if (accountId == null || accountId.isBlank()) return List.of();
        String trimmed = rawBaseUrl == null ? "" : rawBaseUrl.strip();
        while (trimmed.endsWith("/")) trimmed = trimmed.substring(0, trimmed.length() - 1);
        if (trimmed.isEmpty()) return List.of();
        URI uri;
        try {
            uri = URI.create(trimmed + "/api/v1/feedback/mine?account=" + URLEncoder.encode(accountId.strip(), StandardCharsets.UTF_8));
        } catch (IllegalArgumentException invalid) {
            return List.of();
        }
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(4))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        HttpRequest req = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(6))
                .header("Accept", "application/json")
                .GET()
                .build();
        try {
            HttpResponse<String> res = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                throw new IOException("加载吐槽记录失败（HTTP " + res.statusCode() + "）");
            }
            FeedbackItem[] items = new Gson().fromJson(res.body(), FeedbackItem[].class);
            return items == null ? List.of() : Arrays.asList(items);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("请求被中断", interrupted);
        }
    }

    /** Submits user feedback/吐槽 to POST /api/v1/feedback (works even when cloud sync is disabled). */
    static String submitFeedback(
            String rawBaseUrl,
            String accountId,
            String petName,
            String appVersion,
            String osName,
            String category,
            String content,
            String contact
    ) throws IOException {
        String trimmed = rawBaseUrl == null ? "" : rawBaseUrl.strip();
        while (trimmed.endsWith("/")) trimmed = trimmed.substring(0, trimmed.length() - 1);
        if (trimmed.isEmpty()) throw new IOException(I18n.t("请先填写反馈服务器地址"));
        URI uri;
        try {
            uri = URI.create(trimmed + "/api/v1/feedback");
        } catch (IllegalArgumentException invalid) {
            throw new IOException(I18n.t("服务器地址格式无效：") + trimmed, invalid);
        }
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("accountId", accountId == null ? "" : accountId);
        payload.put("petName", petName == null ? I18n.t("小狗") : petName);
        payload.put("appVersion", appVersion == null ? "" : appVersion);
        payload.put("osName", osName == null ? "" : osName);
        payload.put("category", category == null ? I18n.t("体验吐槽") : category);
        payload.put("content", content == null ? "" : content.strip());
        payload.put("contact", contact == null ? "" : contact.strip());

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(4))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        HttpRequest req = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(8))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(new Gson().toJson(payload), StandardCharsets.UTF_8))
                .build();
        try {
            HttpResponse<String> res = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                String msg = I18n.t("提交失败（HTTP ") + res.statusCode() + "）";
                try {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> err = new Gson().fromJson(res.body(), Map.class);
                    if (err != null && err.get("error") != null) msg = String.valueOf(err.get("error"));
                } catch (RuntimeException ignored) {}
                throw new IOException(msg);
            }
            try {
                @SuppressWarnings("unchecked")
                Map<String, Object> ok = new Gson().fromJson(res.body(), Map.class);
                if (ok != null && ok.get("message") != null) return String.valueOf(ok.get("message"));
            } catch (RuntimeException ignored) {}
            return I18n.t("收到你的吐槽啦，管理员已经放进小本本！");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException(I18n.t("发送被中断"), interrupted);
        }
    }

    /** Standard HTTP/JSON implementation speaking /api/v1/* to the central relay server. */
    final class HttpCloudClient implements CloudClient {
        private static final String DEVICE_OS = detectDeviceOs();
        private static final String DEVICE_ARCH = detectDeviceArch();

        private final String baseUrl;
        private final String deviceId;
        private final HttpClient http;
        private final Gson json = new Gson();

        HttpCloudClient(String rawBaseUrl) {
            this(rawBaseUrl, UUID.randomUUID().toString());
        }

        HttpCloudClient(String rawBaseUrl, String deviceId) {
            String trimmed = rawBaseUrl == null ? "" : rawBaseUrl.strip();
            if (!trimmed.isEmpty() && !trimmed.contains("://")) {
                boolean local = trimmed.startsWith("localhost") || trimmed.startsWith("127.")
                        || trimmed.startsWith("192.168.") || trimmed.startsWith("10.");
                trimmed = (local ? "http://" : "https://") + trimmed;
            }
            while (trimmed.endsWith("/")) trimmed = trimmed.substring(0, trimmed.length() - 1);
            this.baseUrl = trimmed;
            this.deviceId = (deviceId == null || deviceId.isBlank()) ? UUID.randomUUID().toString() : deviceId.strip();
            this.http = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(4))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();
        }

        private static String detectDeviceOs() {
            String osName = System.getProperty("os.name", "Unknown").strip();
            String osVer = System.getProperty("os.version", "").strip();
            String lower = osName.toLowerCase(Locale.ROOT);
            if (lower.contains("win")) {
                return sanitizeAscii(osName);
            }
            if (lower.contains("mac") || lower.contains("darwin")) {
                return sanitizeAscii(osVer.isEmpty() ? "macOS" : "macOS " + osVer);
            }
            if (lower.contains("linux")) {
                try {
                    java.nio.file.Path osRelease = java.nio.file.Path.of("/etc/os-release");
                    if (java.nio.file.Files.isReadable(osRelease)) {
                        String distroName = null;
                        String distroVer = null;
                        for (String line : java.nio.file.Files.readAllLines(osRelease, StandardCharsets.UTF_8)) {
                            if (line.startsWith("NAME=")) {
                                distroName = line.substring(5).replace("\"", "").strip();
                            } else if (line.startsWith("VERSION_ID=")) {
                                distroVer = line.substring(11).replace("\"", "").strip();
                            }
                        }
                        if (distroName != null && !distroName.isBlank()) {
                            String combined = (distroVer != null && !distroVer.isBlank())
                                    ? (distroName + " " + distroVer) : distroName;
                            return sanitizeAscii(combined);
                        }
                    }
                } catch (Exception ignored) {}
                return "Linux";
            }
            return sanitizeAscii(osName);
        }

        private static String detectDeviceArch() {
            String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT).strip();
            if (arch.equals("amd64") || arch.equals("x86_64")) return "x64";
            if (arch.equals("aarch64") || arch.equals("arm64")) return "arm64";
            return sanitizeAscii(arch.isEmpty() ? "unknown" : arch);
        }

        private static String sanitizeAscii(String s) {
            if (s == null) return "";
            StringBuilder sb = new StringBuilder(Math.min(48, s.length()));
            for (int i = 0; i < s.length() && sb.length() < 48; i++) {
                char c = s.charAt(i);
                if (c >= 0x20 && c <= 0x7E) sb.append(c);
            }
            return sb.toString().strip();
        }

        private URI endpoint(String path) throws IOException {
            try {
                if (baseUrl.isEmpty()) throw new IOException(I18n.t("未配置云端服务器地址"));
                return URI.create(baseUrl + path);
            } catch (IllegalArgumentException invalid) {
                throw new IOException(I18n.t("服务器地址格式无效：") + baseUrl, invalid);
            }
        }

        private HttpResponse<String> sendJson(String method, String path, Object body) throws IOException {
            return sendJson(method, path, body, Map.of());
        }

        private HttpResponse<String> sendJson(String method, String path, Object body, Map<String, String> extraHeaders) throws IOException {
            try {
                var builder = HttpRequest.newBuilder(endpoint(path))
                        .timeout(Duration.ofSeconds(6))
                        .header("Accept", "application/json")
                        .header("X-Device-Id", deviceId)
                        .header("X-Device-OS", DEVICE_OS)
                        .header("X-Device-Arch", DEVICE_ARCH)
                        .header("X-Client-Lang", I18n.language().code)
                        .header("X-Client-Version", sanitizeAscii(Pup.VERSION));
                for (var entry : extraHeaders.entrySet()) {
                    builder.header(entry.getKey(), entry.getValue());
                }
                if (body != null) {
                    builder.header("Content-Type", "application/json; charset=utf-8");
                    builder.method(method, HttpRequest.BodyPublishers.ofString(json.toJson(body), StandardCharsets.UTF_8));
                } else {
                    builder.method(method, HttpRequest.BodyPublishers.noBody());
                }
                return http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException(I18n.t("请求被中断"), interrupted);
            }
        }

        private static void checkSessionReplaced(HttpResponse<String> res) throws SessionReplacedException {
            if (res.statusCode() == 409 && res.body() != null && res.body().contains("SESSION_REPLACED")) {
                throw new SessionReplacedException(I18n.t("该账号已在另一台设备接管云端联机，本机云端已自动暂停"));
            }
        }

        @Override public boolean ping() throws IOException {
            var res = sendJson("GET", "/api/v1/health", null);
            return res.statusCode() >= 200 && res.statusCode() < 300;
        }

        @Override public void heartbeat(AccountCard self) throws IOException {
            heartbeat(self, false);
        }

        @Override public void heartbeat(AccountCard self, boolean takeover) throws IOException {
            Map<String, String> headers = takeover ? Map.of("X-Session-Takeover", "true") : Map.of();
            var res = sendJson("POST", "/api/v1/accounts/heartbeat", self, headers);
            checkSessionReplaced(res);
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                throw new IOException(I18n.t("心跳上报失败（HTTP ") + res.statusCode() + "）");
            }
        }

        @Override public AccountCard lookupAccount(UUID accountId) throws IOException {
            var res = sendJson("GET", "/api/v1/accounts/" + accountId, null);
            if (res.statusCode() == 404) return null;
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                throw new IOException(I18n.t("查询云端账号失败（HTTP ") + res.statusCode() + "）");
            }
            return json.fromJson(res.body(), AccountCard.class);
        }

        @Override public List<AccountCard> listDirectory(String query) throws IOException {
            String q = URLEncoder.encode(query == null ? "" : query.strip(), StandardCharsets.UTF_8);
            var res = sendJson("GET", "/api/v1/accounts?q=" + q, null);
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                throw new IOException(I18n.t("获取云端目录失败（HTTP ") + res.statusCode() + "）");
            }
            AccountCard[] cards = json.fromJson(res.body(), AccountCard[].class);
            return cards == null ? List.of() : Arrays.asList(cards);
        }

        @Override public void sendFriendAction(UUID fromId, UUID targetId, String action) throws IOException {
            var payload = Map.of("fromId", fromId.toString(), "targetId", targetId.toString(), "action", action);
            var res = sendJson("POST", "/api/v1/friends/action", payload);
            checkSessionReplaced(res);
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                throw new IOException(I18n.t("好友操作失败（HTTP ") + res.statusCode() + "）");
            }
        }

        @Override public RelayResult relayLetter(UUID letterId, UUID senderId, UUID recipientId, long sentAt, String encryptedEnvelope) throws IOException {
            var payload = Map.of(
                    "letterId", letterId.toString(),
                    "senderId", senderId.toString(),
                    "recipientId", recipientId.toString(),
                    "sentAt", sentAt,
                    "encryptedEnvelope", encryptedEnvelope
            );
            var res = sendJson("POST", "/api/v1/mail/relay", payload);
            checkSessionReplaced(res);
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                return new RelayResult(RelayStatus.UNAVAILABLE, null, "HTTP " + res.statusCode());
            }
            RelayResult parsed = json.fromJson(res.body(), RelayResult.class);
            return parsed == null ? new RelayResult(RelayStatus.STORED_OFFLINE, null, I18n.t("已暂存云端")) : parsed;
        }

        @Override public boolean cancelRelayedLetter(UUID letterId, UUID senderId) throws IOException {
            var res = sendJson("DELETE", "/api/v1/mail/" + letterId + "?sender=" + senderId, null);
            checkSessionReplaced(res);
            return res.statusCode() >= 200 && res.statusCode() < 300;
        }

        @Override public void ackDelivered(UUID letterId, UUID recipientId, String encryptedReceipt) throws IOException {
            var payload = Map.of("recipientId", recipientId.toString(), "encryptedReceipt", encryptedReceipt);
            var res = sendJson("POST", "/api/v1/mail/" + letterId + "/ack", payload);
            checkSessionReplaced(res);
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                throw new IOException(I18n.t("投递签收失败（HTTP ") + res.statusCode() + "）");
            }
        }

        @Override public SyncPayload sync(UUID selfId, int activeAppVersion) throws IOException {
            var res = sendJson("GET", "/api/v1/sync?account=" + selfId + "&appVersion=" + activeAppVersion, null);
            checkSessionReplaced(res);
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                throw new IOException(I18n.t("云端同步失败（HTTP ") + res.statusCode() + "）");
            }
            SyncPayload payload = json.fromJson(res.body(), SyncPayload.class);
            return payload == null ? SyncPayload.empty() : payload;
        }

        @Override public byte[] downloadUpdate(UpdateNotice notice) throws IOException {
            if (notice == null || notice.downloadUrl() == null || notice.downloadUrl().isBlank()) {
                throw new IOException(I18n.t("缺少更新包下载地址"));
            }
            try {
                URI uri = notice.downloadUrl().startsWith("http://") || notice.downloadUrl().startsWith("https://")
                        ? URI.create(notice.downloadUrl())
                        : endpoint(notice.downloadUrl().startsWith("/") ? notice.downloadUrl() : "/" + notice.downloadUrl());
                var req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30)).GET().build();
                var res = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
                if (res.statusCode() < 200 || res.statusCode() >= 300) {
                    throw new IOException(I18n.t("下载更新包失败（HTTP ") + res.statusCode() + "）");
                }
                return res.body();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException(I18n.t("下载被中断"), interrupted);
            } catch (IllegalArgumentException invalid) {
                throw new IOException(I18n.t("更新包地址无效"), invalid);
            }
        }
    }
}
