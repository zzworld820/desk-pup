import java.util.UUID;

/** Interface reserved for a future asynchronous inbox. No transport is started. */
interface PetMail {
    int RESERVED_PORT = 42735;
    record Notice(UUID messageId, UUID senderId) {}
    void onNewMail(Notice notice);
}
