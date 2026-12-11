import com.google.gson.*;
import javax.swing.*;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

class Services {
    final Pup p;
    final Gson json=new Gson();
    PetNetwork network;
    Mailbox mailbox;
    CloudService cloud;
    boolean thinking;
    String ai=I18n.t("本地性格");

    Services(Pup p){this.p=p;
        try{mailbox=new Mailbox(Pup.home);}catch(java.io.IOException e){System.err.println("信箱初始化失败 "+e);}
        try{network=new PetNetwork(p,mailbox);}catch(java.io.IOException e){System.err.println("局域网初始化失败 "+e);}
        cloud=new CloudService(p);
    }
    Map<String,Object> status(){Map<String,Object> s=new LinkedHashMap<>(p.snapshot());s.put("version",Pup.VERSION);s.put("ai",ai);if(network!=null){s.put("nearby",network.nearby.size());s.put("lan",network.visible);s.put("network",network.status);s.put("appVersion",network.updates.active);s.put("availableApp",network.updates.version(PetUpdates.Kind.APP));s.put("styleVersion",network.updates.version(PetUpdates.Kind.STYLE));}if(cloud!=null){s.put("cloudEnabled",cloud.enabled());s.put("cloudState",cloud.state().label);}return s;}
    void startDebug(){
        String port=System.getProperty("desk.debug.port");
        if(port==null)return;
        try{
            var debug=new DebugWeb(Integer.parseInt(port),this);
            Runtime.getRuntime().addShutdownHook(new Thread(debug::close));
            System.out.println("桌宠调试台 "+debug.address());
        }catch(Exception e){System.err.println("调试台启动失败 "+e.getMessage());}
    }
    void think(){
        String url=System.getenv("PUP_AI_URL"),model=System.getenv("PUP_AI_MODEL");
        if(url==null||model==null||thinking)return;
        var contextState=p.snapshot();contextState.remove("speech");String context=json.toJson(contextState);String persona=p.pack.getProperty("personality");thinking=true;
        Thread t=new Thread(()->{try{
            var body=Map.of("model",model,"messages",List.of(Map.of("role","system","content",persona+I18n.t(" 根据当前状态决定下一步。只返回 JSON 对象，pose 从值班、伸懒腰、打盹、歪头、蹦跶、讨饭中选一个，speech 是十五字内的第一人称中文心里话。")),Map.of("role","user","content",context)));
            var request=HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(18)).header("Content-Type","application/json");
            String key=System.getenv("PUP_AI_KEY");if(key!=null)request.header("Authorization","Bearer "+key);
            var res=HttpClient.newHttpClient().send(request.POST(HttpRequest.BodyPublishers.ofString(json.toJson(body))).build(),HttpResponse.BodyHandlers.ofString());
            if(res.statusCode()!=200)throw new IllegalStateException("HTTP "+res.statusCode());
            String line=JsonParser.parseString(res.body()).getAsJsonObject().getAsJsonArray("choices").get(0).getAsJsonObject().getAsJsonObject("message").get("content").getAsString().strip();
            var decision=JsonParser.parseString(line).getAsJsonObject();
            Action pose=Action.tryLabel(decision.get("pose").getAsString());
            String words=decision.get("speech").getAsString().strip();
            if(!Set.of(Action.GUARD,Action.STRETCH,Action.NAP,Action.TILT,Action.HOP,Action.BEG).contains(pose)||words.isBlank())throw new IllegalArgumentException();
            SwingUtilities.invokeLater(()->{ai=I18n.t("模型已回应");p.act(pose,words,8);});
        }catch(Exception e){SwingUtilities.invokeLater(()->ai=I18n.t("模型请求失败，使用本地台词"));}finally{SwingUtilities.invokeLater(()->thinking=false);}});t.setDaemon(true);t.start();
    }
}
