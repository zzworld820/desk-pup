import com.github.kwhat.jnativehook.GlobalScreen;
import com.github.kwhat.jnativehook.keyboard.*;
import com.github.kwhat.jnativehook.mouse.*;
import java.util.concurrent.TimeUnit;

class OwnerActivity {
    static final long IDLE_MS=TimeUnit.MINUTES.toMillis(7);
    volatile long lastPress=System.nanoTime();
    volatile String coverage=I18n.t("初始化中");
    boolean busy,idle;
    int recent;
    OwnerActivity(){
        Thread thread=new Thread(()->{
            try{
                GlobalScreen.addNativeKeyListener(new NativeKeyListener(){
                    public void nativeKeyPressed(NativeKeyEvent ignored){press();}
                });
                GlobalScreen.addNativeMouseListener(new NativeMouseListener(){
                    public void nativeMousePressed(NativeMouseEvent e){if(e.getButton()>=1 && e.getButton()<=3)press();}
                });
                GlobalScreen.registerNativeHook();
                coverage="wayland".equalsIgnoreCase(System.getenv("XDG_SESSION_TYPE"))?I18n.t("XWayland 窗口"):I18n.t("系统输入");
            }catch(Exception|LinkageError e){coverage=I18n.t("宠物窗口");}
        },"input-monitor");thread.setDaemon(true);thread.start();
    }
    void press(){lastPress=System.nanoTime();}
    void sample(){
        long quiet=TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-lastPress);
        recent=Math.max(0,Math.min(5,recent+(quiet<5000?1:-1)));
        if(recent>=3)busy=true;
        if(recent<=1||quiet>20000)busy=false;
        idle=quiet>=IDLE_MS;
    }
}
