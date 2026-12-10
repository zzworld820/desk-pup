import com.google.gson.Gson;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;

/** Verifies multi-pet roster (max 3), independent pet IDs/names/companionship, account ID/signature preservation, shift-change, and friend card appearance updates. */
public class PetRosterTest {
    static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    public static void main(String[] args) throws Exception {
        // 1. Legacy single-pet migration preserves name, companionshipStart, minutes, and account UUID/signature
        Pup pet = new Pup();
        pet.packs.addAll(Pup.builtInDogs());
        String accountUid = UUID.randomUUID().toString();
        pet.uid = accountUid;
        pet.data.setProperty("uuid", accountUid);
        pet.data.setProperty("signature", "今天也准点下班");
        pet.data.setProperty("id", "mantou");
        pet.data.setProperty("name", "老馒头");
        pet.data.setProperty("companionshipStart", "2026-12-01");
        pet.data.setProperty("minutes", "185");
        pet.data.setProperty("food", "92");
        pet.data.setProperty("mood", "88");
        pet.data.setProperty("energy", "160");
        pet.data.setProperty("energyMax", String.valueOf(Pup.MAX_ENERGY));
        pet.data.setProperty("mealMemory.zip", "2");

        PetRoster.PetRecord first = PetRoster.ensureActiveRecord(pet.data, "mantou", "馒头", LocalDate.of(2026, 12, 10));
        PetRoster.applyToLiveProperties(pet.data, first);
        pet.activePetId = first.petId;
        pet.pack = pet.findPack(first.packId);
        pet.title = first.name;
        pet.dog = new Dog(pet.pack);
        pet.food = first.food;
        pet.mood = first.mood;
        pet.energy = first.energy;
        pet.minutes = first.minutes;
        pet.save();

        check(first.name.equals("老馒头"), "migrated pet name mismatch");
        check(first.minutes == 185, "migrated minutes mismatch");
        check(first.companionshipDays(LocalDate.of(2026, 12, 10)) == 10, "migrated companionship days mismatch");
        check(PetRoster.PetRecord.formatDuration(185).equals("3 小时 5 分"), "duration format mismatch");

        // 2. Adopt 2nd and 3rd pets -> each gets independent petId, name, companionshipStart, and minutes
        Properties chestnutPack = pet.findPack("chestnut");
        Properties sesamePack = pet.findPack("sesame");
        PetRoster.PetRecord second = pet.adoptAdditionalPet(chestnutPack, "团子花卷", false);
        check(!second.petId.equals(first.petId), "second pet must have distinct petId");
        check(pet.activePetId.equals(second.petId), "newly adopted pet should become active");
        check(pet.title.equals("团子花卷"), "active title should switch to 2nd pet");
        check(pet.minutes == 0, "new pet minutes must start at 0");
        check(pet.uid.equals(accountUid), "account UUID must stay unchanged");
        check(pet.data.getProperty("signature").equals("今天也准点下班"), "account signature must stay unchanged");

        // Simulate 42 minutes of companionship with 2nd pet
        pet.minutes = 42;
        pet.mood = 95;
        pet.save();

        // Adopt 3rd pet (panda)
        PetRoster.PetRecord third = pet.adoptAdditionalPet(sesamePack, "滚滚芝麻", false);
        check(pet.ownedPets().size() == 3, "should have 3 owned pets");
        check(pet.pack.getProperty("art").equals("sesame"), "3rd pet art should be sesame");

        // 3. Enforce max 3 pets cap
        boolean rejectedFourth = false;
        try {
            pet.adoptAdditionalPet(pet.findPack("mantou"), "第四只", false);
        } catch (IllegalStateException expected) {
            rejectedFourth = true;
        }
        check(rejectedFourth, "should reject adopting a 4th pet");

        // 4. Switch back to 1st pet -> verifies full isolation of minutes, food, mood, and mealMemory
        pet.switchToPet(first.petId, false);
        check(pet.title.equals("老馒头"), "switching back should restore 1st pet name");
        check(pet.minutes == 185, "1st pet minutes should remain 185");
        check(pet.food == 92 && pet.mood == 88, "1st pet stats should remain intact");
        check("2".equals(pet.data.getProperty("mealMemory.zip")), "1st pet mealMemory should remain intact");
        check(pet.data.getProperty("signature").equals("今天也准点下班"), "account signature still intact");

        // Switch to 2nd pet and rename it independently
        pet.switchToPet(second.petId, false);
        check(pet.minutes == 42 && pet.mood == 95, "2nd pet independent minutes/mood should be preserved");
        check(pet.renamePet(third.petId, "大熊猫滚滚"), "renaming resting pet should succeed");
        check(PetRoster.find(pet.data, third.petId).name.equals("大熊猫滚滚"), "resting pet rename persisted");
        check(pet.title.equals("团子花卷"), "renaming resting pet must not overwrite active pet name");

        // 5. ShiftChange animation lifecycle
        pet.shiftChange.start(pet, new Dog(chestnutPack), new Dog(sesamePack), "大熊猫滚滚", 1_000_000_000L);
        check(pet.shiftChange.active(1_500_000_000L), "shift change should be active during exit");
        pet.shiftChange.step(pet, 2_200_000_000L);
        check(pet.speech.contains("大熊猫滚滚"), "shift change should announce incoming pet at midpoint");
        check(!pet.shiftChange.active(3_500_000_000L), "shift change should complete after total duration");

        // 6. SocialDirectory updates saved friend card when a friend switches pet art (even with same name)
        Path friendDir = Files.createTempDirectory("pup-friend-art");
        MailCipher friendCipher = new MailCipher(friendDir);
        UUID friendId = UUID.randomUUID();
        PetNetwork net = new PetNetwork(pet, new Mailbox(Pup.home));
        LanDirectory social = net.social;
        long now = System.currentTimeMillis();
        var msg1 = new LanDirectory.Message("card", friendId, "同事", "摸鱼中", "terrier", "#E6A154", "#FFF1D5", 12345, now, UUID.randomUUID(), 12346);
        String wire1 = "PUP3 MSG " + friendCipher.publicText() + " " + Base64.getUrlEncoder().encodeToString(
                friendCipher.seal(MailCipher.publicKey(social.cipher.publicText()), "social", new Gson().toJson(msg1).getBytes(StandardCharsets.UTF_8)));
        social.receive(wire1, InetAddress.getLoopbackAddress(), now);
        social.change(social.lookup(friendId), "friend", false);
        check(social.contacts().get(friendId).art().equals("terrier"), "friend initial art should be terrier");

        var msg2 = new LanDirectory.Message("card", friendId, "同事", "摸鱼中", "sesame", "#333B45", "#F7F8F9", 12345, now + 1000, UUID.randomUUID(), 12346);
        String wire2 = "PUP3 MSG " + friendCipher.publicText() + " " + Base64.getUrlEncoder().encodeToString(
                friendCipher.seal(MailCipher.publicKey(social.cipher.publicText()), "social", new Gson().toJson(msg2).getBytes(StandardCharsets.UTF_8)));
        social.receive(wire2, InetAddress.getLoopbackAddress(), now + 1000);
        check(social.contacts().get(friendId).art().equals("sesame"), "friend switched pet art must update saved friend card");

        System.out.println("PASS multi-pet roster, independent stats, cap of 3, shift-change, and friend art sync");
    }
}
