import java.nio.file.*;
import java.util.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import com.google.gson.Gson;

class SocialReleaseTest {
    static void check(boolean valid){if(!valid)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("pup-social-check");
        Path a=Files.createDirectory(root.resolve("a")),b=Files.createDirectory(root.resolve("b"));
        System.setProperty("desk.home",a.toString());
        Pup pet=new Pup();pet.uid=UUID.randomUUID().toString();pet.title="林克";pet.pack=new Properties();pet.pack.setProperty("id","test");
        PetNetwork net=new PetNetwork(pet,new Mailbox(a));
        LanDirectory social=net.social; MailCipher other=new MailCipher(b);
        UUID id=UUID.randomUUID();
        check(!social.visibleTo(id));
        var msg=new LanDirectory.Message("card",id,"wind","你好","classic","#FFFFFF","#AAAAAA",12345,System.currentTimeMillis(),UUID.randomUUID(),12346);
        byte[] encrypted=other.seal(MailCipher.publicKey(social.cipher.publicText()),"social",new Gson().toJson(msg).getBytes(StandardCharsets.UTF_8));
        String wire="PUP3 MSG "+other.publicText()+" "+Base64.getUrlEncoder().encodeToString(encrypted);
        social.receive(wire,InetAddress.getLoopbackAddress(),System.currentTimeMillis());
        check(net.nearby.containsKey(id));social.allow(id);check(social.visibleTo(id));
        social.change(social.lookup(id),"friend",false);check(social.contacts().containsKey(id));
        social.block(id);net.visible=true;check(!social.visibleTo(id)&&!net.nearby.containsKey(id));
        social.receive(wire,InetAddress.getLoopbackAddress(),System.currentTimeMillis());check(!net.nearby.containsKey(id));
        check(other.discoveryTag(social.cipher.publicText(),1).equals(social.cipher.discoveryTag(other.publicText(),1)));
        javax.swing.SwingUtilities.invokeAndWait(()->{});
        Files.writeString(a.resolve("life.properties"),"name=test");
        char[] password="test-password".toCharArray();Path archive=root.resolve("backup");
        PetMigration.exportTo(a,archive,password);
        Path restored=Files.createDirectory(root.resolve("restored"));
        try{PetMigration.restore(restored,archive,"incorrect".toCharArray());throw new AssertionError();}catch(javax.crypto.AEADBadTagException expected){}
        PetMigration.restore(restored,archive,password);check(Files.mismatch(a.resolve("mail-key"),restored.resolve("mail-key"))==-1);
        if(args.length==2){var bundle=PetUpdates.readDropped(Path.of(args[0]));check(bundle.version()==PetUpdates.BASE_VERSION&&Arrays.equals(bundle.payload(),Files.readAllBytes(Path.of(args[1]))));}
        System.out.println("PASS social visibility, block, private discovery tag, encrypted migration, signed release payload");
    }
}
