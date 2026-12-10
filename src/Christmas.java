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

        // Undulating snow-frosted bottom sill with a tiny swaying snowman
        paintSnowDrift(g, w, h, 10, 5);
        paintSnowman(g, w - 42, h - 7, 0.72, seconds * 1.1, false, true);
        g.dispose();
    }

    private static final java.awt.image.BufferedImage SANTA_SPRITE = SantaSleigh.drawSprite();

    /** Transparent rooftop winter scene for PetRosterDialog: snowdrifts, Christmas trees, and Santa's sleigh flying back and forth above the treetops. */
    static void paintWindowSantaRoof(Graphics2D raw, int w, int h, double seconds) {
        if (w <= 0 || h <= 0) return;
        Graphics2D g = (Graphics2D) raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int roofY = h - 7; // bottom 7px leaves room for scalloped snow drips overhanging the top edge of the window

        // Gentle falling snow drifting in the transparent air above the window
        int flakes = Math.max(18, w / 34);
        for (int i = 0; i < flakes; i++) {
            double seed = i * 37.9 + 11.3;
            double fx = ((seed * 19.7) % Math.max(24, w - 20) + 10 + Math.sin(seconds * 1.1 + i) * 7.0 + w) % w;
            double fy = ((seed * 6.7) + seconds * (11 + (i % 3) * 4.5)) % Math.max(12, roofY - 4);
            double r = 1.7 + (i % 3) * 0.7;
            g.setColor(new Color(142, 168, 198, 105));
            g.fill(new Ellipse2D.Double(fx - 0.5, fy - 0.5, r + 1.0, r + 1.0));
            g.setColor(new Color(255, 254, 250, 230));
            g.fill(new Ellipse2D.Double(fx, fy, r, r));
        }

        // Santa & reindeer sleigh flying back and forth above the Christmas trees!
        double spriteScale = 1.35;
        double sw = SANTA_SPRITE.getWidth() * spriteScale;
        double sh = SANTA_SPRITE.getHeight() * spriteScale;
        double minX = 14;
        double maxX = Math.max(minX + 10, w - sw - 14);
        double cycle = (seconds * 0.14) % 2.0; // smooth ~14.3s round-trip across the window
        boolean flyingRight = cycle < 1.0;
        double progress = flyingRight ? cycle : (2.0 - cycle);
        double eased = 0.5 - 0.5 * Math.cos(progress * Math.PI);
        double sx = minX + (maxX - minX) * eased;
        double sy = 5.0 + Math.sin(seconds * 2.6) * 3.8;

        // Shimmering golden stardust trail behind the sleigh
        for (int i = 0; i < 8; i++) {
            double dist = 10 + i * 11;
            double tx = flyingRight ? (sx - dist) : (sx + sw + dist);
            if (tx < 4 || tx > w - 4) continue;
            double ty = sy + sh * 0.62 + Math.sin(seconds * 3.4 - i * 0.65) * 3.2 + (i % 2 == 0 ? -1.5 : 1.5);
            double fade = (1.0 - i / 8.5) * (0.65 + 0.35 * Math.sin(seconds * 5.0 + i));
            int alpha = Math.max(15, Math.min(240, (int) (fade * 220)));
            double sr = Math.max(1.2, 3.3 - i * 0.28);
            g.setColor(new Color(252, 218, 112, alpha));
            g.fill(new Ellipse2D.Double(tx - sr, ty - sr, sr * 2, sr * 2));
            if (i % 2 == 0) {
                g.setColor(new Color(255, 250, 224, Math.min(255, alpha + 25)));
                g.fill(new Ellipse2D.Double(tx - sr * 0.45, ty - sr * 0.45, sr * 0.9, sr * 0.9));
            }
        }

        // Draw crisp pixel-art Santa & reindeer sleigh (horizontally flipped when flying right)
        Graphics2D sg = (Graphics2D) g.create();
        sg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        double tilt = Math.cos(seconds * 2.6) * (flyingRight ? 0.045 : -0.045);
        sg.translate(sx + sw / 2.0, sy + sh / 2.0);
        sg.rotate(tilt);
        if (flyingRight) {
            sg.scale(-spriteScale, spriteScale);
        } else {
            sg.scale(spriteScale, spriteScale);
        }
        sg.drawImage(SANTA_SPRITE, -SANTA_SPRITE.getWidth() / 2, -SANTA_SPRITE.getHeight() / 2, null);
        // Subtle glowing red Rudolph nose on the lead reindeer
        double noseGlow = 0.65 + 0.35 * Math.sin(seconds * 6.0);
        sg.setColor(new Color(255, 76, 76, (int) (135 * noseGlow)));
        sg.fill(new Ellipse2D.Double(-SANTA_SPRITE.getWidth() / 2.0 - 1.5, -SANTA_SPRITE.getHeight() / 2.0 + 9.5, 4.5, 4.5));
        sg.dispose();

        // Row of snow-dusted Christmas trees perched along the rooftop snow
        double[] treeRatios = {0.06, 0.14, 0.31, 0.51, 0.72, 0.85, 0.94};
        double[] treeScales = {1.05, 0.82, 0.95, 1.12, 0.88, 1.08, 0.80};
        for (int i = 0; i < treeRatios.length; i++) {
            double tx = w * treeRatios[i];
            if (tx < 18 || tx > w - 18) continue;
            paintMiniPine(g, tx, roofY - 1.5, treeScales[i], seconds + i * 0.9);
        }

        // Thick undulating snow bank piled along the top outer edge of the window
        Path2D snow = new Path2D.Double();
        snow.moveTo(2, roofY + 1);
        int humps = Math.max(6, w / 115);
        double hw = (w - 4.0) / humps;
        for (int i = 0; i < humps; i++) {
            double x0 = 2 + i * hw;
            double x1 = x0 + hw;
            double peak = (i % 2 == 0) ? 10.5 : 7.5;
            snow.quadTo((x0 + x1) / 2.0, roofY - peak, x1, roofY - 2.5);
        }
        snow.lineTo(w - 2, roofY + 1.5);
        int scallops = Math.max(12, w / 46);
        double scw = (w - 4.0) / scallops;
        for (int i = scallops - 1; i >= 0; i--) {
            double x0 = 2 + i * scw;
            double x1 = x0 + scw;
            double dip = (i % 2 == 0) ? 5.8 : 3.4;
            snow.quadTo((x0 + x1) / 2.0, roofY + dip, x0, roofY + 1.5);
        }
        snow.closePath();

        // Soft cool-blue outline so white snow reads crisply over both light & dark desktops
        g.setColor(new Color(162, 184, 206, 190));
        g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(snow);
        g.setColor(new Color(252, 252, 250));
        g.fill(snow);

        // Two cozy mini snowmen tucked on the snow between the Christmas trees
        if (w >= 460) {
            paintSnowman(g, w * 0.22, roofY - 3.2, 0.84, seconds * 1.9, true, false);
            paintSnowman(g, w * 0.785, roofY - 3.0, 0.80, seconds * 1.6 + 1.1, false, true);
        }
        g.dispose();
    }

    /** Transparent-sky rooftop snow, frosted Christmas trees, and slowly moving snowmen perched on top of PetMenu. */
    static void paintMenuRoofOverlay(Graphics2D raw, int w, int roofY, double seconds) {
        if (w <= 0 || roofY <= 0) return;
        Graphics2D g = (Graphics2D) raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // Gentle falling snowflakes in the transparent air above the roof
        int flakes = Math.max(8, w / 28);
        for (int i = 0; i < flakes; i++) {
            double seed = i * 31.7 + 7.1;
            double fx = ((seed * 17.3) % Math.max(20, w - 16) + 8 + Math.sin(seconds * 1.2 + i) * 5.0 + w) % w;
            double fy = ((seed * 5.3) + seconds * (9 + (i % 3) * 3.5)) % Math.max(10, roofY - 4);
            double r = 1.7 + (i % 3) * 0.65;
            g.setColor(new Color(148, 174, 202, 110));
            g.fill(new Ellipse2D.Double(fx - 0.5, fy - 0.5, r + 1.0, r + 1.0));
            g.setColor(new Color(255, 254, 250, 225));
            g.fill(new Ellipse2D.Double(fx, fy, r, r));
        }

        // Miniature snow-dusted Christmas trees perched on left & right of the roof
        paintMiniPine(g, 20, roofY - 1, 0.96, seconds);
        paintMiniPine(g, w - 22, roofY - 1, 0.88, seconds + 1.4);

        // Fluffy snow drift piled on top of the outer menu border
        Path2D snow = new Path2D.Double();
        snow.moveTo(0, roofY + 2);
        snow.quadTo(w * 0.08, roofY - 6, w * 0.22, roofY - 4);
        snow.curveTo(w * 0.36, roofY - 9, w * 0.54, roofY - 3, w * 0.72, roofY - 7);
        snow.quadTo(w * 0.88, roofY - 9, w, roofY - 1);
        snow.lineTo(w, roofY + 2);
        // Gentle scalloped snow drips hanging slightly over the top crimson border
        int scallops = Math.max(6, w / 34);
        double sw = (double) w / scallops;
        for (int i = scallops - 1; i >= 0; i--) {
            double x0 = i * sw;
            double x1 = (i + 1) * sw;
            double dip = (i % 2 == 0) ? 5.2 : 3.2;
            snow.quadTo((x0 + x1) / 2.0, roofY + dip, x0, roofY + 1.6);
        }
        snow.closePath();

        // Soft cool shadow outline so white snow reads cleanly on both light & dark desktops
        g.setColor(new Color(166, 186, 206, 185));
        g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(snow);
        g.setColor(new Color(252, 252, 250));
        g.fill(snow);

        // Snowman 1: slowly strolling back and forth on the rooftop snow
        double leftBound = Math.min(46, w * 0.22);
        double rightBound = Math.max(leftBound + 20, w - 72);
        double cycle = (seconds * 0.08) % 2.0; // calm ~25s round-trip
        boolean facingRight = cycle < 1.0;
        double progress = facingRight ? cycle : (2.0 - cycle);
        double eased = 0.5 - 0.5 * Math.cos(progress * Math.PI);
        double walkerX = leftBound + (rightBound - leftBound) * eased;
        double walkerY = roofY - 3.5 - Math.abs(Math.sin(seconds * 3.0)) * 1.3;
        paintSnowman(g, walkerX, walkerY, 0.90, seconds * 3.0, facingRight, false);

        // Snowman 2: cozy buddy near the right tree, slowly swaying & waving
        if (w >= 175) {
            paintSnowman(g, w - 45, roofY - 3.0, 0.78, seconds * 1.8, false, true);
        }
        g.dispose();
    }

    private static void paintSnowDrift(Graphics2D g, int w, int h, int backDepth, int frontDepth) {
        // Distant cool-blue snow mound
        Path2D back = new Path2D.Double();
        back.moveTo(0, h);
        back.lineTo(0, h - backDepth + 3);
        back.curveTo(w * 0.28, h - backDepth - 5, w * 0.62, h - backDepth + 5, w, h - backDepth + 1);
        back.lineTo(w, h);
        back.closePath();
        g.setColor(new Color(224, 234, 244));
        g.fill(back);

        // Foreground bright snow bank
        Path2D front = new Path2D.Double();
        front.moveTo(0, h);
        front.lineTo(0, h - frontDepth);
        front.curveTo(w * 0.22, h - frontDepth - 4, w * 0.52, h - frontDepth + 3, w * 0.78, h - frontDepth - 3);
        front.quadTo(w * 0.90, h - frontDepth - 4, w, h - frontDepth);
        front.lineTo(w, h);
        front.closePath();
        g.setColor(new Color(252, 250, 246));
        g.fill(front);
    }

    private static void paintMiniPine(Graphics2D g, double x, double baseY, double scale, double seconds) {
        Graphics2D t = (Graphics2D) g.create();
        t.translate(x, baseY);
        t.scale(scale, scale);
        t.setColor(new Color(104, 70, 48));
        t.fillRect(-2, -3, 4, 6);
        t.setColor(PINE);
        t.fillPolygon(new int[]{0, -10, 10}, new int[]{-17, -2, -2}, 3);
        t.setColor(PINE_LIGHT);
        t.fillPolygon(new int[]{0, -8, 8}, new int[]{-24, -10, -10}, 3);
        // Snow caps on pine boughs
        t.setColor(new Color(248, 251, 255, 220));
        t.fillPolygon(new int[]{0, -4, 4}, new int[]{-24, -17, -17}, 3);
        double glow = 0.65 + 0.35 * Math.sin(seconds * 2.4);
        t.setColor(new Color(248, 210, 96, (int) (180 + 75 * glow)));
        t.fill(new Ellipse2D.Double(-2.2, -27, 4.4, 4.4));
        t.setColor(CRIMSON);
        t.fill(new Ellipse2D.Double(-4.5, -8, 2.8, 2.8));
        t.setColor(GOLD);
        t.fill(new Ellipse2D.Double(2.2, -13, 2.5, 2.5));
        t.dispose();
    }

    private static void paintSnowman(Graphics2D g, double x, double baseY, double scale, double phase,
                                     boolean facingRight, boolean beanie) {
        Graphics2D s = (Graphics2D) g.create();
        s.translate(x, baseY);
        s.scale(scale, scale);
        // Soft ground shadow on the snow
        s.setColor(new Color(180, 198, 214, 130));
        s.fill(new Ellipse2D.Double(-7.5, -1.5, 15, 4));

        // Gentle waddle / sway rotation around feet
        double tilt = Math.sin(phase) * (beanie ? 0.08 : 0.11);
        s.rotate(tilt, 0, -2);

        int dir = facingRight ? 1 : -1;
        // Lower snow body
        s.setColor(new Color(224, 234, 244));
        s.fill(new Ellipse2D.Double(-7.0, -12.5, 14.0, 12.8));
        s.setColor(new Color(255, 253, 250));
        s.fill(new Ellipse2D.Double(-6.5, -12.5, 12.6, 11.8));

        // Twig arms gently waving
        double wave = Math.sin(phase * 1.4) * 2.6;
        s.setColor(new Color(118, 82, 54));
        s.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        s.draw(new Line2D.Double(-5.8, -8.5, -10.5, -11.5 - wave * 0.4));
        s.draw(new Line2D.Double(5.8, -8.5, 10.5, -11.5 + wave * (beanie ? -0.9 : 0.4)));

        // Coal buttons
        s.setColor(new Color(52, 48, 56));
        s.fill(new Ellipse2D.Double(-1.0, -9.2, 2.0, 2.0));
        s.fill(new Ellipse2D.Double(-1.0, -5.8, 2.0, 2.0));

        // Head
        s.setColor(new Color(228, 237, 246));
        s.fill(new Ellipse2D.Double(-5.0, -20.5, 10.0, 9.6));
        s.setColor(new Color(255, 253, 250));
        s.fill(new Ellipse2D.Double(-4.7, -20.5, 9.2, 9.0));

        // Cozy scarf with slightly fluttering tail
        s.setColor(beanie ? PINE : CRIMSON);
        s.fill(new RoundRectangle2D.Double(-5.0, -12.6, 10.0, 2.7, 2.2, 2.2));
        double flutter = Math.sin(phase * 1.2) * 1.2;
        s.fill(new RoundRectangle2D.Double(-dir * 4.4 - 1.2, -10.8, 2.6, 4.6 + flutter * 0.3, 1.5, 1.5));

        // Eyes & carrot nose
        s.setColor(new Color(44, 42, 50));
        s.fill(new Ellipse2D.Double(dir > 0 ? -1.4 : -2.6, -17.4, 1.7, 1.7));
        s.fill(new Ellipse2D.Double(dir > 0 ? 1.4 : 0.2, -17.4, 1.7, 1.7));
        s.setColor(new Color(238, 128, 46));
        Path2D nose = new Path2D.Double();
        nose.moveTo(dir * 0.6, -15.6);
        nose.lineTo(dir * 4.6, -14.8);
        nose.lineTo(dir * 0.6, -13.9);
        nose.closePath();
        s.fill(nose);

        // Hat: either cute red Santa beanie or classic winter top hat
        if (beanie) {
            s.setColor(CRIMSON);
            Path2D cap = new Path2D.Double();
            cap.moveTo(-4.8, -19.5);
            cap.quadTo(0, -26.5, 5.2, -21.2);
            cap.lineTo(4.8, -19.5);
            cap.closePath();
            s.fill(cap);
            s.setColor(new Color(255, 252, 246));
            s.fill(new RoundRectangle2D.Double(-5.2, -20.5, 10.4, 2.2, 2, 2));
            s.fill(new Ellipse2D.Double(4.2, -22.5, 2.8, 2.8));
        } else {
            s.setColor(new Color(54, 50, 58));
            s.fill(new RoundRectangle2D.Double(-5.8, -21.0, 11.6, 2.0, 1.6, 1.6));
            s.fill(new RoundRectangle2D.Double(-3.8, -26.5, 7.6, 6.0, 1.8, 1.8));
            s.setColor(CRIMSON);
            s.fill(new Rectangle2D.Double(-3.8, -22.3, 7.6, 1.5));
        }
        s.dispose();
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
