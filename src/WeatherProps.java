import java.awt.*;
import java.awt.geom.*;

/**
 * Seasonal & extreme-weather visual props painted around the pet:
 * - BEACH_SHADE: warm sandy patch, gentle ocean ripple, and a striped beach umbrella overhead for hot days.
 * - WARM_STOVE: cozy cast-iron stove with flickering orange flames and rising embers for cold days.
 */
final class WeatherProps {
    static void paintBehind(Graphics2D raw, Action action, double time) {
        if (action == Action.BEACH_SHADE) {
            paintBeachBehind(raw, time);
        } else if (action == Action.WARM_STOVE) {
            paintStoveGlow(raw, time);
        }
    }

    static void paintFront(Graphics2D raw, Action action, double time) {
        if (action == Action.WARM_STOVE) {
            paintStoveFront(raw, time);
        }
    }

    private static void paintBeachBehind(Graphics2D raw, double time) {
        Graphics2D g = (Graphics2D) raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // Gentle turquoise ocean ripple tucked under the left edge of the sand
        double waveShift = Math.sin(time * 2.1) * 3.0;
        g.setColor(new Color(118, 198, 224, 175));
        g.fill(new Ellipse2D.Double(42 + waveShift, 158, 96, 22));
        g.setColor(new Color(236, 250, 255, 190));
        g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Arc2D.Double(48 + waveShift, 160, 56, 12, 195, 130, Arc2D.OPEN));

        // Warm golden sand patch
        g.setPaint(new GradientPaint(120, 148, new Color(248, 224, 162), 120, 180, new Color(230, 192, 120)));
        g.fill(new Ellipse2D.Double(54, 150, 140, 30));
        g.setColor(new Color(206, 165, 98, 140));
        g.setStroke(new BasicStroke(1.2f));
        g.draw(new Ellipse2D.Double(54, 150, 140, 30));

        // Cool umbrella shade cast onto the sand where the pet rests
        g.setColor(new Color(92, 118, 132, 72));
        g.fill(new Ellipse2D.Double(70, 154, 98, 18));

        // Tiny seashell accent on the sand
        g.setColor(new Color(255, 240, 228));
        g.fill(new Ellipse2D.Double(62, 165, 8, 6));
        g.setColor(new Color(212, 146, 126));
        g.draw(new Ellipse2D.Double(62, 165, 8, 6));

        // Wooden umbrella pole planted on the right, leaning slightly over the pet
        g.setColor(new Color(142, 92, 52));
        g.setStroke(new BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(156, 160, 130, 62));

        // Striped beach umbrella canopy overhead (tilted gently)
        Graphics2D u = (Graphics2D) g.create();
        u.translate(128, 66);
        u.rotate(-0.18 + Math.sin(time * 1.4) * 0.015);
        // Canopy base dome (coral red)
        u.setColor(new Color(224, 86, 72));
        u.fill(new Arc2D.Double(-56, -14, 112, 54, 0, 180, Arc2D.CHORD));
        // Cream-white alternating stripes
        u.setColor(new Color(255, 248, 236));
        u.fill(new Arc2D.Double(-34, -14, 68, 54, 0, 180, Arc2D.CHORD));
        u.setColor(new Color(224, 86, 72));
        u.fill(new Arc2D.Double(-14, -14, 28, 54, 0, 180, Arc2D.CHORD));
        // Soft underside rim & outline
        u.setColor(new Color(164, 58, 48));
        u.setStroke(new BasicStroke(1.5f));
        u.draw(new Arc2D.Double(-56, -14, 112, 54, 0, 180, Arc2D.CHORD));
        // Scalloped trim dots along umbrella edge
        u.setColor(new Color(252, 214, 112));
        u.fill(new Ellipse2D.Double(-4, -18, 8, 8));
        u.dispose();

        g.dispose();
    }

    private static void paintStoveGlow(Graphics2D raw, double time) {
        Graphics2D g = (Graphics2D) raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        float pulse = (float) (0.85 + 0.15 * Math.sin(time * 6.5));
        float r = 68f * pulse;
        g.setPaint(new RadialGradientPaint(156f, 152f, r,
                new float[]{0f, 0.5f, 1f},
                new Color[]{
                        new Color(255, 168, 72, Math.round(130 * pulse)),
                        new Color(248, 120, 48, Math.round(62 * pulse)),
                        new Color(248, 120, 48, 0)
                }));
        g.fill(new Ellipse2D.Double(156 - r, 152 - r, r * 2, r * 2));
        g.dispose();
    }

    private static void paintStoveFront(Graphics2D raw, double time) {
        Graphics2D g = (Graphics2D) raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int sx = 162, sy = 152;
        // Ground shadow under stove
        g.setColor(new Color(45, 36, 30, 68));
        g.fill(new Ellipse2D.Double(sx - 24, sy + 18, 48, 10));

        // Short iron chimney pipe
        g.setColor(new Color(64, 62, 66));
        g.fillRoundRect(sx - 5, sy - 34, 10, 18, 3, 3);
        g.setColor(new Color(42, 40, 44));
        g.fillRoundRect(sx - 7, sy - 36, 14, 4, 2, 2);

        // Cast-iron legs
        g.setColor(new Color(48, 46, 50));
        g.fillRoundRect(sx - 16, sy + 14, 5, 8, 2, 2);
        g.fillRoundRect(sx + 11, sy + 14, 5, 8, 2, 2);

        // Cozy rounded stove body
        g.setPaint(new GradientPaint(sx - 20, sy - 18, new Color(86, 82, 88), sx + 20, sy + 16, new Color(52, 48, 54)));
        g.fillRoundRect(sx - 20, sy - 18, 40, 35, 12, 12);
        g.setColor(new Color(38, 34, 38));
        g.setStroke(new BasicStroke(1.5f));
        g.drawRoundRect(sx - 20, sy - 18, 40, 35, 12, 12);

        // Warm stove top rim
        g.setColor(new Color(108, 98, 96));
        g.fillRoundRect(sx - 22, sy - 20, 44, 5, 4, 4);

        // Glowing firebox window
        g.setColor(new Color(52, 22, 14));
        g.fillRoundRect(sx - 13, sy - 9, 26, 20, 8, 8);

        // Flickering layered flames inside the firebox
        double f1 = Math.sin(time * 11.0) * 2.2;
        double f2 = Math.cos(time * 14.5) * 1.8;
        Path2D outerFlame = new Path2D.Double();
        outerFlame.moveTo(sx - 10, sy + 10);
        outerFlame.quadTo(sx - 9, sy - 3 + f1, sx - 2, sy - 7 + f2);
        outerFlame.quadTo(sx + 4, sy - 9 - f1, sx + 10, sy + 10);
        outerFlame.closePath();
        g.setColor(new Color(238, 88, 36));
        g.fill(outerFlame);

        Path2D innerFlame = new Path2D.Double();
        innerFlame.moveTo(sx - 6, sy + 10);
        innerFlame.quadTo(sx - 4, sy + 1 - f2, sx + 1, sy - 3 + f1);
        innerFlame.quadTo(sx + 6, sy + 2 + f2, sx + 6, sy + 10);
        innerFlame.closePath();
        g.setColor(new Color(255, 198, 66));
        g.fill(innerFlame);

        // Tiny iron grate bars across the firebox
        g.setColor(new Color(44, 38, 42, 200));
        g.setStroke(new BasicStroke(1.4f));
        g.drawLine(sx - 5, sy - 8, sx - 5, sy + 10);
        g.drawLine(sx + 5, sy - 8, sx + 5, sy + 10);

        // Rising warm embers floating gently above the stove
        for (int i = 0; i < 3; i++) {
            double phase = (time * 0.65 + i * 0.33) % 1.0;
            double ex = sx + Math.sin(time * 3.0 + i * 2.1) * 8.0 + (i - 1) * 5.0;
            double ey = sy - 22 - phase * 24.0;
            int alpha = (int) Math.round(220 * (1.0 - phase));
            g.setColor(new Color(255, 202, 92, Math.max(0, alpha)));
            g.fill(new Ellipse2D.Double(ex - 1.5, ey - 1.5, 3.0, 3.0));
        }
        g.dispose();
    }
}
