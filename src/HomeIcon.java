import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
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
        g.setColor(new Color(52,63,55,60));
        g.fillOval(6,51,52,9);
        g.setColor(new Color(64,64,50));
        g.fillRoundRect(13,25,38,31,7,7);
        g.setColor(new Color(233,207,162));
        g.fillRoundRect(16,28,32,25,5,5);
        g.setColor(new Color(103,73,53));
        g.fillRoundRect(24,32,16,23,9,9);
        g.setColor(new Color(200,149,97));
        g.fillRoundRect(26,34,12,19,6,6);
        g.setColor(new Color(78,61,49));
        g.fillOval(29,41,6,5);
        g.fillOval(27,39,3,3);
        g.fillOval(31,37,3,4);
        g.fillOval(35,39,3,3);
        g.setColor(new Color(54,71,64));
        g.fillPolygon(new int[]{4,29,35,60,56,32,8},new int[]{29,8,8,29,34,16,34},7);
        g.setColor(new Color(102,128,109));
        g.fillPolygon(new int[]{10,30,34,54,51,32,13},new int[]{29,11,11,29,30,15,30},7);
        theme.homeBadge().accept(g);
        g.dispose();
        var bytes=new ByteArrayOutputStream();
        if(!ImageIO.write(image,"png",bytes))throw new IOException("无法生成小屋图标");
        return bytes.toByteArray();
    }

    static void christmasBadge(Graphics2D g){
        g.setColor(new Color(250,246,228));
        g.fillOval(40,2,22,22);
        g.setColor(new Color(153,58,51));
        g.fillPolygon(new int[]{42,47,54,59,53},new int[]{16,5,5,11,17},5);
        g.setColor(Color.WHITE);
        g.fillRoundRect(42,15,14,5,5,5);
        g.fillOval(56,9,5,5);
    }

    static byte[] ico(byte[] png){
        // A single 256 px PNG entry in a Windows ICO directory.
        return ByteBuffer.allocate(22+png.length).order(ByteOrder.LITTLE_ENDIAN)
                .putShort((short)0).putShort((short)1).putShort((short)1)
                .putInt(0).putShort((short)1).putShort((short)32)
                .putInt(png.length).putInt(22).put(png).array();
    }
}
