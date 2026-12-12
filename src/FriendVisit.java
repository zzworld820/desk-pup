import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import javax.swing.*;

/**
 * Friend-only door-knock & greeting choreography:
 * 1. Outbound: our pet trots off-screen to knock on a confirmed friend's door, leaves a cozy cabin note, and trots back.
 * 2. Inbound: the friend's pet appears next to ours in a non-focus-stealing translucent overlay, knocks ("tok-tok"), waves, and trots home.
 */
final class FriendVisit {
    static final long COOLDOWN_MS = 15_000L;
    private static final double OUT_EXIT_END = 0.95;
    private static final double OUT_AWAY_END = 3.55;
    private static final double OUT_TOTAL = 4.65;

    private static final double IN_ENTER_END = 0.85;
    private static final double IN_STAY_END = 5.25;
    private static final double IN_TOTAL = 6.15;

    private static final Map<UUID, Long> SENT_AT = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> RECEIVED_AT = new ConcurrentHashMap<>();
    private static JWindow activeVisitorWindow;
    private static javax.swing.Timer activeVisitorTimer;

    private String targetFriendName = "";
    private long outboundStartNano;
    private boolean outboundReturnedSpeech;
    private boolean outboundActive;

    static int cooldownSeconds(UUID friendId) {
        if (friendId == null) return 0;
        Long at = SENT_AT.get(friendId);
        if (at == null) return 0;
        long rem = COOLDOWN_MS - (System.currentTimeMillis() - at);
        return rem <= 0 ? 0 : (int) Math.ceil(rem / 1000.0);
    }

    /** Sends a friend-only knock over LAN and/or Cloud and starts our pet's outbound visit trip. */
    static boolean sendKnock(Pup pet, UUID friendId, String friendName, boolean friendOnline) {
        if (pet == null || friendId == null || pet.services == null || pet.services.network == null) return false;
        PetNetwork net = pet.services.network;
        LanDirectory social = net.social;
        if (social == null || !social.friend(friendId) || social.blocked(friendId)) {
            pet.say(I18n.t("只有成为好友后才能上门敲门打招呼哦。"));
            return false;
        }
        if (!friendOnline) {
            pet.say(I18n.tf("%s 当前不在工位，先写封信留给它吧～", friendName));
            return false;
        }
        int cd = cooldownSeconds(friendId);
        if (cd > 0) {
            pet.say(I18n.tf("刚去敲过门啦，歇 %d 秒再去串门吧～", cd));
            return false;
        }
        if (pet.shiftChange.active(System.nanoTime()) || pet.friendVisit.outboundActive(System.nanoTime())) {
            pet.say(I18n.t("正在路上呢，等我回来再去下一家！"));
            return false;
        }

        SENT_AT.put(friendId, System.currentTimeMillis());
        boolean lanSent = social.knockFriend(friendId);
        CloudService cloud = pet.services.cloud;
        boolean cloudSent = false;
        if (cloud != null && cloud.enabled()) {
            cloud.notifyFriendActionAsync(friendId, "knock");
            cloudSent = true;
        }
        if (!lanSent && !cloudSent) {
            SENT_AT.remove(friendId);
            pet.say(I18n.t("当前没有可用的局域网或云端通道。"));
            return false;
        }

        if (pet.longActivity != null && pet.longActivity.active()) {
            pet.longActivity.interrupt(pet, false);
        }
        pet.friendVisit.startOutbound(pet, friendName, System.nanoTime());
        return true;
    }

    boolean outboundActive(long now) {
        if (!outboundActive) return false;
        if ((now - outboundStartNano) / 1e9 >= OUT_TOTAL) {
            outboundActive = false;
            return false;
        }
        return true;
    }

    void startOutbound(Pup pet, String friendName, long now) {
        this.targetFriendName = (friendName == null || friendName.isBlank()) ? I18n.t("好友") : friendName;
        this.outboundStartNano = now;
        this.outboundReturnedSpeech = false;
        this.outboundActive = true;
        pet.speech = I18n.tf("我去敲敲 %s 的门，打个招呼就回来～", this.targetFriendName);
        pet.speechUntil = System.currentTimeMillis() + 2600;
        pet.last = I18n.t("出门串门");
        SoundEffects.play(SoundEffects.Clip.POP);
    }

    void stepOutbound(Pup pet, long now) {
        if (!outboundActive(now)) return;
        double t = (now - outboundStartNano) / 1e9;
        if (!outboundReturnedSpeech && t >= OUT_AWAY_END) {
            outboundReturnedSpeech = true;
            pet.mood = Math.min(100, pet.mood + 2);
            pet.speech = I18n.tf("咚咚！跟 %s 打过招呼回来啦！", targetFriendName);
            pet.speechUntil = System.currentTimeMillis() + 4200;
            pet.last = I18n.t("串门归来");
            SoundEffects.play(SoundEffects.Clip.CHIME);
        }
    }

    void paintOutbound(Graphics2D raw, Dog dog, long now, double elapsed, FestivalTheme festival) {
        double t = Math.max(0, (now - outboundStartNano) / 1e9);
        Graphics2D g = (Graphics2D) raw.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        if (t < OUT_EXIT_END) {
            double u = t / OUT_EXIT_END;
            double eased = u * u * (3 - 2 * u);
            double dx = eased * 96;
            double hop = Math.abs(Math.sin(u * Math.PI * 3.5)) * 8.0;
            float alpha = (float) Math.max(0.0, Math.min(1.0, 1.0 - Math.max(0, (u - 0.60) / 0.40)));
            paintPawPrints(g, 76, 130, dx, alpha * 0.7f, true);
            Graphics2D body = (Graphics2D) g.create();
            body.setComposite(AlphaComposite.SrcOver.derive(alpha));
            body.translate(dx, -hop);
            dog.draw(body, Action.WALK, elapsed * 1.45, 1, null, null, festival);
            body.dispose();
        } else if (t < OUT_AWAY_END) {
            double u = (t - OUT_EXIT_END) / (OUT_AWAY_END - OUT_EXIT_END);
            paintDoorSign(g, 80, 96, u, festival, I18n.tf("去 %s 家敲门中…", targetFriendName));
        } else {
            double u = Math.min(1.0, (t - OUT_AWAY_END) / (OUT_TOTAL - OUT_AWAY_END));
            double enter = Math.min(1.0, u / 0.72);
            double eased = 1.0 - Math.pow(1.0 - enter, 3);
            double dx = 96 * (1.0 - eased);
            double hop = enter < 1.0
                    ? Math.abs(Math.sin(enter * Math.PI * 3.0)) * 8.5
                    : Math.sin((u - 0.72) / 0.28 * Math.PI) * 9.0;
            float alpha = (float) Math.min(1.0, enter * 2.4);
            paintPawPrints(g, 80, 130, dx, (float) ((1.0 - enter) * 0.65), false);
            Graphics2D body = (Graphics2D) g.create();
            body.setComposite(AlphaComposite.SrcOver.derive(alpha));
            body.translate(dx, -hop);
            dog.draw(body, enter < 0.94 ? Action.WALK : Action.GREET, elapsed * 1.38, -1, null, null, festival);
            body.dispose();
        }
        g.dispose();
    }

    private static void paintPawPrints(Graphics2D g, double baseX, double baseY, double dx, float alpha, boolean toRight) {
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

    private static void paintDoorSign(Graphics2D g, double cx, double cy, double u, FestivalTheme festival, String text) {
        double bob = Math.sin(u * Math.PI * 3.0) * 3.0;
        g.setFont(Cabin.font(Font.BOLD, 11.5f));
        FontMetrics fm = g.getFontMetrics();
        int w = Math.max(96, Math.min(152, fm.stringWidth(text) + 22));
        int h = 26;
        double x = cx - w / 2.0;
        double y = cy - h / 2.0 + bob;

        // Little wooden hanger string
        Color border = festival == FestivalTheme.CHRISTMAS ? Christmas.CRIMSON : Cabin.MOSS;
        g.setColor(border);
        g.setStroke(new BasicStroke(1.3f));
        g.draw(new Line2D.Double(cx - 12, y, cx, y - 9));
        g.draw(new Line2D.Double(cx + 12, y, cx, y - 9));
        g.fill(new Ellipse2D.Double(cx - 2.2, y - 11, 4.4, 4.4));

        g.setColor(Cabin.paper());
        g.fill(new RoundRectangle2D.Double(x, y, w, h, 13, 13));
        g.setColor(border);
        g.draw(new RoundRectangle2D.Double(x, y, w, h, 13, 13));

        String clipped = clipText(text, fm, w - 14);
        g.setColor(Cabin.INK);
        g.drawString(clipped, (float) (cx - fm.stringWidth(clipped) / 2.0), (float) (y + (h + fm.getAscent() - fm.getDescent()) / 2.0));
    }

    /** Displays an incoming friend's pet knocking & waving right beside our pet. */
    static void receiveVisit(Pup hostPet, PetNetwork.Profile visitor) {
        if (hostPet == null || visitor == null || hostPet.frame == null || !hostPet.frame.isDisplayable()) return;
        if (GraphicsEnvironment.isHeadless()) return;
        long nowMs = System.currentTimeMillis();
        Long prev = RECEIVED_AT.put(visitor.id(), nowMs);
        if (prev != null && nowMs - prev < 8_000L) {
            return; // Deduplicate simultaneous LAN + Cloud knock delivery
        }

        closeActiveVisitor();

        String visitorName = (visitor.name() == null || visitor.name().isBlank()) ? I18n.t("好友小狗") : visitor.name();
        SoundEffects.play(SoundEffects.Clip.KNOCK);
        hostPet.mood = Math.min(100, hostPet.mood + 2);
        hostPet.act(Action.GREET, I18n.tf("哇，%s 来敲门串门啦！", visitorName), 5);

        // Prepare visitor Dog or Petdex thumbnail renderer
        String art = visitor.art() == null ? "terrier" : visitor.art();
        Dog visitorDog = null;
        final BufferedImage[] petdexImg = {null};
        if (art.startsWith("petdex:")) {
            String slug = art.substring("petdex:".length());
            petdexImg[0] = PetdexArt.peekCachedThumbnail(slug);
            if (petdexImg[0] == null) {
                PetNetwork.background("petdex-visitor-" + slug, () -> {
                    BufferedImage loaded = PetdexArt.loadThumbnailBySlug(slug);
                    if (loaded != null) {
                        SwingUtilities.invokeLater(() -> {
                            petdexImg[0] = loaded;
                            if (activeVisitorWindow != null) activeVisitorWindow.repaint();
                        });
                    }
                });
            }
        }
        try {
            Properties style = new Properties();
            style.setProperty("art", art.startsWith("petdex:") ? "terrier" : art);
            style.setProperty("coat", visitor.coat() != null && visitor.coat().matches("#[a-fA-F0-9]{6}") ? visitor.coat() : "#E6A154");
            style.setProperty("cream", visitor.cream() != null && visitor.cream().matches("#[a-fA-F0-9]{6}") ? visitor.cream() : "#FFF1D5");
            visitorDog = new Dog(style);
        } catch (RuntimeException fallback) {
            Properties def = new Properties();
            def.setProperty("art", "terrier");
            def.setProperty("coat", "#E6A154");
            def.setProperty("cream", "#FFF1D5");
            visitorDog = new Dog(def);
        }

        GraphicsConfiguration gc = hostPet.frame.getGraphicsConfiguration();
        if (gc == null) return;
        boolean translucent = gc.getDevice().isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT);

        int winW = 236, winH = 228;
        Rectangle hostBounds = hostPet.frame.getBounds();
        Rectangle screen = gc.getBounds();
        boolean placeLeft = (hostBounds.x + hostBounds.width + winW - 20 > screen.x + screen.width);
        int targetX = placeLeft
                ? Math.max(screen.x + 8, hostBounds.x - winW + 26)
                : Math.min(screen.x + screen.width - winW - 8, hostBounds.x + hostBounds.width - 26);
        int targetY = Math.max(screen.y + 12, Math.min(screen.y + screen.height - winH - 36,
                hostBounds.y + hostBounds.height - winH));

        JWindow win = new JWindow(hostPet.frame, gc);
        win.setFocusableWindowState(false);
        win.setAutoRequestFocus(false);
        win.setAlwaysOnTop(true);
        win.setSize(winW, winH);
        win.setLocation(targetX, targetY);
        if (translucent) {
            win.setBackground(new Color(0, 0, 0, 0));
        }

        final Dog drawDog = visitorDog;
        final long startNano = System.nanoTime();
        final String[] bubbleText = {I18n.tf("咚咚！%s 来打招呼啦～", visitorName)};
        final long[] heartBurstNano = {0L};

        JPanel stage = new JPanel() {
            private BufferedImage frame;
            @Override protected void paintComponent(Graphics raw) {
                if (!translucent) {
                    super.paintComponent(raw);
                    drawFrame((Graphics2D)raw.create());
                    return;
                }
                Graphics2D target=(Graphics2D)raw;
                int w=(int)Math.ceil(getWidth()*target.getTransform().getScaleX());
                int h=(int)Math.ceil(getHeight()*target.getTransform().getScaleY());
                if(w<=0 || h<=0)return;
                if(frame==null || frame.getWidth()!=w || frame.getHeight()!=h)
                    frame=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB_PRE);
                Graphics2D layer=frame.createGraphics();
                layer.setComposite(AlphaComposite.Clear);
                layer.fillRect(0,0,w,h);
                layer.setComposite(AlphaComposite.SrcOver);
                layer.scale(w/(double)getWidth(),h/(double)getHeight());
                drawFrame(layer);
                replaceVisitorFrame(target,frame,getWidth(),getHeight());
            }
            private void drawFrame(Graphics2D g) {
                double t = (System.nanoTime() - startNano) / 1e9;
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

                double slideProgress;
                if (t < IN_ENTER_END) {
                    double u = t / IN_ENTER_END;
                    slideProgress = 1.0 - Math.pow(1.0 - u, 3);
                } else if (t > IN_STAY_END) {
                    double u = Math.min(1.0, (t - IN_STAY_END) / (IN_TOTAL - IN_STAY_END));
                    slideProgress = 1.0 - u * u;
                } else {
                    slideProgress = 1.0;
                }

                float alpha = translucent ? (float) Math.max(0.05, Math.min(1.0, slideProgress * 1.25)) : 1.0f;
                double slideOffset = (1.0 - slideProgress) * (placeLeft ? -68 : 68);
                double hop = (t >= IN_ENTER_END && t <= IN_STAY_END)
                        ? Math.abs(Math.sin((t - IN_ENTER_END) * Math.PI * 2.4)) * 7.5
                        : Math.abs(Math.sin(t * Math.PI * 4.0)) * 5.0;

                if (!translucent) {
                    g.setColor(Cabin.paper());
                    g.fillRoundRect(0, 0, getWidth(), getHeight(), 22, 22);
                    g.setColor(Cabin.border());
                    g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 22, 22);
                }

                g.setComposite(AlphaComposite.SrcOver.derive(alpha));

                // Knock sound ripple rings during the first 1.2 seconds
                if (t < 1.25) {
                    double ku = t / 1.25;
                    int rAlpha = Math.max(0, (int) ((1.0 - ku) * 190));
                    Color ringColor = Cabin.isChristmas() ? Christmas.GOLD : Cabin.MOSS;
                    g.setColor(new Color(ringColor.getRed(), ringColor.getGreen(), ringColor.getBlue(), rAlpha));
                    g.setStroke(new BasicStroke(2.0f));
                    double rx = getWidth() / 2.0 + slideOffset;
                    double ry = 132;
                    for (int k = 0; k < 2; k++) {
                        double rad = 16 + ((ku + k * 0.25) % 1.0) * 38;
                        g.draw(new Ellipse2D.Double(rx - rad, ry - rad * 0.7, rad * 2, rad * 1.4));
                    }
                }

                // Speech bubble at top
                paintVisitorBubble(g, getWidth() / 2.0 + slideOffset * 0.5, 10, getWidth() - 16, bubbleText[0]);

                // Draw visiting friend's pet
                int petX = (getWidth() - Dog.DISPLAY_WIDTH) / 2 + (int) Math.round(slideOffset);
                int petY = 56 - (int) Math.round(hop);
                Graphics2D body = (Graphics2D) g.create();
                body.translate(petX, petY);
                if (petdexImg[0] != null) {
                    int dw = 118, dh = 118;
                    int ix = (Dog.DISPLAY_WIDTH - dw) / 2;
                    int iy = Dog.DISPLAY_HEIGHT - dh - 8;
                    if (!placeLeft) {
                        body.drawImage(petdexImg[0], ix + dw, iy, -dw, dh, null);
                    } else {
                        body.drawImage(petdexImg[0], ix, iy, dw, dh, null);
                    }
                } else {
                    int lookDir = placeLeft ? 1 : -1;
                    Action pose = (t < IN_ENTER_END || t > IN_STAY_END) ? Action.WALK : Action.GREET;
                    drawDog.draw(body, pose, t * 1.35, lookDir, null, null, Cabin.theme());
                }
                body.dispose();

                // Visitor cabin nameplate pill at bottom
                paintNameplate(g, getWidth() / 2.0 + slideOffset * 0.7, getHeight() - 28,
                        "🐾 " + visitorName);

                // Heart burst when user clicks the visiting pet to wave back
                if (heartBurstNano[0] > 0) {
                    double hu = (System.nanoTime() - heartBurstNano[0]) / 1e9;
                    if (hu < 1.1) {
                        paintHearts(g, getWidth() / 2.0, 96, hu);
                    }
                }
                g.dispose();
            }
        };
        stage.setOpaque(!translucent);
        stage.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        stage.setToolTipText(I18n.tf("点击回应 %s 的打招呼", visitorName));
        stage.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                heartBurstNano[0] = System.nanoTime();
                bubbleText[0] = I18n.tf("%s 开心摇了摇尾巴！", visitorName);
                SoundEffects.play(SoundEffects.Clip.CHIME);
                hostPet.say(I18n.tf("下次也去 %s 家串门玩！", visitorName));
                win.repaint();
            }
        });

        if(translucent){
            win.getRootPane().setOpaque(false);
            win.getRootPane().setDoubleBuffered(false);
            stage.setDoubleBuffered(false);
        }
        win.setContentPane(stage);
        activeVisitorWindow = win;
        win.setVisible(true);

        activeVisitorTimer = new javax.swing.Timer(35, e -> {
            double elapsed = (System.nanoTime() - startNano) / 1e9;
            if (elapsed >= IN_TOTAL || !hostPet.frame.isDisplayable()) {
                closeActiveVisitor();
            } else {
                win.repaint();
            }
        });
        activeVisitorTimer.start();
    }

    // Src replaces even fully transparent pixels from the previous position.
    static void replaceVisitorFrame(Graphics2D target,BufferedImage frame,int width,int height){
        Graphics2D out=(Graphics2D)target.create();
        out.setComposite(AlphaComposite.Src);
        out.drawImage(frame,0,0,width,height,null);
        out.dispose();
    }

    private static void closeActiveVisitor() {
        if (activeVisitorTimer != null) {
            activeVisitorTimer.stop();
            activeVisitorTimer = null;
        }
        if (activeVisitorWindow != null) {
            activeVisitorWindow.dispose();
            activeVisitorWindow = null;
        }
    }

    private static void paintVisitorBubble(Graphics2D g, double cx, double topY, int maxW, String text) {
        g.setFont(Cabin.font(Font.BOLD, 12f));
        FontMetrics fm = g.getFontMetrics();
        String shown = clipText(text, fm, maxW - 22);
        int bw = Math.max(108, Math.min(maxW, fm.stringWidth(shown) + 22));
        int bh = 30;
        double bx = cx - bw / 2.0;

        g.setColor(new Color(30, 42, 34, 28));
        g.fill(new RoundRectangle2D.Double(bx + 1, topY + 2, bw, bh, 15, 15));

        g.setColor(Cabin.paper());
        g.fill(new RoundRectangle2D.Double(bx, topY, bw, bh, 15, 15));
        Color border = Cabin.isChristmas() ? Christmas.CRIMSON : Cabin.MOSS;
        g.setColor(border);
        g.setStroke(new BasicStroke(1.5f));
        g.draw(new RoundRectangle2D.Double(bx, topY, bw, bh, 15, 15));

        g.setColor(Cabin.INK);
        g.drawString(shown, (float) (cx - fm.stringWidth(shown) / 2.0),
                (float) (topY + (bh + fm.getAscent() - fm.getDescent()) / 2.0));
    }

    private static void paintNameplate(Graphics2D g, double cx, double y, String label) {
        g.setFont(Cabin.font(Font.BOLD, 11.5f));
        FontMetrics fm = g.getFontMetrics();
        String shown = clipText(label, fm, 180);
        int w = fm.stringWidth(shown) + 18;
        int h = 22;
        double x = cx - w / 2.0;
        Color bg = Cabin.isChristmas() ? Christmas.PINE : Cabin.MOSS;
        g.setColor(bg);
        g.fill(new RoundRectangle2D.Double(x, y, w, h, 11, 11));
        g.setColor(Color.WHITE);
        g.drawString(shown, (float) (cx - fm.stringWidth(shown) / 2.0),
                (float) (y + (h + fm.getAscent() - fm.getDescent()) / 2.0));
    }

    private static void paintHearts(Graphics2D g, double cx, double cy, double u) {
        int alpha = Math.max(0, (int) ((1.0 - u) * 235));
        g.setColor(new Color(224, 86, 92, alpha));
        g.setFont(Cabin.font(Font.BOLD, 15f));
        for (int i = -1; i <= 1; i++) {
            double hx = cx + i * 22 + Math.sin(u * 5 + i) * 4;
            double hy = cy - u * 34 - Math.abs(i) * 5;
            g.drawString("♥", (float) hx, (float) hy);
        }
    }

    private static String clipText(String s, FontMetrics fm, int limitPx) {
        if (s == null) return "";
        if (fm.stringWidth(s) <= limitPx) return s;
        String ell = "…";
        int target = Math.max(10, limitPx - fm.stringWidth(ell));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            sb.append(s.charAt(i));
            if (fm.stringWidth(sb.toString()) > target) {
                sb.setLength(Math.max(0, sb.length() - 1));
                break;
            }
        }
        return sb + ell;
    }
}
