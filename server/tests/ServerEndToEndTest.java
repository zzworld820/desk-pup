import com.google.gson.Gson;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.*;
import java.util.jar.*;

/**
 * Full end-to-end integration test driving a live RelayServer using the REAL desktop client classes
 * (CloudClient.HttpCloudClient + MailCipher).
 */
public final class ServerEndToEndTest {
    private static final Gson GSON = new Gson();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError("FAIL: " + msg);
    }

    public static void main(String[] args) throws Exception {
        Path tmpRoot = Files.createTempDirectory("desk-pup-server-e2e");
        Path dataDir = tmpRoot.resolve("data");
        Files.createDirectories(dataDir);

        // Generate temporary Ed25519 release signing keypair for .pup verification test
        KeyPair releaseKp = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        Path releasePubPath = tmpRoot.resolve("test-release-key.der");
        Files.write(releasePubPath, releaseKp.getPublic().getEncoded());

        System.setProperty("DESK_PUP_HOST", "127.0.0.1");
        System.setProperty("DESK_PUP_PORT", "0");
        System.setProperty("DESK_PUP_DATA_DIR", dataDir.toString());
        System.setProperty("DESK_PUP_RELEASE_KEY", releasePubPath.toString());
        System.setProperty("DESK_PUP_ADMIN_TOKEN", "test-admin-secret-token");
        System.setProperty("DESK_PUP_AUTH_MODE", "compat");

        RelayConfig cfg = RelayConfig.load();
        try (RelayServer server = new RelayServer(cfg)) {
            server.start();
            String baseUrl = "http://127.0.0.1:" + server.boundPort();
            CloudClient.HttpCloudClient client = new CloudClient.HttpCloudClient(baseUrl);

            // 1. Health check
            check(client.ping(), "health ping must succeed");

            // 2. Register two pets (Alice & Bob) with real MailCipher X25519 keys
            MailCipher aliceCipher = new MailCipher(Files.createDirectories(tmpRoot.resolve("alice-home")));
            MailCipher bobCipher = new MailCipher(Files.createDirectories(tmpRoot.resolve("bob-home")));
            UUID aliceId = UUID.randomUUID();
            UUID bobId = UUID.randomUUID();

            CloudClient.AccountCard aliceCard = new CloudClient.AccountCard(
                    aliceId, aliceCipher.publicText(), "馒头", "terrier", "#C9854B", "#FFF1D5",
                    "工位摸鱼中", 34, true, System.currentTimeMillis());
            CloudClient.AccountCard bobCard = new CloudClient.AccountCard(
                    bobId, bobCipher.publicText(), "芝麻", "sesame", "#333B45", "#F7F8F9",
                    "啃竹子中", 34, true, System.currentTimeMillis());

            client.heartbeat(aliceCard);
            client.heartbeat(bobCard);

            // 3. TOFU Public-Key Pinning: attempt to overwrite Alice's public key -> must fail (409)
            MailCipher evilCipher = new MailCipher(Files.createDirectories(tmpRoot.resolve("evil-home")));
            CloudClient.AccountCard spoofAlice = new CloudClient.AccountCard(
                    aliceId, evilCipher.publicText(), "假馒头", "terrier", "#C9854B", "#FFF1D5",
                    "劫持测试", 34, true, System.currentTimeMillis());
            boolean keyBlocked = false;
            try {
                client.heartbeat(spoofAlice);
            } catch (IOException expected) {
                keyBlocked = expected.getMessage().contains("409");
            }
            check(keyBlocked, "TOFU must block silent publicKey overwrite with HTTP 409");

            // 4. Lookup & Search
            CloudClient.AccountCard lookedUp = client.lookupAccount(bobId);
            check(lookedUp != null && "芝麻".equals(lookedUp.petName()) && lookedUp.online(), "lookupAccount failed");
            List<CloudClient.AccountCard> found = client.listDirectory("竹子");
            check(found.size() == 1 && bobId.equals(found.get(0).accountId()), "directory search failed");

            // 5. Strangers must NOT appear in sync.contacts before friending; appear after friend request/accept
            check(client.sync(aliceId, 34).contacts().isEmpty(),
                    "stranger Bob must NOT auto-appear in Alice's sync contacts before friending");
            client.sendFriendAction(aliceId, bobId, "request");
            CloudClient.SyncPayload bobSync1 = client.sync(bobId, 34);
            check(bobSync1.friendEvents().size() == 1
                    && "request".equals(bobSync1.friendEvents().get(0).action())
                    && aliceId.equals(bobSync1.friendEvents().get(0).accountId()), "Bob should receive friend request");
            // Non-confirmed friend must NOT be allowed to knock (HTTP 403)
            HttpResponse<String> prematureKnock = postJson(baseUrl + "/api/v1/friends/action", Map.of(
                    "fromId", aliceId.toString(),
                    "targetId", bobId.toString(),
                    "action", "knock"
            ));
            check(prematureKnock.statusCode() == 403, "knock before friend acceptance must return 403, got " + prematureKnock.statusCode());

            client.sendFriendAction(bobId, aliceId, "accepted");
            CloudClient.SyncPayload aliceSync1 = client.sync(aliceId, 34);
            check(aliceSync1.friendEvents().size() == 1
                    && "accepted".equals(aliceSync1.friendEvents().get(0).action())
                    && aliceSync1.contacts().size() == 1 && bobId.equals(aliceSync1.contacts().get(0).accountId()),
                    "Alice should receive accepted event and now see Bob in sync contacts");

            // Confirmed friends CAN knock each other and pull the knock event on sync
            client.sendFriendAction(aliceId, bobId, "knock");
            CloudClient.SyncPayload bobKnockSync = client.sync(bobId, 34);
            check(bobKnockSync.friendEvents().size() == 1
                    && "knock".equals(bobKnockSync.friendEvents().get(0).action())
                    && aliceId.equals(bobKnockSync.friendEvents().get(0).accountId()),
                    "Bob should receive friend knock greeting event");

            String trip="walk:invite:"+UUID.randomUUID()+":GUILIN:118";
            client.sendFriendAction(aliceId,bobId,trip);
            client.sendFriendAction(aliceId,bobId,trip);
            var walking=client.sync(bobId,34).friendEvents();
            check(walking.size()==1 && trip.equals(walking.get(0).action()),"deliver one fresh walk invite");
            String roster=trip.replace("walk:invite:","walk:ok:")+":AAAB-ef_g";
            client.sendFriendAction(aliceId,bobId,roster);
            check(client.sync(bobId,34).friendEvents().get(0).action().equals(roster),"relay team snapshot");

            // 6. E2E Encrypted Mail Relay -> Decrypt -> Burn-After-ACK -> Encrypted Receipt
            UUID letterId = UUID.randomUUID();
            String secretBody = "只有芝麻能解密看到的绝密竹笋坐标！";
            PetMail.Letter letter = new PetMail.Letter(
                    letterId, aliceId, bobId, "馒头", "芝麻", "2026-12-10", secretBody, System.currentTimeMillis());
            byte[] sealed = aliceCipher.seal(
                    MailCipher.publicKey(bobCipher.publicText()),
                    "letter " + aliceId + " " + bobId,
                    GSON.toJson(letter).getBytes(StandardCharsets.UTF_8));
            String wire = Base64.getUrlEncoder().withoutPadding().encodeToString(sealed);

            CloudClient.RelayResult relayRes = client.relayLetter(letterId, aliceId, bobId, letter.sentAt(), wire);
            check(relayRes.status() == CloudClient.RelayStatus.STORED_OFFLINE, "relay should store offline");

            // Verify admin mail-queue exposes metadata only, zero ciphertext or plaintext
            HttpResponse<String> queueRes = adminGet(baseUrl + "/api/admin/mail-queue");
            check(queueRes.statusCode() == 200, "admin mail-queue must return 200");
            check(!queueRes.body().contains(secretBody) && !queueRes.body().contains(wire),
                    "admin mail-queue must NEVER expose plaintext or ciphertext");

            // Verify admin accounts endpoint exposes device OS, CPU arch, and client language telemetry
            HttpResponse<String> adminAccountsRes = adminGet(baseUrl + "/api/admin/accounts");
            check(adminAccountsRes.statusCode() == 200
                    && adminAccountsRes.body().contains("\"deviceOs\":\"")
                    && adminAccountsRes.body().contains("\"deviceArch\":\""),
                    "admin accounts must expose deviceOs and deviceArch telemetry");

            // Bob syncs, decrypts, and sends encrypted ACK receipt
            CloudClient.SyncPayload bobSync2 = client.sync(bobId, 34);
            check(bobSync2.letters().size() == 1 && letterId.equals(bobSync2.letters().get(0).letterId()),
                    "Bob should pull encrypted letter");
            byte[] opened = bobCipher.open(
                    MailCipher.publicKey(aliceCipher.publicText()),
                    "letter " + aliceId + " " + bobId,
                    Base64.getUrlDecoder().decode(bobSync2.letters().get(0).encryptedEnvelope()));
            check(new String(opened, StandardCharsets.UTF_8).contains(secretBody), "Bob must decrypt plaintext");

            byte[] receiptBytes = bobCipher.seal(
                    MailCipher.publicKey(aliceCipher.publicText()),
                    "receipt " + aliceId + " " + bobId,
                    letterId.toString().getBytes(StandardCharsets.US_ASCII));
            String receiptWire = Base64.getUrlEncoder().withoutPadding().encodeToString(receiptBytes);
            client.ackDelivered(letterId, bobId, receiptWire);

            // Ciphertext must be physically burned immediately after ACK
            CloudClient.SyncPayload bobSync3 = client.sync(bobId, 34);
            check(bobSync3.letters().isEmpty(), "burned letter must not appear again");

            // Alice pulls receipt and verifies it
            CloudClient.SyncPayload aliceSync2 = client.sync(aliceId, 34);
            check(aliceSync2.receipts().size() == 1 && letterId.equals(aliceSync2.receipts().get(0).letterId()),
                    "Alice should receive encrypted receipt");
            byte[] openedReceipt = aliceCipher.open(
                    MailCipher.publicKey(bobCipher.publicText()),
                    "receipt " + aliceId + " " + bobId,
                    Base64.getUrlDecoder().decode(aliceSync2.receipts().get(0).encryptedReceipt()));
            check(letterId.toString().equals(new String(openedReceipt, StandardCharsets.US_ASCII)), "receipt verification failed");

            // 7. Replay of already burned letterId must be rejected (HTTP 409)
            HttpResponse<String> replayRes = postJson(baseUrl + "/api/v1/mail/relay", Map.of(
                    "letterId", letterId.toString(),
                    "senderId", aliceId.toString(),
                    "recipientId", bobId.toString(),
                    "sentAt", System.currentTimeMillis(),
                    "encryptedEnvelope", wire
            ));
            check(replayRes.statusCode() == 409, "replaying an already burned letterId must return 409, got " + replayRes.statusCode());

            // 7b. Spamming the SAME letterId > 3 times/min must be rate-limited (HTTP 429 + Retry-After)
            UUID dupSpamId = UUID.randomUUID();
            for (int i = 0; i < 3; i++) {
                client.relayLetter(dupSpamId, aliceId, bobId, System.currentTimeMillis(), wire);
            }
            HttpResponse<String> dupBlocked = postJson(baseUrl + "/api/v1/mail/relay", Map.of(
                    "letterId", dupSpamId.toString(),
                    "senderId", aliceId.toString(),
                    "recipientId", bobId.toString(),
                    "sentAt", System.currentTimeMillis(),
                    "encryptedEnvelope", wire
            ));
            check(dupBlocked.statusCode() == 429 && dupBlocked.headers().firstValue("Retry-After").isPresent(),
                    "same letterId spam must return 429 with Retry-After, got " + dupBlocked.statusCode());

            // Verify /api/admin/mail-pairs shows Alice -> Bob metadata only & allows targeted purge
            HttpResponse<String> pairsRes = adminGet(baseUrl + "/api/admin/mail-pairs");
            check(pairsRes.statusCode() == 200 && pairsRes.body().contains(aliceId.toString())
                    && !pairsRes.body().contains(wire) && !pairsRes.body().contains(secretBody),
                    "admin mail-pairs must expose metadata only");
            HttpResponse<String> purgePairRes = HTTP.send(HttpRequest.newBuilder(URI.create(
                    baseUrl + "/api/admin/mail-pairs?sender=" + aliceId + "&recipient=" + bobId))
                    .header("X-Admin-Token", "test-admin-secret-token")
                    .DELETE().build(), HttpResponse.BodyHandlers.ofString());
            check(purgePairRes.statusCode() == 200 && purgePairRes.body().contains("\"deleted\":1"),
                    "admin pair purge must delete 1 queued letter");

            // 7c. Pairwise sender->recipient burst limit (default 8/min; we already sent 4 from Alice->Bob)
            boolean hitPairLimit = false;
            for (int i = 0; i < 8; i++) {
                HttpResponse<String> r = postJson(baseUrl + "/api/v1/mail/relay", Map.of(
                        "letterId", UUID.randomUUID().toString(),
                        "senderId", aliceId.toString(),
                        "recipientId", bobId.toString(),
                        "sentAt", System.currentTimeMillis(),
                        "encryptedEnvelope", wire
                ));
                if (r.statusCode() == 429) { hitPairLimit = true; break; }
            }
            check(hitPairLimit, "pairwise sender->recipient burst must trigger 429");

            // 7d. Cancel unsent letter (using Bob->Alice so pair limit is fresh)
            UUID cancelId = UUID.randomUUID();
            client.relayLetter(cancelId, bobId, aliceId, System.currentTimeMillis(), wire);
            check(client.cancelRelayedLetter(cancelId, bobId), "sender should be able to cancel unsent letter");
            check(client.sync(aliceId, 34).letters().isEmpty(), "cancelled letter must be deleted");

            // 8. X25519 Challenge-Response Auth flow
            HttpResponse<String> chRes = postJson(baseUrl + "/api/v1/auth/challenge", Map.of("accountId", aliceId.toString()));
            check(chRes.statusCode() == 200, "auth challenge must succeed");
            Models.AuthChallengeRes ch = GSON.fromJson(chRes.body(), Models.AuthChallengeRes.class);

            // Read Alice's private key from mail-key file to compute X25519 proof
            List<String> keyLines = Files.readAllLines(tmpRoot.resolve("alice-home").resolve("mail-key"), StandardCharsets.US_ASCII);
            PrivateKey alicePriv = KeyFactory.getInstance("X25519").generatePrivate(
                    new PKCS8EncodedKeySpec(Base64.getUrlDecoder().decode(keyLines.get(1))));
            String proof = RelayAuth.computeProof(
                    alicePriv, RelayAuth.parseX25519PublicKey(ch.serverPublicKey()), aliceId.toString(), ch.nonce());

            HttpResponse<String> tokRes = postJson(baseUrl + "/api/v1/auth/token",
                    Map.of("accountId", aliceId.toString(), "nonce", ch.nonce(), "proof", proof));
            check(tokRes.statusCode() == 200, "valid X25519 proof must exchange for Bearer token");
            Models.AuthTokenRes tok = GSON.fromJson(tokRes.body(), Models.AuthTokenRes.class);
            check(tok.token() != null && !tok.token().isBlank(), "Bearer token must be present");

            // Verify Bearer token works and mismatched accountId is rejected
            HttpResponse<String> authSyncOk = HTTP.send(HttpRequest.newBuilder(
                    URI.create(baseUrl + "/api/v1/sync?account=" + aliceId + "&appVersion=34"))
                    .header("Authorization", "Bearer " + tok.token()).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            check(authSyncOk.statusCode() == 200, "valid Bearer token for self must succeed");

            HttpResponse<String> authSyncMismatch = HTTP.send(HttpRequest.newBuilder(
                    URI.create(baseUrl + "/api/v1/sync?account=" + bobId + "&appVersion=34"))
                    .header("Authorization", "Bearer " + tok.token()).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            check(authSyncMismatch.statusCode() == 401, "Bearer token for Alice must NOT access Bob's sync");

            // 9. Two-stage .pup release: Upload & Pre-flight Check (STAGED) -> Admin Confirm -> Push & Download
            byte[] validPup = buildSignedPup(releaseKp.getPrivate(), 35);
            byte[] tamperedPup = validPup.clone();
            tamperedPup[tamperedPup.length - 1] ^= 0xFF;

            HttpResponse<String> badUpload = adminUploadPup(baseUrl, tamperedPup, "v0.1.28", "tampered");
            check(badUpload.statusCode() == 400, "tampered .pup must be rejected with 400");

            HttpResponse<String> okUpload = adminUploadPup(baseUrl, validPup, "v0.1.28", "新增云端邮局正式版");
            check(okUpload.statusCode() == 200 && okUpload.body().contains("\"staged\":true")
                    && okUpload.body().contains("\"signatureValid\":true"),
                    "valid signed .pup must be staged with check report: " + okUpload.body());

            // Must NOT be pushed to pets before admin explicitly confirms!
            check(client.sync(aliceId, 34).update() == null,
                    "staged release must NOT be pushed to clients before admin confirms");

            // Admin confirms push after inspecting pre-flight check report
            HttpResponse<String> confirmPush = HTTP.send(HttpRequest.newBuilder(
                    URI.create(baseUrl + "/api/admin/releases/35/toggle"))
                    .header("X-Admin-Token", "test-admin-secret-token")
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"active\":true}", StandardCharsets.UTF_8))
                    .build(), HttpResponse.BodyHandlers.ofString());
            check(confirmPush.statusCode() == 200, "admin release confirm toggle must succeed");

            CloudClient.SyncPayload updateSync = client.sync(aliceId, 34);
            check(updateSync.update() != null && updateSync.update().version() == 35,
                    "client on v34 must receive update notice for v35 after admin confirms");
            check(client.sync(aliceId, 35).update() == null, "client already on v35 must NOT receive update notice");

            byte[] downloaded = client.downloadUpdate(updateSync.update());
            check(Arrays.equals(validPup, downloaded), "downloaded .pup must match uploaded bundle byte-for-byte");
            check(PupVerifier.sha256Hex(downloaded).equals(updateSync.update().sha256()), "SHA-256 must match notice");

            // 9b. Official Website (/) + Public Download Service
            HttpResponse<String> siteRes = HTTP.send(HttpRequest.newBuilder(URI.create(baseUrl + "/"))
                    .GET().build(), HttpResponse.BodyHandlers.ofString());
            check(siteRes.statusCode() == 200 && siteRes.body().contains("工位小狗"), "official site / must serve HTML");

            check(siteRes.body().contains("你不仅是使用者，也是创造者") && siteRes.body().contains("walkPreview"), "travel and feedback section");
            for (int i=1;i<=12;i++) {
                var shot = HTTP.send(HttpRequest.newBuilder(URI.create(baseUrl+"/assets/travel/"+i+".jpg"))
                        .GET().build(), HttpResponse.BodyHandlers.ofByteArray());
                check(shot.statusCode()==200 && shot.body().length>1000 && shot.body()[0]==(byte)0xff && shot.body()[1]==(byte)0xd8,
                        "missing journey preview "+i);
            }

            byte[] fakeInstaller = "DESK-PUP-INSTALLER-PAYLOAD-V0128".getBytes(StandardCharsets.UTF_8);
            HttpResponse<String> dlUpload = HTTP.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/admin/downloads/upload"))
                    .header("X-Admin-Token", "test-admin-secret-token")
                    .header("Content-Type", "application/octet-stream")
                    .header("X-Platform", "jar")
                    .header("X-Version", "v0.1.28")
                    .header("X-File-Name", "desk-pup.jar")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(fakeInstaller))
                    .build(), HttpResponse.BodyHandlers.ofString());
            check(dlUpload.statusCode() == 200, "admin installer upload must succeed");

            HttpResponse<byte[]> dlGet = HTTP.send(HttpRequest.newBuilder(URI.create(baseUrl + "/downloads/jar"))
                    .GET().build(), HttpResponse.BodyHandlers.ofByteArray());
            check(dlGet.statusCode() == 200 && Arrays.equals(fakeInstaller, dlGet.body()),
                    "public /downloads/jar must serve uploaded installer bytes");

            HttpResponse<String> pubSiteApi = HTTP.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/public/site"))
                    .GET().build(), HttpResponse.BodyHandlers.ofString());
            check(pubSiteApi.statusCode() == 200 && pubSiteApi.body().contains("\"downloadCount\":1"),
                    "public site API must reflect downloads and downloadCount");

            // 9c. Client 吐槽 / Feedback -> Visible & Manageable in Admin Web
            String fbReply = CloudClient.submitFeedback(
                    baseUrl, aliceId.toString(), "馒头", "0.1.27 (#34)", "Linux (amd64)",
                    "功能许愿", "希望馒头可以多加几个圣诞小帽子，还有抛球的时候跑快一点！", "user@example.com");
            check(fbReply != null && fbReply.contains("吐槽"), "client feedback submission must succeed");

            HttpResponse<String> adminFbList = adminGet(baseUrl + "/api/admin/feedback");
            check(adminFbList.statusCode() == 200 && adminFbList.body().contains("希望馒头可以多加几个圣诞小帽子")
                    && adminFbList.body().contains("\"status\":\"OPEN\""),
                    "admin web must see submitted client feedback");

            HttpResponse<String> adminFbResolve = HTTP.send(HttpRequest.newBuilder(
                    URI.create(baseUrl + "/api/admin/feedback/1"))
                    .header("X-Admin-Token", "test-admin-secret-token")
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"status\":\"RESOLVED\",\"adminNote\":\"安排在下个版本\"}", StandardCharsets.UTF_8))
                    .build(), HttpResponse.BodyHandlers.ofString());
            check(adminFbResolve.statusCode() == 200, "admin must be able to mark feedback RESOLVED");

            List<CloudClient.FeedbackItem> myFb = CloudClient.fetchMyFeedback(baseUrl, aliceId.toString());
            check(myFb.size() == 1 && "RESOLVED".equals(myFb.get(0).status())
                    && "安排在下个版本".equals(myFb.get(0).adminNote()),
                    "client must see own feedback and admin reply via /api/v1/feedback/mine");

            // 10. Single-device cloud session takeover (X-Device-Id) + legacy multi-IP detection
            // Device A explicitly takes over Bob's cloud session from the initial test client
            HttpResponse<String> devA = HTTP.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/accounts/heartbeat"))
                    .header("Content-Type", "application/json")
                    .header("X-Device-Id", "device-office-pc")
                    .header("X-Session-Takeover", "true")
                    .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(bobCard), StandardCharsets.UTF_8))
                    .build(), HttpResponse.BodyHandlers.ofString());
            check(devA.statusCode() == 200, "Device A takeover heartbeat must succeed, got " + devA.statusCode());

            // The original HttpCloudClient (with its own X-Device-Id) must now get SessionReplacedException on sync!
            boolean clientGotReplaced = false;
            try {
                client.sync(bobId, 34);
            } catch (CloudClient.SessionReplacedException expected) {
                clientGotReplaced = true;
            }
            check(clientGotReplaced, "Original HttpCloudClient must throw SessionReplacedException after Device A takeover");

            // Device B without takeover header gets rejected with 409 SESSION_REPLACED
            HttpResponse<String> devBRejected = HTTP.send(HttpRequest.newBuilder(
                    URI.create(baseUrl + "/api/v1/sync?account=" + bobId + "&appVersion=34"))
                    .header("X-Device-Id", "device-home-pc")
                    .GET().build(), HttpResponse.BodyHandlers.ofString());
            check(devBRejected.statusCode() == 409 && devBRejected.body().contains("SESSION_REPLACED"),
                    "Device B without takeover must be rejected with 409 SESSION_REPLACED, got " + devBRejected.statusCode());

            // Device B explicitly takes over cloud session (e.g. startup or '接管联机')
            HttpResponse<String> devBTakeover = HTTP.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/session/takeover"))
                    .header("Content-Type", "application/json")
                    .header("X-Device-Id", "device-home-pc")
                    .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(Map.of("accountId", bobId.toString())), StandardCharsets.UTF_8))
                    .build(), HttpResponse.BodyHandlers.ofString());
            check(devBTakeover.statusCode() == 200 && devBTakeover.body().contains("TAKEN_OVER"),
                    "Device B takeover must succeed");

            // Old Device A is now cleanly kicked on its next sync with 409 SESSION_REPLACED (no ping-pong!)
            HttpResponse<String> devAKicked = HTTP.send(HttpRequest.newBuilder(
                    URI.create(baseUrl + "/api/v1/sync?account=" + bobId + "&appVersion=34"))
                    .header("X-Device-Id", "device-office-pc")
                    .GET().build(), HttpResponse.BodyHandlers.ofString());
            check(devAKicked.statusCode() == 409 && devAKicked.body().contains("SESSION_REPLACED"),
                    "Old Device A must receive 409 SESSION_REPLACED after Device B takeover");

            // Legacy client (no X-Device-Id) from two different X-Real-IPs within 30s triggers MULTI_DEVICE_DETECTED audit
            HttpResponse<String> leg1 = HTTP.send(HttpRequest.newBuilder(
                    URI.create(baseUrl + "/api/v1/sync?account=" + aliceId + "&appVersion=34"))
                    .header("X-Real-IP", "10.0.0.11").GET().build(), HttpResponse.BodyHandlers.ofString());
            HttpResponse<String> leg2 = HTTP.send(HttpRequest.newBuilder(
                    URI.create(baseUrl + "/api/v1/sync?account=" + aliceId + "&appVersion=34"))
                    .header("X-Real-IP", "10.0.0.22").GET().build(), HttpResponse.BodyHandlers.ofString());
            check(leg1.statusCode() == 200 && leg2.statusCode() == 200, "legacy clients must remain compatible");

            // 11. Admin overview, storage compaction & audit clear checks
            HttpResponse<String> ovRes = adminGet(baseUrl + "/api/admin/overview");
            check(ovRes.statusCode() == 200 && ovRes.body().contains("\"totalBurned\":1")
                    && ovRes.body().contains("\"totalKeyPinBlocks\":1")
                    && ovRes.body().contains("\"totalSessionConflicts\":")
                    && ovRes.body().contains("\"storage\":")
                    && ovRes.body().contains("\"diskUsagePercent\":"), "admin overview metrics mismatch: " + ovRes.body());

            HttpResponse<String> auditRes = adminGet(baseUrl + "/api/admin/audit");
            check(auditRes.statusCode() == 200 && auditRes.body().contains("SESSION_TAKEOVER")
                    && auditRes.body().contains("MULTI_DEVICE_DETECTED"),
                    "audit log must record SESSION_TAKEOVER and MULTI_DEVICE_DETECTED");

            HttpResponse<String> compactRes = HTTP.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/admin/storage/compact"))
                    .header("X-Admin-Token", "test-admin-secret-token")
                    .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
            check(compactRes.statusCode() == 200 && compactRes.body().contains("\"ok\":true"), "storage compact failed");

            HttpResponse<String> clearAuditRes = HTTP.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/admin/audit/clear"))
                    .header("X-Admin-Token", "test-admin-secret-token")
                    .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
            check(clearAuditRes.statusCode() == 200 && clearAuditRes.body().contains("\"ok\":true"), "audit clear failed");

            System.out.println("PASS ALL E2E TESTS: health, TOFU key-pinning, directory, friends, E2E burn-after-ACK mail, burned replay 409, same-letter spam 429, pair burst 429, pair purge, X-Device-Id session takeover 409, multi-IP detection, storage compact, X25519 auth, Ed25519 .pup push & download!");
        }
    }

    private static byte[] buildSignedPup(PrivateKey ed25519Priv, int version) throws Exception {
        ByteArrayOutputStream jarBuf = new ByteArrayOutputStream();
        Manifest mf = new Manifest();
        mf.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        mf.getMainAttributes().put(Attributes.Name.MAIN_CLASS, "Pup");
        try (JarOutputStream jos = new JarOutputStream(jarBuf, mf)) {
            jos.putNextEntry(new JarEntry("hello.txt"));
            jos.write("desk-pup-test".getBytes(StandardCharsets.UTF_8));
            jos.closeEntry();
        }
        byte[] payload = jarBuf.toByteArray();
        byte[] header = String.format(Locale.ROOT, "APP   %09d\n", version).getBytes(StandardCharsets.US_ASCII);
        Signature signer = Signature.getInstance("Ed25519");
        signer.initSign(ed25519Priv);
        signer.update(header);
        signer.update(payload);
        byte[] sig = signer.sign();

        ByteArrayOutputStream wire = new ByteArrayOutputStream();
        wire.write(sig);
        wire.write(header);
        wire.write(payload);
        return wire.toByteArray();
    }

    private static HttpResponse<String> postJson(String url, Object body) throws Exception {
        return HTTP.send(HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body), StandardCharsets.UTF_8))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> adminGet(String url) throws Exception {
        return HTTP.send(HttpRequest.newBuilder(URI.create(url))
                .header("X-Admin-Token", "test-admin-secret-token")
                .GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> adminUploadPup(String baseUrl, byte[] pup, String label, String changelog) throws Exception {
        return HTTP.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/admin/releases/upload"))
                .header("X-Admin-Token", "test-admin-secret-token")
                .header("Content-Type", "application/octet-stream")
                .header("X-Release-Label", label)
                .header("X-Release-Changelog", java.net.URLEncoder.encode(changelog, StandardCharsets.UTF_8))
                .POST(HttpRequest.BodyPublishers.ofByteArray(pup))
                .build(), HttpResponse.BodyHandlers.ofString());
    }
}
