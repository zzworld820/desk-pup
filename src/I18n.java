import java.io.*;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

final class I18n {
    enum Lang {
        ZH_CN("zh-CN", "简体中文", Locale.SIMPLIFIED_CHINESE),
        ZH_TW("zh-TW", "繁體中文", Locale.TRADITIONAL_CHINESE),
        EN("en", "English", Locale.ENGLISH),
        JA("ja", "日本語", Locale.JAPANESE),
        KO("ko", "한국어", Locale.KOREAN),
        ES("es", "Español", Locale.forLanguageTag("es")),
        FR("fr", "Français", Locale.FRENCH),
        DE("de", "Deutsch", Locale.GERMAN),
        PT("pt", "Português", Locale.forLanguageTag("pt-BR")),
        RU("ru", "Русский", Locale.forLanguageTag("ru"));

        final String code;
        final String nativeName;
        final Locale locale;

        Lang(String code, String nativeName, Locale locale) {
            this.code = code;
            this.nativeName = nativeName;
            this.locale = locale;
        }

        @Override public String toString() { return nativeName; }

        static Lang fromCode(String raw) {
            if (raw == null || raw.isBlank()) return null;
            String norm = raw.trim().replace('_', '-').toLowerCase(Locale.ROOT);
            for (Lang lang : values()) {
                if (lang.code.toLowerCase(Locale.ROOT).equals(norm)) return lang;
            }
            if (norm.startsWith("zh-tw") || norm.startsWith("zh-hk") || norm.startsWith("zh-mo") || norm.contains("hant")) {
                return ZH_TW;
            }
            if (norm.startsWith("zh")) return ZH_CN;
            if (norm.startsWith("en")) return EN;
            if (norm.startsWith("ja")) return JA;
            if (norm.startsWith("ko")) return KO;
            if (norm.startsWith("es")) return ES;
            if (norm.startsWith("fr")) return FR;
            if (norm.startsWith("de")) return DE;
            if (norm.startsWith("pt")) return PT;
            if (norm.startsWith("ru")) return RU;
            return null;
        }

        static Lang fromLocale(Locale locale) {
            if (locale == null) return EN;
            Lang matched = fromCode(locale.toLanguageTag());
            return matched != null ? matched : EN;
        }
    }

    private static volatile Lang current = Lang.ZH_CN;
    private static final Map<Lang, Map<String, String>> CACHE = new ConcurrentHashMap<>();
    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    static Lang language() { return current; }

    static boolean isChinese() { return current == Lang.ZH_CN || current == Lang.ZH_TW; }

    static void setLanguage(Lang lang) {
        if (lang == null || lang == current) return;
        current = lang;
        for (Runnable listener : LISTENERS) {
            try { listener.run(); } catch (RuntimeException ignored) {}
        }
    }

    static void addListener(Runnable listener) {
        if (listener != null) LISTENERS.add(listener);
    }

    static void removeListener(Runnable listener) {
        LISTENERS.remove(listener);
    }

    static Lang init(Path home, Properties savedData) {
        Lang chosen = Lang.fromCode(System.getProperty("desk.lang"));
        if (chosen == null && savedData != null) {
            chosen = Lang.fromCode(savedData.getProperty("language"));
        }
        if (chosen == null && home != null) {
            chosen = readLanguageFile(home.resolve("language.txt"));
        }
        if (chosen == null) {
            Path jarDir = jarDirectory();
            if (jarDir != null) chosen = readLanguageFile(jarDir.resolve("install-lang.txt"));
        }
        if (chosen == null) {
            chosen = Lang.fromLocale(Locale.getDefault());
        }
        current = chosen;
        return chosen;
    }

    static void persistChoice(Path home, Properties savedData, Lang lang) {
        if (lang == null) return;
        setLanguage(lang);
        if (savedData != null) savedData.setProperty("language", lang.code);
        if (home != null) {
            try {
                Files.createDirectories(home);
                Files.writeString(home.resolve("language.txt"), lang.code + "\n", StandardCharsets.UTF_8);
            } catch (IOException ignored) {}
        }
    }

    private static Lang readLanguageFile(Path file) {
        try {
            if (file != null && Files.isRegularFile(file)) {
                return Lang.fromCode(Files.readString(file, StandardCharsets.UTF_8));
            }
        } catch (IOException ignored) {}
        return null;
    }

    private static Path jarDirectory() {
        try {
            var source = I18n.class.getProtectionDomain().getCodeSource();
            if (source == null || source.getLocation() == null) return null;
            Path loc = Path.of(source.getLocation().toURI());
            return Files.isDirectory(loc) ? loc : loc.getParent();
        } catch (URISyntaxException | IllegalArgumentException | SecurityException ignored) {
            return null;
        }
    }

    static String t(String zh) {
        if (zh == null || zh.isEmpty()) return zh;
        Lang lang = current;
        if (lang == Lang.ZH_CN) return zh;
        String translated = bundle(lang).get(zh);
        if (translated != null && !translated.isEmpty()) return translated;
        if (lang != Lang.EN) {
            String en = bundle(Lang.EN).get(zh);
            if (en != null && !en.isEmpty()) return en;
        }
        return zh;
    }

    static String tf(String zhFormat, Object... args) {
        if (zhFormat == null) return "";
        String pattern = t(zhFormat);
        try {
            return String.format(current.locale, pattern, args);
        } catch (IllegalFormatException bad) {
            try {
                return String.format(Locale.ROOT, zhFormat, args);
            } catch (IllegalFormatException ignored) {
                return pattern;
            }
        }
    }

    static Map<String, String> bundle(Lang lang) {
        if (lang == null || lang == Lang.ZH_CN) return Map.of();
        return CACHE.computeIfAbsent(lang, I18n::loadBundle);
    }

    private static Map<String, String> loadBundle(Lang lang) {
        String resource = "/i18n/" + lang.code + ".tsv";
        Map<String, String> map = new LinkedHashMap<>();
        try (InputStream in = I18n.class.getResourceAsStream(resource)) {
            if (in == null) return map;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.isEmpty() || line.startsWith("#")) continue;
                    int tab = line.indexOf('\t');
                    if (tab <= 0) continue;
                    String key = unescape(line.substring(0, tab));
                    String val = unescape(line.substring(tab + 1));
                    map.put(key, val);
                }
            }
        } catch (IOException ignored) {}
        return Collections.unmodifiableMap(map);
    }

    static String unescape(String s) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\\' && i + 1 < s.length()) {
                char next = s.charAt(++i);
                switch (next) {
                    case 'n' -> out.append('\n');
                    case 'r' -> out.append('\r');
                    case 't' -> out.append('\t');
                    case '\\' -> out.append('\\');
                    default -> { out.append('\\'); out.append(next); }
                }
            } else {
                out.append(ch);
            }
        }
        return out.toString();
    }
}
