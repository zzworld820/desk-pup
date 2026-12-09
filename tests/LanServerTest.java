import java.io.InputStream;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.swing.JPanel;

/** A silent peer must not delay other LAN requests (the server used to handle one connection at a time). */
public class LanServerTest {
    static void check(boolean yes,String reason){if(!yes)throw new AssertionError(reason);}
    public static void main(String[] args)throws Exception{
        Pup pet=new Pup();
        pet.uid=UUID.randomUUID().toString();pet.title="测试";pet.pack=new Properties();
        try(var in=Pup.class.getResourceAsStream("/dog.properties")){pet.pack.load(new java.io.InputStreamReader(in,StandardCharsets.UTF_8));}
        pet.canvas=new JPanel();pet.services=new Services(pet);
        PetNetwork network=pet.services.network;
        var serve=PetNetwork.class.getDeclaredMethod("serve",ServerSocket.class);
        serve.setAccessible(true);
        try(var server=new ServerSocket(0,8,InetAddress.getLoopbackAddress())){
            PetNetwork.background("test-serve",()->{try{serve.invoke(network,server);}catch(ReflectiveOperationException e){throw new RuntimeException(e);}});
            var address=new InetSocketAddress(InetAddress.getLoopbackAddress(),server.getLocalPort());
            try(var silent=new Socket()){
                silent.connect(address,1000); // connects and never sends a request byte
                Thread.sleep(100);
                long started=System.nanoTime();
                try(var asker=new Socket()){
                    asker.connect(address,1000);
                    asker.setSoTimeout(3000);
                    asker.getOutputStream().write(2); // style update request; none cached, so the server just closes
                    InputStream reply=asker.getInputStream();
                    check(reply.read()==-1,"unexpected update payload");
                }
                long waited=(System.nanoTime()-started)/1_000_000;
                check(waited<700,"request waited "+waited+" ms behind a silent peer");
            }
        }
        System.exit(0);
    }
}
