import java.util.*;

public class FriendVisitTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) throws Exception {
        var surface=new java.awt.image.BufferedImage(64,32,java.awt.image.BufferedImage.TYPE_INT_ARGB_PRE);
        var graphics=surface.createGraphics();
        graphics.scale(2,2);
        graphics.fillRect(0,0,32,16);
        var frame=new java.awt.image.BufferedImage(64,32,java.awt.image.BufferedImage.TYPE_INT_ARGB_PRE);
        frame.setRGB(42,12,0x80ffffff);
        FriendVisit.replaceVisitorFrame(graphics,frame,32,16);
        graphics.dispose();
        check(surface.getRGB(5,5)==0 && surface.getRGB(42,12)==0x80ffffff,"old greeting pixels must be replaced");
        Pup pet = new Pup();
        pet.packs.addAll(Pup.builtInDogs());
        pet.pack = pet.packs.get(0);
        pet.title = "馒头";
        pet.uid = UUID.randomUUID().toString();
        pet.data.setProperty("uuid", pet.uid);
        pet.services = new Services(pet);

        PetNetwork net = pet.services.network;
        LanDirectory social = net.social;

        UUID strangerId = UUID.randomUUID();
        UUID friendOnlineId = UUID.randomUUID();
        UUID friendOfflineId = UUID.randomUUID();

        // 1. Non-friend cannot be knocked
        check(!FriendVisit.sendKnock(pet, strangerId, "陌生小狗", true),
                "stranger must not be knockable");

        // 2. Register two confirmed friends (one online on LAN, one offline)
        MailCipher tmpCipher1 = new MailCipher(java.nio.file.Files.createTempDirectory("fv-k1"));
        MailCipher tmpCipher2 = new MailCipher(java.nio.file.Files.createTempDirectory("fv-k2"));
        long now = System.currentTimeMillis();

        PetNetwork.Profile onlineProfile = new PetNetwork.Profile(
                friendOnlineId, "花卷伙伴", "chestnut", "#E6A154", "#FFF1D5", now);
        PetNetwork.Profile offlineProfile = new PetNetwork.Profile(
                friendOfflineId, "离线芝麻", "sesame", "#333B45", "#F7F8F9", now - 300_000L);

        social.save(new LanDirectory.Contact(
                friendOfflineId, tmpCipher2.publicText(), "127.0.0.1", PetNetwork.DISCOVERY_PORT,
                offlineProfile, "friend", false));
        social.save(new LanDirectory.Contact(
                friendOnlineId, tmpCipher1.publicText(), "127.0.0.1", PetNetwork.DISCOVERY_PORT,
                onlineProfile, "friend", false));
        net.nearby.put(friendOnlineId, onlineProfile);

        // 3. FriendHub lists both friends with online friend sorted first
        List<FriendHub.FriendItem> list = FriendHub.listFriends(pet);
        check(list.size() == 2, "expected 2 confirmed friends, got " + list.size());
        check(list.get(0).id().equals(friendOnlineId) && list.get(0).online(),
                "online friend must sort first and be marked online");
        check(list.get(1).id().equals(friendOfflineId) && !list.get(1).online(),
                "offline friend must be marked offline");

        // 4. Offline friend knock gracefully declined
        check(!FriendVisit.sendKnock(pet, friendOfflineId, "离线芝麻", false),
                "offline friend knock should not dispatch outbound trip");

        // 5. Online confirmed friend knock succeeds, activates outbound visit & 15s cooldown
        check(FriendVisit.sendKnock(pet, friendOnlineId, "花卷伙伴", true),
                "online confirmed friend knock must succeed");
        check(pet.friendVisit.outboundActive(System.nanoTime()),
                "outbound visit animation must become active");
        check(FriendVisit.cooldownSeconds(friendOnlineId) > 0,
                "15s knock cooldown must be active");
        check(!FriendVisit.sendKnock(pet, friendOnlineId, "花卷伙伴", true),
                "duplicate knock during cooldown must be blocked");

        // 6. Verify extensible action registry has primary knock + letter slots
        check(FriendHub.ACTIONS.size() >= 2, "extensible action registry must expose knock and letter slots");
        check("knock".equals(FriendHub.ACTIONS.get(0).id()), "first slot must be knock");
        check("letter".equals(FriendHub.ACTIONS.get(1).id()), "second slot must be letter");

        // 7. Verify per-friend correspondence filtering (lettersWith) isolates each friend's letters
        UUID selfId = UUID.fromString(pet.uid);
        PetMail.Letter toFriend1 = new PetMail.Letter(
                UUID.randomUUID(), selfId, friendOnlineId, "馒头", "花卷伙伴", "2026-12-12", "你好呀花卷！", now - 2000);
        PetMail.Letter fromFriend1 = new PetMail.Letter(
                UUID.randomUUID(), friendOnlineId, selfId, "花卷伙伴", "馒头", "2026-12-12", "收到啦馒头！", now - 1000);
        PetMail.Letter toFriend2 = new PetMail.Letter(
                UUID.randomUUID(), selfId, friendOfflineId, "馒头", "离线芝麻", "2026-12-12", "芝麻在不在？", now - 500);
        pet.services.mailbox.queue(toFriend1);
        pet.services.mailbox.receive(fromFriend1);
        pet.services.mailbox.queue(toFriend2);

        List<Mailbox.Entry> f1Letters = FriendHub.lettersWith(pet, friendOnlineId);
        List<Mailbox.Entry> f2Letters = FriendHub.lettersWith(pet, friendOfflineId);
        check(f1Letters.size() == 2, "expected 2 letters exchanged with friend 1, got " + f1Letters.size());
        check(f2Letters.size() == 1, "expected 1 letter exchanged with friend 2, got " + f2Letters.size());
    }
}
