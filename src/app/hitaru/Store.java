package app.hitaru;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Process;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Seconds per day and per source. A source is the package name of a tracked app, or "mimizuku" and
 * "youtube", which come from the statistics of the Mimizuku server.
 */
final class Store {
    static final String MIMIZUKU = "mimizuku", YOUTUBE = "youtube";
    private static final String MIMIZUKU_APP = "app.mimizuku";
    /** Opens over the page being read, so its time belongs to the app underneath. */
    private static final String FUKIDASHI = "app.explain";
    private static final long BACKFILL = 10 * 86400_000L;
    // Values of UsageEvents.Event; some have a name only in later versions of Android.
    private static final int RESUMED = 1, PAUSED = 2, SCREEN_OFF = 16, LOCKED = 17, STOPPED = 23, SHUTDOWN = 26, STARTUP = 27;

    private static Store instance;
    private final Context c;
    final SharedPreferences prefs;
    /** day (YYYY-MM-DD) to source to seconds */
    private final TreeMap<String, Map<String, Double>> days = new TreeMap<>();
    private final List<String> tracked = new ArrayList<>();
    boolean serverFailed;

    static synchronized Store get(Context c) {
        if (instance == null) instance = new Store(c.getApplicationContext());
        return instance;
    }

    private Store(Context c) {
        this.c = c;
        prefs = c.getSharedPreferences("hitaru", Context.MODE_PRIVATE);
        try {
            JSONObject all = new JSONObject(prefs.getString("days", "{}"));
            for (Iterator<String> i = all.keys(); i.hasNext(); ) {
                String day = i.next();
                JSONObject o = all.getJSONObject(day);
                Map<String, Double> m = new HashMap<>();
                for (Iterator<String> j = o.keys(); j.hasNext(); ) { String k = j.next(); m.put(k, o.getDouble(k)); }
                days.put(day, m);
            }
        } catch (JSONException e) {
            // Keep the unreadable text instead of writing over it.
            prefs.edit().putString("days_damaged", prefs.getString("days", "")).apply();
        }
        for (String p : prefs.getString("tracked", "").split("\n")) if (!p.isEmpty()) tracked.add(p);
    }

    private synchronized void save() {
        JSONObject all = new JSONObject();
        try {
            for (Map.Entry<String, Map<String, Double>> d : days.entrySet()) {
                JSONObject o = new JSONObject();
                for (Map.Entry<String, Double> s : d.getValue().entrySet()) o.put(s.getKey(), Math.round(s.getValue() * 10) / 10.0);
                all.put(d.getKey(), o);
            }
        } catch (JSONException e) { throw new IllegalStateException(e); }
        prefs.edit().putString("days", all.toString()).putString("tracked", String.join("\n", tracked)).apply();
    }

    // ---------- settings ----------

    boolean eink() { return prefs.getBoolean("eink", c.getResources().getBoolean(R.bool.eink_default)); }

    String server() { return prefs.getString("server", c.getString(R.string.server_default)); }

    void setServer(String url) {
        url = url.trim().replaceAll("/+$", "");
        if (!url.isEmpty() && !url.contains("://")) url = "https://" + url;
        prefs.edit().putString("server", url).apply();
    }

    /** Apps with an icon in the launcher: package to label, by label. */
    LinkedHashMap<String, String> launcherApps() {
        PackageManager pm = c.getPackageManager();
        TreeMap<String, String> byLabel = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            String p = r.activityInfo.packageName;
            if (!p.equals(c.getPackageName())) byLabel.put(r.activityInfo.applicationInfo.loadLabel(pm) + "\0" + p, p);
        }
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : byLabel.entrySet()) out.put(e.getValue(), e.getKey().substring(0, e.getKey().indexOf('\0')));
        return out;
    }

    synchronized boolean isTracked(String pkg) { return tracked.contains(pkg); }

    /** With a server address, the time of Mimizuku comes from there, and counting its app too would double it. */
    boolean fromServer(String pkg) { return pkg.equals(MIMIZUKU_APP) && !server().isEmpty(); }

    synchronized void track(String pkg, String label, boolean on) {
        if (!on) { tracked.remove(pkg); save(); return; }
        if (tracked.contains(pkg)) return;
        tracked.add(pkg);
        SharedPreferences.Editor e = prefs.edit().putString("name." + pkg, label);
        if (prefs.getInt("slot." + pkg, -1) < 0) {
            int next = prefs.getInt("slots", 0);
            e.putInt("slot." + pkg, next).putInt("slots", next + 1);
        }
        e.apply();
        // Time from before the app was tracked, unless some is already counted.
        boolean known = false;
        for (Map<String, Double> d : days.values()) known |= d.containsKey(pkg) || pkg.equals(MIMIZUKU_APP) && d.containsKey(MIMIZUKU);
        long cursor = prefs.getLong("cursor", 0);
        if (!known && cursor > 0 && allowed()) scan(cursor - BACKFILL, cursor, Collections.singleton(pkg), new String[3]);
        save();
    }

    /** Tracks Terebi, Chimahon, and Mimizuku the first time each one is seen on the device. */
    private synchronized void trackKnownApps() {
        Set<String> seen = new HashSet<>(prefs.getStringSet("seen", new HashSet<>()));
        boolean changed = false;
        for (Map.Entry<String, String> a : launcherApps().entrySet()) {
            String p = a.getKey();
            boolean known = p.startsWith("com.telly.player") || p.startsWith("app.chimahon") || p.equals(MIMIZUKU_APP) && !fromServer(p);
            if (known && seen.add(p)) { changed = true; track(p, a.getValue(), true); }
        }
        if (changed) prefs.edit().putStringSet("seen", seen).apply();
    }

    String name(String source) {
        if (source.equals(MIMIZUKU)) return "Mimizuku";
        if (source.equals(YOUTUBE)) return "YouTube";
        return prefs.getString("name." + source, source);
    }

    /** Fixed color of a source: 0 to 5, or 6 for the apps beyond the palette. */
    int slot(String s) {
        if (s.equals(MIMIZUKU) || s.equals(MIMIZUKU_APP)) return 0;
        if (s.startsWith("com.telly.player")) return 1;
        if (s.startsWith("app.chimahon")) return 2;
        if (s.equals(YOUTUBE)) return 3;
        int known = 0, mine = prefs.getInt("slot." + s, 99);
        for (String k : prefs.getAll().keySet()) {
            if (k.startsWith("slot.") && (k.startsWith("slot.com.telly.player") || k.startsWith("slot.app.chimahon") || k.equals("slot." + MIMIZUKU_APP))
                    && prefs.getInt(k, 0) < mine) known++;
        }
        return Math.min(6, 4 + mine - known);
    }

    // ---------- counting ----------

    boolean allowed() {
        AppOpsManager ops = c.getSystemService(AppOpsManager.class);
        int mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName());
        return mode == AppOpsManager.MODE_ALLOWED;
    }

    synchronized void countApps() {
        trackKnownApps();
        if (!allowed()) return;
        long now = System.currentTimeMillis(), cursor = prefs.getLong("cursor", 0);
        if (cursor > now) cursor = now; // the clock was set back
        boolean first = cursor == 0;
        // The app on the screen at the end of the last count: credited package, package, and activity.
        String[] open = first ? new String[3] : Arrays.copyOf(prefs.getString("open", "").split("\n", 3), 3);
        if (open[0] != null && open[0].isEmpty()) open[0] = null;
        scan(first ? now - BACKFILL : cursor, now, new HashSet<>(tracked), open);
        prefs.edit().putLong("cursor", now)
                .putString("open", open[0] == null ? "" : open[0] + "\n" + open[1] + "\n" + open[2]).apply();
        save();
    }

    /** Adds the time each app of `apps` was in front between two moments. `open` is updated. */
    private void scan(long from, long to, Set<String> apps, String[] open) {
        UsageEvents events = c.getSystemService(UsageStatsManager.class).queryEvents(from, to);
        if (events == null) return;
        UsageEvents.Event e = new UsageEvents.Event();
        long start = from, last = from, closedAt = 0;
        String closed = null;
        while (events.hasNextEvent()) {
            events.getNextEvent(e);
            int type = e.getEventType();
            long t = e.getTimeStamp();
            String pkg = e.getPackageName(), cls = String.valueOf(e.getClassName());
            boolean end = false;
            if (type == RESUMED) end = true;
            else if (type == PAUSED || type == STOPPED) end = open[0] != null && pkg.equals(open[1]) && cls.equals(open[2]);
            else if (type == SCREEN_OFF || type == LOCKED || type == SHUTDOWN || type == STARTUP) end = true;
            if (end && open[0] != null) {
                // A start without a shutdown means the power went out: nothing is known after the last event.
                add(open[0], start, type == STARTUP ? last : t, apps);
                closed = open[0];
                closedAt = t;
                open[0] = null;
            }
            if (type == RESUMED) {
                String credit = pkg;
                if (pkg.equals(FUKIDASHI) && !apps.contains(pkg) && closed != null && t - closedAt < 3000) credit = closed;
                open[0] = credit;
                open[1] = pkg;
                open[2] = cls;
                start = t;
            }
            last = t;
        }
        if (open[0] != null) add(open[0], start, to, apps);
    }

    private void add(String source, long from, long to, Set<String> apps) {
        if (!apps.contains(source) || fromServer(source)) return;
        ZoneId zone = ZoneId.systemDefault();
        while (from < to) {
            LocalDate day = Instant.ofEpochMilli(from).atZone(zone).toLocalDate();
            long midnight = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), stop = Math.min(to, midnight);
            days.computeIfAbsent(day.toString(), k -> new HashMap<>()).merge(source, (stop - from) / 1000.0, Double::sum);
            from = stop;
        }
    }

    /** Reads the daily time from Mimizuku. Its server keeps everything, so a missed day comes back later. */
    void fetchMimizuku() {
        String url = server();
        if (url.isEmpty()) { serverFailed = false; return; }
        try {
            HttpURLConnection h = (HttpURLConnection) new URL(url + "/api/stats").openConnection();
            h.setConnectTimeout(15000);
            h.setReadTimeout(20000);
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                merge(new JSONObject(out.toString("UTF-8")));
            } finally { h.disconnect(); }
            serverFailed = false;
        } catch (Exception e) {
            serverFailed = true;
        }
    }

    private synchronized void merge(JSONObject stats) throws JSONException {
        Set<String> exact = new HashSet<>();
        JSONArray recent = stats.getJSONObject("tabs").getJSONObject("day").getJSONArray("periods");
        for (int i = 0; i < recent.length(); i++) {
            JSONObject p = recent.getJSONObject(i);
            double youtube = p.optDouble("mikan", 0);
            exact.add(p.getString("start"));
            set(p.getString("start"), MIMIZUKU, p.getDouble("seconds") - youtube);
            set(p.getString("start"), YOUTUBE, youtube);
        }
        // Older days come as one total. The share of YouTube is only known for the whole week.
        Map<String, Double> share = new HashMap<>();
        JSONArray weeks = stats.getJSONObject("tabs").getJSONObject("week").getJSONArray("periods");
        for (int i = 0; i < weeks.length(); i++) {
            JSONObject p = weeks.getJSONObject(i);
            if (p.getDouble("seconds") > 0) share.put(p.getString("start"), p.optDouble("mikan", 0) / p.getDouble("seconds"));
        }
        JSONArray older = stats.getJSONArray("heatmap");
        for (int i = 0; i < older.length(); i++) {
            String day = older.getJSONObject(i).getString("day");
            double total = older.getJSONObject(i).getDouble("seconds");
            Map<String, Double> d = days.get(day);
            if (exact.contains(day) || total <= 0 || d != null && (d.containsKey(MIMIZUKU) || d.containsKey(YOUTUBE))) continue;
            double y = share.getOrDefault(monday(LocalDate.parse(day)).toString(), 0.0);
            set(day, MIMIZUKU, total * (1 - y));
            set(day, YOUTUBE, total * y);
        }
        save();
    }

    private void set(String day, String source, double seconds) {
        if (seconds >= 1) days.computeIfAbsent(day, k -> new HashMap<>()).put(source, seconds);
        else if (days.containsKey(day)) days.get(day).remove(source);
    }

    // ---------- reading ----------

    static LocalDate monday(LocalDate d) { return d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)); }

    /** Seconds per source, both days included. */
    synchronized Map<String, Double> between(LocalDate from, LocalDate to) {
        Map<String, Double> out = new HashMap<>();
        for (Map<String, Double> d : days.subMap(from.toString(), true, to.toString(), true).values())
            for (Map.Entry<String, Double> s : d.entrySet()) out.merge(s.getKey(), s.getValue(), Double::sum);
        return out;
    }

    double total(LocalDate from, LocalDate to) {
        double t = 0;
        for (double s : between(from, to).values()) t += s;
        return t;
    }

    synchronized LocalDate firstDay() {
        for (Map.Entry<String, Map<String, Double>> d : days.entrySet())
            for (double s : d.getValue().values()) if (s >= 1) return LocalDate.parse(d.getKey());
        return LocalDate.now();
    }

    /** Days in a row with at least one minute. Today does not break it while it has none yet. */
    int streak() {
        LocalDate d = LocalDate.now();
        if (total(d, d) < 60) d = d.minusDays(1);
        int n = 0;
        for (; total(d, d) >= 60; d = d.minusDays(1)) n++;
        return n;
    }
}
