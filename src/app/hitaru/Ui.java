package app.hitaru;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;

/** Colors, type, and words shared by the screens and the charts. */
final class Ui {
    final boolean eink;
    final float dp;
    final int bg, surface, ink, ink2, line, accent, empty;
    /** One color per source, in a fixed order; the last one is for the apps beyond the palette. */
    final int[] series;
    /** From little to much time. */
    final int[] ramp;
    final Typeface regular, medium, bold;

    Ui(Context c, boolean eink) {
        this.eink = eink;
        dp = c.getResources().getDisplayMetrics().density;
        boolean dark = !eink && (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        if (eink) {
            bg = surface = empty = Color.WHITE;
            ink = ink2 = line = accent = Color.BLACK;
            series = new int[] {ink, ink, ink, ink, ink, ink, ink};
            ramp = new int[] {ink, ink, ink, ink};
        } else if (dark) {
            bg = 0xff121212; surface = 0xff1c1c1e; ink = 0xfff2f2f0; ink2 = 0xffb9b6b0; line = 0xff2f2f32; accent = 0xfff0915a; empty = 0xff2a2a2d;
            series = new int[] {0xffdd7d42, 0xff4a90dc, 0xffd4608c, 0xffb08a1c, 0xff9a78d8, 0xff45a05e, 0xff7d7a75};
            ramp = new int[] {0xff5a3a28, 0xff8c5433, 0xffc0703f, 0xfff0915a};
        } else {
            bg = 0xfff6f5f2; surface = 0xffffffff; ink = 0xff1c1b1a; ink2 = 0xff55524d; line = 0xffe2dfd8; accent = 0xffc8692f; empty = 0xffeeece7;
            series = new int[] {0xffc8692f, 0xff2f78c4, 0xffc04a78, 0xffa8820f, 0xff7a55b8, 0xff3f9a55, 0xff8e8a83};
            ramp = new int[] {0xfff3cdb3, 0xffe5a073, 0xffc8692f, 0xff8a4117};
        }
        regular = face(c, 400);
        medium = face(c, 550);
        bold = face(c, 650);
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
