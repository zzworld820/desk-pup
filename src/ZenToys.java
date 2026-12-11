import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.util.*;
import java.util.List;
import javax.swing.*;

/** Calm, low-effort office-slack toy: electronic wooden fish. */
final class ZenToys {
    private static final String[] MERIT_LINES = {
            I18n.t("功德 +1"), "Bug -1", I18n.t("需求不改"), I18n.t("准点下班 +1"), I18n.t("心平气和"), I18n.t("咖啡续命 +1"), I18n.t("甲方满意 +1")
    };

    static void openWoodFish(Pup pet) {
        JDialog d = new JDialog(pet.frame, I18n.t("电子木鱼"), false);
        var panel = new WoodFishPanel(pet);
        var page = new JPanel(new BorderLayout());
        page.add(panel, BorderLayout.CENTER);

        var bar = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 6));
        JToggleButton auto = new JToggleButton(I18n.t("自动敲（挂机积德）"));
        auto.setFocusPainted(false);
        auto.addActionListener(e -> {
            panel.autoTap = auto.isSelected();
            auto.setBackground(panel.autoTap ? Cabin.MOSS : Cabin.LINEN);
            auto.setForeground(panel.autoTap ? Color.WHITE : Cabin.INK);
        });
        JLabel tip = new JLabel(I18n.t("点击木鱼或按空格键敲击"));
        tip.setForeground(Cabin.MUTED);
        bar.add(auto);
        bar.add(tip);
        page.add(bar, BorderLayout.SOUTH);

        d.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        d.setContentPane(Cabin.frame(I18n.t("电子木鱼 · 赛博积德"), page));
        d.getRootPane().registerKeyboardAction(e -> panel.tap(),
                KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.pack();
        d.setLocationRelativeTo(pet.frame);
        d.setVisible(true);
    }

    private static final class WoodFishPanel extends JPanel {
        private record Floating(String text, double born, double x) {}
        private final Pup pet;
        private final Dog dog;
        private final Random rng = new Random();
        private final long started = System.nanoTime();
        private final List<Floating> floaters = new ArrayList<>();
        private int count;
        private double lastTap = -10, lastAuto = 0;
        boolean autoTap;
        private final javax.swing.Timer clock = new javax.swing.Timer(30, e -> tick());

        WoodFishPanel(Pup pet) {
            this.pet = pet;
            this.dog = new Dog(pet.pack);
            this.count = pet.num("meritCount", 0);
            setPreferredSize(new Dimension(420, 260));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) tap();
                }
            });
        }

        private double seconds() { return (System.nanoTime() - started) / 1e9; }

        void tap() {
            double now = seconds();
            lastTap = now;
            count++;
            pet.data.setProperty("meritCount", String.valueOf(count));
            if (count % 10 == 0) pet.save();
            String msg = MERIT_LINES[rng.nextInt(MERIT_LINES.length)];
            floaters.add(new Floating(msg, now, Math.max(getWidth(), 420) * 0.58 + (rng.nextDouble() - 0.5) * 44));
            SoundEffects.play(SoundEffects.Clip.WOOD_FISH);
            repaint();
        }

        private void tick() {
            double now = seconds();
            floaters.removeIf(f -> now - f.born > 1.0);
            if (autoTap && now - lastAuto >= 1.1) {
                lastAuto = now;
                tap();
            } else {
                repaint();
            }
        }

        @Override public void addNotify() { super.addNotify(); clock.start(); }
        @Override public void removeNotify() { clock.stop(); pet.save(); super.removeNotify(); }

        @Override protected void paintComponent(Graphics raw) {
            super.paintComponent(raw);
            Graphics2D g = (Graphics2D) raw.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            double now = seconds();

            g.setColor(Cabin.PAPER);
            g.fillRect(0, 0, w, h);

            g.setColor(Cabin.INK);
            g.setFont(Cabin.font(Font.BOLD, 16f));
            g.drawString(I18n.t("累计功德：") + count, 16, 28);

            // Little pet watching peacefully on the left
            Graphics2D pup = (Graphics2D) g.create();
            pup.translate(16, h - 115);
            pup.scale(0.65, 0.65);
            dog.draw(pup, (now - lastTap < 0.4) ? Action.HOP : Action.NAP, now, 1);
            pup.dispose();

            // Cushion & wooden fish
            int cx = (int) (w * 0.58), cy = (int) (h * 0.62);
            double age = now - lastTap;
            double bounce = age >= 0 && age < 0.25 ? Math.sin(Math.PI * age / 0.25) : 0;

            if (age >= 0 && age < 0.65) {
                double r = 45 + age * 95;
                int a = Math.max(0, (int) (180 * (1 - age / 0.65)));
                g.setColor(new Color(196, 152, 74, a));
                g.setStroke(new BasicStroke(2f));
                g.draw(new Ellipse2D.Double(cx - r, cy - r * 0.65, r * 2, r * 1.3));
            }

            // Red-brown cushion
            g.setColor(new Color(146, 72, 54));
            g.fillOval(cx - 64, cy + 22, 128, 28);
            g.setColor(new Color(118, 52, 38));
            g.drawOval(cx - 64, cy + 22, 128, 28);

            // Wooden fish body
            Graphics2D fish = (Graphics2D) g.create();
            fish.translate(cx, cy);
            fish.scale(1.0 + bounce * 0.08, 1.0 - bounce * 0.12);
            fish.setColor(new Color(164, 108, 62));
            fish.fillOval(-54, -36, 108, 72);
            fish.setColor(new Color(192, 134, 82));
            fish.fillOval(-42, -28, 68, 36);
            fish.setColor(new Color(92, 56, 32));
            fish.setStroke(new BasicStroke(2.2f));
            fish.drawOval(-54, -36, 108, 72);
            // Slit mouth
            fish.setColor(new Color(62, 36, 20));
            fish.fillRoundRect(-8, -2, 62, 10, 8, 8);
            fish.fillOval(-16, -6, 16, 16);
            fish.dispose();

            // Mallet swing: pivot at the handle end on the right, round padded head at the left strikes the top of the fish
            double swing = 0.0;
            if (age >= 0 && age < 0.24) {
                swing = age < 0.08 ? (age / 0.08) : Math.max(0.0, 1.0 - (age - 0.08) / 0.16);
            }
            Graphics2D mallet = (Graphics2D) g.create();
            mallet.translate(cx + 86, cy - 20);
            // Positive angle raises the left head up; swinging toward -0.22 brings the round head down onto the fish top
            mallet.rotate(0.42 - swing * 0.64);
            // Wooden handle extending from pivot (0,0) toward left head (-70,0)
            mallet.setColor(new Color(116, 74, 42));
            mallet.fillRoundRect(-70, -4, 72, 8, 6, 6);
            mallet.setColor(new Color(88, 54, 30));
            mallet.setStroke(new BasicStroke(1.3f));
            mallet.drawRoundRect(-70, -4, 72, 8, 6, 6);
            // Round padded striker head at the left tip (-73, 0)
            mallet.setColor(new Color(230, 206, 158));
            mallet.fillOval(-86, -13, 26, 26);
            mallet.setColor(new Color(246, 232, 200));
            mallet.fillOval(-82, -10, 10, 8);
            mallet.setColor(Cabin.INK);
            mallet.setStroke(new BasicStroke(1.6f));
            mallet.drawOval(-86, -13, 26, 26);
            mallet.dispose();

            // Floating merit labels
            g.setFont(Cabin.font(Font.BOLD, 16f));
            FontMetrics fm = g.getFontMetrics();
            for (Floating f : floaters) {
                double fa = now - f.born;
                int a = Math.max(0, Math.min(255, (int) (255 * (1 - fa))));
                g.setColor(new Color(Cabin.MOSS.getRed(), Cabin.MOSS.getGreen(), Cabin.MOSS.getBlue(), a));
                g.drawString(f.text, (int) f.x - fm.stringWidth(f.text) / 2, (int) (cy - 48 - fa * 46));
            }
            g.dispose();
        }
    }
}
