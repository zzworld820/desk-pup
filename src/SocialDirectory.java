import java.net.InetAddress;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import com.google.gson.Gson;

/** Directory actions shared by the LAN UI and a future account-backed directory. */
interface SocialDirectory {
    Map<UUID,PetNetwork.Profile> contacts();
    void request(UUID id);
    void allow(UUID id);
    void block(UUID id);
    void connect(InetAddress address);
    void reconnect(UUID friend,InetAddress address);
}

final class LanDirectory implements SocialDirectory {
    final PetNetwork net;
    final MailCipher cipher;
    final Gson json=new Gson();
    record Contact(UUID id,String key,String address,int udp,PetNetwork.Profile card,String relation,boolean open){}
    record Message(String action,UUID id,String name,String signature,String art,String coat,String cream,int port,long time,UUID nonce,int udp){}
    final Map<UUID,Contact> book=new ConcurrentHashMap<>();
    final Map<InetAddress,long[]> budgets=new HashMap<>();
    final Map<UUID,Long> received=new ConcurrentHashMap<>();
    final Map<String,Long> invited=new ConcurrentHashMap<>();
    final Map<InetAddress,Long> probes=new ConcurrentHashMap<>();
    final Map<UUID,Contact> visitors=new ConcurrentHashMap<>();
    LanDirectory(PetNetwork net,MailCipher cipher){
        this.net=net;this.cipher=cipher;
        for(String k:net.pet.data.stringPropertyNames())if(k.startsWith("contact.")){
            try{Contact c=json.fromJson(net.pet.data.getProperty(k),Contact.class);book.put(c.id,c);}catch(RuntimeException ignored){}
        }
    }
    Contact lookup(UUID id){return book.getOrDefault(id,visitors.get(id));}
    boolean friend(UUID id){Contact c=book.get(id);return c!=null&&c.relation.equals("friend");}
    boolean blocked(UUID id){Contact c=book.get(id);return c!=null&&c.relation.equals("blocked");}
    boolean visibleTo(UUID id){Contact c=book.get(id);return !blocked(id)&&(friend(id)?!hidden():(net.visible||c!=null&&c.open));}
    boolean hidden(){return Boolean.parseBoolean(net.pet.data.getProperty("friendHidden","false"));}
    public Map<UUID,PetNetwork.Profile> contacts(){
        Map<UUID,PetNetwork.Profile> result=new HashMap<>();
        book.values().stream().filter(c->friend(c.id)).forEach(c->result.put(c.id,c.card));return result;
    }
    synchronized void save(Contact c){
        book.put(c.id,c);net.pet.data.setProperty("contact."+c.id,json.toJson(c));
        javax.swing.SwingUtilities.invokeLater(net.pet::save);
    }
    Contact change(Contact c,String relation,boolean open){
        Contact n=new Contact(c.id,c.key,c.address,c.udp,c.card,relation,open);save(n);return n;
    }
    public void allow(UUID id){Contact c=lookup(id);if(c!=null){c=change(c,c.relation.equals("blocked")?"known":c.relation,!c.open);send(c,visibleTo(id)?"card":"bye",false);}}
    public void block(UUID id){Contact c=lookup(id);if(c!=null){send(c,"bye",false);change(c,"blocked",false);net.nearby.remove(id);net.mail.remove(id);}}
    public void request(UUID id){Contact c=lookup(id);if(c==null||blocked(id))return;
        CloudService cloud=net.pet.services==null?null:net.pet.services.cloud;
        if(c.relation.equals("incoming")){
            send(change(c,"friend",c.open),"accepted",false);
            if(cloud!=null)cloud.notifyFriendActionAsync(id,"accepted");
        }else if(!friend(id)){
            send(change(c,"outgoing",c.open),"request",false);
            if(cloud!=null)cloud.notifyFriendActionAsync(id,"request");
        }
    }
    public void reconnect(UUID friend,InetAddress address){
        Contact c=book.get(friend);
        if(c!=null&&friend(friend)&&!hidden())send(new Contact(c.id,c.key,address.getHostAddress(),PetNetwork.DISCOVERY_PORT,c.card,c.relation,c.open),"presence",false);
    }
    boolean knockFriend(UUID friendId){
        Contact c=book.get(friendId);
        if(c==null||!friend(friendId)||blocked(friendId))return false;
        if(c.address!=null&&!c.address.isBlank()&&!"0.0.0.0".equals(c.address)){
            send(c,"knock",false);
        }
        send(c,"knock",true);
        return true;
    }
    public void connect(InetAddress ip){probes.put(ip,System.currentTimeMillis());net.direct("PUP3 INTRO "+cipher.publicText()+" "+PetNetwork.DISCOVERY_PORT,ip);}
    void tick(){
        if(net.privateSocket==null||net.lanClonePaused)return;
        if(net.visible)net.send("PUP3 HELLO "+net.privateSocket.getLocalPort());
        for(Contact c:book.values()){
            if(blocked(c.id))continue;
            if(c.relation.equals("outgoing"))send(c,"request",false);
            else if(visibleTo(c.id)&&(friend(c.id)||c.open)){
                boolean lost=!net.nearby.containsKey(c.id);
                send(c,"presence",false);
                if(lost&&friend(c.id))send(c,"presence",true);
            }
        }
    }
    void send(Contact c,String action,boolean broadcast){
        try{
            Pup p=net.pet;
            String coat=p.pack==null?"#E6A154":p.pack.getProperty("coat","#E6A154");
            String cream=p.pack==null?"#FFF1D5":p.pack.getProperty("cream","#FFF1D5");
            Message m=new Message(action,UUID.fromString(p.uid),p.networkDisplayName(),p.data.getProperty("signature",""),p.networkArt(),coat,cream,net.port,System.currentTimeMillis(),UUID.randomUUID(),PetNetwork.DISCOVERY_PORT);
            String encrypted=Base64.getUrlEncoder().encodeToString(cipher.seal(MailCipher.publicKey(c.key),"social",json.toJson(m).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            String packet="PUP3 MSG "+cipher.publicText()+" "+encrypted;
            if(broadcast){
                net.send("PUP3 KNOCK "+cipher.discoveryTag(c.key,System.currentTimeMillis()/60000)+" "+encrypted);
            }else{
                InetAddress addr=InetAddress.getByName(c.address);
                net.direct(packet,addr,c.udp);
                if(!action.equals("bye"))net.offerToFriend(c.id,addr);
                if(c.udp!=PetNetwork.DISCOVERY_PORT)net.direct(packet,addr,PetNetwork.DISCOVERY_PORT);
            }
        }catch(Exception ignored){}
    }
    synchronized void receive(String wire,InetAddress ip,long now){
        try{
            budgets.values().removeIf(bucket->now-bucket[0]>5000);
            if(budgets.size()>=256&&!budgets.containsKey(ip))return;
            long[] budget=budgets.computeIfAbsent(ip,key->new long[]{now,0});
            if(++budget[1]>60)return;
            String[] f=wire.split(" ",4);
            if(f.length==3&&f[1].equals("HELLO")){net.direct("PUP3 QUERY "+cipher.publicText()+" "+net.privateSocket.getLocalPort(),ip,Integer.parseInt(f[2]));return;}
            if(f.length==4&&f[1].equals("KNOCK")){
                Contact match=null;
                for(Contact c:book.values())if(!blocked(c.id)&&(friend(c.id)||c.open||c.relation.equals("known"))){
                    for(long epoch=now/60000-1;epoch<=now/60000+1;epoch++)if(cipher.discoveryTag(c.key,epoch).equals(f[2])){match=c;break;}
                    if(match!=null)break;
                }
                if(match==null)return;f[1]="MSG";f[2]=match.key;
            }
            if(f.length<3||cipher.publicText().equals(f[2]))return;
            if(book.values().stream().anyMatch(c->c.key.equals(f[2])&&blocked(c.id)))return;
            Contact endpoint=new Contact(null,f[2],ip.getHostAddress(),(f[1].equals("QUERY")||f[1].equals("READY"))?Integer.parseInt(f[3]):PetNetwork.DISCOVERY_PORT,null,"known",false);
            if(f[1].equals("QUERY")){if(net.visible&&book.values().stream().noneMatch(c->friend(c.id)&&hidden()&&c.key.equals(f[2])))send(endpoint,"card",false);return;}
            if(f[1].equals("INTRO")){net.direct("PUP3 READY "+cipher.publicText()+" "+PetNetwork.DISCOVERY_PORT,ip,Integer.parseInt(f[3]));return;}
            if(f[1].equals("READY")){Long at=probes.remove(ip);if(at!=null&&now-at<15000){invited.put(f[2],now);send(endpoint,"request",false);javax.swing.SwingUtilities.invokeLater(()->net.pet.say(I18n.t("已敲开对方大门，好友申请已送达！")));}return;}
            if(!f[1].equals("MSG")||f.length!=4)return;
            Message m=json.fromJson(new String(cipher.open(MailCipher.publicKey(f[2]),"social",Base64.getUrlDecoder().decode(f[3])),java.nio.charset.StandardCharsets.UTF_8),Message.class);
            if(m.udp<1||m.udp>65535||m.coat==null||!m.coat.matches("#[a-fA-F0-9]{6}")||m.cream==null||!m.cream.matches("#[a-fA-F0-9]{6}")||m.id==null||m.nonce==null||m.time<now-90000||m.time>now+90000||m.name==null||m.name.length()>32||m.signature==null||m.signature.length()>100||m.port<1||m.port>65535)return;
            if(m.id.toString().equals(net.pet.uid)){net.handleLanCloneConflict(null,ip);return;}
            received.values().removeIf(v->now-v>180000);
            if(received.size()>4096||received.putIfAbsent(m.nonce,now)!=null)return;
            Contact prior=lookup(m.id);
            if(blocked(m.id)||prior!=null&&!prior.key.equals(f[2]))return;
            var card=new PetNetwork.Profile(m.id,m.name,m.art,m.coat,m.cream,now);
            Contact c=new Contact(m.id,f[2],ip.getHostAddress(),m.udp,card,prior==null?"known":prior.relation,prior!=null&&prior.open);
            if(m.action.equals("bye")){net.nearby.remove(m.id);net.mail.remove(m.id);return;}
            if(m.action.equals("request")){
                if(c.relation.equals("declined"))return;
                if(friend(m.id)){send(c,"accepted",false);return;}
                if(book.size()<256 && !c.relation.equals("incoming")){change(c,"incoming",c.open);javax.swing.SwingUtilities.invokeLater(()->net.pet.say(I18n.t("收到好友申请，去附近小狗看看。")));}
                return;
            }
            if(m.action.equals("accepted")){
                if(!c.relation.equals("outgoing")&&invited.remove(f[2])==null)return;
                c=change(c,"friend",c.open);
            }
            if(m.action.startsWith("walk:")){
                if(friend(m.id)&&!hidden()&&!net.lanClonePaused)
                    javax.swing.SwingUtilities.invokeLater(()->net.pet.longActivity.party.receive(net.pet,card,m.action));
                return;
            }
            if(m.action.equals("knock")){
                if(!friend(m.id)||hidden())return;
                net.offerToFriend(m.id,ip);
                visitors.put(m.id,c);
                net.signatures.put(m.id,m.signature);
                javax.swing.SwingUtilities.invokeLater(()->FriendVisit.receiveVisit(net.pet,card));
                return;
            }
            if(!Set.of("card","presence","accepted").contains(m.action))return;
            if(visitors.size()>=512&&!visitors.containsKey(m.id))visitors.values().removeIf(v->now-v.card.seen()>PetNetwork.EXPIRY);
            if(visitors.size()>=512&&!visitors.containsKey(m.id))return;
            visitors.put(m.id,c);net.signatures.put(m.id,m.signature);
            if(friend(m.id)&&!m.signature.equals(net.pet.data.getProperty("signature."+m.id,""))){net.pet.data.setProperty("signature."+m.id,m.signature);save(c);}
            if(book.containsKey(m.id)){
                Contact prev=book.get(m.id);
                if(c.udp!=prev.udp||!c.address.equals(prev.address)
                        ||!c.card.name().equals(prev.card.name())
                        ||!c.card.art().equals(prev.card.art())
                        ||!c.card.coat().equals(prev.card.coat())
                        ||!c.card.cream().equals(prev.card.cream()))save(c);
            }
            net.lastPeerSeen=now;net.nearby.put(m.id,card);net.mail.observe(m.id,ip,m.port,f[2],now);
            if(m.action.equals("presence")&&visibleTo(m.id))send(c,"card",false);
            else if(m.action.equals("accepted"))net.offerToFriend(m.id,ip);
        }catch(Exception ignored){}
    }

}
