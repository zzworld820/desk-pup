import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.HexFormat;
import java.util.jar.JarEntry;
import java.util.jar.JarInputStream;
import java.util.jar.Manifest;

/**
 * Verifies signed Desk Pup .pup APP bundles using the same Ed25519 binary format as src/PetUpdates.java:
 *   [64 bytes Ed25519 signature][16 bytes ASCII header "APP   NNNNNNNNN\n"][payload JAR <= 32 MiB]
 *
 * Also performs a full pre-flight JAR integrity scan (entry count, Main-Class, Implementation-Version)
 * so administrators can review the check report before pushing to live pets.
 */
final class PupVerifier {
    static final int MAX_APP_BYTES = 32 * 1024 * 1024;
    static final int MAX_WIRE_BYTES = MAX_APP_BYTES + 80;

    record VerifiedBundle(
            String kind,
            int version,
            String implVersion,
            String mainClass,
            int jarEntries,
            String sha256,
            int wireSize,
            boolean signatureValid
    ) {}

    private final PublicKey releasePublicKey;

    PupVerifier(Path externalKeyPath) throws IOException, GeneralSecurityException {
        byte[] der = loadKeyBytes(externalKeyPath);
        this.releasePublicKey = KeyFactory.getInstance("Ed25519")
                .generatePublic(new X509EncodedKeySpec(der));
    }

    private static byte[] loadKeyBytes(Path externalKeyPath) throws IOException {
        if (externalKeyPath != null && Files.exists(externalKeyPath)) {
            return Files.readAllBytes(externalKeyPath);
        }
        try (InputStream res = PupVerifier.class.getResourceAsStream("/release-key.der")) {
            if (res != null) return res.readAllBytes();
        }
        Path repoDefault = Path.of("assets/release-key.der");
        if (Files.exists(repoDefault)) return Files.readAllBytes(repoDefault);
        Path parentDefault = Path.of("../assets/release-key.der");
        if (Files.exists(parentDefault)) return Files.readAllBytes(parentDefault);
        throw new IOException("未找到发布验签公钥 release-key.der");
    }

    VerifiedBundle verifyAppBundle(byte[] wire) throws IOException, GeneralSecurityException {
        if (wire == null || wire.length <= 80 || wire.length > MAX_WIRE_BYTES) {
            throw new IOException("更新包大小无效（需在 81 字节 ~ 32 MiB 之间）");
        }
        byte[] sig = new byte[64];
        byte[] header = new byte[16];
        System.arraycopy(wire, 0, sig, 0, 64);
        System.arraycopy(wire, 64, header, 0, 16);

        String headerText = new String(header, StandardCharsets.US_ASCII);
        if (!headerText.matches("APP   [0-9]{9}\n")) {
            throw new IOException("更新包头格式无效（仅支持签名 APP 包）");
        }
        int version = Integer.parseInt(headerText.substring(6, 15));
        if (version <= 0) {
            throw new IOException("更新包版本号无效");
        }

        int payloadLen = wire.length - 80;
        if (payloadLen <= 0 || payloadLen > MAX_APP_BYTES) {
            throw new IOException("更新包负载大小超出限制");
        }

        Signature verifier = Signature.getInstance("Ed25519");
        verifier.initVerify(releasePublicKey);
        verifier.update(header);
        verifier.update(wire, 80, payloadLen);
        if (!verifier.verify(sig)) {
            throw new SignatureException("Ed25519 发布签名校验失败，拒绝上传");
        }

        String mainClass;
        String implVersion = "";
        int entryCount = 0;
        byte[] drain = new byte[4096];
        try (JarInputStream jar = new JarInputStream(new ByteArrayInputStream(wire, 80, payloadLen))) {
            Manifest mf = jar.getManifest();
            mainClass = mf == null ? null : mf.getMainAttributes().getValue("Main-Class");
            if (!"Pup".equals(mainClass)) {
                throw new IOException("JAR 缺少合法的 Main-Class: Pup 入口");
            }
            String iv = mf.getMainAttributes().getValue("Implementation-Version");
            if (iv != null) implVersion = iv.trim();
            JarEntry entry;
            while ((entry = jar.getNextJarEntry()) != null) {
                entryCount++;
                while (jar.read(drain) != -1) { /* verify stream readability */ }
                jar.closeEntry();
            }
        }
        if (entryCount == 0) {
            throw new IOException("JAR 内容为空，缺少可执行类文件");
        }

        String sha256 = sha256Hex(wire);
        return new VerifiedBundle("APP", version, implVersion, mainClass, entryCount, sha256, wire.length, true);
    }

    static String sha256Hex(byte[] data) throws GeneralSecurityException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        return HexFormat.of().formatHex(digest.digest(data));
    }
}
