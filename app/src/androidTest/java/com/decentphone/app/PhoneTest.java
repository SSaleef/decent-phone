package com.decentphone.app;

import static org.junit.Assert.*;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.FileInputStream;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.concurrent.Callable;

/** Runs on a real or virtual phone. */
@RunWith(AndroidJUnit4.class)
public class PhoneTest {
    private final Instrumentation inst = InstrumentationRegistry.getInstrumentation();
    private final Context app = inst.getTargetContext();

    private void shell(String cmd) throws Exception {
        try (ParcelFileDescriptor p = inst.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
                .executeShellCommand(cmd); FileInputStream in = new FileInputStream(p.getFileDescriptor())) {
            byte[] b = new byte[4096];
            while (in.read(b) > 0) { }
        }
    }

    private static void await(String what, int seconds, Callable<Boolean> ready) throws Exception {
        for (int i = 0; i < seconds * 10; i++) {
            if (ready.call()) return;
            Thread.sleep(100);
        }
        fail("Timed out: " + what);
    }

    private void showTestScreen(String text) {
        Intent i = new Intent().setComponent(new ComponentName(app.getPackageName() + ".test",
                "com.decentphone.app.TestScreen")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (text != null) i.putExtra("text", text);
        app.startActivity(i);
    }

    private static boolean covering() {
        ScreenGuard g = ScreenGuard.instance;
        return g != null && g.isCovering();
    }

    @Before public void reset() throws Exception { shell("input keyevent KEYCODE_WAKEUP"); shell("wm dismiss-keyguard"); }

    @After public void off() throws Exception {
        ScreenGuard.blockedClasses = NudityDetector.BLOCKED;
        shell("settings delete secure enabled_accessibility_services");
        FilterVpn.stop(app);
        Prefs.setWanted(app, false);
        Prefs.setStrict(app, false);
        Prefs.setLocked(app, new java.util.HashSet<>());
        Prefs.setGuardSeen(app, false);
        Prefs.setDailyLimit(app, 0);
        Prefs.setBedtime(app, false);
        Guarded.testSettings = new java.util.HashSet<>();
        Guarded.testVideo = new java.util.HashSet<>();
        ScreenGuard.settingsOpenUntil = 0;
    }

    @Test public void mainScreenOpensInBothLanguages() throws Exception {
        for (String lang : new String[]{"ur", "en"}) {
            Prefs.setLanguage(app, lang);
            android.app.Activity a = inst.startActivitySync(new Intent(app, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            inst.waitForIdleSync();
            inst.runOnMainSync(a::finish);
        }
    }

    @Test public void messagesKeepTheirLines() {
        for (String lang : new String[]{"ur", "en"}) {
            Prefs.setLanguage(app, lang);
            assertTrue(Prefs.localised(app).getString(R.string.covered).contains("\n\n"));
            assertTrue(Prefs.localised(app).getString(R.string.disclosure).contains("\n\n"));
        }
    }

    @Test public void scannerReadsThisPhone() {
        Scanner.Report r = new Scanner(app).scan();
        Log.i("DecentPhone", "TEST scanned " + r.checked + " apps, red " + r.red + ", yellow " + r.yellow);
        assertTrue(r.checked >= 1); // at least the test app itself
    }

    @Test public void pin() {
        Prefs.setPin(app, "4821");
        assertTrue(Prefs.checkPin(app, "4821"));
        assertFalse(Prefs.checkPin(app, "1111"));
    }

    @Test public void modelMatchesTheOriginal() throws Exception {
        Bitmap b = BitmapFactory.decodeStream(inst.getContext().getAssets().open("face.png"));
        try (NudityDetector d = new NudityDetector(app)) {
            long t = System.nanoTime();
            float[] s = d.scan(b);
            Log.i("DecentPhone", "TEST face " + s[NudityDetector.FACE_FEMALE] + " nudity "
                    + NudityDetector.worst(s, NudityDetector.BLOCKED) + " ms " + (System.nanoTime() - t) / 1000000);
            assertTrue(s[NudityDetector.FACE_FEMALE] > 0.5f);
            assertTrue(NudityDetector.worst(s, NudityDetector.BLOCKED) < NudityDetector.LIMIT);
        }
    }

    @Test public void lockedAppCannotBeUsed() throws Exception {
        Prefs.setLocked(app, java.util.Collections.singleton(app.getPackageName() + ".test"));
        guardOn();
        showTestScreen("Cricket highlights");
        await("lock shown", 10, () -> ScreenGuard.instance != null && ScreenGuard.instance.isLocking());
        Thread.sleep(1500);
        assertTrue(covering());
        shell("input keyevent KEYCODE_HOME");
        await("lock gone at home", 10, () -> !covering());
        Prefs.setLocked(app, new java.util.HashSet<>());
        ScreenGuard.instance.applyLocks();
        showTestScreen("Cricket highlights");
        Thread.sleep(2000);
        assertFalse(covering());
    }

    @Test public void settingsCannotRemoveTheApp() throws Exception {
        Guarded.testSettings = java.util.Collections.singleton(app.getPackageName() + ".test");
        guardOn();
        ScreenGuard.instance.applyLocks();
        showTestScreen("Decent Phone - Uninstall");
        await("settings locked", 10, () -> ScreenGuard.instance.isLocking());
        shell("input keyevent KEYCODE_HOME");
        await("unlocked at home", 10, () -> !covering());
        ScreenGuard.settingsOpenUntil = System.currentTimeMillis() + 60_000;
        showTestScreen("Decent Phone - Uninstall");
        Thread.sleep(2500);
        assertFalse("PIN pass lets settings open", covering());
    }

    @Test public void dailyTimeLimit() throws Exception {
        Guarded.testVideo = java.util.Collections.singleton(app.getPackageName() + ".test");
        Prefs.setDailyLimit(app, 30);
        Prefs.setUsedToday(app, 29 * 60_000L + 57_000L);
        guardOn();
        ScreenGuard.instance.reloadTime();
        showTestScreen("Cricket highlights");
        await("time up", 20, () -> ScreenGuard.instance.isLocking());
        assertTrue(Prefs.usedToday(app) >= 29 * 60_000L);
    }

    @Test public void suspiciousNewAppIsLocked() throws Exception {
        assertTrue(Updates.newer("9.9", BuildConfig.VERSION_NAME));
        Prefs.setWanted(app, true);
        // The test app itself is not suspicious, so nothing is locked.
        FilterVpn f = new FilterVpn();
        java.lang.reflect.Method attach = android.content.ContextWrapper.class.getDeclaredMethod("attachBaseContext", Context.class);
        attach.setAccessible(true);
        attach.invoke(f, app);
        f.checkNewApp(app.getPackageName() + ".test");
        assertFalse(Prefs.locked(app).contains(app.getPackageName() + ".test"));
    }

    @Test public void swearsFollowTheChoice() throws Exception {
        guardOn();
        Prefs.setSwears(app, false);
        showTestScreen("harami");
        Thread.sleep(2000);
        assertFalse(covering());
        Prefs.setSwears(app, true);
        showTestScreen("haramzada");
        await("swear covered", 10, PhoneTest::covering);
    }

    @Test public void popupFinderNamesTheApp() throws Exception {
        shell("appops set " + app.getPackageName() + " GET_USAGE_STATS allow");
        assertTrue(Recent.allowed(app));
        showTestScreen("Pop-up");
        await("app found", 15, () -> {
            for (Recent.Item i : Recent.list(app)) if (i.packageName.endsWith(".app.test")) return true;
            return false;
        });
    }

    private static void collect(android.view.View v, java.util.List<String> out) {
        if (v instanceof android.widget.TextView) out.add(((android.widget.TextView) v).getText().toString());
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), out);
        }
    }

    /** Runs a private step of the main screen on its own thread, as a tap would. */
    private void tap(android.app.Activity a, String method) throws Exception {
        java.lang.reflect.Method m = MainActivity.class.getDeclaredMethod(method);
        m.setAccessible(true);
        Throwable[] problem = new Throwable[1];
        inst.runOnMainSync(() -> { try { m.invoke(a); } catch (Throwable t) { problem[0] = t; } });
        if (problem[0] != null) throw new AssertionError(method, problem[0]);
        inst.waitForIdleSync();
    }

    @Test public void everyNewButtonWorksInBothLanguages() throws Exception {
        shell("appops set " + app.getPackageName() + " GET_USAGE_STATS allow");
        shell("appops set " + app.getPackageName() + " ACTIVATE_VPN allow");
        Prefs.setPin(app, "4821");
        guardOn();
        FilterVpn.start(app);
        await("filter on", 10, () -> FilterVpn.running);
        showTestScreen("Pop-up");
        Thread.sleep(1500);
        for (String lang : new String[]{"ur", "en"}) {
            Prefs.setLanguage(app, lang);
            android.app.Activity a = inst.startActivitySync(new Intent(app, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            tap(a, "findPopup");
            java.util.List<String> texts = new java.util.ArrayList<>();
            await("pop-up app listed", 18, () -> {
                texts.clear();
                inst.runOnMainSync(() -> collect(a.getWindow().getDecorView(), texts));
                return texts.toString().contains("com.decentphone.app.test");
            });
            String all = texts.toString();
            assertTrue(all, all.contains("com.decentphone.app.test"));
            assertTrue(all, all.contains(a.getString(R.string.protected_now)));
            assertTrue(all, all.contains(a.getString(R.string.keep_title)));
            tap(a, "speak");
            tap(a, "chooseLocked");
            tap(a, "askScreenCheck");
            Thread.sleep(800);
            inst.runOnMainSync(a::finish);
        }
        android.app.Activity last = inst.startActivitySync(new Intent(app, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        KeepOn.openBrandScreen(last);
        Thread.sleep(1000);
        inst.runOnMainSync(last::finishAndRemoveTask);
        shell("input keyevent KEYCODE_HOME");
    }

    @Test public void brands() {
        assertEquals(KeepOn.Brand.XIAOMI, KeepOn.brand("Xiaomi Redmi"));
        assertEquals(KeepOn.Brand.TRANSSION, KeepOn.brand("INFINIX MOBILITY LIMITED Infinix"));
        assertEquals(KeepOn.Brand.OPPO, KeepOn.brand("realme realme"));
        assertEquals(KeepOn.Brand.OTHER, KeepOn.brand("Google google"));
        for (KeepOn.Brand b : KeepOn.Brand.values()) {
            if (b != KeepOn.Brand.OTHER) assertFalse(app.getString(KeepOn.help(b)).isEmpty());
        }
    }

    @Test public void warnsWhenScreenCheckStops() throws Exception {
        if (Build.VERSION.SDK_INT >= 33) shell("pm grant " + app.getPackageName() + " android.permission.POST_NOTIFICATIONS");
        shell("appops set " + app.getPackageName() + " ACTIVATE_VPN allow");
        FilterVpn.GUARD_GRACE_MS = 1000;
        guardOn();
        assertTrue(FilterVpn.start(app));
        await("filter on", 10, () -> FilterVpn.running);
        shell("settings delete secure enabled_accessibility_services");
        await("guard off", 10, () -> ScreenGuard.instance == null);
        await("warning", 45, () -> {
            for (android.service.notification.StatusBarNotification n : app.getSystemService(
                    android.app.NotificationManager.class).getActiveNotifications()) if (n.getId() == 2) return true;
            return false;
        });
        app.getSystemService(android.app.NotificationManager.class).cancel(2);
    }

    @Test public void strictChoice() {
        float[] s = new float[18];
        s[16] = 0.6f;
        assertFalse(NudityDetector.isBad(s, NudityDetector.BLOCKED, false));
        assertTrue(NudityDetector.isBad(s, NudityDetector.BLOCKED, true));
        s[3] = 0.6f;
        assertTrue(NudityDetector.isBad(s, NudityDetector.BLOCKED, false));
        Prefs.setStrict(app, true);
        assertTrue(Prefs.strict(app));
        Prefs.setStrict(app, false);
    }

    @Test public void badSitesDoNotOpen() throws Exception {
        shell("appops set " + app.getPackageName() + " ACTIVATE_VPN allow");
        Prefs.setWanted(app, true);
        assertTrue(FilterVpn.start(app));
        await("filter on", 10, () -> FilterVpn.running);
        await("safe search", 15, () -> {
            try {
                return java.util.Arrays.equals(InetAddress.getByName("www.google.com").getAddress(), Domains.GOOGLE_SAFE);
            } catch (UnknownHostException e) { return false; }
        });
        try {
            InetAddress a = InetAddress.getByName("onlyfans.com");
            fail("onlyfans.com opened at " + a);
        } catch (UnknownHostException expected) { }
        await("normal site works", 15, () -> {
            try { return !InetAddress.getByName("example.com").isAnyLocalAddress(); }
            catch (UnknownHostException e) { return false; }
        });
        FilterVpn.stop(app);
        await("filter off", 10, () -> !FilterVpn.running);
    }

    @Test public void switchingQuicklyDoesNotCrash() throws Exception {
        shell("appops set " + app.getPackageName() + " ACTIVATE_VPN allow");
        for (int i = 0; i < 15; i++) {
            Prefs.setWanted(app, true);
            FilterVpn.start(app);
            FilterVpn.start(app);
            if (i % 2 == 0) await("filter on", 10, () -> FilterVpn.running);
            Prefs.setWanted(app, false);
            FilterVpn.stop(app);
            if (i % 3 == 0) Thread.sleep(150);
        }
        await("filter off", 10, () -> !FilterVpn.running);
        Prefs.setWanted(app, true);
        FilterVpn.start(app);
        await("filter on again", 10, () -> FilterVpn.running);
        Thread.sleep(12000); // Android reports a missed start only after about ten seconds.
        assertTrue(FilterVpn.running);
    }

    private void guardOn() throws Exception {
        Prefs.setWanted(app, true);
        shell("settings put secure enabled_accessibility_services "
                + app.getPackageName() + "/com.decentphone.app.ScreenGuard");
        shell("settings put secure accessibility_enabled 1");
        await("screen check on", 20, () -> ScreenGuard.instance != null);
    }

    @Test public void badWordsAreCovered() throws Exception {
        guardOn();
        showTestScreen("Cricket highlights from Lahore");
        Thread.sleep(2500);
        assertFalse(covering());
        showTestScreen("Click here to meet girls near you");
        await("cover shown", 10, PhoneTest::covering);
        showTestScreen("Cricket highlights from Lahore");
        await("cover gone", 10, () -> !covering());
        showTestScreen("Click here to meet girls near you");
        await("cover shown again", 10, PhoneTest::covering);
        shell("input keyevent KEYCODE_HOME");
        await("cover gone at home", 10, () -> !covering());
    }

    @Test public void badPicturesAreCovered() throws Exception {
        if (Build.VERSION.SDK_INT < 30) return;
        ScreenGuard.blockedClasses = new int[]{NudityDetector.FACE_FEMALE}; // harmless stand-in
        guardOn();
        int before = ScreenGuard.picturesChecked;
        long t = System.currentTimeMillis();
        showTestScreen(null);
        await("picture covered", 25, PhoneTest::covering);
        Log.i("DecentPhone", "TEST covered after ms " + (System.currentTimeMillis() - t)
                + " checks " + (ScreenGuard.picturesChecked - before));
        if (Build.VERSION.SDK_INT >= 34) {
            Thread.sleep(3000);
            assertTrue("cover must stay while the picture is there", covering());
            showTestScreen("Cricket");
            await("cover gone", 15, () -> !covering());
        }
    }

    @Test public void ordinaryPicturesAreNotCovered() throws Exception {
        if (Build.VERSION.SDK_INT < 30) return;
        Prefs.setStrict(app, true); // a fully dressed person is fine even in the strict choice
        guardOn();
        int before = ScreenGuard.picturesChecked;
        showTestScreen(null);
        await("pictures checked", 25, () -> ScreenGuard.picturesChecked >= before + 4);
        assertFalse(covering());
    }
}
