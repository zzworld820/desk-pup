import java.awt.*;
import java.awt.geom.Line2D;

record Ambience(boolean rain,boolean snow,double wind) {
    private static final Ambience STILL=new Ambience(false,false,0);
    private static final Color CLOUD_LIGHT=new Color(201,223,250,68);
    private static final Color CLOUD_SHADE=new Color(84,110,145,65);

    static Ambience forWeather(Weather weather){
        if(weather==null||!weather.current())return STILL;
        boolean rain=weather.raining(),snow=weather.snowing();
        double wind=weather.windPush();
        return rain||snow||wind!=0?new Ambience(rain,snow,wind):STILL;
    }

    void tint(Graphics2D source,int width,int height){
        if(!rain&&!snow)return;
        Graphics2D g=(Graphics2D)source.create();
        g.setComposite(AlphaComposite.SrcAtop);
        g.setPaint(new GradientPaint(width*.47f,height*.1f,CLOUD_LIGHT,
                width*.54f,height*.87f,CLOUD_SHADE));
        g.fillRect(0,0,width,height);
        g.dispose();
    }

    void particles(Graphics2D base,double time){
        if(!rain&&!snow&&wind==0)return;
        Graphics2D g=(Graphics2D)base.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        if(rain||snow){
            for(int i=0;i<(rain?14:11);i++){
                double speed=rain?118+i%4*17:22+i%4*6;
                double y=(time*speed+i*31.31)%132+3;
                double x=5+wrap(i*59.17+y*(wind*.28+(rain?.18:0))+
                        (snow?Math.sin(time*1.8+i)*7:0),148);
                float fade=(float)Math.min(1,Math.min((y-3)/12,(135-y)/18));
                if(rain){
                    g.setColor(new Color(68,112,164,(int)(132*fade)));
                    g.setStroke(new BasicStroke(i%3==0?1.3f:1f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                    g.draw(new Line2D.Double(x,y,x+2.6+wind*4,y+8+i%5));
                }else{
                    int size=i%3==0?4:3;
                    g.setColor(new Color(106,139,176,(int)(110*fade)));
                    g.fillOval((int)x-1,(int)y-1,size+2,size+2);
                    g.setColor(new Color(252,253,255,(int)(231*fade)));
                    g.fillOval((int)x,(int)y,size,size);
                }
            }
        }
        if(wind!=0){
            g.setStroke(new BasicStroke(1f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            for(int i=0;i<3;i++){
                double x=12+wrap(wind*time*(95+i*21)+i*43,134);
                double y=44+i*25+Math.sin(time*3+i)*4;
                int opacity=(int)(94*Math.min(1,Math.min((x-12)/18,(146-x)/18)));
                g.setColor(new Color(118,147,164,opacity));
                g.draw(new Line2D.Double(x,y,x+Math.signum(wind)*(11+i*4),y-3));
            }
        }
        g.dispose();
    }

    private static double wrap(double x,double size){return x-size*Math.floor(x/size);}
}
