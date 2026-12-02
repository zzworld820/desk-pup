import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import com.google.gson.*;
import javax.swing.SwingUtilities;

class Weather {
    String city="", condition="";
    double temperature;
    long expires;
    boolean enabled, busy;
    int generation;
    void toggle(){enabled=!enabled;generation++;expires=0;if(enabled)refresh();}
    boolean current(){return enabled && System.currentTimeMillis()<expires;}
    static JsonObject get(String url)throws Exception {
        var req=HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8)).build();
        var res=HttpClient.newHttpClient().send(req,HttpResponse.BodyHandlers.ofString());
        if(res.statusCode()!=200)throw new IllegalStateException();
        return JsonParser.parseString(res.body()).getAsJsonObject();
    }
    void refresh(){
        if(!enabled||busy)return;
        busy=true;int version=generation;
        Thread t=new Thread(()->{try{
            var loc=get("https://ipwho.is/");double lat=loc.get("latitude").getAsDouble(),lon=loc.get("longitude").getAsDouble();
            var now=get("https://api.open-meteo.com/v1/forecast?latitude="+lat+"&longitude="+lon+"&current=temperature_2m,weather_code").getAsJsonObject("current");
            String place=loc.get("city").getAsString();double temp=now.get("temperature_2m").getAsDouble();int code=now.get("weather_code").getAsInt();
            SwingUtilities.invokeLater(()->{if(version==generation){city=place;temperature=temp;condition=code>=95?"雷雨":code>=71&&code<=77||code==85||code==86?"雪":code>=51?"雨":code>=45?"雾":code==0?"晴":"多云";expires=System.currentTimeMillis()+1800000;}});
        }catch(Exception ignored){SwingUtilities.invokeLater(()->{if(version==generation)expires=0;});}finally{SwingUtilities.invokeLater(()->{busy=false;if(enabled&&version!=generation)refresh();});}});t.setDaemon(true);t.start();
    }
}
