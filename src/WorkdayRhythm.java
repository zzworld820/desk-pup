import java.awt.*;
import java.time.*;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Office-worker daily rhythm: off-work countdown and periodic stretch/hydration reminders. */
final class WorkdayRhythm {
    private static final String KEY_OFF_WORK = "offWorkTime";
    private static final String KEY_HYDRATE = "hydrateMinutes";

    private LocalDate lastTenMinDay;
    private LocalDate lastOffWorkDay;
    private int activeSeconds;

    static LocalTime offWorkTime(Pup pet) {
        String raw = pet.data.getProperty(KEY_OFF_WORK, "18:00").strip();
        if (raw.isEmpty() || raw.equalsIgnoreCase("off")) return null;
        try { return LocalTime.parse(raw); }
        catch (DateTimeParseException ignored) { return LocalTime.of(18, 0); }
    }

    static int hydrateMinutes(Pup pet) {
        try { return Math.max(0, Math.min(240, Integer.parseInt(pet.data.getProperty(KEY_HYDRATE, "50")))); }
        catch (NumberFormatException ignored) { return 50; }
    }

    static String countdownText(Pup pet, LocalTime now) {
        LocalTime target = offWorkTime(pet);
        if (target == null) return I18n.t("下班提醒已关闭");
        long mins = ChronoUnit.MINUTES.between(now.withSecond(0).withNano(0), target);
        if (mins > 0 && mins <= 180) {
            long h = mins / 60, m = mins % 60;
            return h > 0 ? I18n.t("距下班 ") + h + I18n.t(" 小时 ") + m + I18n.t(" 分") : I18n.t("距下班 ") + m + I18n.t(" 分钟！");
        }
        if (mins <= 0 && mins >= -120) return I18n.t("已到下班时间，辛苦啦！");
        return I18n.t("下班时间 ") + target;
    }

    /** Called once per second from Pup.tick(). Returns true if a rhythm reminder took the stage. */
    boolean second(Pup pet, LocalDate today, LocalTime now, boolean ownerActive, boolean busyScene) {
        if (ownerActive) activeSeconds++;
        if (busyScene || pet.upgrading) return false;

        LocalTime target = offWorkTime(pet);
        if (target != null) {
            long mins = ChronoUnit.MINUTES.between(now.withSecond(0).withNano(0), target);
            if (mins > 0 && mins <= 10 && !today.equals(lastTenMinDay)) {
                lastTenMinDay = today;
                pet.act(Action.HOP, I18n.t("还有 ") + mins + I18n.t(" 分钟下班！准备收拾东西啦！"), 8);
                SoundEffects.play(SoundEffects.Clip.CHIME);
                return true;
            }
            if (mins <= 0 && mins >= -5 && !today.equals(lastOffWorkDay)) {
                lastOffWorkDay = today;
                pet.act(Action.VICTORY_BALL, I18n.t("下班时间到！今天辛苦了，快溜吧！"), 10);
                SoundEffects.play(SoundEffects.Clip.CHIME);
                return true;
            }
        }

        int interval = hydrateMinutes(pet);
        if (interval > 0 && activeSeconds >= interval * 60) {
            activeSeconds = 0;
            pet.act(Action.STRETCH, I18n.t("坐了 ") + interval + I18n.t(" 分钟啦，喝口水伸个懒腰吧！"), 8);
            SoundEffects.play(SoundEffects.Clip.CHIME);
            return true;
        }
        return false;
    }

    static void configure(Pup pet) {
        JDialog d = new JDialog(pet.frame, I18n.t("工位作息提醒"), true);
        JPanel body = new JPanel(new GridBagLayout());
        body.setBorder(new EmptyBorder(14, 18, 14, 18));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 4, 5, 8);
        c.anchor = GridBagConstraints.WEST;

        LocalTime current = offWorkTime(pet);
        JCheckBox offToggle = new JCheckBox(I18n.t("开启下班倒计时"), current != null);
        JTextField timeField = new JTextField(current != null ? current.toString() : "18:00", 8);
        timeField.setEnabled(current != null);
        offToggle.addActionListener(e -> timeField.setEnabled(offToggle.isSelected()));

        int interval = hydrateMinutes(pet);
        JCheckBox hydrateToggle = new JCheckBox(I18n.t("久坐喝水 / 伸懒腰提醒"), interval > 0);
        JSpinner minutesSpinner = new JSpinner(new SpinnerNumberModel(interval > 0 ? interval : 50, 10, 180, 5));
        minutesSpinner.setEnabled(interval > 0);
        hydrateToggle.addActionListener(e -> minutesSpinner.setEnabled(hydrateToggle.isSelected()));

        c.gridx = 0; c.gridy = 0; body.add(offToggle, c);
        c.gridx = 1; body.add(timeField, c);
        c.gridx = 0; c.gridy = 1; body.add(hydrateToggle, c);
        JPanel minRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        minRow.setOpaque(false);
        minRow.add(minutesSpinner);
        minRow.add(new JLabel(I18n.t("分钟")));
        c.gridx = 1; body.add(minRow, c);

        JLabel status = new JLabel(countdownText(pet, LocalTime.now()));
        status.setForeground(Cabin.MUTED);
        c.gridx = 0; c.gridy = 2; c.gridwidth = 2;
        body.add(status, c);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton cancel = new JButton(I18n.t("取消"));
        JButton save = new JButton(I18n.t("保存"));
        cancel.addActionListener(e -> d.dispose());
        save.addActionListener(e -> {
            if (offToggle.isSelected()) {
                try {
                    LocalTime parsed = LocalTime.parse(timeField.getText().strip());
                    pet.data.setProperty(KEY_OFF_WORK, parsed.toString());
                } catch (DateTimeParseException invalid) {
                    Cabin.notice(d, I18n.t("时间格式不对"), I18n.t("请使用 24 小时制格式，例如 18:00 或 17:30。"));
                    return;
                }
            } else {
                pet.data.setProperty(KEY_OFF_WORK, "off");
            }
            pet.data.setProperty(KEY_HYDRATE, hydrateToggle.isSelected() ? String.valueOf(minutesSpinner.getValue()) : "0");
            pet.save();
            pet.say(I18n.t("作息提醒记好啦：") + countdownText(pet, LocalTime.now()));
            d.dispose();
        });
        actions.add(cancel);
        actions.add(save);
        c.gridy = 3; c.anchor = GridBagConstraints.EAST;
        body.add(actions, c);

        d.setContentPane(Cabin.frame(I18n.t("工位作息提醒"), body));
        save.setBackground(Cabin.MOSS);
        save.setForeground(Color.WHITE);
        d.getRootPane().setDefaultButton(save);
        d.pack();
        d.setLocationRelativeTo(pet.frame);
        d.setVisible(true);
    }
}
