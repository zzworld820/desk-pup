import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import javax.swing.SwingUtilities;

final class PetNetwork {
    static final int DISCOVERY_PORT=42734;
    static final long EXPIRY=65_000;
    record Profile(UUID id,String name,String art,String coat,String cream,long seen) {}
    final Pup pet;
    final PetUpdates updates;
    final LanMail mail;
    final Map<UUID,Profile> nearby=new ConcurrentHashMap<>();
    final UUID session=UUID.randomUUID();
    final InetAddress group=InetAddress.getByName("239.192.72.34");
    volatile long lastPeerSeen;
    volatile boolean visible;
    volatile boolean lanClonePaused;
    volatile long searchingUntil;
    volatile String status=I18n.t("正在连接局域网");
    private record Discovery(MulticastSocket socket,List<NetworkInterface> interfaces) {}
    private volatile Discovery discovery;
    volatile DatagramSocket privateSocket;
    final Map<UUID,String> signatures=new ConcurrentHashMap<>();
    final LanDirectory social;
    volatile int port;
    private volatile String appearance;
    private final Set<PetUpdates.Kind> downloading=ConcurrentHashMap.newKeySet();
    private final Map<PetUpdates.Kind,Long> retryAfter=new ConcurrentHashMap<>();
    PetNetwork(Pup pet,Mailbox mailbox) throws IOException {
        this.pet=pet;
        updates=new PetUpdates(Pup.home);
        LanMail transport=null;
        if(mailbox!=null)try{transport=new LanMail(this,mailbox);}
        catch(IOException|java.security.GeneralSecurityException|IllegalArgumentException failure){
            System.err.println("局域网邮件初始化失败 "+failure.getMessage());
        }
        mail=transport;
        social=mail==null?null:new LanDirectory(this,mail.cipher);
        visible=Boolean.parseBoolean(pet.data.getProperty("social"));
        updateAppearance();
    }
    void updateAppearance() {
        appearance=pet.pack.getProperty("art","classic")+" "+pet.pack.getProperty("coat")+" "+pet.pack.getProperty("cream");
    }
    static void background(String name,Runnable task) {
        Thread t=new Thread(task,name); t.setDaemon(true); t.start();
    }
    void start() { background("pet-discovery",()->{
        while(true) {
            try(var tcp=new ServerSocket(0,4);var udp=new MulticastSocket(null);var inbox=new DatagramSocket(0)) {
                port=tcp.getLocalPort();
                udp.setReuseAddress(true); udp.bind(new InetSocketAddress(DISCOVERY_PORT));
                udp.setTimeToLive(1); udp.setSoTimeout(1000);
                discovery=new Discovery(udp,joinInterfaces(udp));
                privateSocket=inbox;
                background("pet-private-discovery",()->{
                    byte[] bytes=new byte[4096];
                    while(!inbox.isClosed())try{
                        var packet=new DatagramPacket(bytes,bytes.length);inbox.receive(packet);
                        if(social!=null)social.receive(new String(bytes,0,packet.getLength(),StandardCharsets.UTF_8),packet.getAddress(),System.currentTimeMillis());
                    }catch(IOException closed){break;}
                });
                status=I18n.t("局域网已就绪");
                background("pet-update-server",()->serve(tcp));
                send("PUP2 SYNC");
                long next=0,lastReply=0,lastSync=0;
                byte[] buffer=new byte[4096];
                while(true) {
                    long now=System.currentTimeMillis();
                    if(now>=next){ announce(); next=now+20000; }
                    nearby.values().removeIf(p->now-p.seen()>EXPIRY);
                    if(mail!=null)mail.retry(now);
                    var packet=new DatagramPacket(buffer,buffer.length);
                    try {udp.receive(packet);} catch(SocketTimeoutException e){continue;}
                    String msg=new String(buffer,0,packet.getLength(),StandardCharsets.UTF_8);
                    if(msg.equals("PUP2 FIND") && visible && now-lastReply>800) { profile();lastReply=now; }
                    else if(msg.equals("PUP2 SYNC") && now-lastSync>800){announce();lastSync=now;}
                    else receive(msg,packet.getAddress(),now);
                }
            } catch(IOException e) {
                discovery=null; status=I18n.t("等待可用的局域网"); nearby.clear();
                if(mail!=null)mail.clear();
                try {Thread.sleep(10000);} catch(InterruptedException done){return;}
            }
        }
    }); }
    private List<NetworkInterface> joinInterfaces(MulticastSocket udp) throws IOException{
        var joined=new ArrayList<NetworkInterface>();
        var address=new InetSocketAddress(group,DISCOVERY_PORT);
        for(var nic:Collections.list(NetworkInterface.getNetworkInterfaces())){
            try{
                if(!nic.isUp() || nic.isLoopback() || !nic.supportsMulticast()
                    || nic.inetAddresses().noneMatch(ip->ip instanceof Inet4Address))continue;
                udp.joinGroup(address,nic);
                joined.add(nic);
            }catch(IOException unavailable){/* A second interface may still reach the LAN. */}
        }
        if(joined.isEmpty())throw new IOException(I18n.t("没有可用的 IPv4 组播网络"));
        return List.copyOf(joined);
    }
    void direct(String msg,InetAddress address){direct(msg,address,DISCOVERY_PORT);}
    void direct(String msg,InetAddress address,int destPort){
        var d=discovery;if(d==null)return;
        byte[] bytes=msg.getBytes(StandardCharsets.UTF_8);
        try{d.socket.send(new DatagramPacket(bytes,bytes.length,address,destPort));}catch(IOException ignored){}
    }
    void send(String msg) {
        var active=discovery;
        if(active==null)return;
        var udp=active.socket();
        byte[] b=msg.getBytes(StandardCharsets.UTF_8);
        var packet=new DatagramPacket(b,b.length,group,DISCOVERY_PORT);
        synchronized(udp){
            for(var nic:active.interfaces()){
                try{
                    udp.setNetworkInterface(nic);
                    udp.send(packet);
                }catch(IOException unavailable){/* Other joined interfaces can still send. */}
            }
        }
    }
    boolean socketReady(){return discovery!=null;}
    void find() { searchingUntil=System.currentTimeMillis()+5000; send("PUP2 FIND"); }
    void toggle() {
        lanClonePaused=false;
        visible=!visible; pet.data.setProperty("social",String.valueOf(visible));pet.save();
        if(visible){status=I18n.t("局域网已就绪");profile();find();} else {send("PUP2 BYE "+pet.uid);nearby.clear();searchingUntil=0;if(mail!=null)mail.clear();}
    }
    private void profile(){
        if(social!=null && !lanClonePaused)social.tick();
    }
    private String updateNotice(){
        var app=updates.get(PetUpdates.Kind.APP);var style=updates.get(PetUpdates.Kind.STYLE);
        return "PUP2 UPDATE "+session+" "+port+" "+(app==null?0:app.version())+" "+(style==null?0:style.version());
    }
    // Use the legacy discovery port so existing clients can request the signed bundle too.
    void offerToFriend(UUID id,InetAddress address){
        if(id==null || social==null || !social.friend(id) || social.hidden() || lanClonePaused ||
                port<=0 || updates.get(PetUpdates.Kind.APP)==null || address.isMulticastAddress() ||
                address.isAnyLocalAddress())return;
        direct(updateNotice(),address);
    }
    void announce(){
        send(updateNotice());
        if(visible && !lanClonePaused && pet.uid!=null) send("PUP2 IDCHECK "+pet.uid+" "+session);
        profile();
    }
    /** Handles same-UUID clone detection on LAN: deterministic tie-break so one instance pauses LAN social while local play continues. */
    void handleLanCloneConflict(String remoteSession, InetAddress address) {
        if (remoteSession != null && session.toString().compareTo(remoteSession) < 0) {
            if (visible && !lanClonePaused && pet.uid != null) {
                send("PUP2 IDCHECK " + pet.uid + " " + session);
            }
            return;
        }
        boolean first = !lanClonePaused;
        lanClonePaused = true;
        visible = false;
        nearby.clear();
        searchingUntil = 0;
        if (mail != null) mail.clear();
        String from = address == null ? I18n.t("局域网另一设备") : address.getHostAddress();
        status = I18n.t("检测到同 ID 分身（") + from + I18n.t("），已暂停本机局域网串门");
        if (first) {
            SwingUtilities.invokeLater(() -> pet.say(I18n.t("局域网里发现另一只同 ID 的我！已暂停本机串门，单机不受影响～")));
        }
    }
    private void receive(String msg,InetAddress address,long now) {
        if(msg.startsWith("PUP3 ")){if(social!=null)social.receive(msg,address,now);return;}
        String[] f=msg.split(" ");
        if(f.length<3 || !f[0].equals("PUP2"))return;
        try {
            UUID id=UUID.fromString(f[2]);
            if(f[1].equals("UPDATE") && f.length==6 && !session.equals(id)) {
                int remote=Integer.parseInt(f[3]);
                if(remote<1 || remote>65535)return;
                fetch(PetUpdates.Kind.APP,Integer.parseInt(f[4]),address,remote);
                fetch(PetUpdates.Kind.STYLE,Integer.parseInt(f[5]),address,remote);
            }
            if(f[1].equals("IDCHECK") && f.length==4 && id.toString().equals(pet.uid) && !session.toString().equals(f[3])) {
                handleLanCloneConflict(f[3], address);
                return;
            }
            if(id.toString().equals(pet.uid))return;
            if(social!=null&&social.blocked(id))return;
            if(f[1].equals("BYE")){
                nearby.remove(id);
                if(mail!=null)mail.remove(id);
            }
            if(social!=null&&social.lookup(id)!=null)return;
            if(f[1].equals("MAIL") && f.length==5 && mail!=null)
                mail.observe(id,address,Integer.parseInt(f[3]),f[4],now);
            if(f[1].equals("PET") && f.length==7 && (visible||now<searchingUntil)) {
                String name=new String(Base64.getUrlDecoder().decode(f[3]),StandardCharsets.UTF_8);
                if(name.isBlank()||name.length()>24||name.chars().anyMatch(Character::isISOControl)||
                    !f[5].matches("#[a-fA-F0-9]{6}")||!f[6].matches("#[a-fA-F0-9]{6}")||
                    (nearby.size()>=128&&!nearby.containsKey(id)))return;
                lastPeerSeen=now;
                var previous=nearby.put(id,new Profile(id,name,f[4],f[5],f[6],now));
                if(previous==null && visible) SwingUtilities.invokeLater(()->{if(visible)pet.act(Action.GREET,I18n.t("隔壁工位的")+name+I18n.t("来啦！"),5);});
            }
        } catch(IllegalArgumentException ignored){}
    }
    private void serve(ServerSocket server) {
        while(!server.isClosed()) {
            Socket client;
            try{client=server.accept();}catch(IOException closed){continue;}
            // A slow peer must not hold up mail or update requests from everyone else.
            try{HANDLERS.execute(()->handle(client));}
            catch(RejectedExecutionException busy){close(client);}
        }
    }
    private void handle(Socket socket) {
        try(var client=socket){
            client.setSoTimeout(1500);
            int request=client.getInputStream().read();
            if(request==LanMail.REQUEST && mail!=null){
                var timeout=DEADLINES.schedule(()->close(client),5,TimeUnit.SECONDS);
                try{mail.receive(client);}finally{timeout.cancel(false);}
                return;
            }
            if(request!=1 && request!=2)return;
            var bundle=updates.get(request==1?PetUpdates.Kind.APP:PetUpdates.Kind.STYLE);
            if(bundle!=null) {
                var timeout=DEADLINES.schedule(()->close(client),15,TimeUnit.SECONDS);
                try {client.getOutputStream().write(bundle.wire());} finally {timeout.cancel(false);}
            }
        }catch(IOException ignored){}
    }
    private static final int MAX_HANDLERS=4;
    private static final ThreadPoolExecutor HANDLERS=new ThreadPoolExecutor(0,MAX_HANDLERS,30,TimeUnit.SECONDS,
            new SynchronousQueue<>(),r->{Thread t=new Thread(r,"pet-lan-request");t.setDaemon(true);return t;});
    private static final ScheduledThreadPoolExecutor DEADLINES=new ScheduledThreadPoolExecutor(1,r->{Thread t=new Thread(r,"pet-update-timeout");t.setDaemon(true);return t;});
    static {DEADLINES.setRemoveOnCancelPolicy(true);}
    private static void close(Socket s){try{s.close();}catch(IOException ignored){}}
    private void fetch(PetUpdates.Kind kind,int version,InetAddress address,int port) {
        if(version<=updates.version(kind)||System.currentTimeMillis()<retryAfter.getOrDefault(kind,0L)||!downloading.add(kind))return;
        background("pet-download",()->{
            try(var s=new Socket()) {
                var timeout=DEADLINES.schedule(()->close(s),20,TimeUnit.SECONDS);
                try {
                    s.connect(new InetSocketAddress(address,port),2500);s.setSoTimeout(5000);
                    s.getOutputStream().write(kind==PetUpdates.Kind.APP?1:2);
                    var bundle=PetUpdates.verify(s.getInputStream(),kind);
                    if(bundle.version()!=version)throw new IOException();
                    if(updates.accept(bundle)) SwingUtilities.invokeLater(()->{
                        if(kind==PetUpdates.Kind.STYLE)pet.refreshStyle();
                        else pet.say(I18n.t("新本领到啦，右键可以升级。"));
                        announce();
                    });
                } finally {timeout.cancel(false);}
            }catch(Exception ignored){retryAfter.put(kind,System.currentTimeMillis()+5000);}
            finally{downloading.remove(kind);}
        });
    }
}
