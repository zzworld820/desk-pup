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
                    petName == null || petName.isBlank() ? "远方伙伴" : petName,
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

    AccountCard lookupAccount(UUID accountId) throws IOException;

    List<AccountCard> listDirectory(String query) throws IOException;

    void sendFriendAction(UUID fromId, UUID targetId, String action) throws IOException;

    RelayResult relayLetter(UUID letterId, UUID senderId, UUID recipientId, long sentAt, String encryptedEnvelope) throws IOException;

    boolean cancelRelayedLetter(UUID letterId, UUID senderId) throws IOException;

    void ackDelivered(UUID letterId, UUID recipientId, String encryptedReceipt) throws IOException;

    SyncPayload sync(UUID selfId, int activeAppVersion) throws IOException;

    byte[] downloadUpdate(UpdateNotice notice) throws IOException;

    /** Standard HTTP/JSON implementation speaking /api/v1/* to the central relay server. */
    final class HttpCloudClient implements CloudClient {
        private final String baseUrl;
        private final HttpClient http;
        private final Gson json = new Gson();

        HttpCloudClient(String rawBaseUrl) {
            String trimmed = rawBaseUrl == null ? "" : rawBaseUrl.strip();
            while (trimmed.endsWith("/")) trimmed = trimmed.substring(0, trimmed.length() - 1);
            this.baseUrl = trimmed;
            this.http = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(4))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();
        }

        private URI endpoint(String path) throws IOException {
            try {
                if (baseUrl.isEmpty()) throw new IOException("未配置云端服务器地址");
                return URI.create(baseUrl + path);
            } catch (IllegalArgumentException invalid) {
                throw new IOException("服务器地址格式无效：" + baseUrl, invalid);
            }
        }

        private HttpResponse<String> sendJson(String method, String path, Object body) throws IOException {
            try {
                var builder = HttpRequest.newBuilder(endpoint(path))
                        .timeout(Duration.ofSeconds(6))
                        .header("Accept", "application/json");
                if (body != null) {
                    builder.header("Content-Type", "application/json; charset=utf-8");
                    builder.method(method, HttpRequest.BodyPublishers.ofString(json.toJson(body), StandardCharsets.UTF_8));
                } else {
                    builder.method(method, HttpRequest.BodyPublishers.noBody());
                }
                return http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException("请求被中断", interrupted);
            }
        }

        @Override public boolean ping() throws IOException {
            var res = sendJson("GET", "/api/v1/health", null);
            return res.statusCode() >= 200 && res.statusCode() < 300;
        }

        @Override public void heartbeat(AccountCard self) throws IOException {
            var res = sendJson("POST", "/api/v1/accounts/heartbeat", self);
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                throw new IOException("心跳上报失败（HTTP " + res.statusCode() + "）");
            }
        }

        @Override public AccountCard lookupAccount(UUID accountId) throws IOException {
            var res = sendJson("GET", "/api/v1/accounts/" + accountId, null);
            if (res.statusCode() == 404) return null;
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                throw new IOException("查询云端账号失败（HTTP " + res.statusCode() + "）");
            }
            return json.fromJson(res.body(), AccountCard.class);
        }

        @Override public List<AccountCard> listDirectory(String query) throws IOException {
            String q = URLEncoder.encode(query == null ? "" : query.strip(), StandardCharsets.UTF_8);
            var res = sendJson("GET", "/api/v1/accounts?q=" + q, null);
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                throw new IOException("获取云端目录失败（HTTP " + res.statusCode() + "）");
            }
            AccountCard[] cards = json.fromJson(res.body(), AccountCard[].class);
            return cards == null ? List.of() : Arrays.asList(cards);
        }

        @Override public void sendFriendAction(UUID fromId, UUID targetId, String action) throws IOException {
            var payload = Map.of("fromId", fromId.toString(), "targetId", targetId.toString(), "action", action);
            var res = sendJson("POST", "/api/v1/friends/action", payload);
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                throw new IOException("好友操作失败（HTTP " + res.statusCode() + "）");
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
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                return new RelayResult(RelayStatus.UNAVAILABLE, null, "HTTP " + res.statusCode());
            }
            RelayResult parsed = json.fromJson(res.body(), RelayResult.class);
            return parsed == null ? new RelayResult(RelayStatus.STORED_OFFLINE, null, "已暂存云端") : parsed;
        }

        @Override public boolean cancelRelayedLetter(UUID letterId, UUID senderId) throws IOException {
            var res = sendJson("DELETE", "/api/v1/mail/" + letterId + "?sender=" + senderId, null);
            return res.statusCode() >= 200 && res.statusCode() < 300;
        }

        @Override public void ackDelivered(UUID letterId, UUID recipientId, String encryptedReceipt) throws IOException {
            var payload = Map.of("recipientId", recipientId.toString(), "encryptedReceipt", encryptedReceipt);
            var res = sendJson("POST", "/api/v1/mail/" + letterId + "/ack", payload);
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                throw new IOException("投递签收失败（HTTP " + res.statusCode() + "）");
            }
        }

        @Override public SyncPayload sync(UUID selfId, int activeAppVersion) throws IOException {
            var res = sendJson("GET", "/api/v1/sync?account=" + selfId + "&appVersion=" + activeAppVersion, null);
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                throw new IOException("云端同步失败（HTTP " + res.statusCode() + "）");
            }
            SyncPayload payload = json.fromJson(res.body(), SyncPayload.class);
            return payload == null ? SyncPayload.empty() : payload;
        }

        @Override public byte[] downloadUpdate(UpdateNotice notice) throws IOException {
            if (notice == null || notice.downloadUrl() == null || notice.downloadUrl().isBlank()) {
                throw new IOException("缺少更新包下载地址");
            }
            try {
                URI uri = notice.downloadUrl().startsWith("http://") || notice.downloadUrl().startsWith("https://")
                        ? URI.create(notice.downloadUrl())
                        : endpoint(notice.downloadUrl().startsWith("/") ? notice.downloadUrl() : "/" + notice.downloadUrl());
                var req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30)).GET().build();
                var res = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
                if (res.statusCode() < 200 || res.statusCode() >= 300) {
                    throw new IOException("下载更新包失败（HTTP " + res.statusCode() + "）");
                }
                return res.body();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException("下载被中断", interrupted);
            } catch (IllegalArgumentException invalid) {
                throw new IOException("更新包地址无效", invalid);
            }
        }
    }
}
