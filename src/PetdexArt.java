import com.google.gson.Gson;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;

/**
 * Loads and imports Petdex pet packs (pet.json + 8x9 / 8x11 spritesheet.webp or .png) from
 * ~/.petdex/pets/ and ~/.codex/pets/, with capability-aware animation mapping, lively procedural
 * effects (squash/stretch, hearts, Zzz, hop), and one-click search/install from petdex.dev/api/manifest.
 */
final class PetdexArt {
    private static final int CELL_W = 192;
    private static final int CELL_H = 208;
    private static final String MANIFEST_URL = "https://petdex.dev/api/manifest";
    private static final Map<String, PetdexArt> CACHE = new ConcurrentHashMap<>();
    private static final Gson GSON = new Gson();
    private static volatile List<CatalogEntry> catalogCache;
    private static volatile long catalogFetchedAt;

    private record Manifest(String id, String displayName, String description, String spritesheetPath) {}
    private record CatalogResponse(List<CatalogEntry> pets) {}
    record CatalogEntry(String slug, String displayName, String kind, String submittedBy,
                        String spritesheetUrl, String petJsonUrl, int spriteVersionNumber) {}

    private final BufferedImage sheet;
    private final int cols;
    private final int rows;
    private final int frameW;
    private final int frameH;
    private final int[][] rowFrames;

    private PetdexArt(BufferedImage sheet) {
        this.sheet = sheet;
        this.cols = Math.max(1, Math.round(sheet.getWidth() / (float) CELL_W));
        this.rows = Math.max(1, Math.round(sheet.getHeight() / (float) CELL_H));
        this.frameW = sheet.getWidth() / cols;
        this.frameH = sheet.getHeight() / rows;
        this.rowFrames = detectNonEmptyFrames(sheet, rows, cols, frameW, frameH);
    }

    /** Scans each row once so empty trailing grid cells (e.g. 6-frame idle in an 8-col sheet) are never drawn. */
    private static int[][] detectNonEmptyFrames(BufferedImage img, int rows, int cols, int fw, int fh) {
        int[][] result = new int[rows][];
        for (int r = 0; r < rows; r++) {
            List<Integer> valid = new ArrayList<>();
            for (int c = 0; c < cols; c++) {
                if (hasVisiblePixels(img, c * fw, r * fh, fw, fh)) {
                    valid.add(c);
                }
            }
            if (valid.isEmpty()) valid.add(0);
            result[r] = valid.stream().mapToInt(Integer::intValue).toArray();
        }
        return result;
    }

    private static boolean hasVisiblePixels(BufferedImage img, int x0, int y0, int w, int h) {
        int hits = 0;
        for (int y = y0; y < y0 + h; y += 4) {
            for (int x = x0; x < x0 + w; x += 4) {
                if (((img.getRGB(x, y) >>> 24) & 0xFF) > 16) {
                    if (++hits >= 8) return true;
                }
            }
        }
        return false;
    }

    /** Discovers installed Petdex packs under ~/.petdex/pets and ~/.codex/pets as Desk Pup Properties packs. */
    static List<Properties> discoverPacks(Properties base) {
        List<Properties> result = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        Path userHome = Path.of(System.getProperty("user.home", "."));
        for (Path root : List.of(userHome.resolve(".petdex/pets"), userHome.resolve(".codex/pets"))) {
            if (!Files.isDirectory(root)) continue;
            try (var dirs = Files.list(root)) {
                for (Path dir : dirs.filter(Files::isDirectory).sorted().toList()) {
                    Properties pack = packFromDir(dir, base);
                    if (pack != null && seenIds.add(pack.getProperty("id"))) {
                        result.add(pack);
                    }
                }
            } catch (IOException ignored) {}
        }
        return result;
    }

    /** Checks whether a .zip file is an offline Petdex pet pack (contains pet.json). */
    static boolean isOfflinePetZip(Path path) {
        if (path == null) return false;
        String lower = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (lower.endsWith(".pet.zip")) return true;
        if (!lower.endsWith(".zip")) return false;
        try (var zf = new java.util.zip.ZipFile(path.toFile())) {
            var entries = zf.entries();
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName().replace('\\', '/');
                if (name.equals("pet.json") || name.endsWith("/pet.json")) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    /** Safely extracts an offline .pet.zip into ~/.petdex/pets/<slug>/ and returns its Desk Pup Properties pack. */
    static Properties importOfflineZip(Path zipPath, Properties base) throws IOException {
        if (zipPath == null || !Files.isRegularFile(zipPath)) throw new IOException("离线宠物包不存在");
        if (Files.size(zipPath) > 24L * 1024 * 1024) throw new IOException("离线宠物包过大（超过 24MB）");

        String jsonText = null;
        String spriteName = null;
        byte[] spriteBytes = null;

        try (var zf = new java.util.zip.ZipFile(zipPath.toFile())) {
            var entries = zf.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                if (entry.isDirectory()) continue;
                String norm = entry.getName().replace('\\', '/');
                if (norm.contains("..")) continue;
                String baseName = norm.contains("/") ? norm.substring(norm.lastIndexOf('/') + 1) : norm;
                if ("pet.json".equals(baseName)) {
                    try (var in = zf.getInputStream(entry)) {
                        jsonText = new String(in.readNBytes(256 * 1024), StandardCharsets.UTF_8);
                    }
                } else if (baseName.toLowerCase(Locale.ROOT).endsWith(".png") || baseName.toLowerCase(Locale.ROOT).endsWith(".webp")) {
                    if (spriteBytes == null || baseName.toLowerCase(Locale.ROOT).endsWith(".png")) {
                        try (var in = zf.getInputStream(entry)) {
                            spriteBytes = in.readNBytes(20 * 1024 * 1024);
                            spriteName = baseName;
                        }
                    }
                }
            }
        }
        if (jsonText == null || spriteBytes == null || spriteBytes.length == 0) {
            throw new IOException("离线包缺少 pet.json 或宠物图集文件");
        }
        com.google.gson.JsonObject metaObj = com.google.gson.JsonParser.parseString(jsonText).getAsJsonObject();
        String jsonSlug = metaObj.has("slug") && !metaObj.get("slug").isJsonNull() ? metaObj.get("slug").getAsString().trim() : "";
        String rawSlug = !jsonSlug.isBlank()
                ? jsonSlug
                : zipPath.getFileName().toString().replaceAll("(?i)^deskpup-pet-|\\.pet\\.zip$|\\.zip$", "");
        String safeSlug = rawSlug.replaceAll("[^a-zA-Z0-9._-]", "-");
        if (safeSlug.isBlank()) safeSlug = "offline-pet-" + Math.abs(zipPath.hashCode());

        Path petDir = Files.createDirectories(
                Path.of(System.getProperty("user.home", ".")).resolve(".petdex/pets").resolve(safeSlug));
        Path sheetOut = petDir.resolve(spriteName);
        Files.write(sheetOut, spriteBytes);

        // Rewrite pet.json so spritesheetPath matches the extracted sprite file cleanly
        metaObj.addProperty("slug", safeSlug);
        metaObj.addProperty("spritesheetPath", spriteName);
        Files.writeString(petDir.resolve("pet.json"), GSON.toJson(metaObj), StandardCharsets.UTF_8);

        Properties pack = packFromDir(petDir, base);
        if (pack == null) throw new IOException("无法解析离线宠物包");
        // Verify image loads cleanly right away
        PetdexArt loaded = load(pack.getProperty("petdexSheet"));
        if (loaded == null) throw new IOException("离线宠物图片无法解码（建议使用包含 spritesheet.png 的官方离线包）");
        return pack;
    }

    static Properties packFromDir(Path dir, Properties base) {
        Path metaFile = dir.resolve("pet.json");
        if (!Files.isRegularFile(metaFile)) return null;
        try {
            String jsonText = Files.readString(metaFile, StandardCharsets.UTF_8);
            Manifest m = GSON.fromJson(jsonText, Manifest.class);
            if (m == null) return null;
            String slug = dir.getFileName().toString();
            String packId = "petdex:" + slug;
            String sheetRel = (m.spritesheetPath == null || m.spritesheetPath.isBlank())
                    ? "spritesheet.webp" : m.spritesheetPath.trim();
            Path sheetFile = dir.resolve(sheetRel).normalize();
            if (!sheetFile.startsWith(dir) || !Files.isRegularFile(sheetFile)) return null;

            Properties p = new Properties();
            p.putAll(base);
            p.setProperty("id", packId);
            p.setProperty("name", (m.displayName == null || m.displayName.isBlank()) ? slug : m.displayName.strip());
            p.setProperty("role", "外部导入");
            String desc = (m.description == null || m.description.isBlank())
                    ? "来自 Petdex 社区的像素小伙伴。" : m.description.strip();
            p.setProperty("bio", desc);
            p.setProperty("description", desc);
            p.setProperty("art", packId);
            p.setProperty("coat", "#C9854B");
            p.setProperty("cream", "#FFF1D5");
            p.setProperty("petdexSheet", sheetFile.toAbsolutePath().toString());
            return p;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static final List<String> CURATED_POPULAR = List.of(
            "eve", "lulu-capybara-2", "boba", "tiko", "wall-e", "mecha-xiaobai",
            "homelander", "kirby", "pikachu", "totoro", "corgi", "shiba"
    );

    /** Returns popular/curated + polished (v2+) character pets with pagination. */
    static List<CatalogEntry> popularCatalog(int offset, int limit) throws IOException {
        List<CatalogEntry> all = loadCatalog();
        Map<String, CatalogEntry> bySlug = new LinkedHashMap<>();
        for (CatalogEntry e : all) {
            if (e != null && e.slug() != null && e.spritesheetUrl() != null) {
                bySlug.putIfAbsent(e.slug().toLowerCase(Locale.ROOT), e);
            }
        }
        List<CatalogEntry> ordered = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String slug : CURATED_POPULAR) {
            CatalogEntry hit = bySlug.get(slug);
            if (hit != null && seen.add(hit.slug())) ordered.add(hit);
        }
        for (CatalogEntry e : all) {
            if (e != null && e.slug() != null && e.spritesheetUrl() != null
                    && e.spriteVersionNumber() >= 2 && seen.add(e.slug())) {
                ordered.add(e);
            }
        }
        for (CatalogEntry e : all) {
            if (e != null && e.slug() != null && e.spritesheetUrl() != null
                    && "character".equalsIgnoreCase(e.kind()) && seen.add(e.slug())) {
                ordered.add(e);
            }
        }
        return slice(ordered, offset, limit);
    }

    /** Returns newest submitted pets (manifest is newest-first) with pagination. */
    static List<CatalogEntry> newestCatalog(int offset, int limit) throws IOException {
        List<CatalogEntry> all = loadCatalog();
        List<CatalogEntry> valid = new ArrayList<>();
        for (CatalogEntry e : all) {
            if (e != null && e.slug() != null && e.spritesheetUrl() != null) valid.add(e);
        }
        return slice(valid, offset, limit);
    }

    /** Returns a fresh random sample of character pets for discovery browsing. */
    static List<CatalogEntry> randomCatalog(int limit) throws IOException {
        List<CatalogEntry> all = loadCatalog();
        List<CatalogEntry> chars = new ArrayList<>();
        for (CatalogEntry e : all) {
            if (e != null && e.slug() != null && e.spritesheetUrl() != null
                    && "character".equalsIgnoreCase(e.kind())) {
                chars.add(e);
            }
        }
        Collections.shuffle(chars);
        return slice(chars, 0, limit);
    }

    private static List<CatalogEntry> slice(List<CatalogEntry> list, int offset, int limit) {
        if (offset >= list.size() || offset < 0) return List.of();
        return list.subList(offset, Math.min(list.size(), offset + limit));
    }

    /** Backward-compatible helper. */
    static List<CatalogEntry> featuredCatalog(int limit) throws IOException {
        return popularCatalog(0, limit);
    }

    static int catalogTotal() {
        return catalogCache == null ? 0 : catalogCache.size();
    }

    /** Converts low-level network exceptions into a clear, friendly offline prompt for end users. */
    static String friendlyError(Throwable err) {
        if (err == null) return I18n.t("当前无法连接到网络，请检查网络连接后重试。");
        Throwable cur = err;
        while (cur != null) {
            if (cur instanceof java.net.UnknownHostException
                    || cur instanceof java.net.ConnectException
                    || cur instanceof java.net.NoRouteToHostException
                    || cur instanceof java.net.http.HttpConnectTimeoutException
                    || cur instanceof java.net.http.HttpTimeoutException
                    || cur instanceof java.nio.channels.UnresolvedAddressException) {
                return I18n.t("当前设备没有网络连接或无法访问 Petdex，请检查网络后再试。");
            }
            cur = cur.getCause();
        }
        String msg = err.getMessage();
        if (msg == null || msg.isBlank()) return I18n.t("当前设备没有网络连接，请检查网络后再试。");
        String lower = msg.toLowerCase(Locale.ROOT);
        if (lower.contains("unresolved") || lower.contains("timed out") || lower.contains("network is unreachable")
                || lower.contains("failed to connect") || lower.contains("connection refused")) {
            return I18n.t("当前设备没有网络连接或无法访问 Petdex，请检查网络后再试。");
        }
        return msg;
    }

    /** Fast local-only lookup for an already cached thumbnail (never blocks on network). */
    static BufferedImage peekCachedThumbnail(String slug) {
        if (slug == null || slug.isBlank()) return null;
        try {
            String safeSlug = slug.replaceAll("[^a-zA-Z0-9._-]", "-");
            Path thumbFile = Pup.home.resolve("petdex-thumbs").resolve(safeSlug + ".png");
            if (Files.isRegularFile(thumbFile) && Files.size(thumbFile) > 0) {
                return ImageIO.read(thumbFile.toFile());
            }
        } catch (Exception ignored) {}
        return null;
    }

    /** Loads or downloads a Petdex pet's 124x124 thumbnail by its slug (e.g. for remote friends' avatars). */
    static BufferedImage loadThumbnailBySlug(String slug) {
        if (slug == null || slug.isBlank()) return null;
        BufferedImage cached = peekCachedThumbnail(slug);
        if (cached != null) return cached;
        try {
            String safeSlug = slug.replaceAll("[^a-zA-Z0-9._-]", "-");
            Path localWebp = Path.of(System.getProperty("user.home", ".")).resolve(".petdex/pets").resolve(safeSlug).resolve("spritesheet.webp");
            Path localPng = Path.of(System.getProperty("user.home", ".")).resolve(".petdex/pets").resolve(safeSlug).resolve("spritesheet.png");
            if (Files.isRegularFile(localPng) || Files.isRegularFile(localWebp)) {
                return loadThumbnail(new CatalogEntry(safeSlug, safeSlug, "", "", "", "", 1));
            }
            List<CatalogEntry> all = loadCatalog();
            for (CatalogEntry e : all) {
                if (e.slug().equalsIgnoreCase(slug) || e.slug().replaceAll("[^a-zA-Z0-9._-]", "-").equalsIgnoreCase(safeSlug)) {
                    return loadThumbnail(e);
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    /** Downloads & crops cell (0,0) of a Petdex spritesheet into a cached 124x124 PNG thumbnail for fast preview browsing. */
    static BufferedImage loadThumbnail(CatalogEntry entry) {
        if (entry == null || entry.slug() == null || entry.spritesheetUrl() == null) return null;
        try {
            String safeSlug = entry.slug().replaceAll("[^a-zA-Z0-9._-]", "-");
            Path thumbDir = Files.createDirectories(Pup.home.resolve("petdex-thumbs"));
            Path thumbFile = thumbDir.resolve(safeSlug + ".png");
            if (Files.isRegularFile(thumbFile) && Files.size(thumbFile) > 0) {
                return ImageIO.read(thumbFile.toFile());
            }
            Path localWebp = Path.of(System.getProperty("user.home", ".")).resolve(".petdex/pets").resolve(safeSlug).resolve("spritesheet.webp");
            Path localPng = Path.of(System.getProperty("user.home", ".")).resolve(".petdex/pets").resolve(safeSlug).resolve("spritesheet.png");
            Path srcTemp = null;
            Path src;
            if (Files.isRegularFile(localPng)) {
                src = localPng;
            } else if (Files.isRegularFile(localWebp)) {
                src = localWebp;
            } else {
                HttpClient http = HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(6))
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .build();
                byte[] bytes = fetchBytes(http, entry.spritesheetUrl());
                String ext = entry.spritesheetUrl().toLowerCase(Locale.ROOT).endsWith(".png") ? ".png" : ".webp";
                srcTemp = Files.createTempFile(thumbDir, "dl-", ext);
                Files.write(srcTemp, bytes);
                src = srcTemp;
            }
            try {
                if (src.toString().toLowerCase(Locale.ROOT).endsWith(".png")) {
                    BufferedImage full = ImageIO.read(src.toFile());
                    if (full == null) return null;
                    int cols = Math.max(1, Math.round(full.getWidth() / (float) CELL_W));
                    int rows = Math.max(1, Math.round(full.getHeight() / (float) CELL_H));
                    BufferedImage cell = full.getSubimage(0, 0, full.getWidth() / cols, full.getHeight() / rows);
                    BufferedImage thumb = scaleThumb(cell, 124);
                    ImageIO.write(thumb, "PNG", thumbFile.toFile());
                    return thumb;
                }
                Path tmpOut = Files.createTempFile(thumbDir, "th-", ".png");
                try {
                    String py = "import sys; from PIL import Image; im=Image.open(sys.argv[1]).convert('RGBA'); "
                            + "w,h=im.size; c=max(1,round(w/192)); r=max(1,round(h/208)); "
                            + "cell=im.crop((0,0,w//c,h//r)); cell.thumbnail((124,124), Image.LANCZOS); cell.save(sys.argv[2],'PNG')";
                    Process p = new ProcessBuilder("python3", "-c", py, src.toString(), tmpOut.toString())
                            .redirectErrorStream(true).start();
                    if (p.waitFor() == 0 && Files.size(tmpOut) > 0) {
                        Files.move(tmpOut, thumbFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                        return ImageIO.read(thumbFile.toFile());
                    }
                } catch (IOException ignored) {
                } finally {
                    Files.deleteIfExists(tmpOut);
                }
                // Cross-platform fallback (Windows/macOS without Python Pillow): ask Desk Pup relay to convert WebP -> PNG thumbnail
                byte[] remoteThumb = fetchConvertedFromRelay(entry.spritesheetUrl(), true);
                if (remoteThumb != null && remoteThumb.length > 0) {
                    Files.write(thumbFile, remoteThumb);
                    return ImageIO.read(thumbFile.toFile());
                }
            } finally {
                if (srcTemp != null) Files.deleteIfExists(srcTemp);
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static byte[] fetchConvertedFromRelay(String assetUrl, boolean thumbOnly) {
        if (assetUrl == null || !assetUrl.startsWith("https://assets.petdex.dev/")) return null;
        try {
            String base = CloudService.DEFAULT_SERVER_URL;
            while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
            String q = java.net.URLEncoder.encode(assetUrl, StandardCharsets.UTF_8);
            String path = base + "/api/v1/petdex/png?url=" + q + (thumbOnly ? "&thumb=1" : "");
            HttpClient http = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();
            HttpRequest req = HttpRequest.newBuilder(URI.create(path))
                    .timeout(Duration.ofSeconds(25))
                    .GET().build();
            HttpResponse<byte[]> res = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
            return (res.statusCode() >= 200 && res.statusCode() < 300) ? res.body() : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static BufferedImage scaleThumb(BufferedImage src, int maxDim) {
        double s = Math.min((double) maxDim / src.getWidth(), (double) maxDim / src.getHeight());
        int w = Math.max(1, (int) Math.round(src.getWidth() * s));
        int h = Math.max(1, (int) Math.round(src.getHeight() * s));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    /** Searches ALL pets in the public Petdex catalog ranked by exact match -> prefix match -> substring match. */
    static List<CatalogEntry> searchCatalog(String rawQuery) throws IOException {
        String q = normalizeSlugOrQuery(rawQuery);
        if (q.isEmpty()) return List.of();
        List<CatalogEntry> all = loadCatalog();
        String lower = q.toLowerCase(Locale.ROOT);
        List<CatalogEntry> exact = new ArrayList<>();
        List<CatalogEntry> prefix = new ArrayList<>();
        List<CatalogEntry> contains = new ArrayList<>();
        for (CatalogEntry e : all) {
            if (e == null || e.slug() == null || e.spritesheetUrl() == null) continue;
            String slugL = e.slug().toLowerCase(Locale.ROOT);
            String nameL = e.displayName() == null ? "" : e.displayName().toLowerCase(Locale.ROOT);
            if (slugL.equals(lower) || nameL.equals(lower)) {
                exact.add(e);
            } else if (slugL.startsWith(lower) || nameL.startsWith(lower)) {
                prefix.add(e);
            } else if (slugL.contains(lower) || nameL.contains(lower)) {
                contains.add(e);
            }
        }
        List<CatalogEntry> combined = new ArrayList<>(exact.size() + prefix.size() + contains.size());
        combined.addAll(exact);
        combined.addAll(prefix);
        combined.addAll(contains);
        return combined;
    }

    private static String normalizeSlugOrQuery(String raw) {
        if (raw == null) return "";
        String s = raw.strip();
        // Support pasting "npx petdex@latest install <slug>" directly
        if (s.contains(" install ")) {
            s = s.substring(s.lastIndexOf(" install ") + " install ".length()).strip();
            int sp = s.indexOf(' ');
            if (sp > 0) s = s.substring(0, sp);
        }
        if (s.contains("petdex.dev/")) {
            while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
            int idx = s.lastIndexOf('/');
            if (idx >= 0 && idx + 1 < s.length()) {
                s = s.substring(idx + 1);
            }
            int q = s.indexOf('?');
            if (q >= 0) s = s.substring(0, q);
        }
        return s.strip();
    }

    private static List<CatalogEntry> loadCatalog() throws IOException {
        long now = System.currentTimeMillis();
        if (catalogCache != null && now - catalogFetchedAt < 10 * 60_000L) {
            return catalogCache;
        }
        HttpClient http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(6))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(MANIFEST_URL))
                    .timeout(Duration.ofSeconds(15))
                    .header("Accept", "application/json")
                    .GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (res.statusCode() < 200 || res.statusCode() >= 300) {
                throw new IOException("无法连接 Petdex 图鉴（HTTP " + res.statusCode() + "）");
            }
            CatalogResponse parsed = GSON.fromJson(res.body(), CatalogResponse.class);
            List<CatalogEntry> list = parsed == null || parsed.pets() == null ? List.of() : parsed.pets();
            catalogCache = list;
            catalogFetchedAt = now;
            return list;
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IOException("搜索被中断", ie);
        }
    }

    /** Downloads a Petdex catalog entry into ~/.petdex/pets/<slug>/ and returns a ready Desk Pup pack. */
    static Properties installFromCatalog(CatalogEntry entry, Properties base) throws IOException {
        if (entry == null || entry.slug() == null || entry.spritesheetUrl() == null) {
            throw new IOException("无效的 Petdex 宠物条目");
        }
        String safeSlug = entry.slug().replaceAll("[^a-zA-Z0-9._-]", "-");
        Path dir = Files.createDirectories(Path.of(System.getProperty("user.home", "."))
                .resolve(".petdex/pets").resolve(safeSlug));
        HttpClient http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(6))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        try {
            // 1. Download spritesheet (if .webp and no local converter, fetch lossless PNG via relay fallback for Win/Mac!)
            String sheetExt = entry.spritesheetUrl().toLowerCase(Locale.ROOT).endsWith(".png") ? "spritesheet.png" : "spritesheet.webp";
            byte[] sheetBytes = fetchBytes(http, entry.spritesheetUrl());
            if (sheetBytes.length == 0) throw new IOException("精灵图下载为空");
            Path sheetPath = dir.resolve(sheetExt);
            Files.write(sheetPath, sheetBytes);

            if (sheetExt.endsWith(".webp") && load(sheetPath.toAbsolutePath().toString()) == null) {
                byte[] convertedPng = fetchConvertedFromRelay(entry.spritesheetUrl(), false);
                if (convertedPng != null && convertedPng.length > 0) {
                    sheetExt = "spritesheet.png";
                    sheetPath = dir.resolve(sheetExt);
                    Files.write(sheetPath, convertedPng);
                }
            }

            // 2. Download or synthesize pet.json
            String petJsonText = null;
            if (entry.petJsonUrl() != null && !entry.petJsonUrl().isBlank()) {
                try {
                    byte[] raw = fetchBytes(http, entry.petJsonUrl());
                    Manifest m = GSON.fromJson(new String(raw, StandardCharsets.UTF_8), Manifest.class);
                    if (m != null) {
                        Manifest normalized = new Manifest(
                                m.id() == null ? safeSlug : m.id(),
                                (m.displayName() == null || m.displayName().isBlank()) ? entry.displayName() : m.displayName(),
                                m.description() == null ? "" : m.description(),
                                sheetExt);
                        petJsonText = GSON.toJson(normalized);
                    }
                } catch (Exception ignored) {}
            }
            if (petJsonText == null) {
                petJsonText = GSON.toJson(new Manifest(safeSlug,
                        entry.displayName() == null ? safeSlug : entry.displayName(),
                        "来自 Petdex 社区的像素小伙伴。", sheetExt));
            }
            Files.writeString(dir.resolve("pet.json"), petJsonText, StandardCharsets.UTF_8);

            // Warm up image decode cache immediately so preview is instant
            CACHE.remove(sheetPath.toAbsolutePath().toString());
            PetdexArt loaded = load(sheetPath.toAbsolutePath().toString());
            if (loaded == null) throw new IOException("精灵图解码失败");

            Properties pack = packFromDir(dir, base);
            if (pack == null) throw new IOException("无法生成宠物配置");
            return pack;
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IOException("下载被中断", ie);
        }
    }

    private static byte[] fetchBytes(HttpClient http, String url) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(25))
                .GET().build();
        HttpResponse<byte[]> res = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
        if (res.statusCode() < 200 || res.statusCode() >= 300) {
            throw new IOException("下载失败（HTTP " + res.statusCode() + "）");
        }
        return res.body();
    }

    static PetdexArt load(String sheetPath) {
        if (sheetPath == null || sheetPath.isBlank()) return null;
        return CACHE.computeIfAbsent(sheetPath, pathStr -> {
            try {
                Path src = Path.of(pathStr);
                if (!Files.isRegularFile(src)) return null;
                BufferedImage img = loadImageWithWebpFallback(src);
                return img == null ? null : new PetdexArt(img);
            } catch (Exception e) {
                System.err.println("加载 Petdex 精灵图失败 (" + pathStr + "): " + e.getMessage());
                return null;
            }
        });
    }

    private static BufferedImage loadImageWithWebpFallback(Path src) throws IOException {
        String lower = src.getFileName().toString().toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".webp")) {
            return ImageIO.read(src.toFile());
        }
        Path cacheDir = Files.createDirectories(Pup.home.resolve("petdex-cache"));
        String key = Integer.toHexString(src.toAbsolutePath().toString().hashCode())
                + "-" + src.getParent().getFileName().toString().replaceAll("[^a-zA-Z0-9._-]", "_") + ".png";
        Path cachedPng = cacheDir.resolve(key);
        long srcMtime = Files.getLastModifiedTime(src).toMillis();
        if (!Files.isRegularFile(cachedPng) || Files.getLastModifiedTime(cachedPng).toMillis() < srcMtime) {
            convertWebpToPng(src, cachedPng);
        }
        return Files.isRegularFile(cachedPng) ? ImageIO.read(cachedPng.toFile()) : null;
    }

    private static void convertWebpToPng(Path src, Path dst) throws IOException {
        Path tmp = Files.createTempFile(dst.getParent(), "webp-", ".png");
        try {
            List<List<String>> cmds = List.of(
                    List.of("python3", "-c",
                            "import sys; from PIL import Image; Image.open(sys.argv[1]).convert('RGBA').save(sys.argv[2], 'PNG')",
                            src.toString(), tmp.toString()),
                    List.of("dwebp", src.toString(), "-o", tmp.toString()),
                    List.of("ffmpeg", "-y", "-loglevel", "error", "-i", src.toString(), tmp.toString())
            );
            for (List<String> cmd : cmds) {
                try {
                    Process proc = new ProcessBuilder(cmd).redirectErrorStream(true).start();
                    int code = proc.waitFor();
                    if (code == 0 && Files.size(tmp) > 0) {
                        Files.move(tmp, dst, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                        return;
                    }
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new IOException("WebP 转换被中断", ie);
                } catch (IOException ignored) {}
            }
            throw new IOException("无法解码 WebP 图像（需要 python3-pil、dwebp 或 ffmpeg）");
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** Maps Desk Pup Action cleanly to Petdex-supported equivalents (skips incompatible skeletal-only moves). */
    static Action adaptAction(Action requested) {
        if (requested == null) return Action.GUARD;
        return switch (requested) {
            case BELLY -> Action.NUZZLE;
            case SWIM, PUSHUP, MARK_ICON, HANG -> Action.GUARD;
            case STRETCH -> Action.NAP;
            default -> requested;
        };
    }

    /** Maps Desk Pup motion state + facing direction to Petdex 9-row standard layout. */
    private int rowFor(String motionName, int facing) {
        int desired = switch (motionName) {
            case "WALK", "RUN", "FETCH" -> facing > 0 ? 1 : 2;
            case "GREET", "HIGH_FIVE", "NUZZLE", "BEG", "PEEK", "EAT" -> 3;
            case "JUMP", "CATCH", "VICTORY", "RELEASE" -> 4;
            case "REFUSE", "TRAP" -> 5;
            case "SLEEP" -> 6;
            case "NUDGE" -> 7;
            case "WATCH", "SNIFF" -> 8;
            default -> 0; // idle
        };
        return Math.min(desired, rows - 1);
    }

    void draw(Graphics2D base, String motionName, double time, int facing, DogDrag.Pose carry, Dog owner) {
        int row = rowFor(motionName, facing);
        double fps = switch (motionName) {
            case "RUN", "JUMP", "VICTORY", "GREET" -> 9.0;
            case "SLEEP" -> 3.5;
            default -> 6.5;
        };
        int[] validCols = rowFrames[row];
        int col = validCols[((int) Math.floor(time * fps)) % validCols.length];

        // Lively procedural juice layered over the sprite frame
        boolean happy = "NUZZLE".equals(motionName) || "GREET".equals(motionName) || "HIGH_FIVE".equals(motionName);
        boolean jumping = "JUMP".equals(motionName) || "CATCH".equals(motionName) || "VICTORY".equals(motionName);
        boolean sleeping = "SLEEP".equals(motionName);
        boolean refusing = "REFUSE".equals(motionName);
        boolean eating = "EAT".equals(motionName);

        double hopY = jumping ? Math.abs(Math.sin(time * 7.5)) * 14.0 : 0.0;
        double shakeX = refusing ? Math.sin(time * 26.0) * 4.5 : 0.0;
        double squash = happy || eating ? Math.sin(time * 9.0) * 0.045 : 0.0;

        Graphics2D g = (Graphics2D) base.create();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // Soft ground shadow (shrinks slightly when jumping)
        double shScale = Math.max(0.65, 1.0 - hopY * 0.018);
        g.setColor(new Color(45, 55, 48, 36));
        g.fill(new Ellipse2D.Double(80 - 44 * shScale, 134, 88 * shScale, 10));

        // Preserve maximum original resolution inside the 160x150 display box without quality compression
        double scale = Math.min((double) Dog.DISPLAY_WIDTH / frameW, (Dog.DISPLAY_HEIGHT - 2.0) / frameH);
        int dw = (int) Math.round(frameW * scale);
        int dh = (int) Math.round(frameH * scale);
        int dx = (Dog.DISPLAY_WIDTH - dw) / 2;
        int dy = Dog.DISPLAY_HEIGHT - dh - 2;

        Graphics2D spriteG = (Graphics2D) g.create();
        spriteG.translate(dx + dw / 2.0 + shakeX, dy + dh - hopY);
        if (carry != null) {
            spriteG.rotate(Math.sin(time * 8) * 0.09, 0, -dh * 0.5);
        }
        spriteG.scale(1.0 + squash, 1.0 - squash);
        boolean mirror = (row != 1 && row != 2) && facing > 0;
        if (mirror) spriteG.scale(-1, 1);
        spriteG.drawImage(sheet, -dw / 2, -dh, dw / 2, 0,
                col * frameW, row * frameH, (col + 1) * frameW, (row + 1) * frameH, null);
        spriteG.dispose();

        // Floating procedural overlays: hearts on pet/greet, Zzz on sleep, sparkles on eat
        if (happy) {
            double p = (time * 1.1) % 1.0;
            g.setColor(new Color(224, 99, 90, (int) ((1.0 - p) * 230)));
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
            g.drawString("\u2665", (int) (74 + Math.sin(p * 6) * 8), (int) (34 - p * 24));
        } else if (sleeping) {
            double p = (time * 0.65) % 1.0;
            g.setColor(new Color(95, 120, 145, (int) ((1.0 - p) * 210)));
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
            g.drawString("Z", (int) (102 + p * 12), (int) (42 - p * 22));
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 9));
            g.drawString("z", (int) (94 + p * 8), (int) (50 - p * 16));
        } else if (eating) {
            double p = (time * 1.4) % 1.0;
            g.setColor(new Color(214, 152, 54, (int) ((1.0 - p) * 220)));
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
            g.drawString("\u2726", (int) (106 + Math.cos(p * 6) * 6), (int) (40 - p * 18));
        }
        g.dispose();

        owner.setPetdexHitboxes(dx, dy, dw, dh);
    }
}
