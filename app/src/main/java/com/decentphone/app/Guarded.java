package com.decentphone.app;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Phone settings screens that could switch off or remove Decent Phone, and video apps for time limits. */
final class Guarded {
    static final Set<String> SETTINGS = new HashSet<>(Arrays.asList(
            "com.android.settings", "com.miui.securitycenter", "com.coloros.safecenter", "com.oplus.safecenter",
            "com.transsion.phonemaster", "com.vivo.permissionmanager", "com.iqoo.secure",
            "com.google.android.packageinstaller", "com.android.packageinstaller", "com.miui.packageinstaller",
            "com.samsung.android.packageinstaller", "com.huawei.systemmanager"));

    static final Set<String> VIDEO_APPS = new HashSet<>(Arrays.asList(
            "com.zhiliaoapp.musically", "com.zhiliaoapp.musically.go", "com.ss.android.ugc.trill",
            "com.instagram.android", "com.instagram.lite", "com.facebook.katana", "com.facebook.lite",
            "com.google.android.youtube", "com.snapchat.android", "com.kwai.bulldog", "com.kwai.video",
            "video.like", "com.twitter.android", "com.reddit.frontpage", "com.pinterest"));

    /** Only for the automatic tests. */
    static volatile Set<String> testSettings = new HashSet<>();
    static volatile Set<String> testVideo = new HashSet<>();

    private static final String[] DANGER = {"uninstall", "force stop", "use decent phone", "disconnect",
            "clear storage", "clear data", "disable", "deactivate", "turn off", "remove", "ان انسٹال", "حذف"};

    private Guarded() {}

    static boolean isSettings(String pkg) { return SETTINGS.contains(pkg) || testSettings.contains(pkg); }

    static boolean isVideo(String pkg) { return VIDEO_APPS.contains(pkg) || testVideo.contains(pkg); }

    /** A settings screen that names Decent Phone and offers a way to stop or remove it. */
    static boolean dangerous(List<String> texts, String appName) {
        boolean ours = false, danger = false;
        String name = appName.toLowerCase(Locale.ROOT);
        for (String t : texts) {
            String s = t.toLowerCase(Locale.ROOT).trim();
            if (s.contains(name)) ours = true;
            for (String d : DANGER) if (s.contains(d)) danger = true;
            if (s.equals("on") || s.equals("off") || s.equals("connected")) danger = true;
        }
        return ours && danger;
    }
}
