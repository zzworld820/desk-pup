import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.spec.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Authentication & cryptographic identity layer:
 * 1. Persists a server-side X25519 keypair in <dataDir>/server-x25519.key.
 * 2. Issues one-time challenges for X25519 ECDH + HMAC-SHA256 proof-of-possession, matching MailCipher's X25519 keypair.
 * 3. Issues and validates short-lived Bearer tokens bound to a specific accountId.
 * 4. Validates admin token in constant time.
 */
final class RelayAuth {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long CHALLENGE_TTL_MS = 60_000L;
    private static final long TOKEN_TTL_MS = 24L * 3600L * 1000L;

    private record Challenge(String accountId, long expiresAt) {}
    private record Session(String accountId, long expiresAt) {}

    private final KeyPair serverKeys;
    private final byte[] adminTokenBytes;
    private final Map<String, Challenge> challenges = new ConcurrentHashMap<>();
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();

    RelayAuth(Path dataDir, String adminToken) throws IOException, GeneralSecurityException {
        this.serverKeys = loadOrCreateServerKeys(dataDir.resolve("server-x25519.key"));
        this.adminTokenBytes = adminToken.getBytes(StandardCharsets.UTF_8);
    }

    private static KeyPair loadOrCreateServerKeys(Path file) throws IOException, GeneralSecurityException {
        if (Files.exists(file)) {
            List<String> lines = Files.readAllLines(file, StandardCharsets.US_ASCII);
            if (lines.size() >= 2) {
                KeyFactory factory = KeyFactory.getInstance("X25519");
                PublicKey pub = parseX25519PublicKey(lines.get(0).trim());
                PrivateKey priv = factory.generatePrivate(
                        new PKCS8EncodedKeySpec(Base64.getUrlDecoder().decode(lines.get(1).trim())));
                return new KeyPair(pub, priv);
            }
        }
        KeyPair kp = KeyPairGenerator.getInstance("X25519").generateKeyPair();
        String content = encodeUrl(kp.getPublic().getEncoded()) + "\n"
                + encodeUrl(kp.getPrivate().getEncoded()) + "\n";
        Files.writeString(file, content, StandardCharsets.US_ASCII);
        RelayConfig.restrictOwnerOnly(file);
        return kp;
    }

    String serverPublicKeyText() {
        return encodeUrl(serverKeys.getPublic().getEncoded());
    }

    static PublicKey parseX25519PublicKey(String encoded) throws GeneralSecurityException {
        if (encoded == null || encoded.isBlank() || encoded.length() > 100) {
            throw new InvalidKeyException("无效的 X25519 公钥长度");
        }
        byte[] raw = Base64.getUrlDecoder().decode(encoded);
        return KeyFactory.getInstance("X25519").generatePublic(new X509EncodedKeySpec(raw));
    }

    static boolean isValidX25519PublicKey(String encoded) {
        try {
            parseX25519PublicKey(encoded);
            return true;
        } catch (GeneralSecurityException | IllegalArgumentException invalid) {
            return false;
        }
    }

    Models.AuthChallengeRes issueChallenge(String accountId) {
        byte[] raw = new byte[24];
        RANDOM.nextBytes(raw);
        String nonce = encodeUrl(raw);
        long expiresAt = System.currentTimeMillis() + CHALLENGE_TTL_MS;
        challenges.put(nonce, new Challenge(accountId, expiresAt));
        return new Models.AuthChallengeRes(nonce, serverPublicKeyText(), expiresAt);
    }

    /**
     * Verifies proof = Base64URL(HMAC-SHA256(ECDH(serverPriv, clientPub), "DeskPup/auth/v1 " + accountId + " " + nonce)).
     * Returns a 24h Bearer session token if valid, or null otherwise.
     */
    Models.AuthTokenRes exchangeToken(String accountId, String nonce, String proof, String registeredPublicKey) {
        if (accountId == null || nonce == null || proof == null || registeredPublicKey == null) return null;
        Challenge ch = challenges.remove(nonce);
        if (ch == null || System.currentTimeMillis() > ch.expiresAt || !accountId.equals(ch.accountId)) {
            return null;
        }
        try {
            PublicKey clientPub = parseX25519PublicKey(registeredPublicKey);
            String expected = computeProof(serverKeys.getPrivate(), clientPub, accountId, nonce);
            if (!MessageDigest.isEqual(
                    expected.getBytes(StandardCharsets.US_ASCII),
                    proof.getBytes(StandardCharsets.US_ASCII))) {
                return null;
            }
            byte[] rawToken = new byte[32];
            RANDOM.nextBytes(rawToken);
            String token = encodeUrl(rawToken);
            long expiresAt = System.currentTimeMillis() + TOKEN_TTL_MS;
            sessions.put(token, new Session(accountId, expiresAt));
            return new Models.AuthTokenRes(token, accountId, expiresAt);
        } catch (GeneralSecurityException | IllegalArgumentException error) {
            return null;
        }
    }

    static String computeProof(PrivateKey privateKey, PublicKey peerPublicKey, String accountId, String nonce)
            throws GeneralSecurityException {
        KeyAgreement agreement = KeyAgreement.getInstance("X25519");
        agreement.init(privateKey);
        agreement.doPhase(peerPublicKey, true);
        byte[] shared = agreement.generateSecret();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(shared, "HmacSHA256"));
        byte[] tag = mac.doFinal(("DeskPup/auth/v1 " + accountId + " " + nonce).getBytes(StandardCharsets.US_ASCII));
        return encodeUrl(tag);
    }

    /** Returns the authenticated accountId for a valid Bearer token, or null if invalid/expired. */
    String verifyBearerToken(String token) {
        if (token == null || token.isBlank()) return null;
        Session s = sessions.get(token);
        if (s == null) return null;
        if (System.currentTimeMillis() > s.expiresAt) {
            sessions.remove(token);
            return null;
        }
        return s.accountId;
    }

    boolean verifyAdminToken(String candidate) {
        if (candidate == null || candidate.isEmpty()) return false;
        return MessageDigest.isEqual(adminTokenBytes, candidate.getBytes(StandardCharsets.UTF_8));
    }

    void pruneExpired() {
        long now = System.currentTimeMillis();
        challenges.entrySet().removeIf(e -> now > e.getValue().expiresAt);
        sessions.entrySet().removeIf(e -> now > e.getValue().expiresAt);
    }

    private static String encodeUrl(byte[] raw) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }
}
