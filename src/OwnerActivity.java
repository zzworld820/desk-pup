import com.github.kwhat.jnativehook.GlobalScreen;
import com.github.kwhat.jnativehook.keyboard.*;
import com.github.kwhat.jnativehook.mouse.*;
import java.awt.*;
import java.util.concurrent.TimeUnit;

class OwnerActivity {
    static final long IDLE_MS=TimeUnit.MINUTES.toMillis(7);
    volatile long lastPress=System.nanoTime();
    volatile long lastKeyPress=0L;
    volatile int keyStrokeCount=0;
    volatile long lastMouseMove=0L;
    volatile double mouseNormX=0.5, mouseNormY=0.5;
    volatile String coverage=I18n.t("初始化中");
    boolean busy,idle;
    int recent;
    private int lastPolledX=Integer.MIN_VALUE, lastPolledY=Integer.MIN_VALUE;

    OwnerActivity(){
        Thread thread=new Thread(()->{
            try{
                GlobalScreen.addNativeKeyListener(new NativeKeyListener(){
                    public void nativeKeyPressed(NativeKeyEvent ignored){
                        // Only records timing & count for typing animation — never inspects or stores key codes!
                        long now=System.nanoTime();
                        lastPress=now;
                        lastKeyPress=now;
                        keyStrokeCount++;
                    }
                });
                GlobalScreen.addNativeMouseListener(new NativeMouseListener(){
                    public void nativeMousePressed(NativeMouseEvent e){if(e.getButton()>=1 && e.getButton()<=3)press();}
                });
                GlobalScreen.addNativeMouseMotionListener(new NativeMouseMotionListener(){
                    public void nativeMouseMoved(NativeMouseEvent e){ recordPointer(e.getX(), e.getY()); }
                    public void nativeMouseDragged(NativeMouseEvent e){ recordPointer(e.getX(), e.getY()); }
                });
                GlobalScreen.registerNativeHook();
                coverage="wayland".equalsIgnoreCase(System.getenv("XDG_SESSION_TYPE"))?I18n.t("XWayland 窗口"):I18n.t("系统输入");
            }catch(Exception|LinkageError e){coverage=I18n.t("宠物窗口");}
        },"input-monitor");thread.setDaemon(true);thread.start();
    }
    void press(){lastPress=System.nanoTime();}
    private void recordPointer(int x, int y){
        Dimension screen=Toolkit.getDefaultToolkit().getScreenSize();
        double sw=Math.max(1.0, screen.getWidth()), sh=Math.max(1.0, screen.getHeight());
        mouseNormX=Math.max(0.0, Math.min(1.0, x/sw));
        mouseNormY=Math.max(0.0, Math.min(1.0, y/sh));
        lastMouseMove=System.nanoTime();
    }
    /** Lightweight pointer poll fallback (works even on Wayland / restricted setups for smooth mouse mirroring). */
    void pollPointer(){
        try{
            PointerInfo pi=MouseInfo.getPointerInfo();
            if(pi==null||pi.getLocation()==null)return;
            Point pt=pi.getLocation();
            if(pt.x!=lastPolledX || pt.y!=lastPolledY){
                lastPolledX=pt.x; lastPolledY=pt.y;
                recordPointer(pt.x, pt.y);
            }
        }catch(Exception ignored){}
    }
    boolean recentlyTyped(long nowNanos, long windowMs){
        return lastKeyPress>0 && TimeUnit.NANOSECONDS.toMillis(nowNanos-lastKeyPress)<=windowMs;
    }
    boolean recentlyMovedMouse(long nowNanos, long windowMs){
        return lastMouseMove>0 && TimeUnit.NANOSECONDS.toMillis(nowNanos-lastMouseMove)<=windowMs;
    }
    void sample(){
        long quiet=TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-lastPress);
        recent=Math.max(0,Math.min(5,recent+(quiet<5000?1:-1)));
        if(recent>=3)busy=true;
        if(recent<=1||quiet>20000)busy=false;
        idle=quiet>=IDLE_MS;
    }
}
