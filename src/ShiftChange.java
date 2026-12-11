import java.awt.*;
import java.awt.geom.*;

/** Smooth desktop handoff animation when switching which owned pet is on duty. */
final class ShiftChange {
    private static final double EXIT_END = 0.85;
    private static final double SWAP_END = 1.15;
    private static final double TOTAL = 2.25;

    private Dog outgoing;
    private Dog incoming;
    private String incomingName = "";
    private long startedAt;
    private boolean swappedSpeech;
    private boolean active;

    boolean active(long now) {
        if (!active) return false;
        if ((now - startedAt) / 1e9 >= TOTAL) {
            active = false;
            outgoing = null;
            incoming = null;
            return false;
        }
        return true;
    }

    void start(Pup pet, Dog fromDog, Dog toDog, String toName, long now) {
        this.outgoing = fromDog;
        this.incoming = toDog;
        this.incomingName = toName == null ? I18n.t("新伙伴") : toName;
        this.startedAt = now;
        this.swappedSpeech = false;
        this.active = true;
        pet.speech = I18n.t("我先回小窝歇会，换") + this.incomingName + I18n.t("来值班！");
        pet.speechUntil = System.currentTimeMillis() + 1400;
        pet.last = I18n.t("换班中");
        SoundEffects.play(SoundEffects.Clip.CLAP);
    }

    void step(Pup pet, long now) {
        if (!active(now)) return;
        double t = (now - startedAt) / 1e9;
        if (!swappedSpeech && t >= SWAP_END - 0.05) {
            swappedSpeech = true;
            pet.speech = incomingName + I18n.t(" 上班打卡！接下来换我陪你~");
            pet.speechUntil = System.currentTimeMillis() + 3600;
            pet.last = I18n.t("上岗值班");
            SoundEffects.play(SoundEffects.Clip.CHIME);
        }
    }

    void paint(Graphics2D raw, long now, double elapsed, FestivalTheme festival) {
        double t = Math.max(0, (now - startedAt) / 1e9);
        Graphics2D g = (Graphics2D) raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        if (t < EXIT_END && outgoing != null) {
            double u = t / EXIT_END;
            double eased = u * u * (3 - 2 * u);
            double dx = eased * 92;
            double hop = Math.abs(Math.sin(u * Math.PI * 3.5)) * 7.5;
            float alpha = (float) Math.max(0.0, Math.min(1.0, 1.0 - Math.max(0, (u - 0.62) / 0.38)));

            // Cute pawprint trail behind outgoing pet
            paintPawTrail(g, 76, 130, dx, alpha * 0.65f, true);

            Graphics2D body = (Graphics2D) g.create();
            body.setComposite(AlphaComposite.SrcOver.derive(alpha));
            body.translate(dx, -hop);
            outgoing.draw(body, Action.WALK, elapsed * 1.4, 1, null, null, festival);
            body.dispose();
        } else if (t < SWAP_END) {
            double u = (t - EXIT_END) / (SWAP_END - EXIT_END);
            paintSwapSparkles(g, 80, 96, u, festival);
        } else if (incoming != null) {
            double u = Math.min(1.0, (t - SWAP_END) / (TOTAL - SWAP_END));
            double enter = Math.min(1.0, u / 0.72);
            double eased = 1.0 - Math.pow(1.0 - enter, 3);
            double dx = -92 * (1.0 - eased);
            double hop = enter < 1.0
                    ? Math.abs(Math.sin(enter * Math.PI * 3.0)) * 8.5
                    : Math.sin((u - 0.72) / 0.28 * Math.PI) * 10.0;
            float alpha = (float) Math.min(1.0, enter * 2.4);

            paintPawTrail(g, 84, 130, dx, (float) ((1.0 - enter) * 0.65), false);

            Graphics2D body = (Graphics2D) g.create();
            body.setComposite(AlphaComposite.SrcOver.derive(alpha));
            body.translate(dx, -hop);
            Action pose = enter < 0.96 ? Action.WALK : Action.GREET;
            incoming.draw(body, pose, elapsed * 1.35, -1, null, null, festival);
            body.dispose();

            if (u >= 0.68) {
                double burst = (u - 0.68) / 0.32;
                paintArrivalSparkles(g, 80, 56, burst, festival);
            }
        }
        g.dispose();
    }

    private static void paintPawTrail(Graphics2D g, double baseX, double baseY, double dx, float alpha, boolean toRight) {
        if (alpha <= 0.02f) return;
        Color tint = Cabin.isChristmas() ? Christmas.GOLD : Cabin.MOSS;
        for (int i = 0; i < 3; i++) {
            double px = baseX + dx + (toRight ? -(22 + i * 18) : (22 + i * 18));
            double py = baseY + (i % 2 == 0 ? 0 : -4);
            float a = alpha * (1f - i * 0.28f);
            if (a <= 0.02f) continue;
            g.setColor(new Color(tint.getRed(), tint.getGreen(), tint.getBlue(), (int) (a * 170)));
            g.fill(new Ellipse2D.Double(px - 3.5, py - 2.5, 7, 5));
            g.fill(new Ellipse2D.Double(px - 5, py - 6, 2.6, 2.6));
            g.fill(new Ellipse2D.Double(px - 1, py - 7, 2.6, 2.6));
            g.fill(new Ellipse2D.Double(px + 2.8, py - 5.5, 2.6, 2.6));
        }
    }

    private static void paintSwapSparkles(Graphics2D g, double cx, double cy, double u, FestivalTheme festival) {
        double radius = 12 + u * 26;
        int ringAlpha = (int) ((1.0 - u) * 180);
        Color accent = festival == FestivalTheme.CHRISTMAS ? Christmas.GOLD : Cabin.MOSS;
        g.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), Math.max(0, ringAlpha)));
        g.setStroke(new BasicStroke(2.2f));
        g.draw(new Ellipse2D.Double(cx - radius, cy - radius, radius * 2, radius * 2));

        // Floating golden sparkles + compact shift badge
        for (int i = 0; i < 6; i++) {
            double angle = i * Math.PI / 3.0 + u * 1.4;
            double sx = cx + Math.cos(angle) * (10 + u * 24);
            double sy = cy + Math.sin(angle) * (8 + u * 18);
            double r = 3.2 * (1.0 - u * 0.5);
            g.setColor(new Color(248, 206, 98, Math.max(0, (int) ((1.0 - u * 0.6) * 235))));
            g.fill(new Ellipse2D.Double(sx - r, sy - r, r * 2, r * 2));
        }

        float pillAlpha = (float) Math.sin(u * Math.PI);
        if (pillAlpha > 0.08f) {
            g.setComposite(AlphaComposite.SrcOver.derive(pillAlpha));
            g.setColor(Cabin.paper());
            g.fill(new RoundRectangle2D.Double(cx - 32, cy - 12, 64, 24, 14, 14));
            g.setColor(festival == FestivalTheme.CHRISTMAS ? Christmas.CRIMSON : Cabin.MOSS);
            g.setStroke(new BasicStroke(1.4f));
            g.draw(new RoundRectangle2D.Double(cx - 32, cy - 12, 64, 24, 14, 14));
            g.setFont(Cabin.font(Font.BOLD, 12f));
            FontMetrics fm = g.getFontMetrics();
            String label = I18n.t("换班中");
            g.drawString(label, (float) (cx - fm.stringWidth(label) / 2.0), (float) (cy + fm.getAscent() / 2.0 - 1.5));
        }
    }

    private static void paintArrivalSparkles(Graphics2D g, double cx, double cy, double u, FestivalTheme festival) {
        int alpha = Math.max(0, (int) ((1.0 - u) * 220));
        Color c1 = festival == FestivalTheme.CHRISTMAS ? Christmas.CRIMSON : new Color(238, 122, 114);
        Color c2 = Christmas.GOLD;
        for (int i = 0; i < 5; i++) {
            double angle = -Math.PI * 0.85 + i * (Math.PI * 0.7 / 4.0);
            double dist = 14 + u * 22;
            double sx = cx + Math.cos(angle) * dist;
            double sy = cy + Math.sin(angle) * dist - u * 8;
            Color c = (i % 2 == 0) ? c2 : c1;
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha));
            double r = 3.0 * (1.0 - u * 0.4);
            g.fill(new Ellipse2D.Double(sx - r, sy - r, r * 2, r * 2));
        }
    }
}
