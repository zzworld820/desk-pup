import java.awt.*;
import java.awt.geom.*;
import java.util.Properties;

/** Drawn in logical coordinates so adoption previews and desktop animation share the same rig. */
class Dog {
    final Color coat, cream;
    static final Color ink=new Color(69,47,40);
    Dog(Properties p){coat=Color.decode(p.getProperty("coat"));cream=Color.decode(p.getProperty("cream"));}
    static void oval(Graphics2D g,Color c,double x,double y,double w,double h){
        g.setColor(c);g.fill(new Ellipse2D.Double(x,y,w,h));
    }
    static void patch(Graphics2D g,Color c,double... points){
        Path2D p=new Path2D.Double();p.moveTo(points[0],points[1]);
        for(int i=2;i<points.length;i+=2)p.lineTo(points[i],points[i+1]);
        p.closePath();g.setColor(c);g.fill(p);
    }
    void draw(Graphics2D base,String act,double t,int look){
        Graphics2D g=(Graphics2D)base.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        double wave=Math.sin(t*5), fast=Math.sin(t*11);
        boolean sleep=act.equals("打盹")||act.equals("晒太阳"), run=act.equals("追球")||act.equals("跑步"), fed=act.equals("干饭"), happy=act.equals("蹭手")||act.equals("迎客");
        oval(g,new Color(70,45,28,44),35,137,112,11);
        if(act.equals("散步"))g.translate(0,-Math.abs(wave)*3);
        if(act.equals("蹦跶")||run)g.translate(0,-Math.abs(fast)*14);
        if(act.equals("哆嗦")){g.translate(3*Math.sin(t*35),7);g.scale(1,.94);}
        if(act.equals("出汗"))oval(g,new Color(80,170,220),130,40+(t*24)%42,6,10);
        if(act.equals("翻找")){g.setColor(Color.GRAY);g.fillRoundRect(13,97,32,39,5,5);g.rotate(.15+wave*.12,65,110);}
        if(act.equals("晒太阳"))oval(g,new Color(255,208,89),122,28,23,23);
        if(act.equals("游泳")){oval(g,new Color(120,196,211),22,108,125,36);g.translate(wave*9,20+wave*3);g.scale(1,.82);}
        if(act.equals("健身")){g.translate(0,12+wave*10);g.scale(1,.90-wave*.07);}
        if(sleep){g.translate(0,48);g.scale(1,0.67);}
        if(act.equals("伸懒腰")){g.translate(-7,22);g.scale(1.09,.84);}
        g.translate(0,Math.sin(t*2)*1.5);
        Graphics2D tail=(Graphics2D)g.create();tail.rotate((happy||run?.6:.20)*fast,126,102);
        oval(tail,coat,119,74,24,40);oval(tail,cream,122,71,20,18);tail.dispose();
        oval(g,coat,45,79,90,60);oval(g,cream,57,89,54,46);
        oval(g,cream,52,125+(run||act.equals("散步")?fast*6:0),28,15);oval(g,cream,99,125-(run||act.equals("散步")?fast*6:0),27,15);
        Graphics2D h=(Graphics2D)g.create();h.translate(look*3,happy?wave*3:0);
        if(fed||act.equals("讨饭"))h.rotate(.12+wave*.1,79,94);
        if(act.equals("歪头")||act.equals("围观"))h.rotate(.17,83,94);
        patch(h,coat,38,56,42,14,71,38);patch(h,coat,91,38,124,12,128,62);
        patch(h,new Color(170,103,74),45,47,47,27,60,40);patch(h,new Color(170,103,74),103,41,119,25,119,50);
        oval(h,coat,33,32,100,72);oval(h,cream,35,69,96,36);
        h.setStroke(new BasicStroke(3,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        for(int x:new int[]{59,102}){
            if(sleep||happy||Math.sin(t*1.7)>.997){h.setColor(ink);h.drawArc(x-3,60,11,7,10,160);}
            else{oval(h,ink,x+look,59,8,11);oval(h,Color.WHITE,x+look+1,60,3,3);}
        }
        oval(h,ink,76,73,14,9);h.setColor(ink);h.drawArc(70,76,13,13,185,164);h.drawArc(82,76,13,13,190,155);
        if(happy||fed)oval(h,new Color(226,128,127),80,86,9,7);
        h.dispose();
        patch(g,new Color(49,111,111),59,104,110,104,88,119);
        if(fed||act.equals("讨饭")){oval(g,new Color(68,139,138),8,126,41,15);oval(g,ink,10,124,37,8);}
        int bite=(int)(wave*4);
        switch(act){
            case "啃串" -> {g.setColor(ink);g.drawLine(34,111+bite,81,85+bite);for(int i=0;i<3;i++)oval(g,new Color(180,93,51),43+i*10,99-i*5+bite,12,10);}
            case "拉面" -> {oval(g,new Color(70,150,146),44,116,38,15);g.setColor(new Color(218,166,60));for(int i=0;i<3;i++)g.drawArc(53+i*4,85+bite,17,36,180,125);}
            case "卷饼" -> {oval(g,new Color(235,185,106),52,86+bite,32,17);oval(g,new Color(92,150,71),52,90+bite,9,10);}
            case "拌菜" -> {oval(g,new Color(73,133,132),36,113,48,17);for(int i=0;i<5;i++)oval(g,i%2==0?new Color(112,171,85):new Color(225,114,78),39+i*8,105+(i%2)*bite,13,10);}
            case "舔点心" -> {oval(g,new Color(224,147,160),62,90,24,20);oval(g,new Color(247,156,154),77,83,7,9+bite);}
        }
        if(act.equals("追球"))oval(g,new Color(232,121,88),10+Math.abs(wave)*35,117,16,16);
        if(act.equals("健身")){g.setColor(ink);g.fillRoundRect(25,110,38,5,4,4);g.fillRoundRect(25,104,7,17,4,4);g.fillRoundRect(56,104,7,17,4,4);}
        if(act.equals("调试")){g.setColor(ink);g.fillRoundRect(17,101,44,31,5,5);g.setColor(new Color(122,215,181));g.drawString(wave>0?">_":">",24,120);g.fillRect(14,132,52,4);}
        if(act.equals("打盹")){g.setColor(ink);g.drawString("z Z",120,(int)(50+wave*3));}
        g.dispose();
    }
}
