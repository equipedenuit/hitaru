package app.hitaru;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.URL;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** The connection to the computer that adds up the devices. */
final class Hub {
    private Hub() {}

    private static String sign(String key, byte[] body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getBytes("UTF-8"), "HmacSHA256"));
        StringBuilder s = new StringBuilder();
        for (byte b : mac.doFinal(body)) s.append(String.format("%02x", b));
        return s.toString();
    }

    /** Tries the last address that worked, the ones of the build, and then the local network. */
    static String send(Context c, Store store, String text) {
        String key = c.getString(R.string.hub_key);
        if (key.isEmpty()) return null;
        Set<String> known = new LinkedHashSet<>();
        known.add(store.prefs.getString("hub", ""));
        for (String a : c.getString(R.string.hub_addresses).split(" ")) known.add(a);
        known.remove("");
        for (String a : known) {
            String answer = post(a, key, text);
            if (answer != null) { store.prefs.edit().putString("hub", a).apply(); return answer; }
        }
        String found = find(c);
        if (found == null || known.contains(found)) return null;
        String answer = post(found, key, text);
        if (answer != null) store.prefs.edit().putString("hub", found).apply();
        return answer;
    }

    private static String post(String address, String key, String text) {
        HttpURLConnection h = null;
        try {
            byte[] body = text.getBytes("UTF-8");
            h = (HttpURLConnection) new URL("http://" + address + "/sync").openConnection();
            h.setConnectTimeout(5000);
            h.setReadTimeout(15000);
            h.setDoOutput(true);
            h.setFixedLengthStreamingMode(body.length);
            h.setRequestProperty("X-Signature", sign(key, body));
            h.getOutputStream().write(body);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = h.getInputStream()) {
                byte[] buf = new byte[16384];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            }
            // Another computer could have this address on another network.
            return sign(key, out.toByteArray()).equals(h.getHeaderField("X-Signature")) ? out.toString("UTF-8") : null;
        } catch (Exception e) {
            return null;
        } finally {
            if (h != null) h.disconnect();
        }
    }

    private static String find(Context c) {
        NsdManager nsd = c.getSystemService(NsdManager.class);
        if (nsd == null) return null;
        String[] found = new String[1];
        CountDownLatch done = new CountDownLatch(1);
        NsdManager.DiscoveryListener listener = new NsdManager.DiscoveryListener() {
            @Override public void onServiceFound(NsdServiceInfo s) {
                try {
                    nsd.resolveService(s, new NsdManager.ResolveListener() {
                        @Override public void onServiceResolved(NsdServiceInfo r) {
                            if (r.getHost() instanceof Inet4Address) { found[0] = r.getHost().getHostAddress() + ":" + r.getPort(); done.countDown(); }
                        }
                        @Override public void onResolveFailed(NsdServiceInfo r, int error) {}
                    });
                } catch (IllegalArgumentException e) { /* already resolving the same service */ }
            }
            @Override public void onServiceLost(NsdServiceInfo s) {}
            @Override public void onDiscoveryStarted(String type) {}
            @Override public void onDiscoveryStopped(String type) {}
            @Override public void onStartDiscoveryFailed(String type, int error) { done.countDown(); }
            @Override public void onStopDiscoveryFailed(String type, int error) {}
        };
        try {
            nsd.discoverServices("_hitaru._tcp", NsdManager.PROTOCOL_DNS_SD, listener);
            done.await(8, TimeUnit.SECONDS);
            nsd.stopServiceDiscovery(listener);
        } catch (InterruptedException | RuntimeException e) { /* no discovery on this device */ }
        return found[0];
    }
}
