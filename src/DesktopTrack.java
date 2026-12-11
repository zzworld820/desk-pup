import com.sun.jna.*;
import com.sun.jna.win32.StdCallLibrary;
import java.awt.*;
import java.nio.file.Files;
import java.util.*;
import java.util.List;

/** Reads real desktop obstacles (files as boulders, open windows as tiered steps, Dock, MenuBar) for DesktopRace. */
final class DesktopTrack {
    record Boulder(Rectangle bounds, String label, boolean folder) {}
    record Platform(Rectangle bounds, String label, boolean dock, int tier) {}
    record Snapshot(Rectangle screen, Rectangle work, Rectangle menuBar, Platform dock,
                    List<Boulder> boulders, List<Platform> platforms) {}

    private static final String MAC_ICONS = """
            tell application "Finder"
                set out to ""
                repeat with itemRef in (items of desktop)
                    try
                        set p to desktop position of itemRef
                        set out to out & (name of itemRef) & "|" & (item 1 of p) & "," & (item 2 of p) & linefeed
                    end try
                end repeat
                return out
            end tell
            """;

    static Snapshot scan(GraphicsConfiguration config, DesktopShell.Dock dockInfo) {
        Rectangle screen = config.getBounds();
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(config);
        Rectangle work = new Rectangle(
                screen.x + insets.left,
                screen.y + insets.top,
                Math.max(200, screen.width - insets.left - insets.right),
                Math.max(200, screen.height - insets.top - insets.bottom));

        Rectangle menuBar = (DesktopShell.MAC && insets.top >= 12)
                ? new Rectangle(screen.x, screen.y, screen.width, insets.top)
                : null;

        Platform dock = detectDock(screen, work, insets, dockInfo);
        List<Boulder> boulders = scanBoulders(screen, work);
        List<Platform> platforms = scanPlatforms(screen, work);
        return new Snapshot(screen, work, menuBar, dock, boulders, platforms);
    }

    private static Platform detectDock(Rectangle screen, Rectangle work, Insets insets, DesktopShell.Dock dockInfo) {
        if (dockInfo != null && screen.intersects(dockInfo.bounds())) {
            Rectangle inter = dockInfo.bounds().intersection(screen);
            if (inter.width >= 80 && inter.height >= 24) return new Platform(inter, I18n.t("Dock 加速带"), true, 1);
        }
        if (insets.bottom >= 24) {
            Rectangle bar = new Rectangle(screen.x + screen.width / 6, work.y + work.height,
                    screen.width * 2 / 3, insets.bottom);
            return new Platform(bar, DesktopShell.MAC ? I18n.t("Dock 加速带") : I18n.t("任务栏加速带"), true, 1);
        }
        return null;
    }

    private static List<Boulder> scanBoulders(Rectangle screen, Rectangle work) {
        var result = new ArrayList<Boulder>();
        if (DesktopShell.MAC) {
            java.nio.file.Path desktop = null;
            try { desktop = Roaming.directory(); } catch (Exception ignored) {}
            String raw = Roaming.query("/usr/bin/osascript", "-e", MAC_ICONS);
            for (String line : raw.split("\\R")) {
                int bar = line.lastIndexOf('|');
                if (bar <= 0) continue;
                String name = line.substring(0, bar).strip();
                Point pt = DesktopIcons.parse(line.substring(bar + 1).strip());
                if (pt == null || !work.contains(pt)) continue;
                Rectangle box = new Rectangle(pt.x - 28, pt.y - 28, 56, 56).intersection(work);
                if (box.width >= 20 && box.height >= 20) {
                    boolean folder = desktop != null && Files.isDirectory(desktop.resolve(name));
                    result.add(new Boulder(box, shorten(name, 14), folder));
                }
                if (result.size() >= 18) break;
            }
        }
        return result;
    }

    private static List<Platform> scanPlatforms(Rectangle screen, Rectangle work) {
        List<Platform> raw = DesktopShell.MAC ? macWindows(screen, work)
                : DesktopShell.WINDOWS ? winWindows(screen, work)
                : List.of();
        if (raw.size() > 6) raw = raw.subList(0, 6);
        return assignTiers(raw);
    }

    /** Assigns elevation tiers back-to-front so overlapping front windows sit physically higher than rear ones. */
    static List<Platform> assignTiers(List<Platform> frontToBack) {
        var tiered = new ArrayList<Platform>(frontToBack.size());
        for (int i = frontToBack.size() - 1; i >= 0; i--) {
            Platform p = frontToBack.get(i);
            int tier = 1;
            for (Platform behind : tiered) {
                if (behind.bounds().intersects(p.bounds())) {
                    tier = Math.max(tier, Math.min(3, behind.tier() + 1));
                }
            }
            tiered.add(new Platform(p.bounds(), p.label(), p.dock(), tier));
        }
        return tiered;
    }

    private static List<Platform> macWindows(Rectangle screen, Rectangle work) {
        var list = new ArrayList<Platform>();
        try {
            Pointer arr = MacCG.INSTANCE.CGWindowListCopyWindowInfo(1 | 16, 0);
            if (arr == null) return list;
            Pointer kLayer = MacCF.INSTANCE.CFStringCreateWithCString(null, "kCGWindowLayer", 0x08000100);
            Pointer kBounds = MacCF.INSTANCE.CFStringCreateWithCString(null, "kCGWindowBounds", 0x08000100);
            Pointer kOwner = MacCF.INSTANCE.CFStringCreateWithCString(null, "kCGWindowOwnerName", 0x08000100);
            try {
                long n = MacCF.INSTANCE.CFArrayGetCount(arr);
                for (long i = 0; i < n; i++) {
                    Pointer dict = MacCF.INSTANCE.CFArrayGetValueAtIndex(arr, i);
                    int[] layer = new int[1];
                    Pointer lv = MacCF.INSTANCE.CFDictionaryGetValue(dict, kLayer);
                    if (lv != null) MacCF.INSTANCE.CFNumberGetValue(lv, 9, layer);
                    if (layer[0] != 0) continue;
                    Pointer bv = MacCF.INSTANCE.CFDictionaryGetValue(dict, kBounds);
                    if (bv == null) continue;
                    CGRect rect = new CGRect();
                    if (!MacCG.INSTANCE.CGRectMakeWithDictionaryRepresentation(bv, rect)) continue;
                    Rectangle box = new Rectangle((int) rect.x, (int) rect.y, (int) rect.width, (int) rect.height)
                            .intersection(work);
                    if (box.width < 110 || box.height < 90) continue;
                    // Skip giant fullscreen/wallpaper windows that cover almost the entire work area
                    if (box.width > work.width * 0.92 && box.height > work.height * 0.92) continue;
                    String owner = cfString(MacCF.INSTANCE.CFDictionaryGetValue(dict, kOwner));
                    if (owner.equals("java") || owner.equals("Desk Pup") || owner.equals("Dock")) continue;
                    list.add(new Platform(box, shorten(owner.isEmpty() ? I18n.t("窗口") : owner, 12), false, 1));
                }
            } finally {
                MacCF.INSTANCE.CFRelease(arr);
                MacCF.INSTANCE.CFRelease(kLayer);
                MacCF.INSTANCE.CFRelease(kBounds);
                MacCF.INSTANCE.CFRelease(kOwner);
            }
        } catch (Throwable unavailable) {
            /* Graceful fallback when CoreGraphics is unavailable */
        }
        return list;
    }

    private static List<Platform> winWindows(Rectangle screen, Rectangle work) {
        var list = new ArrayList<Platform>();
        try {
            WinUser32.INSTANCE.EnumWindows((hwnd, data) -> {
                if (!WinUser32.INSTANCE.IsWindowVisible(hwnd)) return true;
                WinRect r = new WinRect();
                if (!WinUser32.INSTANCE.GetWindowRect(hwnd, r)) return true;
                Rectangle box = new Rectangle(r.left, r.top, r.right - r.left, r.bottom - r.top).intersection(work);
                if (box.width < 110 || box.height < 90) return true;
                if (box.width > work.width * 0.92 && box.height > work.height * 0.92) return true;
                char[] buf = new char[128];
                int len = WinUser32.INSTANCE.GetWindowTextW(hwnd, buf, buf.length);
                String title = len > 0 ? new String(buf, 0, len).strip() : I18n.t("窗口");
                if (title.isEmpty() || title.equals("Program Manager") || title.equals("Desk Pup")) return true;
                list.add(new Platform(box, shorten(title, 12), false, 1));
                return list.size() < 8;
            }, null);
        } catch (Throwable unavailable) {
            /* Graceful fallback */
        }
        return list;
    }

    public static class WinRect extends Structure {
        public int left, top, right, bottom;
        @Override protected List<String> getFieldOrder() { return List.of("left", "top", "right", "bottom"); }
    }

    private interface WinEnumProc extends StdCallLibrary.StdCallCallback {
        boolean callback(Pointer hwnd, Pointer data);
    }

    private interface WinUser32 extends StdCallLibrary {
        WinUser32 INSTANCE = Native.load("user32", WinUser32.class);
        boolean EnumWindows(WinEnumProc enumFunc, Pointer data);
        boolean IsWindowVisible(Pointer hwnd);
        boolean GetWindowRect(Pointer hwnd, WinRect rect);
        int GetWindowTextW(Pointer hwnd, char[] buf, int maxCount);
    }

    private static String cfString(Pointer ptr) {
        if (ptr == null) return "";
        byte[] buf = new byte[256];
        return MacCF.INSTANCE.CFStringGetCString(ptr, buf, buf.length, 0x08000100)
                ? Native.toString(buf, "UTF-8") : "";
    }

    private static String shorten(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    public static class CGRect extends Structure {
        public double x, y, width, height;
        @Override protected List<String> getFieldOrder() { return List.of("x", "y", "width", "height"); }
    }

    private interface MacCG extends Library {
        MacCG INSTANCE = Native.load("CoreGraphics", MacCG.class);
        Pointer CGWindowListCopyWindowInfo(int option, int relativeToWindow);
        boolean CGRectMakeWithDictionaryRepresentation(Pointer dict, CGRect rect);
    }

    private interface MacCF extends Library {
        MacCF INSTANCE = Native.load("CoreFoundation", MacCF.class);
        long CFArrayGetCount(Pointer arr);
        Pointer CFArrayGetValueAtIndex(Pointer arr, long idx);
        Pointer CFDictionaryGetValue(Pointer dict, Pointer key);
        boolean CFNumberGetValue(Pointer num, int type, int[] out);
        Pointer CFStringCreateWithCString(Pointer alloc, String str, int enc);
        boolean CFStringGetCString(Pointer str, byte[] buf, long bufSize, int enc);
        void CFRelease(Pointer ref);
    }
}
