import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import com.google.gson.*;
import javax.swing.SwingUtilities;

import java.util.function.BiConsumer;

class Weather {
    String city="", condition="";
    double temperature, windSpeed, windGust, windDirection=Double.NaN;
    long expires;
    boolean enabled, busy;
    int generation;
    private String lastCity="";
    private BiConsumer<String, Boolean> onCityResolved;

    void setLastCity(String savedCity){ this.lastCity = savedCity == null ? "" : savedCity.strip(); }
    void setOnCityResolved(BiConsumer<String, Boolean> listener){ this.onCityResolved = listener; }
    void toggle(){enabled=!enabled;generation++;expires=0;if(enabled)refresh();}
    boolean current(){return enabled && System.currentTimeMillis()<expires;}
    boolean raining(){return condition.equals(I18n.t("雨"))||condition.equals(I18n.t("雷雨"));}
    boolean snowing(){return condition.equals(I18n.t("雪"));}
    double windPush(){
        double strength=Math.max(windSpeed,windGust*.74);
        if(!Double.isFinite(strength)||strength<26)return 0;
        double horizontal=Double.isFinite(windDirection)?-Math.sin(Math.toRadians(windDirection)):.6;
        double push=Math.max(.26,Math.abs(horizontal))*Math.min(1,.5+(strength-26)/42);
        return Math.copySign(push,horizontal==0?1:horizontal);
    }
    static String condition(int code){
        return switch(code){
            case 0,1 -> I18n.t("晴");
            case 45,48 -> I18n.t("雾");
            case 51,53,55,56,57,61,63,65,66,67,80,81,82 -> I18n.t("雨");
            case 71,73,75,77,85,86 -> I18n.t("雪");
            case 95,96,97,99 -> I18n.t("雷雨");
            default -> I18n.t("多云");
        };
    }
    private static double number(JsonObject object,String key,double fallback){
        JsonElement value=object.get(key);
        return value!=null&&value.isJsonPrimitive()&&value.getAsJsonPrimitive().isNumber()?value.getAsDouble():fallback;
    }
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
            var now=get("https://api.open-meteo.com/v1/forecast?latitude="+lat+"&longitude="+lon+"&wind_speed_unit=kmh&current=temperature_2m,weather_code,wind_speed_10m,wind_direction_10m,wind_gusts_10m").getAsJsonObject("current");
            String place=loc.get("city").getAsString();double temp=now.get("temperature_2m").getAsDouble();int code=now.get("weather_code").getAsInt();
            double speed=number(now,"wind_speed_10m",0), gust=number(now,"wind_gusts_10m",0);
            double direction=number(now,"wind_direction_10m",Double.NaN);
            SwingUtilities.invokeLater(()->{
                if(version==generation){
                    city=place;temperature=temp;condition=condition(code);
                    windSpeed=speed;windGust=gust;windDirection=direction;
                    expires=System.currentTimeMillis()+1800000;
                    String cleanPlace = place == null ? "" : place.strip();
                    if(!cleanPlace.isEmpty()){
                        boolean moved = !lastCity.isEmpty() && !lastCity.equalsIgnoreCase(cleanPlace);
                        boolean changed = !lastCity.equalsIgnoreCase(cleanPlace);
                        lastCity = cleanPlace;
                        if(changed && onCityResolved != null) onCityResolved.accept(cleanPlace, moved);
                    }
                }
            });
        }catch(Exception ignored){SwingUtilities.invokeLater(()->{if(version==generation)expires=0;});}finally{SwingUtilities.invokeLater(()->{busy=false;if(enabled&&version!=generation)refresh();});}});t.setDaemon(true);t.start();
    }
}
