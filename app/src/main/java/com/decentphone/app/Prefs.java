package com.decentphone.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.util.Base64;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** The few things the app remembers: language, whether protection is wanted, and the PIN. */
final class Prefs {
    private Prefs() {}

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    static String language(Context c) { return p(c).getString("lang", "ur"); }

    static void setLanguage(Context c, String lang) { p(c).edit().putString("lang", lang).commit(); }

    static Context localised(Context c) {
        Configuration conf = new Configuration(c.getResources().getConfiguration());
        conf.setLocale(new Locale(language(c)));
        return c.createConfigurationContext(conf);
    }

    static boolean wanted(Context c) { return p(c).getBoolean("on", false); }

    static void setWanted(Context c, boolean on) { p(c).edit().putBoolean("on", on).apply(); }

    /** Also cover cleavage and revealing clothes. */
    static boolean strict(Context c) { return p(c).getBoolean("strict", false); }

    static void setStrict(Context c, boolean on) { p(c).edit().putBoolean("strict", on).apply(); }

    /** Cover swear words too. On unless the parent allows them. */
    static boolean swears(Context c) { return p(c).getBoolean("swears", true); }

    static void setSwears(Context c, boolean on) { p(c).edit().putBoolean("swears", on).apply(); }

    /** Apps the parent has locked completely. */
    static Set<String> locked(Context c) {
        return new HashSet<>(p(c).getStringSet("locked", new HashSet<>()));
    }

    static void setLocked(Context c, Set<String> apps) {
        p(c).edit().putStringSet("locked", new HashSet<>(apps)).apply();
    }

    /** The user says the phone maker's own battery setting is done. Android gives no way to check it. */
    static boolean brandDone(Context c) { return p(c).getBoolean("brand_done", false); }

    static void setBrandDone(Context c) { p(c).edit().putBoolean("brand_done", true).apply(); }

    /** The screen check has worked at least once, so a later silence means the phone stopped it. */
    static boolean guardSeen(Context c) { return p(c).getBoolean("guard_seen", false); }

    static void setGuardSeen(Context c, boolean seen) { p(c).edit().putBoolean("guard_seen", seen).apply(); }

    static long lastUpdateCheck(Context c) { return p(c).getLong("update_at", 0); }

    static void setLastUpdateCheck(Context c, long t) { p(c).edit().putLong("update_at", t).apply(); }

    static String latest(Context c) { return p(c).getString("latest", null); }

    static void setLatest(Context c, String v) { p(c).edit().putString("latest", v).apply(); }

    /** Minutes a day for video apps; 0 means no limit. */
    static int dailyLimit(Context c) { return p(c).getInt("limit", 0); }

    static void setDailyLimit(Context c, int minutes) { p(c).edit().putInt("limit", minutes).apply(); }

    static boolean bedtime(Context c) { return p(c).getBoolean("bedtime", false); }

    static void setBedtime(Context c, boolean on) { p(c).edit().putBoolean("bedtime", on).apply(); }

    static int today() {
        java.util.Calendar k = java.util.Calendar.getInstance();
        return k.get(java.util.Calendar.YEAR) * 1000 + k.get(java.util.Calendar.DAY_OF_YEAR);
    }

    static long usedToday(Context c) {
        return p(c).getInt("used_day", 0) == today() ? p(c).getLong("used_ms", 0) : 0;
    }

    static void setUsedToday(Context c, long ms) {
        p(c).edit().putInt("used_day", today()).putLong("used_ms", ms).apply();
    }

    private static int week() {
        java.util.Calendar k = java.util.Calendar.getInstance();
        return k.get(java.util.Calendar.YEAR) * 100 + k.get(java.util.Calendar.WEEK_OF_YEAR);
    }

    /** Counts for "This week": what = "covered" or "sites". */
    static int weekCount(Context c, String what) {
        return p(c).getInt("week", 0) == week() ? p(c).getInt(what, 0) : 0;
    }

    static synchronized void countUp(Context c, String what) {
        SharedPreferences.Editor e = p(c).edit();
        if (p(c).getInt("week", 0) != week()) e.putInt("week", week()).putInt("covered", 0).putInt("sites", 0);
        e.putInt(what, weekCount(c, what) + 1).apply();
    }

    static long lastWeeklyScan(Context c) { return p(c).getLong("weekly_scan", 0); }

    static void setLastWeeklyScan(Context c, long t) { p(c).edit().putLong("weekly_scan", t).apply(); }

    static boolean hasPin(Context c) { return p(c).contains("pin"); }

    static void setPin(Context c, String pin) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        p(c).edit().putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString("pin", hash(pin, salt)).apply();
    }

    static boolean checkPin(Context c, String pin) {
        byte[] salt = Base64.decode(p(c).getString("salt", ""), Base64.NO_WRAP);
        return MessageDigest.isEqual(hash(pin, salt).getBytes(), p(c).getString("pin", "").getBytes());
    }

    private static String hash(String pin, byte[] salt) {
        try {
            byte[] h = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
                    .generateSecret(new PBEKeySpec(pin.toCharArray(), salt, 20000, 160)).getEncoded();
            return Base64.encodeToString(h, Base64.NO_WRAP);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
