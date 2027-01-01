package app.hitaru;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

public class MainActivity extends Activity {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.ENGLISH),
            SHORT = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH), MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    /** One change after the other, so that two quick touches end as the switch shows. */
    private static final java.util.concurrent.Executor tracking = java.util.concurrent.Executors.newSingleThreadExecutor();
    private Store store;
    private Ui ui;
    private FrameLayout root;
    private boolean settings;
    private int range, ago, page, pages = 1, home; // home: how far the first screen was scrolled
    private boolean rise;
    /** The blocks of the screen, from top to bottom. */
    private final List<View> blocks = new ArrayList<>();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = Store.get(this);
        ui = new Ui(this, store.eink());
        if (state != null) { settings = state.getBoolean("settings"); range = state.getInt("range"); ago = state.getInt("ago"); page = state.getInt("page"); }
        root = new FrameLayout(this);
        root.setBackgroundColor(ui.bg);
        if (ui.eink) {
            getWindow().setStatusBarColor(Color.WHITE);
            getWindow().setWindowAnimations(0);
            root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
        // From Android 15, the app is drawn under the system bars.
        if (Build.VERSION.SDK_INT >= 35) root.setOnApplyWindowInsetsListener((v, in) -> {
            Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 33) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0, this::back);
        SyncJob.schedule(this);
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        b.putBoolean("settings", settings);
        b.putInt("range", range);
        b.putInt("ago", ago);
        b.putInt("page", page);
    }

    @Override protected void onResume() {
        super.onResume();
        show();
        sync();
    }

    private void sync() {
        new Thread(() -> store.update(() -> runOnUiThread(this::refresh))).start();
    }

    private void refresh() { if (!isDestroyed() && !settings) show(); }

    private void back() {
        if (!settings) { finish(); return; }
        boolean saved = saveFields();
        turnTo(-1);
        url = null; // the fields go away
        settings = false;
        page = 0;
        show();
        if (saved) notice("Saved"); else sync();
    }

    @Override public void onBackPressed() { back(); }

    // ---------- pieces ----------

    private TextView text(String s, float sp, Typeface f, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(ui.eink ? sp + 1.5f : sp);
        t.setTypeface(f);
        t.setTextColor(color);
        return t;
    }

    private LinearLayout box(boolean vertical) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        if (!vertical) l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private GradientDrawable shape(int fill, int stroke, float width, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(ui.px(radius));
        if (width > 0) d.setStroke(Math.max(1, ui.px(width)), stroke);
        return d;
    }

    private LinearLayout card(String title) {
        LinearLayout l = box(true);
        l.setBackground(shape(ui.surface, ui.line, ui.eink ? 2 : 0, 14));
        l.setPadding(ui.px(16), ui.px(14), ui.px(16), ui.px(14));
        if (title != null) l.addView(text(title, 17, ui.bold, ui.ink));
        return l;
    }

    private TextView button(String label, boolean main, Runnable action) {
        TextView t = text(label, 15, ui.medium, main ? ui.onAccent : ui.ink);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(ui.px(44));
        t.setPadding(ui.px(16), ui.px(8), ui.px(16), ui.px(8));
        t.setBackground(main ? shape(ui.accent, 0, 0, 10) : shape(ui.surface, ui.line, ui.eink ? 2 : 0, 10));
        t.setOnClickListener(v -> action.run());
        return t;
    }

    /** A filter: tinted when it is the chosen one. */
    private TextView chip(String label, boolean chosen, Runnable action) {
        TextView t = text(label, 14, ui.medium, chosen ? ui.onTint : ui.ink);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(ui.px(36));
        t.setPadding(ui.px(15), ui.px(6), ui.px(15), ui.px(6));
        t.setBackground(shape(chosen ? ui.tint : ui.surface, ui.line, ui.eink ? 2 : 0, 18));
        t.setSelected(chosen);
        t.setOnClickListener(v -> action.run());
        return t;
    }

    /** A round button with an icon alone. */
    private ImageView round(int icon, String label, boolean filled, Runnable action) {
        ImageView v = new ImageView(this);
        v.setImageResource(icon);
        v.setImageTintList(ColorStateList.valueOf(ui.ink));
        v.setScaleType(ImageView.ScaleType.CENTER);
        v.setContentDescription(label);
        v.setTooltipText(label);
        if (filled) v.setBackground(shape(ui.surface, ui.line, ui.eink ? 2 : 0, 22));
        v.setOnClickListener(x -> action.run());
        v.setLayoutParams(lp(ui.px(44), ui.px(44), 0));
        return v;
    }

    /** A short message at the bottom of the screen. */
    private void notice(String message) {
        TextView t = text(message, 14, ui.medium, ui.ink);
        t.setBackground(shape(ui.surface, ui.line, ui.eink ? 2 : 1, 14));
        t.setPadding(ui.px(16), ui.px(12), ui.px(16), ui.px(12));
        if (!ui.eink) t.setElevation(ui.px(8));
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        p.setMargins(ui.px(16), 0, ui.px(16), ui.px(ui.eink ? 78 : 24));
        root.addView(t, p);
        root.postDelayed(() -> root.removeView(t), 2600);
    }

    private static LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }

    private void space(LinearLayout l, View v, float top) {
        LinearLayout.LayoutParams p = lp(-1, -2, 0);
        p.topMargin = ui.px(top);
        l.addView(v, p);
    }

    private View swatch(int slot) {
        return new View(this) {
            @Override protected void onMeasure(int w, int h) { int s = ui.px(ui.eink ? 18 : 12); setMeasuredDimension(s, s); }
            @Override protected void onDraw(Canvas g) {
                float m = ui.px(1);
                RectF r = new RectF(m, m, getWidth() - m, getHeight() - m);
                Path p = new Path();
                p.addRoundRect(r, ui.px(3), ui.px(3), Path.Direction.CW);
                Bars.fill(g, p, r, slot, ui, new Paint(Paint.ANTI_ALIAS_FLAG));
            }
        };
    }

    /** Time of each source, as rows with the key of the chart. */
    private void rows(LinearLayout into, Map<String, Double> sources) {
        // The same app can have another package name on another device.
        Map<String, Double> times = new HashMap<>();
        Map<String, String> byName = new HashMap<>();
        for (Map.Entry<String, Double> e : sources.entrySet()) {
            String first = byName.putIfAbsent(store.name(e.getKey()), e.getKey());
            times.merge(first == null ? e.getKey() : first, e.getValue(), Double::sum);
        }
        List<Map.Entry<String, Double>> list = new ArrayList<>(times.entrySet());
        list.removeIf(e -> e.getValue() < 1);
        list.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        for (Map.Entry<String, Double> e : list) {
            if (into.getChildCount() > 0) into.addView(rule(), lp(-1, Math.max(1, ui.px(1)), 0));
            LinearLayout row = box(false);
            row.setPadding(ui.px(18), ui.px(13), ui.px(18), ui.px(13));
            row.addView(swatch(store.slot(e.getKey())));
            TextView name = text(store.name(e.getKey()), 15, ui.medium, ui.ink);
            name.setPadding(ui.px(12), 0, ui.px(12), 0);
            row.addView(name, lp(0, -2, 1));
            row.addView(text(Ui.time(e.getValue()), 15, ui.bold, ui.ink));
            into.addView(row);
        }
        if (list.isEmpty()) {
            TextView none = text("No immersion", 15, ui.regular, ui.ink2);
            none.setPadding(ui.px(18), ui.px(13), ui.px(18), ui.px(13));
            into.addView(none);
        }
    }

    private View rule() {
        View rule = new View(this);
        rule.setBackgroundColor(ui.line);
        return rule;
    }

    // ---------- screens ----------

    private void show() {
        int scrolled = root.getChildAt(0) instanceof ScrollView ? root.getChildAt(0).getScrollY() : 0;
        blocks.clear();
        if (settings) settingsScreen(); else overview();
        root.removeAllViews();
        if (ui.eink) {
            // The size is needed to cut the screen into pages.
            if (root.getWidth() == 0) root.post(this::paginate); else paginate();
            return;
        }
        LinearLayout column = column();
        for (View b : blocks) place(column, b);
        ScrollView s = new ScrollView(this);
        s.setVerticalScrollBarEnabled(false);
        s.addView(column);
        root.addView(s);
        int top = enter > 0 ? 0 : enter < 0 ? home : scrolled;
        s.post(() -> s.scrollTo(0, top));
        if (enter != 0) {
            s.setAlpha(0);
            s.setTranslationX(ui.px(28) * enter);
            s.animate().alpha(1).translationX(0).setDuration(240).setInterpolator(Ui.EASE);
            enter = 0;
        }
    }

    private int enter;

    /** The next screen comes in from the right (1), or from the left on the way back (-1). */
    private void turnTo(int way) {
        enter = way;
        if (way > 0 && root.getChildAt(0) instanceof ScrollView) home = root.getChildAt(0).getScrollY();
    }

    private LinearLayout column() {
        LinearLayout l = box(true);
        int side = Math.max(ui.px(16), (getResources().getDisplayMetrics().widthPixels - ui.px(680)) / 2);
        l.setPadding(side, ui.px(14), side, ui.px(32));
        return l;
    }

    /** Sections of a page are 32 apart. The groups of settings have part of that space above their title. */
    private int gap(View b) { return settings ? 16 : b.getTag() == GROUP ? 22 : 32; }
    private static final Object GROUP = new Object();

    private void place(LinearLayout column, View b) {
        space(column, b, column.getChildCount() == 0 ? 0 : b == band || column.getChildCount() == 1 ? 14 : ui.eink ? 18 : column.getChildAt(column.getChildCount() - 1) == band ? 20 : gap(b));
        if (b != band) return;
        // The band goes around the whole page, from edge to edge.
        LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) b.getLayoutParams();
        p.leftMargin = -column.getPaddingLeft();
        p.rightMargin = -column.getPaddingRight();
        column.setClipChildren(false);
        column.setClipToPadding(false);
    }

    /** E-ink: whole blocks on pages, because scrolling smears. */
    private void paginate() {
        root.removeAllViews();
        int w = root.getWidth() - root.getPaddingLeft() - root.getPaddingRight(), h = root.getHeight() - root.getPaddingTop() - root.getPaddingBottom();
        int bar = ui.px(66);
        List<LinearLayout> all = new ArrayList<>();
        LinearLayout column = null;
        for (View b : blocks) {
            if (b.getParent() != null) ((ViewGroup) b.getParent()).removeView(b);
            if (column == null) all.add(column = column());
            place(column, b);
            column.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), 0);
            if (column.getMeasuredHeight() > h - bar && column.getChildCount() > 1) {
                column.removeView(b);
                all.add(column = column());
                place(column, b);
            }
        }
        pages = all.size();
        page = Math.max(0, Math.min(page, pages - 1));
        LinearLayout screen = box(true);
        ScrollView s = new ScrollView(this); // only moves when a single block is taller than the screen
        s.setOverScrollMode(View.OVER_SCROLL_NEVER);
        s.addView(all.get(page));
        screen.addView(s, lp(-1, 0, 1));
        if (pages > 1) {
            LinearLayout nav = box(false);
            nav.setPadding(column.getPaddingLeft(), ui.px(8), column.getPaddingRight(), ui.px(12));
            TextView prev = button("Previous", false, () -> turn(-1)), next = button("Next", false, () -> turn(1));
            prev.setVisibility(page > 0 ? View.VISIBLE : View.INVISIBLE);
            next.setVisibility(page < pages - 1 ? View.VISIBLE : View.INVISIBLE);
            nav.addView(prev, lp(ui.px(120), -2, 0));
            TextView where = text(page + 1 + " / " + pages, 15, ui.medium, ui.ink);
            where.setGravity(Gravity.CENTER);
            nav.addView(where, lp(0, -2, 1));
            nav.addView(next, lp(ui.px(120), -2, 0));
            screen.addView(nav);
        }
        root.addView(screen, new FrameLayout.LayoutParams(-1, -1));
        // Without a focused view, Android uses up the first page key after a touch to look for one.
        View focus = new View(this);
        focus.setFocusableInTouchMode(true);
        focus.setDefaultFocusHighlightEnabled(false);
        root.addView(focus, new FrameLayout.LayoutParams(1, 1));
        focus.requestFocus();
    }

    private void turn(int by) {
        if (page + by < 0 || page + by >= pages) return;
        page += by;
        paginate();
    }

    /** Page buttons of e-readers, before the views use them to scroll. */
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int key = e.getKeyCode();
        boolean next = key == KeyEvent.KEYCODE_PAGE_DOWN || key == KeyEvent.KEYCODE_VOLUME_DOWN;
        if (ui.eink && pages > 1 && (next || key == KeyEvent.KEYCODE_PAGE_UP || key == KeyEvent.KEYCODE_VOLUME_UP)) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) turn(next ? 1 : -1);
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    private void header(boolean sub, String title) {
        LinearLayout h = box(false);
        if (sub) h.addView(round(R.drawable.back, "Back", true, this::back));
        else {
            ImageView logo = new ImageView(this);
            logo.setImageResource(R.drawable.logo);
            h.addView(logo, lp(ui.px(44), ui.px(44), 0));
        }
        TextView t = text(title, sub ? 22 : 30, ui.bold, ui.ink);
        t.setPadding(ui.px(sub ? 14 : 8), 0, ui.px(8), 0);
        h.addView(t, lp(0, -2, 1));
        if (!sub) h.addView(round(R.drawable.gear, "Settings", true, () -> { turnTo(1); settings = true; page = 0; show(); }));
        blocks.add(h);
    }

    private void overview() {
        LocalDate today = LocalDate.now(), first = store.firstDay();
        header(false, "Hitaru");
        if (!store.allowed()) blocks.add(accessCard());
        if (store.serverFailed) blocks.add(text("Mimizuku is not reachable. Its last known time is shown.", 14, ui.regular, ui.ink2));

        int streak = store.streak();
        band = band(Ui.time(store.total(today, today)), streak == 0 ? "No current streak" : streak == 1 ? "1 day in a row" : streak + " days in a row");
        blocks.add(band);
        blocks.add(periodCard(today));
        long days = ChronoUnit.DAYS.between(first, today) + 1, months = ChronoUnit.MONTHS.between(first.withDayOfMonth(1), today) + 1;
        double all = store.total(first, today);
        blocks.add(chartSection());
        blocks.add(appsSection());
        blocks.add(calendarSection(today));
        blocks.add(group("Overall", value("Total", "Since " + first.format(DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH)), Ui.time(all)),
                value("Average per day", null, Ui.time(all / days)), value("Average per month", null, Ui.time(all / months))));
    }

    /** A row that ends with its figure. */
    private View value(String title, String detail, String figure) { return row(title, detail, text(figure, 15, ui.bold, ui.ink)); }

    private View band;

    /** The time of today on a band across the page, like the paper band of a Japanese book (帯). The book stands out of it. */
    private View band(String time, String row) {
        int side = column().getPaddingLeft();
        FrameLayout all = new FrameLayout(this);
        LinearLayout band = box(true);
        band.setBackgroundColor(ui.accent);
        band.setGravity(Gravity.CENTER_VERTICAL);
        band.setPadding(side + ui.px(4), ui.px(12), side + ui.px(104), ui.px(14));
        band.addView(text("Today", 14, ui.medium, ui.onAccent));
        TextView t = text(time, 42, ui.bold, ui.onAccent);
        t.setSingleLine();
        t.setAutoSizeTextTypeUniformWithConfiguration(24, 44, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        band.addView(t, lp(-1, ui.px(54), 0));
        band.addView(text(row, 14, ui.regular, ui.onAccent));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL);
        p.setMargins(0, ui.px(12), 0, ui.px(12));
        all.addView(band, p);
        // "To soak in", written from top to bottom.
        TextView name = text("浸\nる", 38, ui.japanese, ui.ink);
        name.setTextSize(38);
        name.setGravity(Gravity.CENTER);
        name.setLineSpacing(0, .74f);
        name.setIncludeFontPadding(false);
        name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        name.setBackground(shape(ui.eink || ui.bg == Color.WHITE ? ui.bg : ui.sunk, ui.line, ui.eink ? 2 : 0, 6));
        if (!ui.eink) name.setElevation(ui.px(3));
        FrameLayout.LayoutParams q = new FrameLayout.LayoutParams(ui.px(74), -1, Gravity.END);
        q.setMargins(0, ui.px(2), side + ui.px(8), ui.px(2));
        all.addView(name, q);
        all.setClipChildren(false);
        return all;
    }

    private View accessCard() {
        LinearLayout l = card("Allow usage access");
        space(l, text("Hitaru reads from Android how long each tracked app is on the screen. In the list that opens, choose Hitaru, and then allow access.", 15, ui.regular, ui.ink), 6);
        space(l, button("Open Usage Access", true, () -> {
            try {
                startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
            } catch (ActivityNotFoundException e) {
                notice("This device has no usage access screen.");
            }
        }), 12);
        if (Build.VERSION.SDK_INT >= 33) {
            space(l, text("If Android blocks the setting, open the app information, and then choose ⋮ → Allow restricted settings.", 14, ui.regular, ui.ink2), 12);
            space(l, button("Open App Information", false, () ->
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())))), 10);
        }
        return l;
    }

    // What the chosen period holds, shared by the sections about it.
    private LocalDate start, end, last;
    private final List<LocalDate[]> periods = new ArrayList<>();
    private LinearLayout apps;

    /** The period, then its four figures: the same page as the statistics of Mimizuku and Terebi. */
    private View periodCard(LocalDate today) {
        LinearLayout l = box(true);
        LinearLayout tabs = box(false);
        String[] names = {"Week", "Month", "Year"};
        for (int i = 0; i < 3; i++) {
            int r = i;
            TextView t = chip(names[i], range == i, () -> { range = r; ago = 0; rise = true; show(); });
            LinearLayout.LayoutParams p = lp(-2, -2, 0);
            if (i > 0) p.leftMargin = ui.px(8);
            tabs.addView(t, p);
        }
        l.addView(tabs);

        // One calendar period at a time, as in Mimizuku and Terebi.
        start = start(today, ago);
        end = start(today, ago - 1).minusDays(1);
        last = end.isAfter(today) ? today : end;
        LinearLayout period = box(false);
        ImageView older = round(R.drawable.back, "Previous " + names[range], false, () -> { ago++; rise = true; show(); });
        ImageView newer = round(R.drawable.next, "Next " + names[range], false, () -> { ago--; rise = true; show(); });
        enable(older, start.isAfter(store.firstDay()));
        enable(newer, ago > 0);
        TextView title = text(range == 0 ? start.format(SHORT) + " – " + end.format(start.getMonth() == end.getMonth() ? DateTimeFormatter.ofPattern("d") : SHORT)
                : range == 1 ? start.format(MONTH) : String.valueOf(start.getYear()), 16, ui.medium, ui.ink2);
        title.setGravity(Gravity.CENTER);
        period.addView(older);
        period.addView(title, lp(0, -2, 1));
        period.addView(newer);
        space(l, period, 14);
        LinearLayout.LayoutParams wide = (LinearLayout.LayoutParams) period.getLayoutParams();
        wide.leftMargin = wide.rightMargin = -ui.px(12);

        double all = store.total(start, last), most = 0;
        int active = 0;
        LocalDate longest = null, from = start.isBefore(store.firstDay()) ? store.firstDay() : start;
        for (LocalDate d = from; !d.isAfter(last); d = d.plusDays(1)) {
            double s = store.total(d, d);
            if (s >= 60) active++;
            if (s > most) { most = s; longest = d; }
        }
        long days = Math.max(1, ChronoUnit.DAYS.between(from, last) + 1);
        LocalDate before = start(today, ago + 1);
        View[] tiles = {
                tile("Immersion time", Ui.time(all), all > 0 ? Ui.time(all / days) + " per day" : null),
                tile("Previous " + names[range].toLowerCase(Locale.ROOT), Ui.time(store.total(before, start.minusDays(1))), null),
                tile("Active days", String.valueOf(active), "Of " + days + (days == 1 ? " day" : " days")),
                tile("Longest day", Ui.time(most), longest == null ? null : longest.format(DateTimeFormatter.ofPattern(range == 0 ? "EEEE" : "EEE, MMM d", Locale.ENGLISH)))};
        int across = getResources().getConfiguration().screenWidthDp >= 600 ? 4 : 2;
        for (int i = 0; i < tiles.length; i += across) {
            LinearLayout line = box(false);
            for (int j = i; j < i + across; j++) {
                LinearLayout.LayoutParams p = lp(0, -1, 1);
                if (j > i) p.leftMargin = ui.px(12);
                line.addView(tiles[j], p);
            }
            space(l, line, i == 0 ? 10 : 12);
        }
        return l;
    }

    /** A figure on its card: the number large, its units small. */
    private View tile(String label, String figure, String detail) {
        LinearLayout l = card(null);
        l.setPadding(ui.px(18), ui.px(16), ui.px(12), ui.px(16));
        l.addView(text(label, 13, ui.medium, ui.ink2));
        android.text.SpannableString s = new android.text.SpannableString(figure);
        for (java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\s?[a-z]+\\s?").matcher(figure); m.find(); ) {
            s.setSpan(new android.text.style.AbsoluteSizeSpan(16, true), m.start(), m.end(), 0);
            s.setSpan(new android.text.style.ForegroundColorSpan(ui.ink2), m.start(), m.end(), 0);
        }
        TextView n = text("", 30, ui.bold, ui.ink);
        n.setText(s);
        n.setSingleLine();
        n.setIncludeFontPadding(false);
        space(l, n, 5);
        if (detail != null) space(l, text(detail, 13, ui.regular, ui.ink2), 5);
        return l;
    }

    private TextView heading(String title) {
        TextView t = text(title, 17, ui.bold, ui.ink);
        t.setIncludeFontPadding(false);
        return t;
    }

    private View chartSection() {
        LinearLayout l = box(true);
        boolean weeks = range == 1;
        l.addView(heading(range == 0 ? "Time per Day" : weeks ? "Time per Week" : "Time per Month"));
        periods.clear();
        List<double[]> values = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        int filled = 0, past = 0, top = -1;
        double most = 0;
        for (LocalDate from = start, to; !from.isAfter(end); from = to.plusDays(1)) {
            to = range == 0 ? from : weeks ? Store.monday(from).plusDays(6) : from.plusMonths(1).minusDays(1);
            if (to.isAfter(end)) to = end;
            labels.add(range == 0 ? from.format(DateTimeFormatter.ofPattern("EEE d", Locale.ENGLISH)) : range == 2 ? from.format(DateTimeFormatter.ofPattern("MMMMM", Locale.ENGLISH))
                    : from.equals(to) ? String.valueOf(from.getDayOfMonth()) : from.getDayOfMonth() + "–" + to.getDayOfMonth());
            periods.add(new LocalDate[] {from, to});
            double[] v = new double[7];
            double sum = 0;
            for (Map.Entry<String, Double> e : store.between(from, to).entrySet()) { v[store.slot(e.getKey())] += e.getValue(); sum += e.getValue(); }
            values.add(v);
            if (!from.isAfter(last)) past++;
            if (sum >= 1) filled++;
            if (sum > most) { most = sum; top = periods.size() - 1; }
        }
        String unit = range == 0 ? "day" : weeks ? "week" : "month";
        String summary = top < 0 ? "No immersion" : filled + " of " + past + " " + unit + (past == 1 ? "" : "s") + ", longest: " + Ui.time(most) + ", " + name(top);
        TextView readout = text(summary, 13, ui.regular, ui.ink2);
        readout.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        space(l, readout, 6);
        Bars bars = new Bars(this, ui, values, labels, i -> {
            // Without a selected column, the whole period.
            LocalDate from = i < 0 ? start : periods.get(i)[0], to = i < 0 ? end : periods.get(i)[1];
            double sum = store.total(from, to);
            readout.setText(i < 0 ? summary : name(i) + ", " + (sum < 1 ? "no immersion" : Ui.time(sum)));
            fillApps(from, to);
        });
        bars.past = past;
        bars.setContentDescription("Immersion time per " + unit + ". The apps of the selected column are listed below.");
        LinearLayout.LayoutParams p = lp(-1, ui.px(ui.eink ? 190 : 231), 0);
        p.topMargin = ui.px(6);
        l.addView(bars, p);
        if (rise && !ui.eink) bars.rise();
        rise = false;
        return l;
    }

    private String name(int i) {
        LocalDate from = periods.get(i)[0], to = periods.get(i)[1];
        return range == 2 ? from.format(DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)) : from.equals(to) ? from.format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.ENGLISH)) : from.format(SHORT) + "–" + to.getDayOfMonth();
    }

    private View appsSection() {
        LinearLayout l = box(true);
        l.addView(heading("Apps"));
        apps = box(true);
        apps.setBackground(shape(ui.surface, ui.line, ui.eink ? 2 : 0, 14));
        space(l, apps, 10);
        fillApps(start, end);
        return l;
    }

    private void fillApps(LocalDate from, LocalDate to) {
        if (apps == null) return;
        apps.removeAllViews();
        rows(apps, store.between(from, to));
    }

    /** The first day of the week, month, or year, `back` before the current one. */
    private LocalDate start(LocalDate today, int back) {
        return range == 0 ? Store.monday(today).minusWeeks(back) : range == 1 ? today.withDayOfMonth(1).minusMonths(back) : today.withDayOfYear(1).minusYears(back);
    }

    private void enable(View v, boolean on) {
        v.setEnabled(on);
        v.setAlpha(on ? 1 : ui.eink ? 0 : .3f);
    }

    private View calendarSection(LocalDate today) {
        LinearLayout l = box(true);
        l.addView(heading("Calendar"));
        TextView caption = text("", 13, ui.regular, ui.ink2);
        java.util.function.Consumer<LocalDate> select = d -> caption.setText((d.equals(today) ? "Today" : d.format(DAY)) + ", " + Ui.time(store.total(d, d)));
        Year year = new Year(this, ui, store, select);
        year.setContentDescription("Immersion time per day. The selected day is written below.");
        select.accept(today);
        space(l, caption, 6);
        space(l, year, 12);
        LinearLayout scale = box(false);
        scale.addView(text("Less", 13, ui.regular, ui.ink2));
        View steps = new View(this) {
            final float cell = ui.px(ui.eink ? 24 : 19);
            @Override protected void onMeasure(int w, int h) { setMeasuredDimension((int) (cell * 5 + ui.px(12)), (int) cell); }
            @Override protected void onDraw(Canvas g) {
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                for (int i = 0; i < 5; i++) Year.square(g, ui.px(6) + i * cell, 0, cell, i, ui, p);
            }
        };
        scale.addView(steps);
        scale.addView(text("More than 1 h", 13, ui.regular, ui.ink2));
        space(l, scale, 8);
        return l;
    }

    private void settingsScreen() {
        header(true, "Settings");

        blocks.add(group("Display", toggle("E-ink mode", "Black on white, patterns instead of colors, and pages instead of scrolling.", store.eink(), on -> {
            saveFields();
            store.prefs.edit().putBoolean("eink", on).apply();
            recreate();
        })));

        url = field(store.server(), "https://…");
        blocks.add(group("Mimizuku", setting("Address", "The listening time comes from the Mimizuku server, with the YouTube time it reads from the browser. Leave it empty to count the Mimizuku app like the others.", url)));

        List<View> devices = new ArrayList<>();
        code = field(store.code(), "xxxx-xxxx-xxxx");
        address = field(store.addresses(), "Optional");
        devices.add(setting("Sync code", "Shown by the hub on the computer, which adds up the time of several devices.", code));
        devices.add(setting("Address of the computer", "Can stay empty on the same Wi-Fi.", address));
        for (Store.Device d : store.otherDevices())
            devices.add(row(d.name, "Last synchronized " + new java.text.SimpleDateFormat("MMM d, HH:mm", Locale.ENGLISH).format(new Date(d.at)), null));
        blocks.add(group("Other Devices", devices.toArray(new View[0])));

        List<Map.Entry<String, String>> apps = new ArrayList<>(store.launcherApps().entrySet());
        apps.removeIf(a -> store.fromServer(a.getKey()));
        apps.sort(Comparator.comparing(a -> !store.isTracked(a.getKey()))); // stable: tracked first, then by name
        // On e-ink a card cannot be cut by a page, so the list is made of several.
        int size = ui.eink ? 6 : Math.max(1, apps.size());
        for (int i = 0; i < apps.size(); i += size) {
            List<View> rows = new ArrayList<>();
            for (Map.Entry<String, String> a : apps.subList(i, Math.min(apps.size(), i + size)))
                rows.add(toggle(a.getValue(), null, store.isTracked(a.getKey()), on -> tracking.execute(() -> store.track(a.getKey(), a.getValue(), on))));
            blocks.add(group(i == 0 ? "Tracked Apps" : null, rows.toArray(new View[0])));
        }
    }

    private EditText url, code, address;

    /** The fields are saved as soon as they are left, without a button. */
    private boolean saveFields() {
        if (url == null) return false;
        String server = store.server(), before = store.code() + " " + store.addresses();
        store.setServer(url.getText().toString());
        if (!(code.getText().toString().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "") + " " + address.getText().toString().trim()).equals(before))
            store.setComputer(code.getText().toString(), address.getText().toString());
        boolean changed = !server.equals(store.server()) || !before.equals(store.code() + " " + store.addresses());
        if (changed) sync();
        return changed;
    }

    @Override protected void onPause() {
        super.onPause();
        saveFields();
    }

    /** A title, and its rows on one card. */
    private View group(String title, View... rows) {
        LinearLayout l = box(true);
        if (title != null) {
            TextView t = text(title, 17, ui.bold, ui.ink);
            t.setPadding(0, ui.px(10), 0, ui.px(10));
            l.addView(t);
        }
        LinearLayout card = box(true);
        card.setBackground(shape(ui.surface, ui.line, ui.eink ? 2 : 0, 14));
        for (int i = 0; i < rows.length; i++) {
            if (i > 0) card.addView(rule(), lp(-1, Math.max(1, ui.px(1)), 0));
            card.addView(rows[i]);
        }
        l.addView(card, lp(-1, -2, 0));
        l.setTag(GROUP);
        return l;
    }

    private LinearLayout row(String title, String detail, View control) {
        LinearLayout l = box(false), words = box(true);
        l.setPadding(ui.px(18), ui.px(13), ui.px(18), ui.px(13));
        words.addView(text(title, 15, ui.medium, ui.ink));
        if (detail != null) {
            TextView d = text(detail, 13, ui.regular, ui.ink2);
            d.setPadding(0, ui.px(2), 0, 0);
            words.addView(d);
        }
        l.addView(words, lp(0, -2, 1));
        if (control != null) {
            LinearLayout.LayoutParams p = lp(-2, -2, 0);
            p.leftMargin = ui.px(16);
            l.addView(control, p);
        }
        return l;
    }

    /** A row with its field below the words. */
    private View setting(String title, String detail, EditText field) {
        LinearLayout l = row(title, detail, null);
        l.setOrientation(LinearLayout.VERTICAL);
        l.getChildAt(0).setLayoutParams(lp(-1, -2, 0));
        field.setContentDescription(title);
        space(l, field, 9);
        return l;
    }

    private EditText field(String value, String hint) {
        EditText e = new EditText(this);
        e.setText(value);
        e.setHint(hint);
        e.setSingleLine();
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        e.setTypeface(ui.regular);
        e.setTextSize(15);
        e.setTextColor(ui.ink);
        e.setHintTextColor(ui.ink2);
        e.setBackground(shape(ui.eink ? ui.bg : ui.sunk, ui.line, ui.eink ? 2 : 0, 10));
        e.setPadding(ui.px(13), 0, ui.px(13), 0);
        e.setMinHeight(ui.px(44));
        e.setOnFocusChangeListener((v, in) -> { if (!in && saveFields()) notice("Saved"); });
        e.setOnEditorActionListener((v, a, k) -> { if (saveFields()) notice("Saved"); return false; });
        return e;
    }

    private View toggle(String label, String detail, boolean on, java.util.function.Consumer<Boolean> change) {
        Toggle t = new Toggle(this, ui, on);
        LinearLayout l = row(label, detail, t);
        l.setMinimumHeight(ui.px(52));
        t.setContentDescription(label);
        t.setOnCheckedChangeListener((v, now) -> change.accept(now));
        l.setOnClickListener(v -> t.toggle());
        return l;
    }
}
