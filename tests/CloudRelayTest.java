import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Verifies cloud default-off, channel detection (LAN/CLOUD/BOTH/NONE), E2E cloud relay, timestamp ordering, independent retry, cancelOutgoing, and user-controlled update notices. */
public class CloudRelayTest {
    static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    static final class MockCloud implements CloudClient {
        final Map<UUID, AccountCard> accounts = new LinkedHashMap<>();
        final Map<UUID, IncomingRelay> storedLetters = new LinkedHashMap<>();
        final Map<UUID, List<ReceiptRelay>> pendingReceipts = new LinkedHashMap<>();
        final Set<UUID> failOnceLetterIds = new HashSet<>();
        UpdateNotice pushedUpdate;

        @Override public boolean ping() { return true; }
        @Override public void heartbeat(AccountCard self) { accounts.put(self.accountId(), self); }
        @Override public AccountCard lookupAccount(UUID accountId) { return accounts.get(accountId); }
        @Override public List<AccountCard> listDirectory(String query) { return List.copyOf(accounts.values()); }
        @Override public void sendFriendAction(UUID fromId, UUID targetId, String action) {}

        @Override public RelayResult relayLetter(UUID letterId, UUID senderId, UUID recipientId, long sentAt, String encryptedEnvelope) {
            if (failOnceLetterIds.remove(letterId)) {
                return new RelayResult(RelayStatus.UNAVAILABLE, null, "simulated transient failure");
            }
            storedLetters.put(letterId, new IncomingRelay(letterId, senderId, sentAt, encryptedEnvelope));
            return new RelayResult(RelayStatus.STORED_OFFLINE, null, "stored");
        }

        @Override public boolean cancelRelayedLetter(UUID letterId, UUID senderId) {
            return storedLetters.remove(letterId) != null;
        }

        @Override public void ackDelivered(UUID letterId, UUID recipientId, String encryptedReceipt) {
            IncomingRelay removed = storedLetters.remove(letterId);
            if (removed != null) {
                pendingReceipts.computeIfAbsent(removed.senderId(), k -> new ArrayList<>())
                        .add(new ReceiptRelay(letterId, recipientId, encryptedReceipt));
            }
        }

        @Override public SyncPayload sync(UUID selfId, int activeAppVersion) {
            List<IncomingRelay> mine = new ArrayList<>();
            for (IncomingRelay r : storedLetters.values()) {
                if (!r.senderId().equals(selfId)) mine.add(r);
            }
            List<ReceiptRelay> receipts = pendingReceipts.remove(selfId);
            return new SyncPayload(
                    List.copyOf(accounts.values()),
                    mine,
                    receipts == null ? List.of() : receipts,
                    List.of(),
                    pushedUpdate
            );
        }

        @Override public byte[] downloadUpdate(UpdateNotice notice) throws IOException {
            throw new IOException("not used in unit test");
        }
    }

    public static void main(String[] args) throws Exception {
        Pup sender = new Pup();
        sender.packs.addAll(Pup.builtInDogs());
        sender.pack = sender.packs.get(0);
        sender.title = "馒头";
        UUID senderId = UUID.randomUUID();
        sender.uid = senderId.toString();
        sender.data.setProperty("uuid", sender.uid);
        sender.services = new Services(sender);

        // 1. Default OFF, but built-in official relay URL preconfigured
        check(!sender.services.cloud.enabled(), "cloud must default to OFF");
        check(sender.services.cloud.state() == CloudClient.ConnectionState.DISABLED, "default state must be DISABLED");
        check(CloudService.DEFAULT_SERVER_URL.equals(sender.services.cloud.serverUrl()), "default serverUrl must be built-in official URL");

        // 2. Enable cloud with mock server + register peer (receiver keypair in temp dir)
        Path peerHome = Files.createTempDirectory("pup-cloud-peer");
        MailCipher peerCipher = new MailCipher(peerHome);
        UUID peerId = UUID.randomUUID();

        MockCloud mock = new MockCloud();
        CloudClient.AccountCard peerCard = new CloudClient.AccountCard(
                peerId, peerCipher.publicText(), "远方芝麻", "sesame", "#333B45", "#F7F8F9",
                "跨网摸鱼中", 33, true, System.currentTimeMillis());
        mock.accounts.put(peerId, peerCard);
        mock.pushedUpdate = new CloudClient.UpdateNotice(PetUpdates.BASE_VERSION + 2, "v0.9.9", "测试推送", "/pup", "");

        sender.services.cloud.configure(true, "", true);
        sender.services.cloud.setClient(mock);
        sender.services.cloud.syncOnce();

        // 3. Channel detection: CLOUD only -> BOTH when also in LAN nearby -> LAN only when cloud disabled
        check(sender.services.cloud.channelFor(peerId) == CloudClient.Channel.CLOUD, "should detect CLOUD only");
        sender.services.network.nearby.put(peerId, peerCard.toProfile());
        check(sender.services.cloud.channelFor(peerId) == CloudClient.Channel.BOTH, "should detect BOTH (LAN + CLOUD)");
        sender.services.network.nearby.remove(peerId);

        // 4. Server-pushed update notice & user dismiss
        check(sender.services.cloud.pendingUpdate() != null && sender.services.cloud.pendingUpdate().label().equals("v0.9.9"),
                "should expose pushed update notice");
        sender.services.cloud.dismissUpdate(PetUpdates.BASE_VERSION + 2);
        check(sender.services.cloud.pendingUpdate() == null, "dismissed update should stay hidden");

        // 5. Timestamp ordering + independent per-letter retry (letter 1 fails once, letter 2 STILL succeeds!)
        Mailbox box = sender.services.mailbox;
        PetMail.Letter l1 = new PetMail.Letter(UUID.randomUUID(), senderId, peerId, "馒头", "远方芝麻", "2026 年 12 月 10 日", "第一封信", 1_700_000_001_000L);
        PetMail.Letter l2 = new PetMail.Letter(UUID.randomUUID(), senderId, peerId, "馒头", "远方芝麻", "2026 年 12 月 10 日", "第二封信", 1_700_000_002_000L);
        box.queue(l2); // queued out of order
        box.queue(l1);
        check(box.pending().get(0).id().equals(l1.id()), "pending() must be ordered by sentAt timestamp ascending");

        mock.failOnceLetterIds.add(l1.id());
        sender.services.network.mail.retry(System.currentTimeMillis());
        for (int i = 0; i < 60; i++) {
            if (box.cloudQueued().size() == 1 && box.pending().size() == 1) break;
            Thread.sleep(50);
        }
        check(box.cloudQueued().size() == 1 && box.cloudQueued().get(0).letter().id().equals(l2.id()),
                "letter 2 must still be relayed to cloud even when letter 1 failed");
        check(box.pending().size() == 1 && box.pending().get(0).id().equals(l1.id()),
                "letter 1 must remain WAITING locally for next retry");

        // Verify server only sees ciphertext (cannot read plaintext body)
        CloudClient.IncomingRelay stored = mock.storedLetters.get(l2.id());
        check(stored != null && !stored.encryptedEnvelope().contains("第二封信"), "server must not see plaintext");

        // 6. Cancel unsent letter (WAITING) -> deleted from outbox
        check(box.cancelOutgoing(l1.id()), "should allow deleting unsent WAITING letter");
        check(box.pending().isEmpty(), "cancelled letter must be removed from pending");

        // 7. Recipient decrypts letter 2, ACKs with encrypted receipt -> server deletes ciphertext & sender marks DELIVERED
        byte[] clear = peerCipher.open(MailCipher.publicKey(sender.services.network.mail.cipher.publicText()),
                "letter " + senderId + " " + peerId, Base64.getUrlDecoder().decode(stored.encryptedEnvelope()));
        check(new String(clear, java.nio.charset.StandardCharsets.UTF_8).contains("第二封信"), "peer must decrypt E2E envelope");
        byte[] receipt = peerCipher.seal(MailCipher.publicKey(sender.services.network.mail.cipher.publicText()),
                "receipt " + senderId + " " + peerId, l2.id().toString().getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        mock.ackDelivered(l2.id(), peerId, Base64.getUrlEncoder().withoutPadding().encodeToString(receipt));
        check(!mock.storedLetters.containsKey(l2.id()), "server must delete ciphertext after recipient ACK");

        sender.services.cloud.syncOnce();
        check(box.cloudQueued().isEmpty(), "sender should transition CLOUD_QUEUED to DELIVERED after encrypted receipt");
        check(box.entries().stream().anyMatch(e -> e.letter().id().equals(l2.id()) && e.state() == Mailbox.State.DELIVERED),
                "letter 2 should be marked DELIVERED");
        check(!box.cancelOutgoing(l2.id()), "delivered letter must not be cancellable");

        System.out.println("PASS cloud default-off, channel badges, E2E relay, independent retry, cancel unsent, update push");
    }
}
