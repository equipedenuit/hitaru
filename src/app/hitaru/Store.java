package app.hitaru;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Process;
import android.provider.Settings;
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
    /** Time of a whole week, month, or year, from before the app counted each day. */
    static final class Past {
        final String source; final long from, to; final double seconds;
        Past(String source, long from, long to, double seconds) { this.source = source; this.from = from; this.to = to; this.seconds = seconds; }
    }

    static final class Device {
        String name = "";
        long at;
        /** day (YYYY-MM-DD) to source to seconds */
        final TreeMap<String, Map<String, Double>> days = new TreeMap<>();
        final List<Past> past = new ArrayList<>();
        /** Apps that are not tracked on this device any more: their time is kept, but it is not shown. */
        Set<String> off = new HashSet<>();

        void read(JSONObject o) throws JSONException {
            name = o.optString("name");
            at = o.optLong("at");
            JSONObject all = o.getJSONObject("days");
            for (Iterator<String> i = all.keys(); i.hasNext(); ) {
                String day = i.next();
                JSONObject d = all.getJSONObject(day);
                Map<String, Double> m = new HashMap<>();
                for (Iterator<String> j = d.keys(); j.hasNext(); ) { String k = j.next(); m.put(k, d.getDouble(k)); }
                days.put(day, m);
            }
            JSONArray a = o.optJSONArray("off");
            for (int i = 0; a != null && i < a.length(); i++) off.add(a.getString(i));
            JSONArray p = o.optJSONArray("past");
            for (int i = 0; p != null && i < p.length(); i++) {
                JSONObject e = p.getJSONObject(i);
                past.add(new Past(e.getString("source"), e.getLong("from"), e.getLong("to"), e.getDouble("seconds")));
            }
        }

        JSONObject write() throws JSONException {
            JSONObject all = new JSONObject();
            for (Map.Entry<String, Map<String, Double>> d : days.entrySet()) {
                JSONObject o = new JSONObject();
                for (Map.Entry<String, Double> s : d.getValue().entrySet()) o.put(s.getKey(), Math.round(s.getValue() * 10) / 10.0);
                all.put(d.getKey(), o);
            }
            JSONArray p = new JSONArray();
            for (Past e : past) p.put(new JSONObject().put("source", e.source).put("from", e.from).put("to", e.to).put("seconds", Math.round(e.seconds)));
            return new JSONObject().put("name", name).put("at", at).put("days", all).put("past", p).put("off", new JSONArray(off));
        }
    }

    private final Device own = new Device();
    private final TreeMap<String, Map<String, Double>> days = own.days;
    private final Map<String, Device> others = new TreeMap<>();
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
            own.read(new JSONObject().put("days", new JSONObject(prefs.getString("days", "{}"))).put("past", new JSONArray(prefs.getString("past", "[]"))));
        } catch (JSONException e) {
            // Keep the unreadable text instead of writing over it.
            prefs.edit().putString("days_damaged", prefs.getString("days", "")).apply();
        }
        keepDefault("server", R.string.server_default);
        keepDefault("code", R.string.hub_code);
        keepDefault("addresses", R.string.hub_addresses);
        own.name = (Build.MANUFACTURER.substring(0, 1).toUpperCase(Locale.ROOT) + Build.MANUFACTURER.substring(1) + " " + Build.MODEL).trim();
        try {
            readOthers(new JSONObject(prefs.getString("others", "{}")));
        } catch (JSONException e) { /* comes back with the next sync */ }
        for (String p : prefs.getString("tracked", "").split("\n")) if (!p.isEmpty()) tracked.add(p);
        findOff();
    }

    /** What was counted for apps that are turned off now. */
    private void findOff() {
        Set<String> off = new HashSet<>();
        for (Map<String, Double> d : days.values()) off.addAll(d.keySet());
        for (Past p : own.past) off.add(p.source);
        off.removeAll(tracked);
        off.removeAll(Arrays.asList(MIMIZUKU, YOUTUBE));
        if (!server().isEmpty()) off.remove(MIMIZUKU_APP);
        own.off = off;
    }

    private synchronized void save() {
        findOff();
        try {
            JSONObject o = own.write();
            prefs.edit().putString("days", o.getJSONObject("days").toString()).putString("past", o.getJSONArray("past").toString())
                    .putString("tracked", String.join("\n", tracked)).apply();
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    // ---------- settings ----------

    boolean eink() { return prefs.getBoolean("eink", c.getResources().getBoolean(R.bool.eink_default)); }

    String server() { return prefs.getString("server", ""); }

    String code() { return prefs.getString("code", ""); }

    String addresses() { return prefs.getString("addresses", ""); }

    void setComputer(String code, String addresses) {
        prefs.edit().putString("code", code.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", ""))
                .putString("addresses", addresses.trim()).remove("hub").apply();
    }

    /** A personal build comes with its addresses and code. They are kept when a public build replaces it. */
    private void keepDefault(String key, int resource) {
        if (!prefs.contains(key) && !c.getString(resource).isEmpty()) prefs.edit().putString(key, c.getString(resource)).apply();
    }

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
        meet(pkg, label);
        // Time from before the app was tracked, unless some is already counted.
        boolean known = false;
        for (Map<String, Double> d : days.values()) known |= d.containsKey(pkg) || pkg.equals(MIMIZUKU_APP) && d.containsKey(MIMIZUKU);
        long cursor = prefs.getLong("cursor", 0);
        if (!known && cursor > 0 && allowed()) scan(cursor - BACKFILL, cursor, Collections.singleton(pkg), new String[3]);
        save();
    }

    /** Remembers the name of a source, and gives it a color for good. */
    private void meet(String pkg, String label) {
        SharedPreferences.Editor e = prefs.edit().putString("name." + pkg, label);
        if (prefs.getInt("slot." + pkg, -1) < 0) {
            int next = prefs.getInt("slots", 0);
            e.putInt("slot." + pkg, next).putInt("slots", next + 1);
        }
        e.apply();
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

    /**
     * Once per app, adds the time from before the daily count. Android keeps totals per week for about
     * a month, per month for about half a year, and per year for about two years. Each total only adds
     * what the days and the shorter periods inside it do not explain.
     */
    synchronized void countPast() {
        if (!allowed() || prefs.getLong("cursor", 0) == 0) return;
        UsageStatsManager usage = c.getSystemService(UsageStatsManager.class);
        ZoneId zone = ZoneId.systemDefault();
        long now = System.currentTimeMillis();
        for (String pkg : tracked) {
            if (fromServer(pkg) || prefs.getBoolean("past." + pkg, false)) continue;
            boolean restored = false;
            for (Past p : own.past) restored |= p.source.equals(pkg);
            List<Past> known = new ArrayList<>();
            long counted = now; // start of the first day that is counted
            for (Map.Entry<String, Map<String, Double>> d : days.entrySet()) {
                Double s = d.getValue().get(pkg);
                if (s == null) continue;
                LocalDate day = LocalDate.parse(d.getKey());
                long from = day.atStartOfDay(zone).toInstant().toEpochMilli(), to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
                counted = Math.min(counted, from);
                known.add(new Past(pkg, from, to, s));
            }
            long installed = 0;
            try {
                installed = c.getPackageManager().getPackageInfo(pkg, 0).firstInstallTime;
            } catch (PackageManager.NameNotFoundException e) { /* removed since */ }
            int[] spans = {UsageStatsManager.INTERVAL_WEEKLY, UsageStatsManager.INTERVAL_MONTHLY, UsageStatsManager.INTERVAL_YEARLY};
            for (int span : spans) {
                if (restored) break;
                List<Past> found = new ArrayList<>();
                Set<Long> seen = new HashSet<>();
                for (UsageStats u : usage.queryUsageStats(span, now - 800 * 86400_000L, now)) {
                    if (!u.getPackageName().equals(pkg) || !seen.add(u.getFirstTimeStamp())) continue;
                    long from = u.getFirstTimeStamp(), to = Math.max(u.getLastTimeStamp(), from + 1);
                    double left = u.getTotalTimeInForeground() / 1000.0;
                    for (Past p : known) left -= p.seconds * Math.max(0, Math.min(to, p.to) - Math.max(from, p.from)) / (double) (p.to - p.from);
                    // The rest was spent after the installation, and before the first counted day.
                    from = Math.max(from, Math.min(installed, to - 1));
                    if (counted > from) to = Math.min(to, counted);
                    if (left >= 60) found.add(new Past(pkg, from, to, left));
                }
                known.addAll(found);
                own.past.addAll(found);
            }
            prefs.edit().putBoolean("past." + pkg, true).apply();
        }
        save();
    }

    // ---------- other devices ----------

    private void readOthers(JSONObject o) throws JSONException {
        others.clear();
        for (Iterator<String> i = o.keys(); i.hasNext(); ) {
            String id = i.next();
            Device d = new Device();
            d.read(o.getJSONObject(id));
            others.put(id, d);
            JSONObject names = o.getJSONObject(id).optJSONObject("names");
            if (names == null) continue;
            for (Iterator<String> j = names.keys(); j.hasNext(); ) {
                String pkg = j.next();
                if (!prefs.contains("name." + pkg)) meet(pkg, names.getString(pkg));
            }
        }
    }

    synchronized List<Device> otherDevices() { return new ArrayList<>(others.values()); }

    /** Sends the time of this device, and gets the time of the others. */
    boolean syncDevices() {
        String text;
        try {
            synchronized (this) {
                String id = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ANDROID_ID);
                JSONObject names = new JSONObject();
                for (String p : tracked) names.put(p, name(p));
                text = own.write().put("device", String.format("%16s", id).replace(' ', '0')).put("names", names).toString();
            }
            String answer = Hub.send(c, this, text);
            if (answer == null) return false;
            JSONObject o = new JSONObject(answer);
            synchronized (this) {
                // After a reinstallation, the history of this device comes back from the computer.
                Device kept = new Device();
                kept.read(o.getJSONObject("own"));
                for (Map.Entry<String, Map<String, Double>> d : kept.days.entrySet())
                    for (Map.Entry<String, Double> s : d.getValue().entrySet()) {
                        if (s.getKey().equals(MIMIZUKU) || s.getKey().equals(YOUTUBE)) continue;
                        days.computeIfAbsent(d.getKey(), k -> new HashMap<>()).merge(s.getKey(), s.getValue(), Math::max);
                    }
                own.past.clear();
                own.past.addAll(kept.past);
                readOthers(o.getJSONObject("others"));
                prefs.edit().putString("others", o.getJSONObject("others").toString()).putLong("synced", System.currentTimeMillis()).apply();
                save();
            }
            return true;
        } catch (JSONException e) {
            return false;
        }
    }

    /** Everything, in the order that lets a reinstalled app find its history before it looks for an older one. */
    void update(Runnable changed) {
        countApps();
        changed.run();
        boolean first = prefs.getLong("synced", 0) == 0;
        if (first) syncDevices();
        countPast();
        changed.run();
        fetchMimizuku();
        changed.run();
        syncDevices();
        changed.run();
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

    /** Seconds per source on all devices, both days included. */
    synchronized Map<String, Double> between(LocalDate from, LocalDate to) {
        Map<String, Double> out = new HashMap<>();
        add(out, own, from, to);
        for (Device d : others.values()) {
            Map<String, Double> theirs = new HashMap<>();
            add(theirs, d, from, to);
            for (Map.Entry<String, Double> s : theirs.entrySet()) {
                // Each device gets the same numbers from Mimizuku, so they do not add up.
                boolean shared = s.getKey().equals(MIMIZUKU) || s.getKey().equals(YOUTUBE);
                out.merge(s.getKey(), s.getValue(), shared ? Math::max : Double::sum);
            }
        }
        if (out.containsKey(MIMIZUKU)) out.remove(MIMIZUKU_APP);
        return out;
    }

    private static void add(Map<String, Double> out, Device device, LocalDate from, LocalDate to) {
        for (Map<String, Double> d : device.days.subMap(from.toString(), true, to.toString(), true).values())
            for (Map.Entry<String, Double> s : d.entrySet()) if (!device.off.contains(s.getKey())) out.merge(s.getKey(), s.getValue(), Double::sum);
        long days = to.toEpochDay() - from.toEpochDay() + 1;
        ZoneId zone = ZoneId.systemDefault();
        for (Past p : device.past) {
            if (device.off.contains(p.source)) continue;
            // A past total only shows in a period about as long as its own: never on a day of the calendar.
            long length = (p.to - p.from) / 86400_000L;
            LocalDate middle = Instant.ofEpochMilli(p.from / 2 + p.to / 2).atZone(zone).toLocalDate();
            if (days >= 7 && days >= length - 1 && !middle.isBefore(from) && !middle.isAfter(to)) out.merge(p.source, p.seconds, Double::sum);
        }
    }

    double total(LocalDate from, LocalDate to) {
        double t = 0;
        for (double s : between(from, to).values()) t += s;
        return t;
    }

    synchronized LocalDate firstDay() {
        LocalDate first = LocalDate.now();
        List<Device> all = new ArrayList<>(others.values());
        all.add(own);
        for (Device device : all) {
            for (Map.Entry<String, Map<String, Double>> d : device.days.entrySet()) {
                double s = 0;
                for (Map.Entry<String, Double> v : d.getValue().entrySet()) if (!device.off.contains(v.getKey())) s += v.getValue();
                if (s < 1) continue;
                LocalDate day = LocalDate.parse(d.getKey());
                if (day.isBefore(first)) first = day;
                break;
            }
            for (Past p : device.past) {
                if (device.off.contains(p.source)) continue;
                LocalDate day = Instant.ofEpochMilli(p.from).atZone(ZoneId.systemDefault()).toLocalDate();
                if (day.isBefore(first)) first = day;
            }
        }
        return first;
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
