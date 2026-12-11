import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import javax.imageio.ImageIO;

final class HomeIcon {
    private static final int SIZE=256;

    static byte[] png(FestivalTheme theme)throws IOException{
        var image=new BufferedImage(SIZE,SIZE,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=image.createGraphics();
        g.scale(4,4);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        cabin(g);
        theme.homeDecoration().accept(g);
        g.dispose();
        var bytes=new ByteArrayOutputStream();
        if(!ImageIO.write(image,"png",bytes))throw new IOException(I18n.t("无法生成小屋图标"));
        return bytes.toByteArray();
    }

    private static void cabin(Graphics2D g){
        g.setColor(new Color(64,51,41,52));
        g.fillOval(5,53,54,8);

        g.setColor(new Color(89,54,43));
        g.fillRoundRect(43,8,10,22,3,3);
        g.setColor(new Color(163,93,69));
        g.fillRect(45,11,6,14);

        g.setColor(new Color(174,118,80));
        g.fillPolygon(new int[]{10,32,54},new int[]{34,13,34},3);
        g.setColor(new Color(225,172,119));
        g.fillPolygon(new int[]{17,32,47},new int[]{32,18,32},3);
        g.setColor(new Color(126,78,52));
        g.fillOval(28,22,8,8);
        g.setColor(new Color(248,195,98));
        g.fillOval(30,24,4,4);

        g.setColor(new Color(89,57,41));
        g.fillRoundRect(11,28,43,29,5,5);
        g.setColor(new Color(235,188,134));
        g.fillRoundRect(13,30,39,24,3,3);
        g.setColor(new Color(203,145,99));
        g.fillRect(14,47,37,7);
        g.fillRect(14,34,37,2);
        g.setColor(new Color(249,211,158));
        g.fillRect(14,39,37,2);

        g.setColor(new Color(112,68,46));
        g.fillRoundRect(16,37,13,13,4,4);
        g.setColor(new Color(255,219,117));
        g.fillRoundRect(18,39,9,9,2,2);
        g.setColor(new Color(155,96,59));
        g.fillRect(21,39,2,9);
        g.fillRect(18,42,9,2);

        g.setColor(new Color(108,58,43));
        g.fillRoundRect(33,33,15,24,8,8);
        g.setColor(new Color(165,79,58));
        g.fillRoundRect(35,35,11,20,6,6);
        g.setColor(new Color(250,205,124));
        g.fillOval(43,48,2,2);
        g.fillOval(38,43,5,4);
        g.fillOval(37,41,2,2);
        g.fillOval(39,39,2,3);
        g.fillOval(42,40,2,3);
        g.setColor(new Color(131,82,54));
        g.fillRoundRect(30,54,20,4,3,3);

        var roof=new Path2D.Double();
        roof.moveTo(5,31);
        roof.lineTo(29,9);
        roof.quadTo(32,6,35,9);
        roof.lineTo(59,31);
        roof.quadTo(61,34,58,36);
        roof.lineTo(54,37);
        roof.lineTo(32,17);
        roof.lineTo(10,37);
        roof.lineTo(6,36);
        roof.quadTo(3,35,5,31);
        g.setColor(new Color(42,65,57));
        g.fill(roof);
        g.setColor(new Color(82,120,103));
        g.setStroke(new BasicStroke(2.2f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.drawPolyline(new int[]{8,32,56},new int[]{32,11,32},3);
    }

    static void decorateChristmas(Graphics2D g){
        // The warm and cool snow edges retain their shape on both light and dark desktops.
        var snow=new Path2D.Double();
        snow.moveTo(5,30);
        snow.lineTo(28,8);
        snow.quadTo(32,4,37,8);
        snow.lineTo(59,29);
        snow.quadTo(61,33,58,34);
        snow.quadTo(54,35,52,30);
        snow.quadTo(48,32,44,24);
        snow.quadTo(41,26,38,20);
        snow.quadTo(34,20,32,16);
        snow.quadTo(30,20,26,21);
        snow.quadTo(24,26,20,26);
        snow.quadTo(18,31,14,30);
        snow.quadTo(10,36,6,34);
        snow.quadTo(3,33,5,30);
        g.setColor(new Color(115,151,154));
        g.setStroke(new BasicStroke(1.4f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.draw(snow);
        g.setColor(new Color(225,239,235));
        g.fill(snow);
        g.setColor(new Color(255,250,230));
        g.setStroke(new BasicStroke(2.6f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.drawPolyline(new int[]{11,32,53},new int[]{27,8,25},3);
        g.fillRoundRect(43,7,10,4,3,3);

        g.setColor(new Color(132,173,168));
        g.fillOval(3,53,59,8);
        g.setColor(new Color(244,249,234));
        g.fillOval(4,52,57,7);
        g.setColor(new Color(161,112,73));
        g.fillRoundRect(30,54,20,4,3,3);

        g.setColor(new Color(36,89,69));
        g.fillPolygon(new int[]{8,14,11,16,13,18,2,6,4,7,5},
                new int[]{36,44,44,50,50,56,56,50,50,44,44},11);
        g.setColor(new Color(100,158,113));
        g.fillPolygon(new int[]{8,12,9,13,5,7,5},new int[]{37,44,44,49,49,44,44},7);
        g.setColor(new Color(252,213,108));
        g.fillOval(7,35,4,4);
        g.setColor(new Color(221,91,75));
        g.fillOval(6,47,3,3);
        g.fillOval(11,51,3,3);
        g.setColor(new Color(251,219,131));
        g.fillOval(6,52,3,3);

        g.setColor(new Color(32,77,55));
        g.fillOval(34,37,13,13);
        g.setColor(new Color(93,157,94));
        g.setStroke(new BasicStroke(2.7f));
        g.drawOval(37,39,7,8);
        g.setColor(new Color(223,71,60));
        g.fillOval(35,45,6,4);
        g.fillOval(40,45,6,4);

        g.setColor(new Color(229,79,67));
        g.fillOval(13,31,4,4);
        g.fillOval(31,18,4,4);
        g.fillOval(50,31,4,4);
        g.setColor(new Color(255,216,101));
        g.fillOval(22,24,4,4);
        g.fillOval(40,24,4,4);
    }

    static byte[] ico(byte[] png){
        // A single 256 px PNG entry in a Windows ICO directory.
        return ByteBuffer.allocate(22+png.length).order(ByteOrder.LITTLE_ENDIAN)
                .putShort((short)0).putShort((short)1).putShort((short)1)
                .putInt(0).putShort((short)1).putShort((short)32)
                .putInt(png.length).putInt(22).put(png).array();
    }
}
