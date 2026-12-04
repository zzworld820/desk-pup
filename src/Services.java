import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;
import javax.swing.*;
import java.awt.Desktop;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

class Services {
    final Pup p;
    final Gson json=new Gson();
    HttpServer web;
    PetNetwork network;
    boolean thinking;
    String ai="本地性格";

    Services(Pup p){this.p=p;
        try{network=new PetNetwork(p);}catch(java.io.IOException e){System.err.println("局域网初始化失败 "+e);}
    }
    Map<String,Object> status(){Map<String,Object> s=new LinkedHashMap<>(p.snapshot());s.put("version",Pup.VERSION);s.put("ai",ai);if(network!=null){s.put("nearby",network.nearby.size());s.put("lan",network.visible);s.put("network",network.status);s.put("appVersion",network.updates.active);s.put("availableApp",network.updates.version(PetUpdates.Kind.APP));s.put("styleVersion",network.updates.version(PetUpdates.Kind.STYLE));}return s;}
    void toggleWeb(){
        if(web!=null){web.stop(0);web=null;p.say("调试台收好了。");return;}
        try{web=HttpServer.create(new InetSocketAddress("127.0.0.1",0),4);
            web.createContext("/",x->{try{
                boolean api=x.getRequestURI().getPath().equals("/state");
                FutureTask<String> state=new FutureTask<>(()->json.toJson(status()));SwingUtilities.invokeLater(state);
                byte[] b;
                if(api)b=state.get(3,TimeUnit.SECONDS).getBytes(StandardCharsets.UTF_8);
                else try(var resource=Services.class.getResourceAsStream("/status.html")){b=resource.readAllBytes();}
                x.getResponseHeaders().set("Content-Type",(api?"application/json":"text/html")+"; charset=utf-8");x.sendResponseHeaders(200,b.length);x.getResponseBody().write(b);
            }catch(Exception ignored){}finally{x.close();}});
            web.start();URI addr=URI.create("http://127.0.0.1:"+web.getAddress().getPort());p.say(addr.toString());if(Desktop.isDesktopSupported())Desktop.getDesktop().browse(addr);
        }catch(Exception e){p.say(web==null?"调试端口未能打开":"调试地址 127.0.0.1:"+web.getAddress().getPort());}
    }
    void think(){
        String url=System.getenv("PUP_AI_URL"),model=System.getenv("PUP_AI_MODEL");
        if(url==null||model==null||thinking)return;
        var contextState=p.snapshot();contextState.remove("speech");String context=json.toJson(contextState);String persona=p.pack.getProperty("personality");thinking=true;
        Thread t=new Thread(()->{try{
            var body=Map.of("model",model,"messages",List.of(Map.of("role","system","content",persona+" 根据当前状态决定下一步。只返回 JSON 对象，pose 从值班、伸懒腰、打盹、歪头、蹦跶、讨饭中选一个，speech 是十五字内的第一人称中文心里话。"),Map.of("role","user","content",context)));
            var request=HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(18)).header("Content-Type","application/json");
            String key=System.getenv("PUP_AI_KEY");if(key!=null)request.header("Authorization","Bearer "+key);
            var res=HttpClient.newHttpClient().send(request.POST(HttpRequest.BodyPublishers.ofString(json.toJson(body))).build(),HttpResponse.BodyHandlers.ofString());
            if(res.statusCode()!=200)throw new IllegalStateException("HTTP "+res.statusCode());
            String line=JsonParser.parseString(res.body()).getAsJsonObject().getAsJsonArray("choices").get(0).getAsJsonObject().getAsJsonObject("message").get("content").getAsString().strip();
            var decision=JsonParser.parseString(line).getAsJsonObject();
            String pose=decision.get("pose").getAsString(), words=decision.get("speech").getAsString().strip();
            if(!Set.of("值班","伸懒腰","打盹","歪头","蹦跶","讨饭").contains(pose)||words.isBlank())throw new IllegalArgumentException();
            SwingUtilities.invokeLater(()->{ai="模型已回应";p.act(pose,words,8);});
        }catch(Exception e){SwingUtilities.invokeLater(()->ai="模型请求失败，使用本地台词");}finally{SwingUtilities.invokeLater(()->thinking=false);}});t.setDaemon(true);t.start();
    }
}
