import java.nio.file.*;
import java.util.*;

public class I18nTest {
    private static void check(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    public static void main(String[] args) throws Exception {
        // 1. Supported languages and code/locale mapping
        check(I18n.Lang.values().length == 10, "expected 10 supported languages");
        check(I18n.Lang.fromCode("zh-CN") == I18n.Lang.ZH_CN, "zh-CN mapping");
        check(I18n.Lang.fromCode("zh_TW") == I18n.Lang.ZH_TW, "zh_TW mapping");
        check(I18n.Lang.fromCode("ja") == I18n.Lang.JA, "ja mapping");
        check(I18n.Lang.fromLocale(Locale.JAPAN) == I18n.Lang.JA, "Locale.JAPAN mapping");
        check(I18n.Lang.fromLocale(Locale.US) == I18n.Lang.EN, "Locale.US mapping");
        check(I18n.Lang.fromLocale(Locale.KOREA) == I18n.Lang.KO, "Locale.KOREA mapping");
        check(I18n.Lang.fromLocale(Locale.GERMANY) == I18n.Lang.DE, "Locale.GERMANY mapping");
        check(I18n.Lang.fromLocale(Locale.FRANCE) == I18n.Lang.FR, "Locale.FRANCE mapping");

        // 2. Every non-zh-CN language pack loads and covers core keys
        Map<String, String> enBundle = I18n.bundle(I18n.Lang.EN);
        check(enBundle.size() >= 1000, "en bundle too small: " + enBundle.size());
        for (I18n.Lang lang : I18n.Lang.values()) {
            I18n.setLanguage(lang);
            if (lang != I18n.Lang.ZH_CN) {
                Map<String, String> b = I18n.bundle(lang);
                check(b.size() == enBundle.size(),
                        lang.code + " bundle size " + b.size() + " != en size " + enBundle.size());
            }
            String adopt = I18n.t("领养它");
            String exit = I18n.t("下班退出");
            String settings = I18n.t("设置");
            check(adopt != null && !adopt.isBlank(), lang.code + " missing adopt");
            check(exit != null && !exit.isBlank(), lang.code + " missing exit");
            check(settings != null && !settings.isBlank(), lang.code + " missing settings");
            if (lang != I18n.Lang.ZH_CN && lang != I18n.Lang.ZH_TW) {
                check(!adopt.equals("领养它"), lang.code + " adopt not translated");
                check(!settings.equals("设置"), lang.code + " settings not translated");
            }
            // Format string sanity checks
            String langMenu = I18n.tf("语言（%s）", lang.nativeName);
            check(langMenu.contains(lang.nativeName), lang.code + " langMenu format failed: " + langMenu);
            String roster = I18n.tf("我的宠物 (%d/%d) · 换班与预览", 2, 5);
            check(roster.contains("2") && roster.contains("5"), lang.code + " roster format failed: " + roster);
            String switched = I18n.tf("已切换到 %s。", lang.nativeName);
            check(switched.contains(lang.nativeName), lang.code + " switched format failed: " + switched);
        }

        // 3. Persistence round-trip
        Path tmpHome = Files.createTempDirectory("deskpup-i18n-test");
        try {
            Properties props = new Properties();
            I18n.persistChoice(tmpHome, props, I18n.Lang.JA);
            check("ja".equals(props.getProperty("language")), "language saved to properties");
            check(Files.exists(tmpHome.resolve("language.txt")), "language.txt created");

            I18n.setLanguage(I18n.Lang.EN);
            I18n.Lang restored = I18n.init(tmpHome, props);
            check(restored == I18n.Lang.JA, "restored language from properties: " + restored);

            // Fallback to language.txt when properties has no language
            I18n.setLanguage(I18n.Lang.EN);
            I18n.Lang fromFile = I18n.init(tmpHome, new Properties());
            check(fromFile == I18n.Lang.JA, "restored language from language.txt: " + fromFile);
        } finally {
            Files.deleteIfExists(tmpHome.resolve("language.txt"));
            Files.deleteIfExists(tmpHome);
            I18n.setLanguage(I18n.Lang.ZH_CN);
        }
    }
}
