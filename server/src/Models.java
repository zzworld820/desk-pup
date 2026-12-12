import java.util.List;
import java.util.UUID;

/**
 * Wire DTOs matching src/CloudClient.java byte-for-byte, plus auth, storage, and admin dashboard DTOs.
 */
final class Models {
    // --- Client API (/api/v1/*) DTOs matching CloudClient.java ---

    record AccountCard(
            UUID accountId,
            String publicKey,
            String petName,
            String art,
            String coat,
            String cream,
            String signature,
            int appVersion,
            boolean online,
            long lastSeen
    ) {}

    record UpdateNotice(
            int version,
            String label,
            String changelog,
            String downloadUrl,
            String sha256
    ) {}

    record IncomingRelay(
            UUID letterId,
            UUID senderId,
            long sentAt,
            String encryptedEnvelope
    ) {}

    record ReceiptRelay(
            UUID letterId,
            UUID recipientId,
            String encryptedReceipt
    ) {}

    record FriendEvent(
            UUID accountId,
            String action,
            AccountCard card
    ) {}

    record SyncPayload(
            List<AccountCard> contacts,
            List<IncomingRelay> letters,
            List<ReceiptRelay> receipts,
            List<FriendEvent> friendEvents,
            UpdateNotice update
    ) {}

    record RelayResult(
            String status,
            String encryptedReceipt,
            String message
    ) {}

    // --- Inbound request payloads ---

    record FriendActionReq(String fromId, String targetId, String action) {}

    record RelayLetterReq(
            String letterId,
            String senderId,
            String recipientId,
            long sentAt,
            String encryptedEnvelope
    ) {}

    record AckReq(String recipientId, String encryptedReceipt) {}

    record PrivacyReq(String accountId, Boolean discoverable, Boolean friendsOnlyMail) {}

    // --- X25519 Challenge-Response Auth DTOs ---

    record AuthChallengeReq(String accountId) {}

    record AuthChallengeRes(String nonce, String serverPublicKey, long expiresAt) {}

    record AuthTokenReq(String accountId, String nonce, String proof) {}

    record AuthTokenRes(String token, String accountId, long expiresAt) {}

    // --- Storage & Disk Health DTO ---

    record StorageSnapshot(
            long diskTotalBytes,
            long diskUsedBytes,
            long diskFreeBytes,
            double diskUsagePercent,
            int warnThresholdPercent,
            int protectThresholdPercent,
            String level, // OK | WARNING | PROTECT
            long dbBytes,
            long mailPayloadBytes,
            long releasesBytes,
            long downloadsBytes,
            int auditLogRows,
            int burnedDedupRows
    ) {}

    // --- Admin Dashboard DTOs (zero ciphertext exposed) ---

    record AdminAccountRow(
            String accountId,
            String shortId,
            String petName,
            String art,
            String coat,
            String cream,
            String signature,
            int appVersion,
            boolean online,
            boolean discoverable,
            boolean friendsOnlyMail,
            long lastSeen,
            long createdAt,
            int queuedMailCount,
            int friendCount,
            String activeDeviceShort,
            String activeIp,
            boolean multiDeviceWarning,
            String deviceOs,
            String deviceArch,
            String clientLang,
            String productVersion,
            String regionCode
    ) {}

    record MailQueueBucket(
            String recipientId,
            String recipientShortId,
            String recipientName,
            int queuedCount,
            long totalBytes,
            long oldestSentAt,
            long nearestExpiry
    ) {}

    record MailPairBucket(
            String senderId,
            String senderShortId,
            String senderName,
            String recipientId,
            String recipientShortId,
            String recipientName,
            int queuedCount,
            long totalBytes,
            long oldestSentAt,
            long newestSentAt,
            long nearestExpiry
    ) {}

    record ReleaseRow(
            int version,
            String label,
            String changelog,
            String downloadUrl,
            String sha256,
            long sizeBytes,
            boolean active,
            long publishedAt,
            String implVersion,
            int jarEntries
    ) {}

    record DownloadRow(
            String platform,
            String displayName,
            String version,
            String fileName,
            String downloadUrl,
            String sha256,
            long sizeBytes,
            String notes,
            long downloadCount,
            long updatedAt
    ) {}

    record FeedbackReq(
            String accountId,
            String petName,
            String appVersion,
            String osName,
            String category,
            String content,
            String contact
    ) {}

    record FeedbackUpdateReq(String status, String adminNote) {}

    record FeedbackRow(
            long id,
            String accountId,
            String shortAccountId,
            String petName,
            String appVersion,
            String osName,
            String category,
            String content,
            String contact,
            String clientIp,
            String status,
            String adminNote,
            long createdAt,
            long updatedAt
    ) {}

    record DownloadLinkReq(
            String platform,
            String displayName,
            String version,
            String downloadUrl,
            String sha256,
            String notes
    ) {}

    record PublicSiteSnapshot(
            String appName,
            String latestLabel,
            Integer latestAppVersion,
            String latestChangelog,
            int onlinePets,
            int totalAccounts,
            List<DownloadRow> downloads
    ) {}

    record AuditRow(long id, long ts, String eventType, String actor, String detail) {}

    record OverviewSnapshot(
            String service,
            String serverVersion,
            String authMode,
            String serverPublicKey,
            long uptimeSec,
            int totalAccounts,
            int onlineAccounts,
            int queuedLetters,
            int pendingReceipts,
            int openFeedbacks,
            long totalRelayed,
            long totalBurned,
            long totalCancelled,
            long totalExpired,
            long totalKeyPinBlocks,
            long totalRateLimits,
            long totalDupBlocks,
            long totalSessionConflicts,
            Integer latestAppVersion,
            String latestAppLabel,
            StorageSnapshot storage
    ) {}
}
