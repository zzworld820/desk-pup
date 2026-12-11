import com.google.gson.Gson;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import javax.swing.SwingUtilities;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.*;

final class DebugWeb implements AutoCloseable {
    private final HttpServer server;
    private final String host;
    private final Services services;
    private final DebugActions actions;
    private final Gson json=new Gson();
    private final byte[] page;

    DebugWeb(int port,Services services) throws IOException {
        this.services=services;
        actions=new DebugActions(services.p);
        try(var resource=DebugWeb.class.getResourceAsStream("/status.html")){
            if(resource==null)throw new IOException(I18n.t("调试页面缺失"));
            page=resource.readAllBytes();
        }
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",port),4);
        host="127.0.0.1:"+server.getAddress().getPort();
        server.createContext("/",this::handle);
        server.start();
    }

    String address(){return "http://"+host;}

    @Override public void close(){server.stop(0);}

    private void handle(HttpExchange response) throws IOException {
        try(response){
            var headers=response.getResponseHeaders();
            headers.set("Cache-Control","no-store");
            headers.set("X-Content-Type-Options","nosniff");
            headers.set("Content-Security-Policy","default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'");
            if(!host.equals(response.getRequestHeaders().getFirst("Host"))){
                result(response,403,I18n.t("请通过本机调试地址访问"));
                return;
            }
            String path=response.getRequestURI().getPath(),method=response.getRequestMethod();
            if(path.equals("/")&&method.equals("GET")){
                send(response,200,"text/html",page);
            }else if(path.equals("/state")&&method.equals("GET")){
                data(response,200,onDesktop(services::status));
            }else if(path.equals("/actions")&&method.equals("GET")){
                data(response,200,actions.buttons());
            }else if(path.startsWith("/actions/")&&method.equals("POST")){
                execute(response,path.substring("/actions/".length()));
            }else result(response,404,I18n.t("调试接口不存在"));
        }
    }

    private void execute(HttpExchange response,String id) throws IOException {
        var headers=response.getRequestHeaders();
        if(!address().equals(headers.getFirst("Origin"))||!"1".equals(headers.getFirst("X-Desk-Pup-Debug"))){
            result(response,403,I18n.t("动作只能由本机调试页触发"));
        }else if(!actions.contains(id)){
            result(response,404,I18n.t("没有这个动作"));
        }else try {
            boolean started=onDesktop(()->!services.p.upgrading&&actions.run(id));
            result(response,started?200:409,started?I18n.t("已触发"):I18n.t("当前不能触发这个动作"));
        }catch(IOException failure){
            result(response,503,I18n.t("桌面应用暂未响应"));
        }
    }

    private static <T> T onDesktop(Callable<T> operation) throws IOException {
        var task=new FutureTask<>(operation);
        SwingUtilities.invokeLater(task);
        try{return task.get(3,TimeUnit.SECONDS);}
        catch(InterruptedException stopped){
            Thread.currentThread().interrupt();
            throw new IOException(stopped);
        }catch(ExecutionException|TimeoutException unavailable){
            throw new IOException(unavailable);
        }finally{task.cancel(false);}
    }

    private void result(HttpExchange response,int code,String message) throws IOException {
        data(response,code,Map.of("message",message));
    }

    private void data(HttpExchange response,int code,Object data) throws IOException {
        send(response,code,"application/json",json.toJson(data).getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange response,int code,String type,byte[] bytes) throws IOException {
        response.getResponseHeaders().set("Content-Type",type+"; charset=utf-8");
        response.sendResponseHeaders(code,bytes.length);
        response.getResponseBody().write(bytes);
    }
}
