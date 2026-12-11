import com.google.gson.Gson;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.SwingUtilities;

final class LanMail implements PetMail {
    static final int REQUEST=3;
    private static final long RETRY_MS=4_000;
    private record Peer(InetAddress address,int port,PublicKey key,String keyText,long seen) {}

    private final PetNetwork network;
    private final Mailbox mailbox;
    private final UUID identity;
    private final Path contacts;
    final MailCipher cipher;
    private final Gson json=new Gson();
    private final Map<UUID,Peer> peers=new ConcurrentHashMap<>();
    private final AtomicBoolean sending=new AtomicBoolean();
    private long nextRetry;

    LanMail(PetNetwork network,Mailbox mailbox) throws IOException,GeneralSecurityException {
        this.network=network;
        this.mailbox=mailbox;
        identity=UUID.fromString(network.pet.uid);
        contacts=Files.createDirectories(Pup.home.resolve("mail-contacts"));
        cipher=new MailCipher(Pup.home);
    }

    String announcement(int port){return "PUP2 MAIL "+identity+" "+port+" "+cipher.publicText();}

    void observe(UUID id,InetAddress address,int port,String key,long now){
        if(identity.equals(id)||port<1||port>65535)return;
        if(peers.size()>=128&&!peers.containsKey(id))return;
        try{
            peers.put(id,new Peer(address,port,MailCipher.publicKey(key),key,now));
        }catch(GeneralSecurityException|IllegalArgumentException ignored){}
    }

    void remove(UUID id){peers.remove(id);}
    void clear(){peers.clear();}

    private Peer available(UUID id){
        if(network.social.blocked(id))return null;
        Peer peer=peers.get(id);
        return peer!=null&&System.currentTimeMillis()-peer.seen()<PetNetwork.EXPIRY?peer:null;
    }

    void retry(long now){
        if(now<nextRetry)return;
        nextRetry=now+RETRY_MS;
        peers.values().removeIf(peer->now-peer.seen()>=PetNetwork.EXPIRY);
        CloudService cloud=network.pet.services==null?null:network.pet.services.cloud;
        boolean cloudReady=cloud!=null && cloud.enabled();
        if((peers.isEmpty()&&!cloudReady)||!sending.compareAndSet(false,true))return;
        PetNetwork.background("pet-mail-outbox",()->{
            try{
                // Try every pending letter independently in timestamp order: LAN first, then optional cloud relay.
                for(Letter letter:mailbox.pending()){
                    if(!identity.equals(letter.sender()))continue;
                    boolean sent=false;
                    try{
                        if(deliver(letter)){
                            mailbox.delivered(letter);
                            sent=true;
                        }
                    }catch(IOException|RuntimeException ignored){}
                    if(!sent && cloudReady){
                        CloudClient.RelayResult res=cloud.tryCloudSend(letter);
                        try{
                            if(res.status()==CloudClient.RelayStatus.DELIVERED_DIRECT)mailbox.delivered(letter);
                            else if(res.status()==CloudClient.RelayStatus.STORED_OFFLINE)mailbox.markCloudQueued(letter);
                        }catch(IOException ignored){}
                    }
                }
            }finally{sending.set(false);}
        });
    }

    @Override public boolean deliver(Letter letter) throws IOException {
        Peer target=available(letter.recipient());
        if(target==null||!identity.equals(letter.sender())||!matchesContact(letter.recipient(),target))return false;
        try(var connection=new Socket()){
            connection.connect(new InetSocketAddress(target.address(),target.port()),1200);
            connection.setSoTimeout(2200);
            if(network.social.blocked(letter.recipient()))return false;
            var out=new DataOutputStream(connection.getOutputStream());
            byte[] encrypted=cipher.seal(target.key(),context("letter",identity,letter.recipient()),
                    json.toJson(letter).getBytes(StandardCharsets.UTF_8));
            out.writeByte(REQUEST);
            out.writeLong(identity.getMostSignificantBits());
            out.writeLong(identity.getLeastSignificantBits());
            writeFrame(out,encrypted);
            byte[] reply=cipher.open(target.key(),context("receipt",identity,letter.recipient()),
                    readFrame(new DataInputStream(connection.getInputStream())));
            boolean accepted=letter.id().toString().equals(new String(reply,StandardCharsets.US_ASCII));
            if(accepted)remember(letter.recipient(),target);
            return accepted;
        }catch(GeneralSecurityException invalid){
            throw new IOException(I18n.t("邮件回执校验失败"),invalid);
        }
    }

    void receive(Socket connection) throws IOException {

        var in=new DataInputStream(connection.getInputStream());
        UUID sender=new UUID(in.readLong(),in.readLong());
        if(!network.social.friend(sender)&&!Boolean.parseBoolean(network.pet.data.getProperty("strangerMail","true")))return;
        Peer peer=available(sender);
        // The discovery address chooses the outbound route. The envelope authenticates
        // the sender independently, including when the peer has multiple interfaces.
        if(peer==null||!matchesContact(sender,peer))return;
        try{
            byte[] clear=cipher.open(peer.key(),context("letter",sender,identity),readFrame(in));
            Letter incoming=json.fromJson(new String(clear,StandardCharsets.UTF_8),Letter.class);
            if(incoming==null||!incoming.valid()||!sender.equals(incoming.sender())
                    ||!identity.equals(incoming.recipient())||!network.social.visibleTo(sender))return;
            remember(sender,peer);
            boolean fresh=mailbox.receive(incoming);
            if(fresh){
                String from=incoming.from()==null||incoming.from().isBlank()?I18n.t("好友"):incoming.from();
                SwingUtilities.invokeLater(()->network.pet.say(from+I18n.t(" 给你寄来了一封信！")));
            }
            byte[] reply=cipher.seal(peer.key(),context("receipt",sender,identity),
                    incoming.id().toString().getBytes(StandardCharsets.US_ASCII));
            writeFrame(new DataOutputStream(connection.getOutputStream()),reply);
        }catch(GeneralSecurityException|RuntimeException invalid){
            throw new IOException(I18n.t("来信校验失败"),invalid);
        }
    }

    private synchronized boolean matchesContact(UUID id,Peer peer) throws IOException {
        Path file=contacts.resolve(id.toString());
        return !Files.exists(file)||Files.readString(file).equals(peer.keyText());
    }

    private synchronized void remember(UUID id,Peer peer) throws IOException {
        if(!matchesContact(id,peer))throw new IOException(I18n.t("收发件人密钥已变更"));
        Path file=contacts.resolve(id.toString());
        if(!Files.exists(file))PetUpdates.replace(file,peer.keyText().getBytes(StandardCharsets.US_ASCII));
    }

    private static String context(String purpose,UUID sender,UUID recipient){
        return purpose+" "+sender+" "+recipient;
    }

    private static byte[] readFrame(DataInputStream in) throws IOException {
        int size=in.readInt();
        if(size<28||size>MailCipher.MAX_FRAME)throw new IOException(I18n.t("邮件数据长度无效"));
        byte[] data=new byte[size];
        in.readFully(data);
        return data;
    }

    private static void writeFrame(DataOutputStream out,byte[] data) throws IOException {
        if(data.length>MailCipher.MAX_FRAME)throw new IOException(I18n.t("信件过长"));
        out.writeInt(data.length);
        out.write(data);
        out.flush();
    }
}
