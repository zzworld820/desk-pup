import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/** Delivery transport. Future transports can leave a letter pending until they have a receipt. */
interface PetMail {
    int RESERVED_PORT = 42735;
    int BODY_LIMIT = 4000;
    DateTimeFormatter SHORT_TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm");
    DateTimeFormatter FULL_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    record Letter(UUID id,UUID sender,UUID recipient,String from,String to,String date,String body,long sentAt) {
        Letter(UUID id,UUID sender,UUID recipient,String from,String to,String date,String body){
            this(id,sender,recipient,from,to,date,body,System.currentTimeMillis());
        }
        long timestamp(long fallback){return sentAt>0?sentAt:fallback;}
        static String formatShort(long millis){
            return millis>0?SHORT_TIME.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())):"";
        }
        static String formatFull(long millis){
            return millis>0?FULL_TIME.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())):"";
        }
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
