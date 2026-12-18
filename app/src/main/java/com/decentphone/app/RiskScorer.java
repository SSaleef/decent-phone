package com.decentphone.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Turns facts about an app into red / yellow / green plus the reasons shown to the user. */
final class RiskScorer {
    enum Level { GREEN, YELLOW, RED }

    enum Reason {
        FAKE, ADULT, VPN, HIDDEN, OVERLAY, FULLSCREEN, CALL, ACCESSIBILITY, ADMIN, OUTSIDE, INSTALLER, BOOT
    }

    static final int RED_AT = 60;
    static final int YELLOW_AT = 35;

    static final class Result {
        final Level level;
        final int score;
        final List<Reason> reasons;

        Result(Level level, int score, List<Reason> reasons) {
            this.level = level;
            this.score = score;
            this.reasons = reasons;
        }
    }

    /** Matched as whole words, so "Essex" or "Sussex" is not caught by "sex". */
    private static final Set<String> ADULT = new HashSet<>(Arrays.asList(
            "sex", "sexy", "porn", "porno", "xxx", "nude", "nudes", "nudity", "naked", "erotic",
            "hentai", "onlyfans", "hookup", "hookups", "escort", "escorts", "dating", "flirt",
            "bhabhi", "desi sex", "adult chat", "girls chat", "meet girls", "سیکس", "ننگی"));

    /** Famous app names and the maker's package prefixes. */
    private static final Map<String, String[]> FAMOUS = new LinkedHashMap<>();
    static {
        FAMOUS.put("whatsapp", new String[]{"com.whatsapp"});
        FAMOUS.put("whatsapp business", new String[]{"com.whatsapp.w4b"});
        FAMOUS.put("instagram", new String[]{"com.instagram"});
        FAMOUS.put("facebook", new String[]{"com.facebook"});
        FAMOUS.put("messenger", new String[]{"com.facebook"});
        FAMOUS.put("tiktok", new String[]{"com.zhiliaoapp", "com.ss.android"});
        FAMOUS.put("youtube", new String[]{"com.google.android"});
        FAMOUS.put("gmail", new String[]{"com.google.android"});
        FAMOUS.put("google play store", new String[]{"com.android.vending"});
        FAMOUS.put("snapchat", new String[]{"com.snapchat"});
        FAMOUS.put("easypaisa", new String[]{"pk.com.telenor"});
        FAMOUS.put("jazzcash", new String[]{"com.techlogix"});
    }

    private static final String[] KNOWN_GOOD = {
            "com.whatsapp", "com.instagram", "com.facebook", "com.zhiliaoapp", "com.ss.android",
            "com.google.android", "com.snapchat", "com.truecaller", "com.imo.android",
            "org.telegram.messenger", "com.microsoft", "pk.com.telenor", "com.techlogix"
    };

    private RiskScorer() {}

    static Result score(AppFacts f) {
        // Genuine big-name apps use overlays and call access for real features.
        // A package name alone proves nothing for a link install, so a store source is required.
        if (f.fromStore && matchesAny(f.packageName, KNOWN_GOOD)) {
            return new Result(Level.GREEN, 0, new ArrayList<>());
        }

        int score = 0;
        List<Reason> why = new ArrayList<>();

        if (isFake(f)) { score += 60; why.add(Reason.FAKE); }
        if (isAdult(f)) { score += 60; why.add(Reason.ADULT); }
        if (f.vpn) { score += 35; why.add(Reason.VPN); }
        if (!f.hasIcon) { score += f.fromStore ? 15 : 35; why.add(Reason.HIDDEN); }
        if (f.overlayAllowed) { score += 25; why.add(Reason.OVERLAY); }
        else if (f.overlayRequested) { score += 5; }
        if (f.fullScreen) { score += 10; why.add(Reason.FULLSCREEN); }
        // "Aftercall" adware: watches calls, then draws an ad on top.
        if (f.readsCalls && (f.overlayAllowed || f.fullScreen)) { score += 20; why.add(Reason.CALL); }
        if (f.accessibilityOn) { score += f.fromStore ? 20 : 40; why.add(Reason.ACCESSIBILITY); }
        if (f.deviceAdmin) { score += f.fromStore ? 15 : 30; why.add(Reason.ADMIN); }
        if (!f.fromStore) { score += 20; why.add(Reason.OUTSIDE); }
        if (f.installsApps) { score += 10; why.add(Reason.INSTALLER); }
        if (f.startsAtBoot) { score += 5; why.add(Reason.BOOT); }

        Level level = score >= RED_AT ? Level.RED : score >= YELLOW_AT ? Level.YELLOW : Level.GREEN;
        return new Result(level, score, why);
    }

    static boolean isAdult(AppFacts f) {
        String words = " " + words(f.label) + " " + words(f.packageName) + " ";
        for (String w : ADULT) if (words.contains(" " + w + " ")) return true;
        return false;
    }

    static boolean isFake(AppFacts f) {
        String[] real = FAMOUS.get(words(f.label));
        return real != null && !matchesAny(f.packageName, real);
    }

    /** Lower case, with everything except letters and digits turned into single spaces. */
    private static String words(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}]+", " ").trim();
    }

    private static boolean matchesAny(String pkg, String[] prefixes) {
        for (String p : prefixes) if (pkg.equals(p) || pkg.startsWith(p + ".")) return true;
        return false;
    }
}
