import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.BooleanSupplier;

class FriendPairTest {
    static void await(BooleanSupplier test,String reason)throws Exception{
        for(int i=0;i<250;i++){if(test.getAsBoolean())return;Thread.sleep(100);}
        throw new AssertionError(reason);
    }
    public static void main(String[] args)throws Exception{
        boolean initiator=args[0].equals("a");
        Path shared=Path.of(args[1]);
        UUID self=new UUID(0,initiator?1:2),other=new UUID(0,initiator?2:1);
        Pup p=new Pup();p.uid=self.toString();p.title=args[0];p.pack=new Properties();
        p.pack.setProperty("id","test");p.pack.setProperty("cream","#FFFFFF");p.pack.setProperty("coat","#112233");
        p.data.setProperty("signature","hello");PetNetwork net=new PetNetwork(p,new Mailbox(Pup.home));
        net.start();await(()->net.privateSocket!=null&&net.socketReady(),"socket");LanDirectory dir=net.social;
        if(!initiator){
            Files.writeString(shared.resolve("port"),String.valueOf(net.privateSocket.getLocalPort()));
            await(()->dir.lookup(other)!=null,"incoming request");
            dir.request(other);
            await(()->net.nearby.containsKey(other),"private friend presence");
            dir.block(other);await(()->!net.nearby.containsKey(other),"blocked");
        }else{
            await(()->Files.exists(shared.resolve("port")),"receiver");
            InetAddress local=InetAddress.getLocalHost();dir.probes.put(local,System.currentTimeMillis());
            net.direct("PUP3 INTRO "+dir.cipher.publicText()+" "+net.privateSocket.getLocalPort(),local,Integer.parseInt(Files.readString(shared.resolve("port"))));
            await(()->dir.friend(other),"friend accepted");dir.tick();
            await(()->!net.nearby.containsKey(other),"withdraw presence");
        }
        System.out.println("PASS hidden pairing "+args[0]);System.exit(0);
    }
}
