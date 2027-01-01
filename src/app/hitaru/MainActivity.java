package app.hitaru;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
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

    private Store store;
    private Ui ui;
    private FrameLayout root;
    private boolean settings;
    private int range, page, pages = 1;
    /** The blocks of the screen, from top to bottom. */
    private final List<View> blocks = new ArrayList<>();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = Store.get(this);
        ui = new Ui(this, store.eink());
        if (state != null) { settings = state.getBoolean("settings"); range = state.getInt("range"); page = state.getInt("page"); }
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
        if (settings) { settings = false; page = 0; show(); sync(); } else finish();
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
        l.setBackground(shape(ui.surface, ui.line, ui.eink ? 1.5f : 0.7f, 14));
        l.setPadding(ui.px(16), ui.px(14), ui.px(16), ui.px(14));
        if (title != null) l.addView(text(title, 16, ui.bold, ui.ink));
        return l;
    }

    private TextView button(String label, boolean main, Runnable action) {
        TextView t = text(label, 15, ui.medium, main ? ui.eink ? Color.WHITE : ui.surface : ui.ink);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(ui.px(46));
        t.setPadding(ui.px(16), ui.px(8), ui.px(16), ui.px(8));
        t.setBackground(main ? shape(ui.accent, 0, 0, 10) : shape(ui.surface, ui.line, ui.eink ? 1.5f : 1, 10));
        t.setOnClickListener(v -> action.run());
        return t;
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
            LinearLayout row = box(false);
            row.addView(swatch(store.slot(e.getKey())));
            TextView name = text(store.name(e.getKey()), 15, ui.regular, ui.ink);
            name.setPadding(ui.px(10), 0, ui.px(10), 0);
            row.addView(name, lp(0, -2, 1));
            row.addView(text(Ui.time(e.getValue()), 15, ui.medium, ui.ink));
            space(into, row, 9);
        }
        if (list.isEmpty()) space(into, text("No immersion time.", 15, ui.regular, ui.ink2), 9);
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
        for (View b : blocks) space(column, b, column.getChildCount() == 0 ? 0 : 12);
        ScrollView s = new ScrollView(this);
        s.setVerticalScrollBarEnabled(false);
        s.addView(column);
        root.addView(s);
        s.post(() -> s.scrollTo(0, scrolled));
    }

    private LinearLayout column() {
        LinearLayout l = box(true);
        int side = Math.max(ui.px(16), (getResources().getDisplayMetrics().widthPixels - ui.px(680)) / 2);
        l.setPadding(side, ui.px(10), side, ui.px(20));
        return l;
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
            space(column, b, column.getChildCount() == 0 ? 0 : 12);
            column.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), 0);
            if (column.getMeasuredHeight() > h - bar && column.getChildCount() > 1) {
                column.removeView(b);
                all.add(column = column());
                space(column, b, 0);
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

    private void header(String title, String action, Runnable run) {
        LinearLayout h = box(false);
        h.addView(text(title, 24, ui.bold, ui.ink), lp(0, -2, 1));
        h.addView(button(action, false, run));
        blocks.add(h);
    }

    private void overview() {
        LocalDate today = LocalDate.now(), first = store.firstDay();
        header("Hitaru", "Settings", () -> { settings = true; page = 0; show(); });
        if (!store.allowed()) blocks.add(accessCard());
        if (store.serverFailed) blocks.add(text("Mimizuku is not reachable. Its last known time is shown.", 14, ui.regular, ui.ink2));

        LinearLayout now = card(null);
        now.addView(text("Today", 15, ui.medium, ui.ink2));
        now.addView(text(Ui.time(store.total(today, today)), 48, ui.bold, ui.ink));
        int streak = store.streak();
        now.addView(text(streak == 0 ? "No current streak" : streak == 1 ? "1 day in a row" : streak + " days in a row", 15, ui.regular, ui.ink2));
        double all = store.total(first, today);
        long days = ChronoUnit.DAYS.between(first, today) + 1, months = ChronoUnit.MONTHS.between(first.withDayOfMonth(1), today) + 1;
        String[][] figures = {
                {"This week", Ui.time(store.total(Store.monday(today), today))}, {"This month", Ui.time(store.total(today.withDayOfMonth(1), today))},
                {"All time", Ui.time(all)}, {"Average per day", Ui.time(all / days)}, {"Average per month", Ui.time(all / months)},
                {"Since", first.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH))}};
        int across = getResources().getConfiguration().screenWidthDp >= 600 ? 3 : 2;
        for (int i = 0; i < figures.length; i += across) {
            LinearLayout pair = box(false);
            for (int j = i; j < i + across; j++) {
                LinearLayout f = box(true);
                f.addView(text(figures[j][0], 13, ui.regular, ui.ink2));
                f.addView(text(figures[j][1], 18, ui.medium, ui.ink));
                pair.addView(f, lp(0, -2, 1));
            }
            space(now, pair, 14);
        }
        blocks.add(now);
        blocks.add(chartCard(today));
        blocks.add(calendarCard(today));
    }

    private View accessCard() {
        LinearLayout l = card("Allow usage access");
        space(l, text("Hitaru reads from Android how long each tracked app is on the screen. In the list that opens, choose Hitaru, and then allow access.", 15, ui.regular, ui.ink), 6);
        space(l, button("Open Usage Access", true, () -> {
            try {
                startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, "This device has no usage access screen.", Toast.LENGTH_LONG).show();
            }
        }), 12);
        if (Build.VERSION.SDK_INT >= 33) {
            space(l, text("If Android blocks the setting, open the app information, and then choose ⋮ → Allow restricted settings.", 14, ui.regular, ui.ink2), 12);
            space(l, button("Open App Information", false, () ->
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())))), 10);
        }
        return l;
    }

    private View chartCard(LocalDate today) {
        LinearLayout l = card("Immersion time");
        LinearLayout tabs = box(false);
        String[] names = {"Days", "Weeks", "Months"};
        for (int i = 0; i < 3; i++) {
            int r = i;
            TextView t = button(names[i], range == i, () -> { range = r; show(); });
            t.setSelected(range == i);
            LinearLayout.LayoutParams p = lp(0, -2, 1);
            if (i > 0) p.leftMargin = ui.px(8);
            tabs.addView(t, p);
        }
        space(l, tabs, 10);

        List<LocalDate[]> periods = new ArrayList<>();
        List<double[]> values = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        int n = range == 0 ? 7 : range == 1 ? 8 : 12;
        for (int i = n - 1; i >= 0; i--) {
            LocalDate from, to;
            if (range == 0) { from = to = today.minusDays(i); labels.add(from.format(DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH))); }
            else if (range == 1) { from = Store.monday(today).minusWeeks(i); to = from.plusDays(6); labels.add(from.format(DateTimeFormatter.ofPattern("M/d", Locale.ENGLISH))); }
            else { from = today.withDayOfMonth(1).minusMonths(i); to = from.plusMonths(1).minusDays(1); labels.add(from.format(DateTimeFormatter.ofPattern("MMMMM", Locale.ENGLISH))); }
            periods.add(new LocalDate[] {from, to});
            double[] v = new double[7];
            for (Map.Entry<String, Double> e : store.between(from, to).entrySet()) v[store.slot(e.getKey())] += e.getValue();
            values.add(v);
        }
        LinearLayout detail = box(true);
        java.util.function.IntConsumer select = i -> {
            LocalDate from = periods.get(i)[0], to = periods.get(i)[1];
            Map<String, Double> times = store.between(from, to);
            detail.removeAllViews();
            LinearLayout head = box(false);
            String name = range == 0 ? i == n - 1 ? "Today" : from.format(DAY) : range == 1 ? from.format(SHORT) + " – " + to.format(SHORT) : from.format(MONTH);
            head.addView(text(name, 15, ui.bold, ui.ink), lp(0, -2, 1));
            head.addView(text(Ui.time(times.values().stream().mapToDouble(x -> x).sum()), 15, ui.bold, ui.ink));
            detail.addView(head);
            rows(detail, times);
        };
        Bars bars = new Bars(this, ui, values, labels, n - 1, select);
        bars.setContentDescription("Immersion time per period. The selected period is listed below.");
        LinearLayout.LayoutParams p = lp(-1, ui.px(190), 0);
        p.topMargin = ui.px(14);
        l.addView(bars, p);
        select.accept(n - 1);
        space(l, detail, 12);
        return l;
    }

    private View calendarCard(LocalDate today) {
        LinearLayout l = card("Calendar");
        TextView caption = text("", 15, ui.medium, ui.ink);
        java.util.function.Consumer<LocalDate> select = d -> caption.setText((d.equals(today) ? "Today" : d.format(DAY)) + ": " + Ui.time(store.total(d, d)));
        Year year = new Year(this, ui, store, select);
        year.setContentDescription("Immersion time per day. The selected day is written below.");
        space(l, year, 10);
        select.accept(today);
        space(l, caption, 10);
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
        header("Settings", "Done", this::back);

        LinearLayout look = card(null);
        look.addView(toggle("E-ink mode", store.eink(), on -> {
            store.prefs.edit().putBoolean("eink", on).apply();
            recreate();
        }));
        look.addView(text("Black on white, patterns instead of colors, and pages instead of scrolling.", 14, ui.regular, ui.ink2));
        blocks.add(look);

        LinearLayout mimizuku = card("Mimizuku address");
        space(mimizuku, text("The listening time comes from the Mimizuku server, with the YouTube time it reads from the browser. Leave it empty to count the Mimizuku app like the others.", 14, ui.regular, ui.ink2), 4);
        EditText url = field(store.server(), "https://…");
        space(mimizuku, url, 10);
        space(mimizuku, button("Save", true, () -> {
            store.setServer(url.getText().toString());
            back();
        }), 10);
        blocks.add(mimizuku);

        LinearLayout devices = card("Other devices");
        List<Store.Device> others = store.otherDevices();
        space(devices, text(others.isEmpty() ? "A computer can add up the time of several devices. Type the sync code that its hub shows. On the same Wi-Fi, the address can stay empty."
                : "Their time is included in all figures.", 14, ui.regular, ui.ink2), 4);
        for (Store.Device d : others) {
            LinearLayout row = box(false);
            TextView name = text(d.name, 15, ui.regular, ui.ink);
            name.setPadding(0, 0, ui.px(10), 0);
            row.addView(name, lp(0, -2, 1));
            row.addView(text(new java.text.SimpleDateFormat("MMM d, HH:mm", Locale.ENGLISH).format(new Date(d.at)), 15, ui.medium, ui.ink));
            space(devices, row, 9);
        }
        EditText code = field(store.code(), "Sync code"), address = field(store.addresses(), "Address of the computer (optional)");
        space(devices, code, 10);
        space(devices, address, 8);
        space(devices, button("Save", true, () -> {
            store.setComputer(code.getText().toString(), address.getText().toString());
            back();
        }), 10);
        blocks.add(devices);

        blocks.add(text("Tracked apps", 16, ui.bold, ui.ink));
        List<Map.Entry<String, String>> apps = new ArrayList<>(store.launcherApps().entrySet());
        apps.sort(Comparator.comparing(a -> !store.isTracked(a.getKey()))); // stable: tracked first, then by name
        for (Map.Entry<String, String> a : apps) {
            if (store.fromServer(a.getKey())) continue;
            blocks.add(toggle(a.getValue(), store.isTracked(a.getKey()), on -> new Thread(() -> store.track(a.getKey(), a.getValue(), on)).start()));
        }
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
        e.setBackground(shape(ui.surface, ui.line, ui.eink ? 1.5f : 1, 10));
        e.setPadding(ui.px(12), ui.px(12), ui.px(12), ui.px(12));
        return e;
    }

    private View toggle(String label, boolean on, java.util.function.Consumer<Boolean> change) {
        CheckBox b = new CheckBox(this);
        b.setText(label);
        b.setTextSize(ui.eink ? 17.5f : 16);
        b.setTypeface(ui.regular);
        b.setTextColor(ui.ink);
        if (ui.eink) b.setButtonTintList(android.content.res.ColorStateList.valueOf(Color.BLACK));
        b.setPadding(ui.px(8), ui.px(6), 0, ui.px(6));
        b.setChecked(on);
        b.setOnCheckedChangeListener((v, now) -> change.accept(now));
        return b;
    }
}
