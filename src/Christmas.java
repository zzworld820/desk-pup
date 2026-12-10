import java.awt.*;
import java.awt.geom.*;

final class Christmas {
    static final Color CRIMSON = new Color(176, 46, 56);
    static final Color CRIMSON_DARK = new Color(132, 34, 42);
    static final Color PINE = new Color(41, 94, 62);
    static final Color PINE_LIGHT = new Color(56, 118, 79);
    static final Color GOLD = new Color(219, 168, 68);
    static final Color SNOW_PAPER = new Color(252, 246, 234);
    static final Color SNOW_CARD = new Color(247, 236, 222);
    static final Color SNOW_LINEN = new Color(238, 227, 212);
    static final Color SNOW_SELECTED = new Color(245, 223, 210);
    static final Color SNOW_RULE = new Color(224, 198, 186);

    private Christmas(){}

    static void hat(Graphics2D g){
        g.setColor(new Color(98,42,49));
        g.fillPolygon(new int[]{11,13,18,22,28,31,36,35,27,23,18,11},
                new int[]{11,6,3,1,2,4,4,7,7,11,14,14},12);
        g.setColor(new Color(194,53,66));
        g.fillPolygon(new int[]{12,15,18,22,27,30,34,29,25,21,17,12},
                new int[]{11,7,4,2,3,5,5,6,7,11,13,13},12);
        g.setColor(new Color(235,104,103));
        g.fillPolygon(new int[]{15,18,22,26,23,19,16},new int[]{9,5,3,3,5,6,10},7);
        g.setColor(new Color(112,86,72));
        g.fillPolygon(new int[]{10,16,21,24,24,19,14,9},new int[]{12,11,10,11,14,16,17,16},8);
        g.setColor(new Color(255,246,225));
        g.fillPolygon(new int[]{10,15,21,23,23,19,14,10},new int[]{13,12,11,11,14,15,16,15},8);
        g.setColor(new Color(255,239,214));g.fillRect(34,3,4,5);g.fillRect(33,4,6,3);
        g.setColor(new Color(246,200,189));g.fillRect(35,7,3,1);
    }

    /** Crisp holly sprig (two evergreen leaves + three bright berries) centered near (x, y). */
    static void paintHolly(Graphics2D raw, double x, double y, double scale) {
        Graphics2D g = (Graphics2D) raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.translate(x, y);
        g.scale(scale, scale);

        // Left leaf
        Path2D left = new Path2D.Double();
        left.moveTo(0, 0);
        left.quadTo(-6, -6, -12, -2);
        left.quadTo(-8, 4, 0, 2);
        left.closePath();
        g.setColor(PINE);
        g.fill(left);
        g.setColor(PINE_LIGHT);
        g.setStroke(new BasicStroke(0.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(-1, 0, -9, -1.5));

        // Right leaf
        Path2D right = new Path2D.Double();
        right.moveTo(0, 0);
        right.quadTo(6, -6, 12, -2);
        right.quadTo(8, 4, 0, 2);
        right.closePath();
        g.setColor(PINE);
        g.fill(right);
        g.setColor(PINE_LIGHT);
        g.draw(new Line2D.Double(1, 0, 9, -1.5));

        // Three bright crimson berries
        g.setColor(CRIMSON);
        g.fill(new Ellipse2D.Double(-3.8, -1.2, 4.4, 4.4));
        g.fill(new Ellipse2D.Double(0.0, -1.2, 4.4, 4.4));
        g.fill(new Ellipse2D.Double(-1.9, -4.0, 4.4, 4.4));
        g.setColor(new Color(255, 224, 215, 190));
        g.fill(new Ellipse2D.Double(-2.8, -0.3, 1.3, 1.3));
        g.fill(new Ellipse2D.Double(1.0, -0.3, 1.3, 1.3));
        g.fill(new Ellipse2D.Double(-0.9, -3.1, 1.3, 1.3));
        g.dispose();
    }

    /** Cozy winter overlay for Cabin headers: cool twilight frost, falling snow, pine corners, and twinkling fairy lights. */
    static void paintHeaderOverlay(Graphics2D raw, int w, int h, double seconds) {
        if (w <= 0 || h <= 0) return;
        Graphics2D g = (Graphics2D) raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // Subtle winter dusk glaze so snow and warm lights pop over cabin-window.jpg
        g.setPaint(new GradientPaint(0, 0, new Color(22, 38, 60, 115), 0, h, new Color(28, 42, 56, 36)));
        g.fillRect(0, 0, w, h);

        // Gentle falling snow across header
        int flakes = Math.max(18, w / 24);
        for (int i = 0; i < flakes; i++) {
            double seed = i * 37.3 + 11.7;
            double x = ((seed * 19.1) % w + Math.sin(seconds * 1.1 + i) * 7 + w) % w;
            double y = ((seed * 7.3) + seconds * (14 + (i % 4) * 5)) % (h + 8) - 4;
            double size = 2.0 + (i % 3) * 1.1;
            int alpha = 155 + (i % 3) * 30;
            g.setColor(new Color(255, 252, 245, alpha));
            g.fill(new Ellipse2D.Double(x, y, size, size));
        }

        // Swag fairy-light wire draped along top
        int loops = Math.max(2, w / 180);
        double step = (double) w / loops;
        g.setColor(new Color(38, 56, 42, 220));
        g.setStroke(new BasicStroke(2.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Path2D wire = new Path2D.Double();
        wire.moveTo(0, 6);
        for (int i = 0; i < loops; i++) {
            double x0 = i * step;
            double x1 = (i + 1) * step;
            wire.quadTo((x0 + x1) / 2.0, 26, x1, 6);
        }
        g.draw(wire);

        // Twinkling warm Christmas bulbs along the wire
        Color[] palette = {
            new Color(236, 74, 78),
            new Color(248, 206, 98),
            new Color(92, 196, 126),
            new Color(255, 240, 196)
        };
        int bulbs = Math.max(8, w / 34);
        for (int i = 1; i < bulbs; i++) {
            double bx = w * (i / (double) bulbs);
            double localT = (bx % step) / step;
            // Quadratic bezier y for (0,6) -> (0.5,26) -> (1,6)
            double by = 6 + 2 * localT * (1 - localT) * 20;
            double pulse = 0.68 + 0.32 * Math.sin(seconds * 2.8 + i * 1.15);
            Color c = palette[i % palette.length];
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) (95 * pulse)));
            g.fill(new Ellipse2D.Double(bx - 7, by - 4, 14, 14));
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) (220 + 35 * pulse)));
            g.fill(new Ellipse2D.Double(bx - 3, by, 6, 7.5));
            g.setColor(new Color(255, 255, 245, 200));
            g.fill(new Ellipse2D.Double(bx - 1.4, by + 1.2, 2.0, 2.2));
        }

        // Corner holly sprigs
        paintHolly(g, 18, 12, 0.95);
        paintHolly(g, w - 18, 12, 0.95);

        // Subtle snow-frosted bottom sill
        g.setColor(new Color(255, 251, 244, 185));
        g.fillRect(0, h - 3, w, 3);
        g.dispose();
    }

    /** Snowy Christmas twilight backdrop for the Adoption portrait panel. */
    static void paintAdoptionScene(Graphics2D raw, int w, int h, double seconds) {
        Graphics2D g = (Graphics2D) raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(46, 72, 104), 0, h, new Color(118, 146, 174)));
        g.fillRoundRect(0, 0, w, h, 30, 30);
        g.clip(new RoundRectangle2D.Double(0, 0, w, h, 30, 30));

        // Warm winter moon
        g.setColor(new Color(255, 236, 178, 70));
        g.fillOval(w - 105, 10, 60, 60);
        g.setColor(new Color(255, 241, 194));
        g.fillOval(w - 95, 19, 40, 40);

        // Snowy hills
        g.setColor(new Color(230, 238, 246));
        g.fillOval(-55, h - 48, w + 80, 102);
        g.setColor(new Color(246, 249, 252));
        g.fillOval(w / 2 - 20, h - 34, w, 74);

        // Cozy decorated mini Christmas tree on the right
        int tx = w - 58, ty = h - 42;
        g.setColor(new Color(108, 72, 48));
        g.fillRect(tx - 4, ty, 8, 14);
        g.setColor(PINE);
        g.fillPolygon(new int[]{tx, tx - 22, tx + 22}, new int[]{ty - 42, ty - 4, ty - 4}, 3);
        g.setColor(PINE_LIGHT);
        g.fillPolygon(new int[]{tx, tx - 17, tx + 17}, new int[]{ty - 56, ty - 22, ty - 22}, 3);
        g.setColor(GOLD);
        g.fillOval(tx - 4, ty - 62, 8, 8);
        g.setColor(CRIMSON);
        g.fillOval(tx - 9, ty - 18, 5, 5);
        g.fillOval(tx + 6, ty - 28, 5, 5);
        g.setColor(GOLD);
        g.fillOval(tx + 2, ty - 14, 4, 4);
        g.fillOval(tx - 5, ty - 34, 4, 4);

        // Falling snow
        for (int i = 0; i < 24; i++) {
            double sx = ((i * 47.3) % w + Math.sin(seconds * 1.2 + i) * 8 + w) % w;
            double sy = ((i * 29.1) + seconds * (16 + (i % 4) * 5)) % (h + 8) - 4;
            double r = 2.0 + (i % 3);
            g.setColor(new Color(255, 255, 255, 190));
            g.fill(new Ellipse2D.Double(sx, sy, r, r));
        }

        // Top holly corner accent
        paintHolly(g, 24, 18, 0.9);
        g.dispose();
    }

    /** Thin festive candy-cane / holly top accent stripe for menus and cards. */
    static void paintFestiveTopBar(Graphics2D raw, int w) {
        Graphics2D g = (Graphics2D) raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(CRIMSON);
        g.fillRect(0, 0, w, 4);
        g.setColor(GOLD);
        for (int x = 10; x < w; x += 22) {
            g.fillRect(x, 0, 7, 4);
        }
        g.setColor(PINE);
        for (int x = 21; x < w; x += 22) {
            g.fillRect(x, 0, 5, 4);
        }
        g.dispose();
    }
}
