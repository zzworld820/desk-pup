import java.nio.file.*;
import java.util.*;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

public class NetworkTest {
    private static final int BASE=PetUpdates.BASE_VERSION;
    private static final int NEXT=BASE+1;
    private static final int NEWEST=BASE+2;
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
        var drop=new FileMeal(p){
            @Override boolean moveToTrash(java.io.File file)throws java.io.IOException{
                Files.move(file.toPath(),Pup.home.resolve("trash").resolve(file.getName()));
                return true;
            }
        };
        Files.createDirectory(Pup.home.resolve("trash"));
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
        check(Arrays.equals(original,Files.readAllBytes(style)),"首次换装应保留原包");
        verifyDrop(drop,updates.file(PetUpdates.Kind.STYLE),"留着备用");
        verifyDrop(drop,style,"升级布丁");
        check(!Files.exists(style) && Files.exists(Pup.home.resolve("trash").resolve(style.getFileName())),
              "再次拖入已生效的形象包应移入回收站");
        verifyDrop(drop,app,"右键确认");
        check(updates.version(PetUpdates.Kind.APP)==NEXT,"未暂存拖入的功能包");
        check(!Files.exists(updates.dir.resolve("active.pup")),"功能包在确认前被启动");
        verifyDrop(drop,app,"已暂存");
        check(Files.isRegularFile(app) && Files.isRegularFile(installer) && Files.isRegularFile(corrupt),"原包未保留");
        check(p.meals()==1,"待重启的更新包被计作喂食");
        updates.active=NEXT;
        verifyDrop(drop,app,"升级布丁");
        check(p.meals()==2 && !Files.exists(app) && Files.exists(Pup.home.resolve("trash").resolve(app.getFileName())),
              "再次拖入已生效的功能包应移入回收站");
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
            check(Files.readString(Pup.home.resolve("started")).equals(Integer.toString(NEXT)),"恢复版本不正确");
            check(PetUpdates.read(updates.dir.resolve("active.pup"),PetUpdates.Kind.APP).version()==NEXT,"恢复结果未持久化");
            return;
        }
        Pup p=pet();PetNetwork n=p.services.network;
        if(mode.equals("seed")){
            check(n.updates.version(PetUpdates.Kind.STYLE)==3 && n.updates.version(PetUpdates.Kind.APP)==NEXT,"签名种子包加载失败");
            check(!n.visible,"提供方默认关闭串门");
            n.start();await(n::socketReady,"组播未就绪");
            Files.createFile(Pup.home.resolve("ready"));
            await(()->Files.exists(Pup.home.resolve("publish-newer")),"接收方未领到第一批更新");
            check(!n.visible,"更新前提供方意外开启串门");
            check(n.updates.accept(PetUpdates.read(Pup.home.resolve("newer-style.pup"),PetUpdates.Kind.STYLE)),"未加载新版形象");
            check(n.updates.accept(PetUpdates.read(Pup.home.resolve("newer-app.pup"),PetUpdates.Kind.APP)),"未加载新版功能");
            n.announce();
            await(()->Files.exists(Pup.home.resolve("enable-social")),"接收方未缓存新版本");
            n.visible=true;
            n.announce();
            while(!Files.exists(Pup.home.resolve("finish"))){
                check(n.nearby.isEmpty(),"关闭串门的伙伴泄露了身份");Thread.sleep(150);
            }
            return;
        }
        check(!n.visible,"接收方默认关闭串门");
        n.start();await(n::socketReady,"组播未就绪");
        await(()->n.updates.version(PetUpdates.Kind.STYLE)==3,"未自动领取形象更新");
        await(()->"classic".equals(p.pack.getProperty("art")),"未自动应用形象");
        await(()->n.updates.version(PetUpdates.Kind.APP)==NEXT,"未暂存功能包");
        check(n.updates.active==BASE&&!Files.exists(n.updates.dir.resolve("active.pup")),"功能包提前应用");
        check(Files.exists(n.updates.file(PetUpdates.Kind.APP)),"功能包缓存未写入磁盘");
        check(n.nearby.isEmpty(),"关闭串门时记录了附近名单");
        var oldApp=n.updates.get(PetUpdates.Kind.APP);
        Path seed=Pup.home.resolveSibling("seed");
        Files.createFile(seed.resolve("publish-newer"));
        await(()->n.updates.version(PetUpdates.Kind.STYLE)==4,"双方关闭串门时未收到更新形象");
        await(()->"#B16B49".equals(p.pack.getProperty("coat")),"新版形象未自动应用");
        await(()->n.updates.version(PetUpdates.Kind.APP)==NEWEST,"双方关闭串门时未缓存最新功能");
        check(!n.visible && n.nearby.isEmpty(),"自动更新影响了串门状态");
        check(n.updates.active==BASE && !Files.exists(n.updates.dir.resolve("active.pup")),"新功能包未经同意即生效");
        check(!n.updates.accept(oldApp),"新缓存被旧包覆盖");
        Files.createFile(seed.resolve("enable-social"));
        n.find();await(()->n.nearby.values().stream().anyMatch(x->x.name().equals("伙伴甲")),"单次搜索失败");
        var bundle=n.updates.get(PetUpdates.Kind.APP);
        check(!n.updates.accept(bundle),"重复版本未忽略");
        byte[] broken=bundle.wire().clone();broken[broken.length-1]^=1;
        try {PetUpdates.verify(new java.io.ByteArrayInputStream(broken),PetUpdates.Kind.APP);throw new AssertionError("接受了篡改包");}
        catch(java.security.SignatureException expected){}
        n.updates.activate(bundle);
        check(PetUpdates.read(n.updates.dir.resolve("active.pup"),PetUpdates.Kind.APP).version()==NEWEST,"未激活功能包");
        n.updates.undoActivation(NEWEST);
        check(!Files.exists(n.updates.dir.resolve("active.pup")),"未恢复内置版");
    }
    public static void main(String[] args){
        if(args[0].equals("versions")){System.out.println(NEXT+" "+NEWEST);return;}
        try{run(args[0]);System.exit(0);}catch(Throwable error){error.printStackTrace();System.exit(1);}
    }
}
