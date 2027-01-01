package app.hitaru;

import android.content.Context;
import android.graphics.*;
import android.widget.CompoundButton;

/** On or off: the same switch in Mimizuku, Terebi, and Fukidashi. */
final class Toggle extends CompoundButton {
    private final Ui ui;
    private float at; // where the knob is, from off (0) to on (1)
    private android.animation.ValueAnimator slide;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    Toggle(Context c, Ui ui, boolean on) {
        super(c);
        this.ui = ui;
        setChecked(on);
        setClickable(true);
    }

    @Override public void setChecked(boolean on) {
        super.setChecked(on);
        if (slide != null) slide.cancel();
        // `ui` is not set yet while Android builds the view.
        if (ui == null || ui.eink || !isAttachedToWindow()) { at = on ? 1 : 0; invalidate(); return; }
        slide = android.animation.ValueAnimator.ofFloat(at, on ? 1 : 0).setDuration(180);
        slide.setInterpolator(Ui.EASE);
        slide.addUpdateListener(a -> { at = (float) a.getAnimatedValue(); invalidate(); });
        slide.start();
    }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(ui.px(44), ui.px(26)); }

    @Override public CharSequence getAccessibilityClassName() { return "android.widget.Switch"; }

    @Override protected void onDraw(Canvas g) {
        float w = getWidth(), h = getHeight(), line = ui.px(2);
        boolean on = isChecked();
        p.setColor((int) new android.animation.ArgbEvaluator().evaluate(at, ui.off, ui.accent));
        g.drawRoundRect(0, 0, w, h, h / 2, h / 2, p);
        if (ui.eink && !on) { p.setColor(Color.WHITE); g.drawRoundRect(line, line, w - line, h - line, h / 2, h / 2, p); }
        p.setColor(ui.eink ? on ? Color.WHITE : Color.BLACK : on ? ui.onAccent : Color.WHITE);
        g.drawCircle(h / 2 + at * (w - h), h / 2, ui.px(ui.eink && !on ? 7 : 10), p);
    }
}
