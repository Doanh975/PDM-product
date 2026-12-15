package ui;

import dao.QueryDao;
import db.TableData;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;

/** Month view of one employee's shifts, leave and public holidays. */
public class ShiftCalendar extends JPanel {

    private static final Color OUTSIDE = new Color(0xF9FAFB);
    private static final Color[] LEAVE = {new Color(0x5B21B6), new Color(0xEDE9FE)};
    private static final Color[] HOLIDAY = {new Color(0xBE123C), new Color(0xFFF1F2)};

    private record ShiftItem(String name, String start, String end, String status) {}

    private final JLabel title = new JLabel();
    private final JPanel grid = new JPanel(new GridLayout(0, 7, 4, 4));
    private final JPanel weekdays = new JPanel(new GridLayout(1, 7, 4, 0));
    private final Consumer<YearMonth> onNavigate;
    private YearMonth month = YearMonth.now();
    private LocalDate today = LocalDate.now();

    public ShiftCalendar(Consumer<YearMonth> onNavigate) {
        super(new BorderLayout(0, 8));
        this.onNavigate = onNavigate;
        setOpaque(false);

        title.setFont(title.getFont().deriveFont(Font.BOLD, title.getFont().getSize2D() + 1f));
        JButton prev = Theme.subtle("◀");
        JButton next = Theme.subtle("▶");
        JButton now = Theme.subtle("Today");
        prev.setToolTipText("Previous month");
        next.setToolTipText("Next month");
        prev.addActionListener(e -> onNavigate.accept(month.minusMonths(1)));
        next.addActionListener(e -> onNavigate.accept(month.plusMonths(1)));
        now.addActionListener(e -> onNavigate.accept(YearMonth.from(today)));

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(title, BorderLayout.WEST);
        header.add(Theme.row(prev, now, next), BorderLayout.EAST);

        for (DayOfWeek d : DayOfWeek.values()) {
            JLabel l = Theme.muted(d.getDisplayName(TextStyle.SHORT, Locale.ENGLISH));
            l.setHorizontalAlignment(SwingConstants.CENTER);
            weekdays.add(l);
        }
        weekdays.setOpaque(false);
        grid.setOpaque(false);
        JPanel top = new JPanel(new BorderLayout(0, 8));
        top.setOpaque(false);
        top.add(header, BorderLayout.NORTH);
        top.add(weekdays, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);
        add(grid, BorderLayout.CENTER);
        add(legend(), BorderLayout.SOUTH);
    }

    public YearMonth month() { return month; }

    public void show(YearMonth ym, LocalDate today, QueryDao.MonthCalendar data) {
        this.month = ym;
        this.today = today;
        title.setText(ym.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)));

        Map<LocalDate, List<ShiftItem>> shifts = new HashMap<>();
        TableData s = data.shifts();
        for (int r = 0; r < s.rowCount(); r++) {
            Object att = s.value(r, "AttendanceStatus");
            LocalDate d = date(s.value(r, "WorkDate"));
            String status = att != null ? att.toString() : d.isBefore(today) ? "Not recorded" : "Upcoming";
            shifts.computeIfAbsent(d, k -> new ArrayList<>())
                    .add(new ShiftItem(s.value(r, "ShiftName").toString(),
                            hhmm(s.value(r, "StartTime")), hhmm(s.value(r, "EndTime")), status));
        }
        Map<LocalDate, String> holidays = new HashMap<>();
        TableData h = data.holidays();
        for (int r = 0; r < h.rowCount(); r++) holidays.put(date(h.value(r, "HolidayDate")), h.value(r, "HolidayName").toString());

        grid.removeAll();
        LocalDate first = ym.atDay(1);
        LocalDate start = first.minusDays(first.getDayOfWeek().getValue() - 1);
        LocalDate end = ym.atEndOfMonth().plusDays(7 - ym.atEndOfMonth().getDayOfWeek().getValue());
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            grid.add(new DayCell(d, YearMonth.from(d).equals(ym), shifts.getOrDefault(d, List.of()),
                    holidays.get(d), leaveOn(data.leave(), d)));
        }
        grid.revalidate();
        grid.repaint();
    }

    /** "Annual (Approved)" for the leave request covering the day, or null. */
    private static String[] leaveOn(TableData leave, LocalDate d) {
        for (int r = 0; r < leave.rowCount(); r++) {
            if (!d.isBefore(date(leave.value(r, "StartDate"))) && !d.isAfter(date(leave.value(r, "EndDate")))) {
                return new String[] {leave.value(r, "LeaveType").toString(), leave.value(r, "RequestStatus").toString()};
            }
        }
        return null;
    }

    private final class DayCell extends JComponent {
        private final LocalDate date;
        private final boolean inMonth;
        private final List<ShiftItem> shifts;
        private final String holiday;
        private final String[] leave;

        DayCell(LocalDate date, boolean inMonth, List<ShiftItem> shifts, String holiday, String[] leave) {
            this.date = date;
            this.inMonth = inMonth;
            this.shifts = shifts;
            this.holiday = holiday;
            this.leave = leave;
            setPreferredSize(new Dimension(90, 62));
            setToolTipText(tooltip());
        }

        private String tooltip() {
            StringBuilder sb = new StringBuilder("<html><b>")
                    .append(date.format(DateTimeFormatter.ofPattern("EEEE, d MMM yyyy", Locale.ENGLISH))).append("</b>");
            if (holiday != null) sb.append("<br>Holiday: ").append(holiday);
            if (leave != null) sb.append("<br>").append(leave[0]).append(" leave (").append(leave[1]).append(")");
            for (ShiftItem s : shifts) {
                sb.append("<br>").append(s.name).append("  ").append(s.start).append("–").append(s.end)
                        .append("  · ").append(s.status);
            }
            if (holiday == null && leave == null && shifts.isEmpty()) sb.append("<br>No shift");
            return sb.append("</html>").toString();
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();

            Color bg = !inMonth ? OUTSIDE
                    : leave != null ? (leave[1].equals("Approved") ? LEAVE[1] : Theme.statusColors("Pending")[1])
                    : holiday != null ? HOLIDAY[1] : Color.WHITE;
            g2.setColor(bg);
            g2.fillRoundRect(0, 0, w - 1, h - 1, 8, 8);
            boolean isToday = date.equals(today);
            g2.setColor(isToday ? Theme.ACCENT : Theme.BORDER);
            g2.setStroke(new BasicStroke(isToday ? 2f : 1f));
            g2.drawRoundRect(isToday ? 1 : 0, isToday ? 1 : 0, w - (isToday ? 3 : 1), h - (isToday ? 3 : 1), 8, 8);

            Font base = getFont();
            Font small = base.deriveFont(base.getSize2D() - 2f);
            Font bold = base.deriveFont(Font.BOLD);
            g2.setFont(bold);
            FontMetrics fm = g2.getFontMetrics();
            String num = String.valueOf(date.getDayOfMonth());
            int y = 4 + fm.getAscent();
            if (isToday) {
                int dh = fm.getHeight() + 2;
                int dw = Math.max(dh, fm.stringWidth(num) + 10);
                g2.setColor(Theme.ACCENT);
                g2.fillRoundRect(3, 3, dw, dh, dh, dh);
                g2.setColor(Color.WHITE);
                g2.drawString(num, 3 + (dw - fm.stringWidth(num)) / 2, 3 + (dh - fm.getHeight()) / 2 + fm.getAscent());
            } else {
                g2.setColor(inMonth ? Theme.TEXT : Theme.MUTED.brighter());
                g2.drawString(num, 7, y);
            }

            // tag next to the day number: holiday name or leave type
            g2.setFont(small);
            FontMetrics sm = g2.getFontMetrics();
            int tagX = 7 + fm.getHeight() + 6;
            String tag = null;
            Color tagColor = null;
            if (leave != null) {
                tag = leave[0] + (leave[1].equals("Pending") ? "?" : "");
                tagColor = leave[1].equals("Pending") ? Theme.statusColors("Pending")[0] : LEAVE[0];
            } else if (holiday != null) {
                tag = holiday;
                tagColor = HOLIDAY[0];
            }
            if (tag != null && inMonth) {
                g2.setColor(tagColor);
                g2.drawString(fit(tag, sm, w - tagX - 4), tagX, y);
            }

            // shift chips
            int cy = y + 6;
            int chipH = sm.getHeight() + 2;
            for (int i = 0; i < shifts.size(); i++) {
                if (cy + chipH > h - 3) break;
                ShiftItem s = shifts.get(i);
                Color[] c = colors(s.status);
                if (!inMonth) c = new Color[] {Theme.MUTED, new Color(0xF3F4F6)};
                g2.setColor(c[1]);
                g2.fillRoundRect(4, cy, w - 9, chipH, 6, 6);
                g2.setColor(c[0]);
                g2.drawString(fit(s.start + "–" + s.end, sm, w - 16), 8, cy + 1 + sm.getAscent());
                cy += chipH + 2;
            }
            g2.dispose();
        }
    }

    private static JComponent legend() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        p.setOpaque(false);
        p.add(swatch("Upcoming", colors("Upcoming")));
        p.add(swatch("Present", Theme.statusColors("Present")));
        p.add(swatch("Late", Theme.statusColors("Late")));
        p.add(swatch("Absent", Theme.statusColors("Absent")));
        p.add(swatch("On leave", LEAVE));
        p.add(swatch("Holiday", HOLIDAY));
        return p;
    }

    private static JLabel swatch(String text, Color[] c) {
        JLabel l = new JLabel(text);
        l.setFont(l.getFont().deriveFont(l.getFont().getSize2D() - 1f));
        l.setForeground(Theme.MUTED);
        l.setIcon(new javax.swing.Icon() {
            public void paintIcon(java.awt.Component comp, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(c[1]);
                g2.fillRoundRect(x, y, 12, 12, 4, 4);
                g2.setColor(c[0]);
                g2.drawRoundRect(x, y, 11, 11, 4, 4);
                g2.dispose();
            }
            public int getIconWidth() { return 12; }
            public int getIconHeight() { return 12; }
        });
        l.setBorder(BorderFactory.createEmptyBorder(2, 0, 0, 0));
        return l;
    }

    private static Color[] colors(String status) {
        if (status.equals("Upcoming")) return Theme.statusColors("Scheduled");
        Color[] c = Theme.statusColors(status);
        return c != null ? c : new Color[] {Theme.MUTED, new Color(0xF3F4F6)};
    }

    private static String fit(String s, FontMetrics fm, int width) {
        if (fm.stringWidth(s) <= width) return s;
        while (s.length() > 1 && fm.stringWidth(s + "…") > width) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    private static LocalDate date(Object v) { return LocalDate.parse(String.valueOf(v).substring(0, 10)); }

    private static String hhmm(Object time) {
        String s = String.valueOf(time);
        return s.length() >= 5 ? s.substring(0, 5) : s;
    }
}
