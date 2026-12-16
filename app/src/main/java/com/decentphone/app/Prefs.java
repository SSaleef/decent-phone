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
