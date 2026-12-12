import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.ImageIO;

/** Keep just the current destination in memory. Map its path to the common walk plane. */
final class JourneyScenery {
    private BufferedImage image;
    private int loaded;
    // First clear path row in each 800 x 350 source.
    private static final int[] ROAD={0,317,314,304,322,311,322,335,331,324,324,328,306};
    private void load(int n){
        if(loaded==n)return;
        try(var stream=getClass().getResourceAsStream("/journeys/"+n+".jpg")){
            if(stream==null)throw new IOException("Missing panorama "+n);
            image=ImageIO.read(stream);
            if(image==null)throw new IOException("Invalid panorama "+n);
            loaded=n;
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    void paint(Graphics2D g,int number,double distance,double time,boolean cloudy){
        load(number);
        int road=ROAD[number];
        int left=(int)(40+39*Math.sin(distance/510));
        int w=AlpineTrail.W;
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(image,0,0,w,151,left,0,left+720,road,null);
        // Scroll mirrored ends of the empty trail; never duplicate a landmark.
        int edge=switch(number){
            case 1,2,3 -> 136;
            case 7,8,10 -> 115;
            default -> 16;
        };
        int offset=(int)distance;
        for(int x=-(offset%w),tile=offset/w;x<w;x+=w,tile++){
            boolean reverse=(tile&1)!=0;
            g.drawImage(image,x,151,x+w,186,reverse?800-edge:edge,road,reverse?edge:800-edge,350,null);
        }
        if(cloudy){g.setColor(new Color(55,65,94,25));g.fillRect(0,0,w,186);}
        if(number==1 || number==5 || number==7 || number==8 || number==9 || number==12){
            int start=number==12?234:number==5?125:60;
            int end=number==12?317:number==5?315:406;
            for(int i=0;i<22;i++){
                int x=start+Math.floorMod((int)(i*37+time*3-distance*.04),end-start);
                int y=(number==5?128:number==7?109:112)+i%(number==7?9:17);
                g.setColor(new Color(255,246,204,(int)(75+68*Math.sin(time*3+i))));
                g.fillRect(x,y,2+i%6,1);
            }
        }
        if(number==5){
            g.setColor(new Color(237,255,255,110));
            for(int i=0;i<30;i++){
                int x=(int)((490-left)*w/720.)+i%9*9;
                int y=95+(int)((time*43+i*13)%23);
                g.fillRect(x,y,1,3);
            }
        }
        if(number==7 || number==10 || number==12 || number==6 || number==4){
            g.setColor(number==7||number==10?new Color(255,149,151,180):new Color(255,214,85,165));
            for(int i=0;i<12;i++){
                int x=Math.floorMod((int)(i*89-time*7-distance*.37+6*Math.sin(time+i)),w);
                int y=(int)((i*51+time*(8+i%5))%170);
                if(number==4||number==6)y=147+y%30;
                g.fillRect(x,y,2,1+i%2);
            }
        }
    }
}
