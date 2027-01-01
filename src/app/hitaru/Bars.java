package app.hitaru;

import android.content.Context;
import android.graphics.*;
import android.view.MotionEvent;
import android.view.View;
import java.util.*;
import java.util.function.IntConsumer;

/** Stacked columns of time, one per period. A touch selects a column. */
final class Bars extends View {
    private final Ui ui;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<double[]> values; // per period, seconds per color slot
    private final List<String> labels;
    private final IntConsumer onSelect;
    private int selected;

    Bars(Context c, Ui ui, List<double[]> values, List<String> labels, int selected, IntConsumer onSelect) {
        super(c);
        this.ui = ui; this.values = values; this.labels = labels; this.selected = selected; this.onSelect = onSelect;
    }

    private float left() { return ui.px(44); }
    private float band() { return (getWidth() - left()) / values.size(); }

    @Override protected void onDraw(Canvas g) {
        float top = ui.px(10), bottom = getHeight() - ui.px(26), x0 = left();
        double max = 0;
        for (double[] v : values) max = Math.max(max, Arrays.stream(v).sum());
        int[] steps = {5, 10, 15, 30, 60, 120, 180, 300, 600, 1200, 3000, 6000, 12000};
        int step = steps[steps.length - 1];
        for (int s : steps) if (s * 60 * 3 >= max) { step = s; break; }
        double scale = (bottom - top) / (step * 60.0 * 3);
        p.setTypeface(ui.regular);
        p.setTextSize(ui.px(12));
        for (int i = 0; i <= 3; i++) {
            float y = Math.round(bottom - (float) (i * step * 60 * scale));
            p.setStyle(Paint.Style.FILL);
            p.setColor(i == 0 ? ui.ink2 : ui.sunk);
            if (!ui.eink || i == 0) g.drawRect(x0, y, getWidth(), y + Math.max(1, ui.px(ui.eink ? 1.5f : 0.7f)), p);
            p.setColor(ui.ink2);
            p.setTextAlign(Paint.Align.LEFT);
            int m = i * step;
            g.drawText(m == 0 ? "0" : m % 60 == 0 ? m / 60 + " h" : m < 60 ? m + " min" : m / 60 + " h " + m % 60, 0, y + ui.px(4), p);
        }
        float band = band(), w = Math.min(ui.px(24), band * 0.62f);
        for (int i = 0; i < values.size(); i++) {
            float cx = x0 + band * (i + 0.5f), y = bottom;
            double[] v = values.get(i);
            int last = -1;
            for (int s = 0; s < v.length; s++) if (v[s] * scale >= 1) last = s;
            for (int s = 0; s <= last; s++) {
                float h = (float) (v[s] * scale);
                if (h < 1) continue;
                float gap = s == last ? 0 : Math.min(ui.px(2), h / 2);
                RectF r = new RectF(cx - w / 2, y - h + gap, cx + w / 2, y);
                float round = s == last ? Math.min(ui.px(4), h) : 0;
                Path path = new Path();
                path.addRoundRect(r, new float[] {round, round, round, round, 0, 0, 0, 0}, Path.Direction.CW);
                fill(g, path, r, s, ui, p);
                y -= h;
            }
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(i == selected ? ui.bold : ui.regular);
            p.setColor(i == selected ? ui.ink : ui.ink2);
            g.drawText(labels.get(i), cx, bottom + ui.px(17), p);
            if (i == selected) g.drawRect(cx - w / 2, bottom + ui.px(22), cx + w / 2, bottom + ui.px(24.5f), p);
        }
    }

    /** The color of a source, or its pattern on e-ink. */
    static void fill(Canvas g, Path path, RectF r, int slot, Ui ui, Paint p) {
        p.setStyle(Paint.Style.FILL);
        if (!ui.eink) { p.setColor(ui.series[slot]); g.drawPath(path, p); return; }
        p.setColor(slot == 0 ? Color.BLACK : Color.WHITE);
        g.drawPath(path, p);
        p.setColor(Color.BLACK);
        g.save();
        g.clipPath(path);
        float s = ui.px(5), t = ui.px(1.5f);
        p.setStrokeWidth(t);
        if (slot == 2 || slot == 5) for (float x = r.left - r.height(); x < r.right; x += s) g.drawLine(x, r.bottom, x + r.height(), r.top, p);
        if (slot == 5) for (float x = r.left - r.height(); x < r.right; x += s) g.drawLine(x, r.top, x + r.height(), r.bottom, p);
        if (slot == 3) for (float y = r.bottom - s / 2; y > r.top; y -= s) for (float x = r.left + s / 2; x < r.right; x += s) g.drawCircle(x, y, t, p);
        if (slot == 4) for (float y = r.bottom - s / 2; y > r.top; y -= s) g.drawLine(r.left, y, r.right, y, p);
        if (slot == 6) for (float x = r.left + s / 2; x < r.right; x += s) g.drawLine(x, r.top, x, r.bottom, p);
        g.restore();
        p.setStyle(Paint.Style.STROKE);
        g.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_UP) {
            int i = (int) ((e.getX() - left()) / band());
            if (e.getX() >= left() && i < values.size()) { selected = i; invalidate(); onSelect.accept(i); }
            performClick();
        }
        return true;
    }

    @Override public boolean performClick() { return super.performClick(); }
}
