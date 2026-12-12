import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Session state is confined to Swing's event thread. Only the leader assigns places. */
final class WalkParty {
    static final int LIMIT=5;
    private static final int[] PLACES={168,110,196,82,224};
    private final Map<Integer,Walker> companions=new TreeMap<>();
    private int revision;
    private String hostName;
    private final ArrayList<Tag> tags=new ArrayList<>();
    private record Tag(double x,double y,String name,float alpha) {}
    private static String clean(String name){
        String s=Objects.toString(name,"").replaceAll("[\\p{Cc}\\p{Cf}]","").strip();
        if(s.isEmpty())return I18n.t("小伙伴");
        return s.substring(0,s.offsetByCodePoints(0,Math.min(32,s.codePointCount(0,s.length()))));
    }
    private String localName(){
        return clean(owner.title==null || owner.title.isBlank()?owner.pack==null?null:owner.pack.getProperty("name"):owner.title);
    }
    private static String encode(byte[] data){return Base64.getUrlEncoder().withoutPadding().encodeToString(data);}
    // Only the pet's nickname and appearance travel to other walkers. No account names, IDs or addresses.
    String roster(UUID recipient){
        var buf=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(buf)){
            out.writeInt(revision);
            out.writeUTF(localName());
            for(var e:company.entrySet()){
                Walker w=e.getValue();
                if(e.getKey().equals(recipient)||w.leaving!=0)continue;
                out.writeByte(w.slot);
                out.writeUTF(w.name);
                out.writeUTF(w.art);
                out.writeUTF(w.coat);
                out.writeUTF(w.cream);
            }
        }catch(IOException impossible){throw new UncheckedIOException(impossible);}
        return encode(buf.toByteArray());
    }
    private boolean readRoster(String payload,long now){
        try(var in=new DataInputStream(new ByteArrayInputStream(Base64.getUrlDecoder().decode(payload)))){
            int version=in.readInt();
            if(version<revision)return false;
            String name=clean(in.readUTF());
            var members=new TreeMap<Integer,PetNetwork.Profile>();
            while(in.available()>0){
                int slot=in.readUnsignedByte();
                if(slot>=LIMIT||members.containsKey(slot)||members.size()>=LIMIT-1)return false;
                members.put(slot,new PetNetwork.Profile(null,clean(in.readUTF()),in.readUTF(),in.readUTF(),in.readUTF(),now));
            }
            revision=version;
            hostName=name;
            companions.forEach((slot,w)->{if(!members.containsKey(slot)&&w.leaving==0)w.leaving=now;});
            members.forEach((slot,p)->{
                Walker old=companions.get(slot);
                if(old==null||old.leaving!=0||!old.name.equals(p.name())||!old.art.equals(p.art()))
                    companions.put(slot,new Walker(p,slot,now,p.name()));
            });
            // A delayed fade must not occupy the place of a newly confirmed arrival.
            if(companions.size()>=LIMIT)companions.values().removeIf(w->w.leaving!=0);
            return true;
        }catch(IOException|IllegalArgumentException invalid){return false;}
    }
    private void changed(){
        revision++;
        company.forEach((id,w)->{if(w.leaving==0)send(id,"ok");});
    }
    private final Map<UUID,Walker> company=new LinkedHashMap<>();
    private final Set<UUID> departed=new HashSet<>();
    private final Map<UUID,Long> ignored=new HashMap<>();
    private final Set<UUID> invited=new HashSet<>();
    private UUID session,leader;
    private long nextSend,expires,replyDue,launchAt;
    private LongActivities.HikeScene destination;
    private PetNetwork.Profile pending;
    private Pup owner;
    private boolean starting;
    boolean waiting(){return pending!=null;}
    int initialOffset(int fallback){return session==null?fallback:Math.floorMod(session.hashCode(),8000);}
    boolean following(){return leader!=null && pending==null;}
    int size(){return company.size()+companions.size();}

    private static class Walker {
        final Dog dog;
        final int slot;
        final long arrived;
        long seen,leaving;
        double lastTime,position=Double.NaN;
        BufferedImage portrait;
        final String name,art,coat,cream;
        Walker(PetNetwork.Profile profile,int slot,long now,String nickname){
            name=clean(nickname);
            coat=color(profile.coat(),"#e6a154");
            cream=color(profile.cream(),"#fff1d5");
            this.slot=slot;
            arrived=seen=now;
            this.art=profile.art()!=null&&profile.art().matches("[a-zA-Z0-9:_-]{1,98}")?profile.art():"terrier";
            String art=this.art;
            if(art.startsWith("petdex:")){
                String slug=art.substring(7);
                portrait=PetdexArt.peekCachedThumbnail(slug);
                if(portrait==null && slug.matches("[a-z0-9_-]{1,90}"))
                    PetNetwork.background("walk-portrait",()->{
                        var img=PetdexArt.loadThumbnailBySlug(slug);
                        javax.swing.SwingUtilities.invokeLater(()->portrait=img);
                    });
                art="terrier";
            }
            Properties style=new Properties();
            style.setProperty("art",art);
            style.setProperty("coat",coat);
            style.setProperty("cream",cream);
            dog=new Dog(style);
        }
        static String color(String s,String fallback){return s!=null && s.matches("#[a-fA-F0-9]{6}")?s:fallback;}
    }

    private boolean allowed(UUID id){
        var n=owner.services.network;
        return n!=null && n.social!=null && !n.lanClonePaused && !n.social.hidden() && n.social.friend(id);
    }
    private boolean online(UUID id){
        var services=owner.services;
        return services.network.nearby.containsKey(id) ||
                services.cloud!=null && services.cloud.isCloudOnline(id);
    }
    private void send(UUID id,String verb){
        var s=owner.services;
        var n=s.network;
        var contact=n.social.lookup(id);
        if(contact==null || !allowed(id))return;
        long seconds=Math.max(0,Math.min(120,(expires-System.currentTimeMillis()+999)/1000));
        String msg="walk:"+verb+":"+session+":"+destination+":"+seconds+switch(verb){
            case "join" -> ":"+encode(localName().getBytes(StandardCharsets.UTF_8));
            case "ok" -> ":"+roster(id);
            default -> "";
        };
        if(n.nearby.containsKey(id) && contact.address()!=null && !contact.address().equals("0.0.0.0"))
            PetNetwork.background("walk-lan",()->n.social.send(contact,msg,false));
        else if(s.cloud!=null)s.cloud.notifyFriendActionAsync(id,msg);
    }
    void host(Pup p,LongActivities.HikeScene scene,long end){
        if(starting || p.services==null || p.services.network==null || p.services.network.social==null)return;
        if(session!=null)stop();
        owner=p;
        session=UUID.randomUUID();
        destination=scene;
        expires=end;
        nextSend=0;
        tick(System.currentTimeMillis());
    }
    void tick(long now){
        if(session==null)return;
        if(leader!=null){
            if(!allowed(leader)||now>replyDue||now>=expires || (pending!=null&&!owner.freeForWalk())){
                if(following())owner.longActivity.requestSmoothExit();else stop();
                return;
            }
            if(pending!=null && launchAt!=0 && now>=launchAt){
                company.put(leader,new Walker(pending,0,now,hostName));
                pending=null;
                starting=true;
                try{owner.longActivity.joinWalk(owner,destination,expires);}
                finally{starting=false;}
            }
            companions.values().removeIf(w->w.leaving!=0&&now-w.leaving>=1100);
            if(following() && now>=nextSend){send(leader,"join");nextSend=now+14000;}
            return;
        }
        boolean update=false;
        for(var entry:company.entrySet()){
            Walker w=entry.getValue();
            if(w.leaving==0 && (now-w.seen>39000 || !allowed(entry.getKey()))){w.leaving=now;update=true;}
        }
        if(update)changed();
        company.values().removeIf(w->w.leaving!=0 && now-w.leaving>=1100);
        if(now<nextSend || expires-now<20000 || company.size()>=LIMIT)return;
        nextSend=now+18000;
        var candidates=new ArrayList<>(owner.services.network.social.contacts().keySet());
        Collections.shuffle(candidates);
        for(UUID id:candidates){
            if(allowed(id)&&online(id)&&!departed.contains(id)&&!company.containsKey(id)){
                invited.add(id);
                send(id,"invite");
            }
        }
    }
    void receive(Pup p,PetNetwork.Profile peer,String message){
        if(p.services==null || p.services.network==null)return;
        owner=p;
        UUID id=peer.id();
        if(!allowed(id))return;
        String[] parts=message.split(":",-1);
        if((parts.length!=5 && parts.length!=6) || message.length()>1800 || !parts[0].equals("walk"))return;
        UUID trip;
        LongActivities.HikeScene scene;
        int seconds;
        try{
            trip=UUID.fromString(parts[2]);
            scene=LongActivities.HikeScene.valueOf(parts[3]);
            seconds=Integer.parseInt(parts[4]);
        }catch(IllegalArgumentException invalid){return;}
        if(seconds<0 || seconds>120)return;
        long now=System.currentTimeMillis();
        ignored.values().removeIf(t->t<now);
        if(parts[1].equals("invite")){
            if(session!=null || seconds<12 || ignored.containsKey(trip) || !p.freeForWalk())return;
            session=trip;leader=id;pending=peer;destination=scene;launchAt=0;
            expires=now+seconds*1000L;replyDue=now+22000;
            send(id,"join");
            return;
        }
        if(!trip.equals(session)||scene!=destination)return;
        if(leader!=null){
            if(!leader.equals(id))return;
            if(parts[1].equals("end")){
                if(following())p.longActivity.requestSmoothExit();else stop();
            }else if(parts[1].equals("ok")){
                if(parts.length==6&&!readRoster(parts[5],now))return;
                if(parts.length==5)hostName=peer.name();
                expires=Math.min(expires,now+seconds*1000L);
                if(pending!=null && launchAt==0){
                    if(seconds<5||!p.freeForWalk()){stop();return;}
                    p.say(I18n.tf("我要跟 %s 去旅行啦！",peer.name()));
                    launchAt=now+1400;
                }
                nextSend=now+14000;replyDue=now+39000;
            }
            return;
        }
        if(!invited.contains(id))return;
        Walker w=company.get(id);
        if(parts[1].equals("leave")){
            departed.add(id);
            if(w!=null && w.leaving==0){w.leaving=now;changed();}
        }else if(parts[1].equals("join")){
            if(departed.contains(id) || w!=null && w.leaving!=0 || w==null && (company.size()>=LIMIT || expires-now<5000)){
                send(id,"end");return;
            }
            if(w==null){
                boolean[] used=new boolean[LIMIT];
                for(Walker other:company.values())used[other.slot]=true;
                int slot=0;
                while(used[slot])slot++;
                String nickname=I18n.t("小伙伴");
                if(parts.length==6){
                    try{nickname=new String(Base64.getUrlDecoder().decode(parts[5]),StandardCharsets.UTF_8);}
                    catch(IllegalArgumentException invalid){return;}
                }
                company.put(id,new Walker(peer,slot,now,nickname));
                changed();
                return;
            }else w.seen=now;
            send(id,"ok");
        }
    }
    void stop(){
        if(session==null)return;
        if(leader!=null){
            ignored.put(session,System.currentTimeMillis()+150000);
            send(leader,"leave");
            if(pending!=null && launchAt!=0)owner.speechUntil=0;
        }else for(UUID id:company.keySet())send(id,"end");
        session=leader=null;
        pending=null;
        company.clear();departed.clear();invited.clear();
        companions.clear();revision=0;hostName=null;tags.clear();
    }
    void paint(Graphics2D base,int width,int height,double time,boolean running){
        long now=System.currentTimeMillis();
        tags.clear();
        if(company.isEmpty())return;
        ArrayList<Walker> walkers=new ArrayList<>(company.values());
        walkers.addAll(companions.values());
        // Pack the visible slots around the local pet even after a walker goes home.
        for(int i=0;i<walkers.size();i++){
            Walker w=walkers.get(i);
            double enter=Math.min(1,Math.max(0,(now-w.arrived)/1100.));
            double exit=Math.min(1,Math.max(0,(now-(w.leaving==0?expires-1100:w.leaving))/1100.));
            boolean bye=w.leaving!=0||expires-now<2600;
            int pace=w==company.get(leader)?5:w.slot;
            double phase=time*(.47+pace*.073)+pace*2.1;
            double target=PLACES[i]+18*Math.sin(phase)+13*Math.sin(.33*time+pace);
            if(Double.isNaN(w.position))w.position=target;
            double dt=Math.max(0,time-w.lastTime);
            w.position+=(target-w.position)*(1-Math.exp(-4*dt));
            w.lastTime=time;
            double x=w.position
                    +(i%2==1?-1:1)*(55*Math.pow(1-enter,2)+exit*exit*45);
            double y=158+(i%2==0?-4:5)+2*Math.cos(phase)-9*Math.sin(Math.PI*(enter-exit));
            tags.add(new Tag(x,y-32,w.name,(float)(enter*(1-exit))));
            Graphics2D g=(Graphics2D)base.create();
            g.scale(width/420.,height/186.);
            g.setComposite(AlphaComposite.SrcOver.derive((float)(enter*(1-exit))));
            g.translate(x-20,y-31);
            if(w.portrait!=null)g.drawImage(w.portrait,0,0,38,34,null);
            else{
                g.scale(.25,.25);
                w.dog.draw(g,bye?Action.GREET:running?Action.RUN:Action.WALK,time+pace*.24+.22*Math.sin(phase),1);
            }
            g.dispose();
            if(bye || enter<1){
                Graphics2D heart=(Graphics2D)base.create();
                heart.scale(width/420.,height/186.);
                heart.translate(x+15,y-28+2*Math.sin(time*5));
                heart.setComposite(AlphaComposite.SrcOver.derive((float)(enter*(1-exit))));
                GuestArt.heart(heart);heart.dispose();
            }
        }
    }
    void paintNames(Graphics2D base,int width,int height,double hop){
        if(tags.isEmpty())return;
        Graphics2D g=(Graphics2D)base.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,13));
        FontMetrics fm=g.getFontMetrics();
        var placed=new ArrayList<Rectangle>();
        float opacity=((AlphaComposite)g.getComposite()).getAlpha();
        for(int i=-1;i<tags.size();i++){
            boolean self=i<0;
            Tag tag=self?new Tag(420*.33,160-35,localName(),1):tags.get(i);
            if(tag.alpha<.02)continue;
            int x=(int)Math.round(tag.x*width/420.);
            int y=(int)Math.round(tag.y*height/186.-(self?hop:0));
            String name=tag.name;
            int end=name.length();
            while(fm.stringWidth(name)>90&&end>0){
                end=tag.name.offsetByCodePoints(end,-1);
                name=tag.name.substring(0,end)+"…";
            }
            int bw=fm.stringWidth(name)+14,bh=fm.getHeight()+2;
            Rectangle rect=new Rectangle(Math.max(3,Math.min(width-bw-3,x-bw/2)),y-bh-3,bw,bh);
            // Prefer a short sideways adjustment before moving to the next row.
            int center=rect.x;
            for(int row=0;row<=LIMIT;row++){
                rect.x=center;
                if(placed.stream().noneMatch(rect::intersects))break;
                int left=center,right=center;
                for(Rectangle r:placed)if(rect.y<r.y+r.height && rect.y+bh>r.y){
                    if(r.x<center+bw && center<r.x+r.width){
                        left=Math.min(left,r.x-bw);
                        right=Math.max(right,r.x+r.width);
                    }
                }
                rect.x=center-left<right-center?left:right;
                if(Math.abs(rect.x-center)<=bw/2-5 && rect.x>=2 && rect.x+bw<=width-2
                        && placed.stream().noneMatch(rect::intersects))break;
                rect.y-=bh+3;
            }
            placed.add(new Rectangle(rect.x-2,rect.y-1,bw+4,bh+2));
            g.setComposite(AlphaComposite.SrcOver.derive(opacity*tag.alpha));
            g.setColor(self?new Color(255,231,155):new Color(23,54,49,215));
            g.fillRoundRect(rect.x,rect.y,bw,bh,12,12);
            g.fillPolygon(new int[]{x-3,x+3,x},new int[]{rect.y+bh-1,rect.y+bh-1,rect.y+bh+3},3);
            g.setColor(self?new Color(62,48,23):Color.WHITE);
            g.drawString(name,rect.x+7,rect.y+1+fm.getAscent());
        }
        g.dispose();
    }
}
