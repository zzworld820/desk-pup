import java.nio.file.*;
import java.util.*;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

public class NetworkTest {
    static void check(boolean yes,String reason) {if(!yes)throw new AssertionError(reason);}
    static void await(java.util.function.BooleanSupplier condition,String reason)throws Exception {
        for(int i=0;i<260;i++){if(condition.getAsBoolean())return;Thread.sleep(100);}
        throw new AssertionError(reason);
    }
    static Pup pet()throws Exception{
        Pup p=new Pup();
        p.uid=UUID.randomUUID().toString();p.title="伙伴甲";p.pack=new Properties();
        try(var in=Pup.class.getResourceAsStream("/dog.properties")){p.pack.load(new java.io.InputStreamReader(in,java.nio.charset.StandardCharsets.UTF_8));}
        p.packs.add(p.pack);p.canvas=new JPanel();p.services=new Services(p);return p;
    }
    static void dropUpdates() throws Exception {
        Pup p=pet();
        var drop=new FileMeal(p);
        var updates=p.services.network.updates;
        Path style=Pup.home.resolve("形象.PUP");
        Path app=Pup.home.resolve("新本领.pup");
        Path installer=Pup.home.resolve("DeskPup-Windows-x64 (1).exe");
        Path corrupt=Pup.home.resolve("损坏.pup");
        byte[] original=Files.readAllBytes(style);
        byte[] broken=original.clone();
        broken[broken.length-1]^=1;
        Files.write(corrupt,broken);
        Files.createFile(installer);
        SwingUtilities.invokeAndWait(()->check(!drop.handleUpdateDrop(Pup.home.resolve("普通.txt")),"普通文件被识别成更新"));
        verifyDrop(drop,installer,"这是安装包");
        verifyDrop(drop,corrupt,"验包失败");
        check(updates.version(PetUpdates.Kind.STYLE)==0,"接受了篡改的形象包");
        verifyDrop(drop,style,"换好新衣服");
        check("classic".equals(p.pack.getProperty("art")),"拖入形象后没有应用");
        verifyDrop(drop,style,"版本更旧");
        verifyDrop(drop,app,"右键确认");
        check(updates.version(PetUpdates.Kind.APP)==2,"未暂存拖入的功能包");
        check(!Files.exists(updates.dir.resolve("active.pup")),"功能包在确认前被启动");
        check(Arrays.equals(original,Files.readAllBytes(style)) && Files.isRegularFile(app)
              && Files.isRegularFile(installer) && Files.isRegularFile(corrupt),"原包未保留");
        check(p.meals()==0,"更新包被计作喂食");
    }

    static void verifyDrop(FileMeal handler,Path file,String response) throws Exception {
        SwingUtilities.invokeAndWait(()->check(handler.handleUpdateDrop(file),"更新拖入未被接受"));
        await(()->{
            var matched=new java.util.concurrent.atomic.AtomicBoolean();
            try{
                SwingUtilities.invokeAndWait(()->matched.set(handler.p.speech.contains(response)));
                return matched.get();
            }catch(Exception failed){throw new AssertionError(failed);}
        },"缺少反馈："+response);
    }

    static void run(String mode)throws Exception{
        if(mode.equals("drop")){dropUpdates();return;}
        if(mode.equals("restart")){
            var updates=new PetUpdates(Pup.home);
            updates.activate(PetUpdates.read(Pup.home.resolve("works.pup"),PetUpdates.Kind.APP));
            updates.activate(PetUpdates.read(Pup.home.resolve("fails.pup"),PetUpdates.Kind.APP));
            check(PetUpdates.launchActive(),"失败后未启动前一版本");
            check(Files.readString(Pup.home.resolve("started")).equals("2"),"恢复版本不正确");
            check(PetUpdates.read(updates.dir.resolve("active.pup"),PetUpdates.Kind.APP).version()==2,"恢复结果未持久化");
            return;
        }
        Pup p=pet();PetNetwork n=p.services.network;
        if(mode.equals("seed")){
            check(n.updates.version(PetUpdates.Kind.STYLE)==3 && n.updates.version(PetUpdates.Kind.APP)==2,"签名种子包加载失败");
            n.visible=true;n.start();await(n::socketReady,"组播未就绪");
            Files.createFile(Pup.home.resolve("ready"));
            while(!Files.exists(Pup.home.resolve("finish"))){
                check(n.nearby.isEmpty(),"关闭串门的伙伴泄露了身份");Thread.sleep(150);
            }
            return;
        }
        n.start();await(n::socketReady,"组播未就绪");
        await(()->n.updates.version(PetUpdates.Kind.STYLE)==3,"未自动领取形象更新");
        await(()->"classic".equals(p.pack.getProperty("art")),"未自动应用形象");
        await(()->n.updates.version(PetUpdates.Kind.APP)==2,"未暂存功能包");
        check(n.updates.active==1&&!Files.exists(n.updates.dir.resolve("active.pup")),"功能包提前应用");
        check(n.nearby.isEmpty(),"关闭串门时记录了附近名单");
        n.find();await(()->n.nearby.values().stream().anyMatch(x->x.name().equals("伙伴甲")),"单次搜索失败");
        var bundle=n.updates.get(PetUpdates.Kind.APP);
        check(!n.updates.accept(bundle),"重复版本未忽略");
        byte[] broken=bundle.wire().clone();broken[broken.length-1]^=1;
        try {PetUpdates.verify(new java.io.ByteArrayInputStream(broken),PetUpdates.Kind.APP);throw new AssertionError("接受了篡改包");}
        catch(java.security.SignatureException expected){}
        n.updates.activate(bundle);
        check(PetUpdates.read(n.updates.dir.resolve("active.pup"),PetUpdates.Kind.APP).version()==2,"未激活功能包");
        n.updates.undoActivation(2);
        check(!Files.exists(n.updates.dir.resolve("active.pup")),"未恢复内置版");
    }
    public static void main(String[] args){
        try{run(args[0]);System.exit(0);}catch(Throwable error){error.printStackTrace();System.exit(1);}
    }
}
