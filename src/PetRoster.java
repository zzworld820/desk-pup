import com.google.gson.Gson;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Manages up to MAX_PETS owned pets under one account UUID and signature. */
final class PetRoster {
    static final int MAX_PETS = 3;
    static final String ACTIVE_KEY = "activePetId";
    static final String PET_PREFIX = "pet.";
    private static final Gson JSON = new Gson();

    static final class PetRecord {
        String petId;
        String packId;
        String name;
        String companionshipStart;
        int minutes;
        int food;
        int energy;
        int mood;
        int affection;
        String lastDish;
        String mealDay;
        int mealCount;
        int lastMealMinute;
        String forageDay;
        Map<String, String> mealMemory;
        long adoptedAt;
        long lastActiveAt;

        PetRecord() {}

        PetRecord(String petId, String packId, String name, String companionshipStart,
                  int minutes, int food, int energy, int mood, int affection,
                  String lastDish, String mealDay, int mealCount, int lastMealMinute,
                  String forageDay, Map<String, String> mealMemory,
                  long adoptedAt, long lastActiveAt) {
            this.petId = petId;
            this.packId = packId;
            this.name = name;
            this.companionshipStart = companionshipStart;
            this.minutes = Math.max(0, minutes);
            this.food = Math.max(0, Math.min(120, food));
            this.energy = Math.max(0, Math.min(Pup.MAX_ENERGY, energy));
            this.mood = Math.max(0, Math.min(100, mood));
            this.affection = Math.max(0, affection);
            this.lastDish = lastDish == null ? "" : lastDish;
            this.mealDay = mealDay == null ? "" : mealDay;
            this.mealCount = Math.max(0, mealCount);
            this.lastMealMinute = Math.max(0, lastMealMinute);
            this.forageDay = forageDay == null ? "" : forageDay;
            this.mealMemory = mealMemory == null ? new LinkedHashMap<>() : new LinkedHashMap<>(mealMemory);
            this.adoptedAt = adoptedAt;
            this.lastActiveAt = lastActiveAt;
        }

        long companionshipDays(LocalDate today) {
            try {
                LocalDate start = LocalDate.parse(companionshipStart == null ? "" : companionshipStart);
                return Math.max(1, ChronoUnit.DAYS.between(start, today) + 1);
            } catch (DateTimeParseException invalid) {
                return 1;
            }
        }

        String shortId() {
            if (petId == null || petId.isBlank()) return "--------";
            return petId.length() > 8 ? petId.substring(0, 8) : petId;
        }

        static String formatDuration(int totalMinutes) {
            int mins = Math.max(0, totalMinutes);
            int hours = mins / 60;
            int rem = mins % 60;
            if (hours == 0) return rem + I18n.t(" 分钟");
            if (rem == 0) return hours + I18n.t(" 小时");
            return hours + I18n.t(" 小时 ") + rem + I18n.t(" 分");
        }
    }

    private PetRoster() {}

    static List<PetRecord> loadAll(Properties data) {
        List<PetRecord> list = new ArrayList<>();
        for (String key : data.stringPropertyNames()) {
            if (!key.startsWith(PET_PREFIX)) continue;
            try {
                PetRecord rec = JSON.fromJson(data.getProperty(key), PetRecord.class);
                if (rec == null || rec.petId == null || rec.petId.isBlank() || rec.packId == null || rec.packId.isBlank()) {
                    continue;
                }
                if (rec.name == null || rec.name.isBlank()) rec.name = I18n.t("小狗");
                if (rec.mealMemory == null) rec.mealMemory = new LinkedHashMap<>();
                list.add(rec);
            } catch (RuntimeException ignored) {}
        }
        list.sort(Comparator.comparingLong((PetRecord r) -> r.adoptedAt).thenComparing(r -> r.petId));
        return list;
    }

    static PetRecord find(Properties data, String petId) {
        if (petId == null || petId.isBlank()) return null;
        String raw = data.getProperty(PET_PREFIX + petId);
        if (raw == null) return null;
        try {
            PetRecord rec = JSON.fromJson(raw, PetRecord.class);
            if (rec != null && rec.mealMemory == null) rec.mealMemory = new LinkedHashMap<>();
            return rec;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    static void put(Properties data, PetRecord record) {
        data.setProperty(PET_PREFIX + record.petId, JSON.toJson(record));
    }

    static boolean remove(Properties data, String petId) {
        if (petId == null || petId.isBlank()) return false;
        return data.remove(PET_PREFIX + petId) != null;
    }

    static String activeId(Properties data) {
        String id = data.getProperty(ACTIVE_KEY);
        if (id != null && find(data, id) != null) return id;
        List<PetRecord> all = loadAll(data);
        return all.isEmpty() ? null : all.get(0).petId;
    }

    static Map<String, String> readMealMemory(Properties data) {
        Map<String, String> map = new LinkedHashMap<>();
        for (String key : data.stringPropertyNames()) {
            if (key.startsWith("mealMemory.")) {
                map.put(key.substring("mealMemory.".length()), data.getProperty(key, "0"));
            }
        }
        return map;
    }

    static void writeMealMemory(Properties data, Map<String, String> mealMemory) {
        data.keySet().removeIf(k -> k.toString().startsWith("mealMemory."));
        if (mealMemory != null) {
            for (var e : mealMemory.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    data.setProperty("mealMemory." + e.getKey(), e.getValue());
                }
            }
        }
    }

    /** Ensures legacy single-pet life.properties is seamlessly wrapped into a PetRecord. */
    static PetRecord ensureActiveRecord(Properties data, String defaultPackId, String defaultName, LocalDate today) {
        String active = activeId(data);
        if (active != null) {
            data.setProperty(ACTIVE_KEY, active);
            return find(data, active);
        }
        String petId = UUID.randomUUID().toString();
        String packId = data.getProperty("id", defaultPackId);
        String name = data.getProperty("name", defaultName);
        String start = data.getProperty("companionshipStart", today.toString());
        int mins = parseInt(data, "minutes", 0);
        int food = parseInt(data, "food", 75);
        int savedMax = Math.max(1, parseInt(data, "energyMax", 100));
        int savedEnergy = Math.max(0, Math.min(savedMax, parseInt(data, "energy", savedMax)));
        int energy = (int) Math.round(savedEnergy * (double) Pup.MAX_ENERGY / savedMax);
        int mood = parseInt(data, "mood", 75);
        int affection = parseInt(data, "affection", 0);
        String lastDish = data.getProperty("lastDish", "");
        String mealDay = data.getProperty("mealDay", "");
        int mealCount = parseInt(data, "mealCount", 0);
        int lastMealMinute = parseInt(data, "lastMealMinute", mins);
        String forageDay = data.getProperty("forageDay", "");
        long now = System.currentTimeMillis();
        PetRecord rec = new PetRecord(petId, packId, name, start, mins, food, energy, mood, affection,
                lastDish, mealDay, mealCount, lastMealMinute, forageDay, readMealMemory(data), now, now);
        put(data, rec);
        data.setProperty(ACTIVE_KEY, petId);
        return rec;
    }

    static PetRecord createNew(String packId, String name, LocalDate today) {
        long now = System.currentTimeMillis();
        return new PetRecord(
                UUID.randomUUID().toString(),
                packId,
                name,
                today.toString(),
                0,
                75,
                Pup.MAX_ENERGY,
                75,
                0,
                "",
                "",
                0,
                0,
                "",
                new LinkedHashMap<>(),
                now,
                now
        );
    }

    static void applyToLiveProperties(Properties data, PetRecord rec) {
        data.setProperty(ACTIVE_KEY, rec.petId);
        data.setProperty("id", rec.packId);
        data.setProperty("name", rec.name);
        data.setProperty("companionshipStart", rec.companionshipStart == null || rec.companionshipStart.isBlank()
                ? LocalDate.now().toString() : rec.companionshipStart);
        data.setProperty("minutes", String.valueOf(rec.minutes));
        data.setProperty("food", String.valueOf(rec.food));
        data.setProperty("energy", String.valueOf(rec.energy));
        data.setProperty("energyMax", String.valueOf(Pup.MAX_ENERGY));
        data.setProperty("mood", String.valueOf(rec.mood));
        data.setProperty("affection", String.valueOf(rec.affection));
        data.setProperty("lastMealMinute", String.valueOf(rec.lastMealMinute));
        if (rec.lastDish == null || rec.lastDish.isBlank()) data.remove("lastDish");
        else data.setProperty("lastDish", rec.lastDish);
        if (rec.mealDay == null || rec.mealDay.isBlank()) data.remove("mealDay");
        else data.setProperty("mealDay", rec.mealDay);
        data.setProperty("mealCount", String.valueOf(rec.mealCount));
        if (rec.forageDay == null || rec.forageDay.isBlank()) data.remove("forageDay");
        else data.setProperty("forageDay", rec.forageDay);
        writeMealMemory(data, rec.mealMemory);
    }

    private static int parseInt(Properties data, String key, int fallback) {
        try {
            return Integer.parseInt(data.getProperty(key, String.valueOf(fallback)));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
