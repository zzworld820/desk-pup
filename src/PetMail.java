import java.io.IOException;
import java.util.UUID;

/** Delivery transport. Future transports can leave a letter pending until they have a receipt. */
interface PetMail {
    int RESERVED_PORT = 42735;
    int BODY_LIMIT = 4000;

    record Letter(UUID id,UUID sender,UUID recipient,String from,String to,String date,String body) {
        boolean valid(){
            return id!=null && sender!=null && recipient!=null && !sender.equals(recipient)
                && shortText(from,24) && shortText(to,64) && shortText(date,48)
                && body!=null && !body.isBlank() && body.length()<=BODY_LIMIT;
        }
        private static boolean shortText(String text,int limit){
            return text!=null && !text.isBlank() && text.length()<=limit
                && text.chars().noneMatch(Character::isISOControl);
        }
    }

    boolean deliver(Letter letter) throws IOException;
}
