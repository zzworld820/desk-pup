import java.nio.file.*;
import java.util.*;
import java.util.function.BooleanSupplier;

public class MailTest {
    private static final UUID SENDER=UUID.fromString("89c30126-b167-419a-b15a-84ba0a81ecaa");
    private static final UUID RECIPIENT=UUID.fromString("89c30126-b167-419a-b15a-84ba0a81ecab");
    private static final PetMail.Letter LETTER=new PetMail.Letter(
        UUID.fromString("89c30126-b167-419a-b15a-84ba0a81ecac"),
        SENDER,RECIPIENT,"馒头","团子","2026 年 12 月 5 日","等你回来，我们就去追球。");

    static void check(boolean condition,String reason){if(!condition)throw new AssertionError(reason);}

    static void await(BooleanSupplier condition,String reason) throws InterruptedException {
        for(int i=0;i<370;i++){if(condition.getAsBoolean())return;Thread.sleep(100);}
        throw new AssertionError(reason);
    }

    private static Pup start(UUID id,boolean social) throws Exception {
        Pup pet=new Pup();
        pet.uid=id.toString();
        pet.title=social?"馒头":"团子";
        pet.pack=new Properties();
        pet.pack.setProperty("coat","#AABBCC");
        pet.pack.setProperty("cream","#CCDDEE");
        pet.data.setProperty("social",String.valueOf(social));
        pet.services=new Services(pet);
        check(pet.services.network.mail!=null,"邮件传输没有初始化");
        pet.services.network.start();
        await(pet.services.network::socketReady,"局域网启动失败");
        return pet;
    }

    private static void sender() throws Exception {
        var p=start(SENDER,true);
        var mailbox=p.services.mailbox;
        var net=p.services.network;
        check(mailbox.pending().equals(List.of(LETTER)),"重启后未保留待发邮件");
        check(!net.mail.deliver(LETTER),"给离线伙伴送达了信");
        check(mailbox.entries().get(0).state()==Mailbox.State.WAITING,"离线信件没有待发状态");
        Files.createFile(Pup.home.resolve("waiting"));
        Path receiver=Pup.home.resolveSibling("receiver");
        await(()->Files.exists(receiver.resolve("quiet")),"未启动关闭串门的收件方");
        check(!net.mail.deliver(LETTER)&&mailbox.pending().size()==1,"关闭串门的伙伴收到了信");
        Files.createFile(receiver.resolve("allow"));
        await(()->mailbox.pending().isEmpty(),"恢复同时在线后未自动投递");
        check(mailbox.entries().get(0).state()==Mailbox.State.DELIVERED,"缺少送达状态");
        check(new Mailbox(Pup.home).entries().get(0).state()==Mailbox.State.DELIVERED,"回执未持久保存");
        check(net.mail.deliver(LETTER),"重试未返回已有的回执");
        Files.createFile(receiver.resolve("retried"));
    }

    private static void receiver() throws Exception {
        var p=start(RECIPIENT,false);
        var mailbox=p.services.mailbox;
        Path sender=Pup.home.resolveSibling("sender");
        Files.createFile(Pup.home.resolve("quiet"));
        await(()->Files.exists(Pup.home.resolve("allow")),"未收到开启串门的测试信号");
        check(mailbox.entries().isEmpty(),"不可见时收到局域网信件");
        var net=p.services.network;
        net.visible=true;
        net.announce();
        net.find();
        await(()->Files.exists(Pup.home.resolve("retried")),"未完成投递和重试");
        check(mailbox.entries().size()==1,"重复入箱");
        var entry=mailbox.entries().get(0);
        check(entry.state()==Mailbox.State.RECEIVED&&entry.letter().equals(LETTER),"收件正文不正确");
        var reopened=new Mailbox(Pup.home);
        check(!reopened.receive(LETTER)&&reopened.entries().size()==1,"重启后未去重");
        // A received file existing does not imply the sender considered it delivered before a receipt.
        check(Files.exists(sender.resolve("waiting")),"离线等待用例没有执行");
    }

    private static void crypto() throws Exception {
        Path other=Files.createDirectories(Pup.home.resolve("other"));
        var sender=new MailCipher(Pup.home);
        var receiver=new MailCipher(other);
        byte[] payload="测试这封信".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] wire=sender.seal(MailCipher.publicKey(receiver.publicText()),"letter",payload);
        var key=MailCipher.publicKey(sender.publicText());
        check(Arrays.equals(payload,receiver.open(key,"letter",wire)),"邮件加解密不能往返");
        try{receiver.open(key,"receipt",wire);throw new AssertionError("回执接受了信件密文");}
        catch(javax.crypto.AEADBadTagException expected){}
        wire[wire.length-1]^=1;
        try{receiver.open(key,"letter",wire);throw new AssertionError("接受了被篡改的信件");}
        catch(javax.crypto.AEADBadTagException expected){}
    }

    public static void main(String[] args){
        try{
            switch(args[0]){
                case "queue" -> {var box=new Mailbox(Pup.home);box.queue(LETTER);}
                case "sender" -> sender();
                case "receiver" -> receiver();
                case "crypto" -> crypto();
                default -> throw new AssertionError(args[0]);
            }
            System.exit(0);
        }catch(Throwable failure){failure.printStackTrace();System.exit(1);}
    }
}
