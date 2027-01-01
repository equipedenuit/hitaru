package app.hitaru;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;

/** Colors, type, and words shared by the screens and the charts. The colors are those of Mimizuku, Terebi, and Fukidashi. */
final class Ui {
    static final android.animation.TimeInterpolator EASE = new android.view.animation.PathInterpolator(.2f, .8f, .2f, 1);
    final boolean eink;
    final float dp;
    final int bg, surface, sunk, off, ink, ink2, line, accent, onAccent, tint, onTint;
    /** One color per source, in a fixed order; the last one is for the apps beyond the palette. */
    final int[] series;
    /** From little to much time. */
    final int[] ramp;
    final Typeface regular, medium, bold, japanese;

    Ui(Context c, boolean eink) {
        this.eink = eink;
        dp = c.getResources().getDisplayMetrics().density;
        boolean dark = !eink && (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        if (eink) {
            bg = surface = sunk = onAccent = onTint = Color.WHITE;
            ink = ink2 = line = accent = tint = off = Color.BLACK;
            series = new int[] {ink, ink, ink, ink, ink, ink, ink};
            ramp = new int[] {ink, ink, ink, ink};
        } else if (dark) {
            bg = 0xff121212; surface = 0xff1e1e1e; sunk = 0xff2a2a2a; off = 0xff5c5c5c; ink = 0xfff5f5f5; ink2 = 0xffb0b0b0; line = 0xff2a2a2a;
            accent = 0xfff0915a; onAccent = 0xff1c1b1a; tint = 0xff4a2a17; onTint = 0xfff3d6bd;
            series = new int[] {0xffdd7d42, 0xff4a90dc, 0xffd4608c, 0xffb08a1c, 0xff9a78d8, 0xff45a05e, 0xff8f8f8f};
            ramp = new int[] {0xff6f4e3b, 0xffa16847, 0xffc87c50, 0xfff0915a};
        } else {
            bg = 0xffffffff; surface = 0xfff4f4f4; sunk = 0xffe9e9e9; off = 0xffb4b4b4; ink = 0xff111111; ink2 = 0xff555555; line = 0xffebebeb;
            accent = 0xffc2410c; onAccent = 0xffffffff; tint = 0xfff6e5d6; onTint = 0xff7a2e0b;
            series = new int[] {0xffc2410c, 0xff2f78c4, 0xffc04a78, 0xffa8820f, 0xff7a55b8, 0xff3f9a55, 0xff6b6b6b};
            ramp = new int[] {0xffdbae9c, 0xffd28464, 0xffca6338, 0xffc2410c};
        }
        regular = face(c, 400);
        medium = face(c, 600);
        bold = face(c, 700);
        japanese = Typeface.createFromAsset(c.getAssets(), "Shippori.ttf"); // only 浸る
    }

    private static Typeface face(Context c, int weight) {
        return new Typeface.Builder(c.getAssets(), "InstrumentSans.ttf").setFontVariationSettings("'wght' " + weight + ", 'wdth' 100").build();
    }

    int px(float v) { return Math.round(v * dp); }

    static String time(double seconds) {
        long m = Math.round(seconds / 60);
        if (m == 0) return seconds >= 1 ? "< 1 min" : "0 min";
        if (m < 60) return m + " min";
        return m / 60 + " h" + (m % 60 == 0 ? "" : " " + m % 60 + " min");
    }
}
