package com.decentphone.app;

import android.content.Context;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Twice a day: is there a newer version, and the newest list of bad websites. Both from GitHub. */
final class Updates {
    static final String REPO = "SSaleef/decent-phone";
    static final String DOWNLOAD = "https://github.com/" + REPO + "/releases/latest/download/decent-phone.apk";
    private static final String LATEST = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final String LIST = "https://raw.githubusercontent.com/" + REPO + "/main/blocklist.txt";
    private static final long EVERY = 12 * 3600_000L;
    private static volatile boolean busy;

    private Updates() {}

    static void checkIfDue(Context c) {
        Context app = c.getApplicationContext();
        if (busy || System.currentTimeMillis() - Prefs.lastUpdateCheck(app) < EVERY) return;
        busy = true;
        new Thread(() -> {
            try {
                Matcher m = Pattern.compile("\"tag_name\"\\s*:\\s*\"v?([0-9.]+)\"").matcher(get(LATEST, 100_000));
                if (m.find()) Prefs.setLatest(app, m.group(1));
                String list = get(LIST, 8_000_000);
                Set<String> sites = parse(list);
                if (!sites.isEmpty()) {
                    try (FileOutputStream out = new FileOutputStream(file(app))) {
                        out.write(list.getBytes(StandardCharsets.UTF_8));
                    }
                    Domains.extra = sites;
                }
                Prefs.setLastUpdateCheck(app, System.currentTimeMillis());
            } catch (IOException | RuntimeException e) {
                Log.w("DecentPhone", "update check failed: " + e);
            } finally {
                busy = false;
            }
        }, "updates").start();
    }

    /** The list saved last time, so blocking works offline and right after a restart. */
    static void loadSaved(Context c) {
        File f = file(c);
        if (!f.exists() || !Domains.extra.isEmpty()) return;
        try (InputStream in = new FileInputStream(f)) {
            Domains.extra = parse(read(in, 8_000_000));
        } catch (IOException e) {
            Log.w("DecentPhone", "saved list unreadable");
        }
    }

    static Set<String> parse(String text) {
        Set<String> out = new HashSet<>();
        for (String line : text.split("\n")) {
            String s = line.trim().toLowerCase(Locale.ROOT);
            if (s.startsWith("0.0.0.0 ") || s.startsWith("127.0.0.1 ")) s = s.substring(s.indexOf(' ') + 1).trim();
            if (s.isEmpty() || s.startsWith("#") || s.length() > 253) continue;
            if (s.matches("([a-z0-9-]{1,63}\\.)+[a-z]{2,63}")) out.add(s);
            if (out.size() >= 300_000) break;
        }
        return out;
    }

    static boolean newer(String latest, String current) {
        if (latest == null || current == null) return false;
        String[] a = latest.split("\\."), b = current.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? num(a[i]) : 0, y = i < b.length ? num(b[i]) : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    private static int num(String s) {
        try { return Integer.parseInt(s.replaceAll("[^0-9]", "")); } catch (NumberFormatException e) { return 0; }
    }

    private static File file(Context c) { return new File(c.getFilesDir(), "blocklist.txt"); }

    private static String get(String url, int max) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(30000);
        h.setRequestProperty("User-Agent", "DecentPhone");
        try (InputStream in = h.getInputStream()) {
            return read(in, max);
        } finally {
            h.disconnect();
        }
    }

    private static String read(InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        for (int n; (n = in.read(buf)) > 0; ) {
            out.write(buf, 0, n);
            if (out.size() > max) throw new IOException("too large");
        }
        return out.toString("UTF-8");
    }
}
