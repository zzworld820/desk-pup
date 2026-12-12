import com.google.gson.Gson;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.util.*;
import java.util.concurrent.*;
import javax.swing.SwingUtilities;

/**
 * Optional client-side cloud coordinator. Disabled by default (cloudEnabled=false).
 * Handles cloud directory presence, E2E-encrypted offline mail relay, channel classification (LAN / CLOUD / BOTH),
 * and user-controlled update push notifications.
 */
final class CloudService {
    static final String KEY_ENABLED = "cloudEnabled";
    static final String KEY_URL = "cloudUrl";
    static final String KEY_PUSH_UPDATES = "cloudPushUpdates";
    static final String DEFAULT_SERVER_URL = "https://deskpup.life";

    private final Pup pet;
    private final Gson json = new Gson();
    private final String deviceId = UUID.randomUUID().toString();
    private final Map<UUID, CloudClient.AccountCard> directory = new ConcurrentHashMap<>();
    private final Set<Integer> dismissedUpdates = ConcurrentHashMap.newKeySet();
    private final Map<Integer, Path> cachedUpdates = new ConcurrentHashMap<>();
    private final Set<Integer> cachingVersions = ConcurrentHashMap.newKeySet();
    private final Set<UUID> syncedAcceptedFriends = ConcurrentHashMap.newKeySet();

    private volatile boolean enabled;
    private volatile String serverUrl;
    private volatile boolean pushUpdatesEnabled;
    private volatile CloudClient client;
    private volatile CloudClient.ConnectionState state = CloudClient.ConnectionState.DISABLED;
    private volatile String statusDetail = I18n.t("云端联机默认关闭，仅使用本机与局域网");
    private volatile CloudClient.UpdateNotice pendingUpdate;
    private volatile boolean started;
    private volatile boolean needsTakeover = true;
    private volatile boolean sessionReplaced;

    CloudService(Pup pet) {
        this.pet = pet;
        this.enabled = Boolean.parseBoolean(pet.data.getProperty(KEY_ENABLED, "false"));
        String savedUrl = pet.data.getProperty(KEY_URL, "").strip();
        this.serverUrl = savedUrl.isEmpty() ? DEFAULT_SERVER_URL : savedUrl;
        this.pushUpdatesEnabled = Boolean.parseBoolean(pet.data.getProperty(KEY_PUSH_UPDATES, "true"));
        rebuildClient();
    }

    /** Injects a custom CloudClient (e.g. in-memory mock for unit tests). */
    void setClient(CloudClient customClient) {
        this.client = customClient;
    }

    boolean enabled() { return enabled; }
    String serverUrl() { return serverUrl; }
    boolean pushUpdatesEnabled() { return pushUpdatesEnabled; }
    CloudClient.ConnectionState state() { return state; }
    String statusDetail() { return statusDetail; }
    boolean sessionReplaced() { return sessionReplaced; }

    synchronized void reclaimSession() {
        if (!enabled || client == null) return;
        sessionReplaced = false;
        needsTakeover = true;
        state = CloudClient.ConnectionState.CONNECTING;
        statusDetail = I18n.t("正在重新接管云端联机…");
        PetNetwork.background("pet-cloud-reclaim", this::syncOnce);
    }

    CloudClient.UpdateNotice pendingUpdate() {
        CloudClient.UpdateNotice notice = pendingUpdate;
        if (notice == null || !enabled || !pushUpdatesEnabled) return null;
        int active = activeAppVersion();
        if (notice.version() <= active || dismissedUpdates.contains(notice.version())) return null;
        return notice;
    }

    void dismissUpdate(int version) {
        dismissedUpdates.add(version);
        if (pendingUpdate != null && pendingUpdate.version() == version) pendingUpdate = null;
    }

    synchronized void configure(boolean enable, String url, boolean pushUpdates) {
        this.enabled = enable;
        this.serverUrl = url == null ? "" : url.strip();
        this.pushUpdatesEnabled = pushUpdates;
        pet.data.setProperty(KEY_ENABLED, String.valueOf(this.enabled));
        pet.data.setProperty(KEY_URL, this.serverUrl);
        pet.data.setProperty(KEY_PUSH_UPDATES, String.valueOf(this.pushUpdatesEnabled));
        pet.save();
        sessionReplaced = false;
        needsTakeover = true;
        rebuildClient();
        if (!this.enabled) {
            directory.clear();
            pendingUpdate = null;
            state = CloudClient.ConnectionState.DISABLED;
            statusDetail = I18n.t("云端联机已关闭，仅使用本机与局域网");
        } else if (this.serverUrl.isBlank()) {
            state = CloudClient.ConnectionState.ERROR;
            statusDetail = I18n.t("请先填写云端服务器地址");
        } else {
            state = CloudClient.ConnectionState.CONNECTING;
            statusDetail = I18n.t("正在连接云端服务器…");
            PetNetwork.background("pet-cloud-sync-now", this::syncOnce);
        }
    }

    private void rebuildClient() {
        if (!enabled || serverUrl.isBlank()) {
            client = null;
            state = enabled ? CloudClient.ConnectionState.ERROR : CloudClient.ConnectionState.DISABLED;
            return;
        }
        client = new CloudClient.HttpCloudClient(serverUrl, deviceId);
        state = CloudClient.ConnectionState.CONNECTING;
    }

    void start() {
        if (started) return;
        started = true;
        PetNetwork.background("pet-cloud-loop", () -> {
            while (true) {
                try {
                    if (enabled && client != null && !sessionReplaced) {
                        syncOnce();
                    }
                    Thread.sleep(6_000);
                } catch (InterruptedException done) {
                    return;
                } catch (RuntimeException ignored) {}
            }
        });
    }

    boolean testConnection(String candidateUrl) {
        String clean = candidateUrl == null ? "" : candidateUrl.strip();
        if (clean.isEmpty()) return false;
        try {
            return new CloudClient.HttpCloudClient(clean).ping();
        } catch (IOException error) {
            return false;
        }
    }

    CloudClient.Channel channelFor(UUID peerId) {
        if (peerId == null) return CloudClient.Channel.NONE;
        PetNetwork net = pet.services == null ? null : pet.services.network;
        boolean lan = net != null && net.nearby.containsKey(peerId);
        boolean cloud = enabled && isCloudOnline(peerId);
        if (lan && cloud) return CloudClient.Channel.BOTH;
        if (lan) return CloudClient.Channel.LAN;
        if (cloud) return CloudClient.Channel.CLOUD;
        return CloudClient.Channel.NONE;
    }

    boolean isCloudOnline(UUID peerId) {
        if (!enabled || peerId == null) return false;
        CloudClient.AccountCard card = directory.get(peerId);
        return card != null && card.online();
    }

    CloudClient.AccountCard card(UUID peerId) {
        return peerId == null ? null : directory.get(peerId);
    }

    Collection<CloudClient.AccountCard> directoryCards() {
        return enabled ? List.copyOf(directory.values()) : List.of();
    }

    /** Searches discoverable cloud accounts by pet name, signature, or UUID fragment (excluding self). */
    List<CloudClient.AccountCard> searchCloud(String query) throws IOException {
        if (!enabled || client == null) throw new IOException(I18n.t("请先开启云端联机"));
        String clean = query == null ? "" : query.strip();
        if (clean.isEmpty()) return List.of();
        List<CloudClient.AccountCard> found = client.listDirectory(clean);
        List<CloudClient.AccountCard> out = new ArrayList<>();
        for (CloudClient.AccountCard card : found) {
            if (card != null && card.accountId() != null && !card.accountId().toString().equals(pet.uid)) {
                out.add(card);
            }
        }
        return out;
    }

    /** Looks up a remote account via cloud, caches its card/key, and sends a cloud friend request. */
    CloudClient.AccountCard addFriendByCloud(UUID targetId) throws IOException {
        if (!enabled || client == null) throw new IOException(I18n.t("请先在「云端联机设置」中开启云端联机"));
        if (targetId == null || targetId.toString().equals(pet.uid)) throw new IOException(I18n.t("不能添加自己的账号 ID"));
        CloudClient.AccountCard card = client.lookupAccount(targetId);
        if (card == null) throw new IOException(I18n.t("云端未找到该账号 ID，请确认对方已开启云端联机"));
        directory.put(targetId, card);
        cachePeerInDirectory(card, "outgoing");
        client.sendFriendAction(UUID.fromString(pet.uid), targetId, "request");
        return card;
    }

    /** Asynchronously mirrors a local friend request/accept action to the cloud server when cloud is enabled. */
    void notifyFriendActionAsync(UUID targetId, String action) {
        if (!enabled || client == null || targetId == null || action == null) return;
        CloudClient activeClient = client;
        PetNetwork.background("pet-cloud-friend-" + action, () -> {
            try {
                activeClient.sendFriendAction(UUID.fromString(pet.uid), targetId, action);
            } catch (Exception ignored) {}
        });
    }

    /** Encrypts letter end-to-end using recipient's public key and relays it via the central server. */
    CloudClient.RelayResult tryCloudSend(PetMail.Letter letter) {
        if (!enabled || client == null || letter == null) {
            return new CloudClient.RelayResult(CloudClient.RelayStatus.UNAVAILABLE, null, I18n.t("云端未开启"));
        }
        PetNetwork net = pet.services == null ? null : pet.services.network;
        if (net == null || net.mail == null) {
            return new CloudClient.RelayResult(CloudClient.RelayStatus.UNAVAILABLE, null, I18n.t("邮件加密组件不可用"));
        }
        try {
            String keyText = resolvePublicKey(letter.recipient());
            if (keyText == null || keyText.isBlank()) {
                return new CloudClient.RelayResult(CloudClient.RelayStatus.UNAVAILABLE, null, I18n.t("未获取到收件人公钥"));
            }
            PublicKey pub = MailCipher.publicKey(keyText);
            UUID selfId = UUID.fromString(pet.uid);
            byte[] encrypted = net.mail.cipher.seal(
                    pub,
                    "letter " + selfId + " " + letter.recipient(),
                    json.toJson(letter).getBytes(StandardCharsets.UTF_8)
            );
            String wire = Base64.getUrlEncoder().withoutPadding().encodeToString(encrypted);
            CloudClient.RelayResult result = client.relayLetter(
                    letter.id(), selfId, letter.recipient(), letter.timestamp(System.currentTimeMillis()), wire);
            if (result.status() == CloudClient.RelayStatus.DELIVERED_DIRECT && result.encryptedReceipt() != null) {
                if (verifyReceipt(pub, selfId, letter.recipient(), letter.id(), result.encryptedReceipt())) {
                    return result;
                }
                return new CloudClient.RelayResult(CloudClient.RelayStatus.STORED_OFFLINE, null, I18n.t("等待加密回执"));
            }
            return result;
        } catch (IOException | GeneralSecurityException | RuntimeException error) {
            return new CloudClient.RelayResult(CloudClient.RelayStatus.UNAVAILABLE, null, error.getMessage());
        }
    }

    void cancelCloudLetter(UUID letterId) {
        if (!enabled || client == null || letterId == null) return;
        PetNetwork.background("pet-cloud-cancel", () -> {
            try {
                client.cancelRelayedLetter(letterId, UUID.fromString(pet.uid));
            } catch (IOException | RuntimeException ignored) {}
        });
    }

    /** Executes one sync cycle: heartbeat self card, pull cloud directory, decrypt incoming letters, apply receipts, and handle update notices. */
    synchronized void syncOnce() {
        CloudClient activeClient = client;
        if (!enabled || activeClient == null) return;
        PetNetwork net = pet.services == null ? null : pet.services.network;
        Mailbox mailbox = pet.services == null ? null : pet.services.mailbox;
        if (net == null || net.mail == null || pet.uid == null) return;
        try {
            UUID selfId = UUID.fromString(pet.uid);
            CloudClient.AccountCard selfCard = new CloudClient.AccountCard(
                    selfId,
                    net.mail.cipher.publicText(),
                    pet.networkDisplayName(),
                    pet.networkArt(),
                    pet.pack == null ? "#E6A154" : pet.pack.getProperty("coat", "#E6A154"),
                    pet.pack == null ? "#FFF1D5" : pet.pack.getProperty("cream", "#FFF1D5"),
                    pet.data.getProperty("signature", ""),
                    activeAppVersion(),
                    true,
                    System.currentTimeMillis()
            );
            activeClient.heartbeat(selfCard, needsTakeover);
            needsTakeover = false;
            sessionReplaced = false;
            CloudClient.SyncPayload payload = activeClient.sync(selfId, activeAppVersion());
            state = CloudClient.ConnectionState.ONLINE;
            statusDetail = I18n.t("已连接云端服务器");

            Set<UUID> serverFriends = new HashSet<>();
            if (payload.contacts() != null) {
                for (CloudClient.AccountCard card : payload.contacts()) {
                    if (card == null || card.accountId() == null || card.accountId().equals(selfId)) continue;
                    serverFriends.add(card.accountId());
                    directory.put(card.accountId(), card);
                    if (card.signature() != null && !card.signature().isBlank()) {
                        net.signatures.put(card.accountId(), card.signature());
                    }
                    // Server /api/v1/sync contacts() contains confirmed cloud friends; promote non-blocked local entries to "friend".
                    boolean isBlocked = net.social != null && net.social.blocked(card.accountId());
                    cachePeerInDirectory(card, isBlocked ? null : "friend");
                }
            }
            // Self-heal: mirror any locally-accepted friends missing from the cloud server (e.g. accepted on an older build).
            if (net.social != null) {
                for (LanDirectory.Contact local : net.social.book.values()) {
                    if (local != null && "friend".equals(local.relation())
                            && !serverFriends.contains(local.id())
                            && syncedAcceptedFriends.add(local.id())) {
                        try { activeClient.sendFriendAction(selfId, local.id(), "accepted"); } catch (Exception ignored) {}
                    }
                }
            }

            if (payload.friendEvents() != null && net.social != null) {
                for (CloudClient.FriendEvent event : payload.friendEvents()) {
                    if (event == null || event.accountId() == null || event.card() == null) continue;
                    directory.put(event.accountId(), event.card());
                    if ("request".equals(event.action())) {
                        cachePeerInDirectory(event.card(), "incoming");
                        SwingUtilities.invokeLater(() -> pet.say(I18n.t("收到云端好友申请，去附近小狗看看。")));
                    } else if ("accepted".equals(event.action())) {
                        cachePeerInDirectory(event.card(), "friend");
                    } else if (event.action()!=null && event.action().startsWith("walk:")) {
                        SwingUtilities.invokeLater(()->{
                            if(enabled)pet.longActivity.party.receive(pet,event.card().toProfile(),event.action());
                        });
                    } else if ("knock".equals(event.action())) {
                        if (net.social.friend(event.accountId()) && !net.social.hidden()) {
                            PetNetwork.Profile visitorCard = event.card().toProfile();
                            SwingUtilities.invokeLater(() -> FriendVisit.receiveVisit(pet, visitorCard));
                        }
                    }
                }
            }

            if (payload.letters() != null && mailbox != null) {
                for (CloudClient.IncomingRelay incoming : payload.letters()) {
                    receiveCloudLetter(activeClient, net, mailbox, selfId, incoming);
                }
            }

            if (payload.receipts() != null && mailbox != null) {
                for (CloudClient.ReceiptRelay receipt : payload.receipts()) {
                    handleCloudReceipt(net, mailbox, selfId, receipt);
                }
            }

            if (pushUpdatesEnabled && payload.update() != null) {
                CloudClient.UpdateNotice notice = payload.update();
                if (notice.version() > activeAppVersion() && !dismissedUpdates.contains(notice.version())) {
                    if (activeClient instanceof CloudClient.HttpCloudClient) {
                        // Silently pre-cache and verify the .pup package in background before notifying the user
                        precacheUpdateAsync(activeClient, notice);
                    } else {
                        boolean isNew = pendingUpdate == null || pendingUpdate.version() != notice.version();
                        pendingUpdate = notice;
                        if (isNew) {
                            SwingUtilities.invokeLater(() -> pet.say(I18n.t("服务器推送了新版本 ") + notice.label() + I18n.t("，要不要升级由你决定~")));
                        }
                    }
                }
            }
        } catch (CloudClient.SessionReplacedException replaced) {
            boolean firstNotice = !sessionReplaced;
            sessionReplaced = true;
            needsTakeover = false;
            state = CloudClient.ConnectionState.ERROR;
            statusDetail = I18n.t("已在另一台设备接管云端联机，本机已自动暂停（单机不受影响）");
            if (firstNotice) {
                SwingUtilities.invokeLater(() -> pet.say(I18n.t("我在另一台电脑上线啦，这边先切回单机模式～")));
            }
        } catch (IOException | RuntimeException error) {
            state = CloudClient.ConnectionState.ERROR;
            statusDetail = I18n.t("云端暂不可达：") + (error.getMessage() == null ? I18n.t("连接失败") : error.getMessage());
        }
    }

    private void receiveCloudLetter(CloudClient activeClient, PetNetwork net, Mailbox mailbox, UUID selfId, CloudClient.IncomingRelay relay) {
        if (relay == null || relay.senderId() == null || relay.encryptedEnvelope() == null) return;
        try {
            if (net.social != null && net.social.blocked(relay.senderId())) return;
            String keyText = resolvePublicKey(relay.senderId());
            if (keyText == null || keyText.isBlank()) return;
            PublicKey senderKey = MailCipher.publicKey(keyText);
            byte[] cipherBytes = Base64.getUrlDecoder().decode(relay.encryptedEnvelope());
            byte[] clear = net.mail.cipher.open(senderKey, "letter " + relay.senderId() + " " + selfId, cipherBytes);
            PetMail.Letter letter = json.fromJson(new String(clear, StandardCharsets.UTF_8), PetMail.Letter.class);
            if (letter == null || !letter.valid() || !relay.senderId().equals(letter.sender()) || !selfId.equals(letter.recipient())) {
                return;
            }
            boolean fresh = mailbox.receive(letter);
            if (fresh) {
                String from = letter.from() == null || letter.from().isBlank() ? I18n.t("云端好友") : letter.from();
                SwingUtilities.invokeLater(() -> pet.say(from + I18n.t(" 给你寄来了一封信！")));
            }
            // Self-heal: if we received a verified cloud letter from someone still marked outgoing/incoming, promote to friend
            if (net.social != null && !net.social.friend(relay.senderId()) && !net.social.blocked(relay.senderId())) {
                LanDirectory.Contact existing = net.social.lookup(relay.senderId());
                if (existing != null) {
                    net.social.change(existing, "friend", existing.open());
                } else {
                    CloudClient.AccountCard card = directory.get(relay.senderId());
                    if (card == null) {
                        try { card = activeClient.lookupAccount(relay.senderId()); } catch (Exception ignored) {}
                    }
                    if (card != null) cachePeerInDirectory(card, "friend");
                }
                notifyFriendActionAsync(relay.senderId(), "accepted");
            }
            byte[] receiptBytes = net.mail.cipher.seal(
                    senderKey,
                    "receipt " + relay.senderId() + " " + selfId,
                    letter.id().toString().getBytes(StandardCharsets.US_ASCII)
            );
            String receiptWire = Base64.getUrlEncoder().withoutPadding().encodeToString(receiptBytes);
            activeClient.ackDelivered(letter.id(), selfId, receiptWire);
        } catch (IOException | GeneralSecurityException | RuntimeException ignored) {}
    }

    private void handleCloudReceipt(PetNetwork net, Mailbox mailbox, UUID selfId, CloudClient.ReceiptRelay receipt) {
        if (receipt == null || receipt.letterId() == null || receipt.recipientId() == null || receipt.encryptedReceipt() == null) {
            return;
        }
        try {
            String keyText = resolvePublicKey(receipt.recipientId());
            if (keyText == null || keyText.isBlank()) return;
            PublicKey peerKey = MailCipher.publicKey(keyText);
            if (verifyReceipt(peerKey, selfId, receipt.recipientId(), receipt.letterId(), receipt.encryptedReceipt())) {
                mailbox.deliveredById(receipt.letterId());
            }
        } catch (IOException | GeneralSecurityException | RuntimeException ignored) {}
    }

    private boolean verifyReceipt(PublicKey peerKey, UUID senderId, UUID recipientId, UUID letterId, String receiptWire) {
        try {
            PetNetwork net = pet.services == null ? null : pet.services.network;
            if (net == null || net.mail == null) return false;
            byte[] clear = net.mail.cipher.open(
                    peerKey,
                    "receipt " + senderId + " " + recipientId,
                    Base64.getUrlDecoder().decode(receiptWire)
            );
            return letterId.toString().equals(new String(clear, StandardCharsets.US_ASCII));
        } catch (GeneralSecurityException | RuntimeException invalid) {
            return false;
        }
    }

    private String resolvePublicKey(UUID peerId) throws IOException {
        // TOFU priority: prefer locally pinned public key over cloud-supplied directory card
        PetNetwork net = pet.services == null ? null : pet.services.network;
        if (net != null && net.social != null) {
            LanDirectory.Contact c = net.social.lookup(peerId);
            if (c != null && c.key() != null && !c.key().isBlank()) return c.key();
        }
        CloudClient.AccountCard cached = directory.get(peerId);
        if (cached != null && cached.publicKey() != null && !cached.publicKey().isBlank()) return cached.publicKey();
        if (client != null) {
            CloudClient.AccountCard remote = client.lookupAccount(peerId);
            if (remote != null && remote.publicKey() != null && !remote.publicKey().isBlank()) {
                directory.put(peerId, remote);
                return remote.publicKey();
            }
        }
        return null;
    }

    private void cachePeerInDirectory(CloudClient.AccountCard card, String relationOverride) {
        PetNetwork net = pet.services == null ? null : pet.services.network;
        if (net == null || net.social == null || card.publicKey() == null || card.publicKey().isBlank()) return;
        LanDirectory.Contact prior = net.social.lookup(card.accountId());
        // TOFU: never silently overwrite an already pinned peer public key
        String pinnedKey = (prior != null && prior.key() != null && !prior.key().isBlank()) ? prior.key() : card.publicKey();
        String relation = relationOverride != null ? relationOverride : (prior != null ? prior.relation() : "known");
        boolean open = prior != null && prior.open();
        String addr = prior != null && prior.address() != null ? prior.address() : "0.0.0.0";
        int udp = prior != null && prior.udp() > 0 ? prior.udp() : PetNetwork.DISCOVERY_PORT;
        LanDirectory.Contact updated = new LanDirectory.Contact(
                card.accountId(), pinnedKey, addr, udp, card.toProfile(), relation, open);
        if (relationOverride != null || net.social.book.containsKey(card.accountId())) {
            net.social.save(updated);
        } else {
            net.social.visitors.put(card.accountId(), updated);
        }
    }

    private Path updateCacheFile(int version) {
        return pet.home.resolve("updates").resolve("cached-v" + version + ".pup");
    }

    private void precacheUpdateAsync(CloudClient activeClient, CloudClient.UpdateNotice notice) {
        if (pendingUpdate != null && pendingUpdate.version() == notice.version()) return;
        int ver = notice.version();
        if (!cachingVersions.add(ver)) return;
        PetNetwork.background("pet-cloud-precache-v" + ver, () -> {
            try {
                Path target = updateCacheFile(ver);
                Files.createDirectories(target.getParent());
                boolean valid = false;
                if (Files.isRegularFile(target)) {
                    try {
                        PetUpdates.Bundle existing = PetUpdates.readDropped(target);
                        valid = existing.kind() == PetUpdates.Kind.APP && existing.version() == ver;
                    } catch (Exception ignored) {
                        Files.deleteIfExists(target);
                    }
                }
                if (!valid) {
                    byte[] bytes = activeClient.downloadUpdate(notice);
                    Path part = target.resolveSibling("cached-v" + ver + ".pup.part");
                    try {
                        Files.write(part, bytes);
                        PetUpdates.Bundle bundle = PetUpdates.readDropped(part);
                        if (bundle.kind() != PetUpdates.Kind.APP || bundle.version() != ver) {
                            throw new IOException("Invalid precached bundle version");
                        }
                        Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                    } catch (AtomicMoveNotSupportedException e) {
                        Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
                    } catch (Exception err) {
                        Files.deleteIfExists(part);
                        throw err;
                    }
                }
                cachedUpdates.put(ver, target);
                if (!enabled || !pushUpdatesEnabled || dismissedUpdates.contains(ver) || ver <= activeAppVersion()) return;
                boolean isNew = pendingUpdate == null || pendingUpdate.version() != ver;
                pendingUpdate = notice;
                if (isNew) {
                    SwingUtilities.invokeLater(() -> pet.say(I18n.t("新版本 ") + notice.label() + I18n.t(" 已下载就绪，点「云端联机」即可立即升级~")));
                }
            } catch (Exception ignored) {
                // Silent failure on flaky network: will retry cleanly on next sync without bothering the user
            } finally {
                cachingVersions.remove(ver);
            }
        });
    }

    /** Installs a server-pushed .pup update (using local pre-cached file when ready for instant upgrade). */
    void installPushedUpdate(CloudClient.UpdateNotice notice) throws IOException {
        if (client == null || notice == null) throw new IOException(I18n.t("没有可安装的云端更新"));
        Path cached = cachedUpdates.get(notice.version());
        if (cached == null) {
            Path diskCache = updateCacheFile(notice.version());
            if (Files.isRegularFile(diskCache)) cached = diskCache;
        }
        Path tmp = null;
        Path source = cached;
        try {
            if (source == null || !Files.isRegularFile(source)) {
                byte[] bytes = client.downloadUpdate(notice);
                tmp = Files.createTempFile("desk-pup-cloud-", ".pup");
                Files.write(tmp, bytes);
                source = tmp;
            }
            PetUpdates.Bundle bundle;
            try {
                bundle = PetUpdates.readDropped(source);
            } catch (GeneralSecurityException invalid) {
                if (cached != null) Files.deleteIfExists(cached);
                cachedUpdates.remove(notice.version());
                throw new IOException(I18n.t("更新包签名校验失败"), invalid);
            } catch (Exception invalid) {
                if (cached != null) Files.deleteIfExists(cached);
                cachedUpdates.remove(notice.version());
                throw new IOException(I18n.t("无法读取更新包：") + invalid.getMessage(), invalid);
            }
            if (bundle.kind() != PetUpdates.Kind.APP) throw new IOException(I18n.t("更新包类型无效"));
            PetNetwork net = pet.services == null ? null : pet.services.network;
            if (net == null || !net.updates.accept(bundle)) {
                throw new IOException(I18n.t("该更新包版本不高于当前版本"));
            }
            if (cached != null) Files.deleteIfExists(cached);
            cachedUpdates.remove(notice.version());
            pendingUpdate = null;
            net.announce();
            SwingUtilities.invokeLater(pet::applyUpdate);
        } finally {
            if (tmp != null) Files.deleteIfExists(tmp);
        }
    }

    private int activeAppVersion() {
        PetNetwork net = pet.services == null ? null : pet.services.network;
        return net != null ? net.updates.active : PetUpdates.BASE_VERSION;
    }
}
