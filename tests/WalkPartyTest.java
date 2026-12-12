import java.time.LocalTime;
import java.util.*;

public class WalkPartyTest {
    static void check(boolean value,String msg){if(!value)throw new AssertionError(msg);}
    static Pup pet()throws Exception{
        Pup p=new Pup();
        p.uid=UUID.randomUUID().toString();
        p.title="糖糖";
        p.pack=Pup.builtInDogs().get(0);
        p.services=new Services(p);
        p.action=Action.GUARD;
        p.touched=0;
        return p;
    }
    static PetNetwork.Profile friend(Pup p,int i){
        UUID id=UUID.randomUUID();
        String[] coats={"#e39a50","#323b45","#ae633a","#f5d5ac","#8b8680","#aa713d"};
        var card=new PetNetwork.Profile(id,"好友"+i,new String[]{"sesame","chestnut","terrier","sesame","chestnut","terrier"}[i],coats[i],"#fff1d5",System.currentTimeMillis());
        var n=p.services.network;
        n.social.book.put(id,new LanDirectory.Contact(id,"unused","0.0.0.0",42734,card,"friend",false));
        n.nearby.put(id,card);
        return card;
    }
    static String join(String route,PetNetwork.Profile f){
        String name=new String[]{"米粒","芝麻","可乐","团子","奶糖","花卷"}[Integer.parseInt(f.name().substring(2))];
        return "walk:join"+route+":"+Base64.getUrlEncoder().withoutPadding().encodeToString(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    static Pup group()throws Exception{
        Pup p=pet();
        var h=p.longActivity;
        var friends=new ArrayList<PetNetwork.Profile>();
        for(int i=0;i<6;i++)friends.add(friend(p,i));
        h.startHiking(p,LongActivities.HikeScene.GUILIN,LocalTime.NOON,null);
        var party=h.party;
        var field=WalkParty.class.getDeclaredField("session");
        field.setAccessible(true);
        String route=":"+field.get(party)+":GUILIN:110";
        for(var f:friends){
            party.receive(p,f,join(route,f));
            party.receive(p,f,join(route,f));
        }
        check(party.size()==5,"five places including duplicate requests");
        party.receive(p,friends.get(0),"walk:leave"+route);
        party.tick(System.currentTimeMillis()+2000);
        party.receive(p,friends.get(0),"walk:join"+route);
        check(party.size()==4,"recall must survive delayed join");
        party.receive(p,friends.get(5),join(route,friends.get(5)));
        check(party.size()==5,"reuse vacant place");
        var guest=pet();
        guest.title="花卷";
        var leader=friend(guest,1);
        var remote=guest.longActivity.party;
        remote.receive(guest,leader,"walk:invite"+route);
        String roster=party.roster(friends.get(5).id());
        remote.receive(guest,leader,"walk:ok"+route+":"+roster);
        remote.tick(System.currentTimeMillis()+2000);
        check(remote.following()&&remote.size()==5,"guest sees host and four peers");
        party.receive(p,friends.get(3),"walk:leave"+route);
        remote.receive(guest,leader,"walk:ok"+route+":"+party.roster(friends.get(5).id()));
        remote.receive(guest,leader,"walk:ok"+route+":"+roster);
        remote.tick(System.currentTimeMillis()+3500);
        check(remote.size()==4,"a delayed roster cannot bring back a departed walker");
        return p;
    }
    public static void main(String[] args)throws Exception{
        System.setProperty("desk.home",java.nio.file.Files.createTempDirectory("party").toString());
        var host=group();
        var team=host.longActivity.party;
        team.tick(System.currentTimeMillis()+42000);
        team.tick(System.currentTimeMillis()+45000);
        check(team.size()==0,"lost guests expire");
        for(String reason:List.of("click","end","timeout")){
            Pup p=pet();
            var h=p.longActivity;
            var a=h.party;
            var f=friend(p,0);
            String route=":"+UUID.randomUUID()+":GUILIN:80";
            p.touched=System.currentTimeMillis();
            a.receive(p,f,"walk:invite"+route);
            check(!a.waiting(),"busy pet");
            p.touched=0;
            a.receive(p,f,"walk:invite"+route);
            check(a.waiting()&&!h.active(),"wait for acceptance");
            a.receive(p,f,"walk:ok"+route);
            a.tick(System.currentTimeMillis()+2000);
            check(a.following()&&h.isHiking()&&h.hikeScene()==LongActivities.HikeScene.GUILIN,"same route");
            switch(reason){
                case "click" -> h.clickTarget(p,new LongActivities.TrailHit(LongActivities.TrailTarget.DOG),0,0);
                case "end" -> a.receive(p,f,"walk:end"+route);
                case "timeout" -> a.tick(System.currentTimeMillis()+42000);
            }
            h.stepFrame(System.nanoTime()+3000000000L);
            check(!a.following()&&!h.active(),"return "+reason);
            p.action=Action.GUARD;p.touched=0;
            a.receive(p,f,"walk:invite"+route);
            check(!a.waiting(),"no repeat");
        }
        var done=group();
        var end=LongActivities.class.getDeclaredField("endsAt");
        end.setAccessible(true);end.setLong(done.longActivity,0);
        done.longActivity.tick(done,LocalTime.NOON,null,null);
        done.longActivity.stepFrame(System.nanoTime()+3000000000L);
        check(done.longActivity.party.size()==0 && !done.longActivity.active(),"natural finish");
        System.out.println("WalkPartyTest passed");
    }
}
