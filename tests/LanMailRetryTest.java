import java.net.*;
import java.nio.file.*;
import java.util.*;

/** A stale letter from another sender UUID in the outbox must not block valid letters to the same recipient. */
public class LanMailRetryTest {
    static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}

    private static void runReceiver(Path home,UUID senderId,UUID receiverId,Path readyFile,String senderKey) throws Exception {
        Pup receiverPet=new Pup();
        receiverPet.uid=receiverId.toString();receiverPet.title="wind";receiverPet.pack=new Properties();
        receiverPet.pack.setProperty("id","sesame");
        Mailbox receiverBox=new Mailbox(home);
        PetNetwork receiverNet=new PetNetwork(receiverPet,receiverBox);
        receiverNet.visible=true;

        var serve=PetNetwork.class.getDeclaredMethod("serve",ServerSocket.class);
        serve.setAccessible(true);
        try(var server=new ServerSocket(0,4,InetAddress.getLoopbackAddress())){
            PetNetwork.background("test-mail-serve",()->{
                try{serve.invoke(receiverNet,server);}catch(ReflectiveOperationException e){throw new RuntimeException(e);}
            });
            receiverNet.mail.observe(senderId,InetAddress.getLoopbackAddress(),1,senderKey,System.currentTimeMillis());
            Files.writeString(readyFile,server.getLocalPort()+"\n"+receiverNet.mail.cipher.publicText());
            for(int i=0;i<100;i++){
                if(receiverBox.entries().size()==1)break;
                Thread.sleep(50);
            }
            check(receiverBox.entries().size()==1,"receiver did not receive valid letter");
            check(receiverBox.entries().get(0).letter().body().equals("你好"),"unexpected body");
        }
    }

    public static void main(String[] args) throws Exception {
        if(args.length==5&&args[0].equals("--receiver")){
            runReceiver(Pup.home,UUID.fromString(args[1]),UUID.fromString(args[2]),Path.of(args[3]),args[4]);
            System.exit(0);
        }
        Path root=Files.createTempDirectory("pup-mail-retry");
        Path receiverHome=Files.createDirectories(root.resolve("receiver"));
        Path readyFile=root.resolve("ready.txt");

        UUID senderId=UUID.randomUUID();
        UUID staleSenderId=UUID.randomUUID();
        UUID receiverId=UUID.randomUUID();

        Pup senderPet=new Pup();
        senderPet.uid=senderId.toString();senderPet.title="测试小狗";senderPet.pack=new Properties();
        senderPet.pack.setProperty("id","sesame");
        Mailbox senderBox=new Mailbox(Pup.home);
        PetNetwork senderNet=new PetNetwork(senderPet,senderBox);

        String javaBin=ProcessHandle.current().info().command().orElse("java");
        Process receiverProc=new ProcessBuilder(
                javaBin,"-Djava.awt.headless=true","-Ddesk.home="+receiverHome,
                "-cp",System.getProperty("java.class.path"),
                "LanMailRetryTest","--receiver",senderId.toString(),receiverId.toString(),
                readyFile.toString(),senderNet.mail.cipher.publicText())
                .inheritIO().start();
        try{
            for(int i=0;i<100&&!Files.exists(readyFile);i++)Thread.sleep(50);
            check(Files.exists(readyFile),"receiver did not start");
            List<String> info=Files.readAllLines(readyFile);
            int port=Integer.parseInt(info.get(0));
            String receiverKey=info.get(1);

            long now=System.currentTimeMillis();
            senderNet.mail.observe(receiverId,InetAddress.getLoopbackAddress(),port,receiverKey,now);

            var stale=new PetMail.Letter(UUID.randomUUID(),staleSenderId,receiverId,"林克","wind","2026 年 12 月 7 日","nihao");
            var valid=new PetMail.Letter(UUID.randomUUID(),senderId,receiverId,"测试小狗","wind","2026 年 12 月 9 日","你好");
            senderBox.queue(stale);
            senderBox.queue(valid);

            senderNet.mail.retry(now);
            for(int i=0;i<100;i++){
                if(senderBox.pending().size()==1)break;
                Thread.sleep(50);
            }
            check(senderBox.pending().equals(List.of(stale)),"valid letter was not delivered behind stale letter");
            check(receiverProc.waitFor()==0,"receiver exited with failure");
        }finally{
            receiverProc.destroyForcibly();
        }
        System.out.println("PASS stale outbox letter no longer blocks valid letter to same recipient");
    }
}
