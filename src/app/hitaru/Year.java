package app.hitaru;

import android.content.Context;
import android.graphics.*;
import android.view.MotionEvent;
import android.view.View;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.function.Consumer;

/** Calendar of the last months: one square per day, one column per week. */
final class Year extends View {
    private static final int[] LEVELS = {60, 15 * 60, 30 * 60, 60 * 60}; // seconds from which each step starts
    private final Ui ui;
    private final Store store;
    private final Consumer<LocalDate> onSelect;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private LocalDate selected = LocalDate.now();

    Year(Context c, Ui ui, Store store, Consumer<LocalDate> onSelect) {
        super(c);
        this.ui = ui; this.store = store; this.onSelect = onSelect;
    }

    private float cell() { return ui.px(ui.eink ? 24 : 19); }
    private float left() { return ui.px(34); }
    private float top() { return ui.px(20); }
    private int weeks() { return Math.max(1, (int) ((getWidth() - left()) / cell())); }
    private LocalDate first() { return Store.monday(LocalDate.now()).minusWeeks(weeks() - 1); }

    static int level(double seconds) {
        int l = 0;
        for (int s : LEVELS) if (seconds >= s) l++;
        return l;
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), (int) (top() + 7 * cell() + ui.px(2)));
    }

    @Override protected void onDraw(Canvas g) {
        float cell = cell();
        LocalDate today = LocalDate.now(), monday = first();
        p.setTypeface(ui.regular);
        p.setTextSize(ui.px(11.5f));
        p.setStyle(Paint.Style.FILL);
        p.setColor(ui.ink2);
        String[] names = {"Mon", "", "Wed", "", "Fri", "", ""};
        for (int d = 0; d < 7; d++) g.drawText(names[d], 0, top() + cell * d + cell / 2 + ui.px(4), p);
        float free = 0; // where the last month name ends
        for (int w = 0; w < weeks(); w++) {
            LocalDate start = monday.plusWeeks(w);
            float x = left() + w * cell;
            LocalDate firstOfMonth = start.plusDays(6).withDayOfMonth(1);
            if (w == 0 || !firstOfMonth.isBefore(start)) {
                String m = (w == 0 ? start : firstOfMonth).getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
                p.setStyle(Paint.Style.FILL);
                p.setColor(ui.ink2);
                // The first name gives way when the next month starts right after it.
                boolean crowded = w == 0 && start.plusDays(13).getMonth() != start.getMonth();
                if (!crowded && x >= free && x + p.measureText(m) <= getWidth()) { g.drawText(m, x, ui.px(12), p); free = x + p.measureText(m) + ui.px(6); }
            }
            for (int d = 0; d < 7; d++) {
                LocalDate day = start.plusDays(d);
                if (day.isAfter(today)) break;
                float y = top() + d * cell;
                square(g, x, y, cell, level(store.total(day, day)), ui, p);
                if (day.equals(selected)) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(ui.px(2));
                    p.setColor(ui.ink);
                    g.drawRoundRect(x + ui.px(1), y + ui.px(1), x + cell - ui.px(1), y + cell - ui.px(1), ui.px(4), ui.px(4), p);
                    p.setStyle(Paint.Style.FILL);
                }
            }
        }
    }

    /** A step of the scale: a deeper color, or a larger square on e-ink. */
    static void square(Canvas g, float x, float y, float cell, int level, Ui ui, Paint p) {
        float m = ui.px(ui.eink ? 2.5f : 1.5f), r = ui.px(ui.eink ? 2 : 4);
        if (!ui.eink) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(level == 0 ? ui.surface : ui.ramp[level - 1]);
            g.drawRoundRect(x + m, y + m, x + cell - m, y + cell - m, r, r, p);
            return;
        }
        p.setColor(Color.BLACK);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(ui.px(1));
        g.drawRoundRect(x + m, y + m, x + cell - m, y + cell - m, r, r, p);
        p.setStyle(Paint.Style.FILL);
        float half = (cell / 2 - m) * level / 4;
        if (level > 0) g.drawRect(x + cell / 2 - half, y + cell / 2 - half, x + cell / 2 + half, y + cell / 2 + half, p);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_UP) {
            int w = (int) ((e.getX() - left()) / cell()), d = (int) ((e.getY() - top()) / cell());
            if (e.getX() >= left() && e.getY() >= top() && w < weeks() && d < 7) {
                LocalDate day = first().plusDays(7L * w + d);
                if (!day.isAfter(LocalDate.now())) { selected = day; invalidate(); onSelect.accept(day); }
            }
            performClick();
        }
        return true;
    }

    @Override public boolean performClick() { return super.performClick(); }
}
