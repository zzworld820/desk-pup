import java.awt.*;
import java.awt.geom.Line2D;
import java.time.LocalTime;

record Ambience(Color light,Color shade,float direction,boolean rain,boolean snow,double wind) {
    private record Key(double hour,Color light,Color shade,float direction){}
    private static final Key[] DAY={
        new Key(0,new Color(169,204,255,55),new Color(41,57,114,96),1),
        new Key(4.5,new Color(169,204,255,55),new Color(41,57,114,96),1),
        new Key(6.5,new Color(255,190,129,102),new Color(102,66,110,43),-1),
        new Key(9,new Color(255,230,166,62),new Color(109,79,96,25),-.5f),
        new Key(12,new Color(255,245,192,83),new Color(114,88,74,22),0),
        new Key(15,new Color(255,225,166,64),new Color(112,78,92,28),.47f),
        new Key(17.5,new Color(255,155,105,104),new Color(117,65,109,61),1),
        new Key(20,new Color(187,199,255,57),new Color(60,59,123,84),1),
        new Key(24,new Color(169,204,255,55),new Color(41,57,114,96),1)
    };

    static Ambience at(LocalTime time,Weather weather){
        boolean current=weather!=null&&weather.current();
        double hour=time.toSecondOfDay()/3600.0;
        int index=0;
        while(hour>=DAY[index+1].hour)index++;
        Key a=DAY[index],b=DAY[index+1];
        double t=(hour-a.hour)/(b.hour-a.hour);
        t=t*t*(3-2*t);
        Color high=mix(a.light,b.light,t), low=mix(a.shade,b.shade,t);
        boolean rain=current&&weather.raining(),snow=current&&weather.snowing();
        if(rain||snow){
            high=mix(high,new Color(201,223,250,68),.74);
            low=mix(low,new Color(84,110,145,65),.66);
        }
        return new Ambience(high,low,(float)(a.direction+(b.direction-a.direction)*t),
                rain,snow,current?weather.windPush():0);
    }

    private static Color mix(Color a,Color b,double t){
        return new Color(channel(a.getRed(),b.getRed(),t),channel(a.getGreen(),b.getGreen(),t),
                channel(a.getBlue(),b.getBlue(),t),channel(a.getAlpha(),b.getAlpha(),t));
    }
    private static int channel(int a,int b,double t){return (int)Math.round(a+(b-a)*t);}

    void tint(Graphics2D source,int width,int height){
        Graphics2D g=(Graphics2D)source.create();
        g.setComposite(AlphaComposite.SrcAtop);
        float shift=direction*width*.35f;
        g.setPaint(new GradientPaint(width*.47f+shift,height*.1f,light,
                width*.54f-shift,height*.87f,shade));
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
