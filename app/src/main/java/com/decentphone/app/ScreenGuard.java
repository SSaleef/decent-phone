package com.decentphone.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.annotation.TargetApi;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.hardware.HardwareBuffer;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Covers the screen when a video app or browser shows nudity or a bad phrase.
 * Looks only at the apps listed in res/xml/screen_guard.xml. WhatsApp and other chat, mail and
 * bank apps are not on that list. Never taps, swipes or types for the user.
 */
public class ScreenGuard extends AccessibilityService {
    private static final String TAG = "DecentPhone";
    private static final int TICK_MS = 400;       // Android refuses screenshots faster than about 333 ms
    private static final int MAX_NODES = 500;

    static volatile ScreenGuard instance;
    /** Changed only by the automatic tests, which use a photo of a face instead of nudity. */
    static volatile int[] blockedClasses = NudityDetector.BLOCKED;
    static volatile int picturesChecked;

    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler worker;
    private NudityDetector detector;
    private volatile Set<String> watched = new HashSet<>();
    private volatile Set<String> locked = new HashSet<>();

    // Used on the worker thread only.
    private boolean ticking;
    private boolean screenshotPending;
    private long screenshotAskedAt;
    private boolean badWords;
    private boolean badPicture;
    private boolean lockedApp;
    private int lockText = R.string.app_locked;
    private String timedPkg;
    private long timedAt;
    private long usedMs = -1;
    private long savedAt;
    private int cleanInARow;

    // Used on the main thread only.
    private View cover;
    private boolean coverIsLock;
    private int coverText;
    /** Set by the app after the PIN, or for a setup step: phone settings stay open until then. */
    static volatile long settingsOpenUntil;
    private boolean muted;

    @Override
    protected void onServiceConnected() {
        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null && info.packageNames != null) watched = new HashSet<>(Arrays.asList(info.packageNames));
        applyLocks();
        Prefs.setGuardSeen(this, true);
        thread = new HandlerThread("screen-guard");
        thread.start();
        worker = new Handler(thread.getLooper());
        worker.post(() -> {
            try {
                detector = new NudityDetector(this);
            } catch (Exception | UnsatisfiedLinkError e) {
                Log.e(TAG, "picture check unavailable", e); // Bad words still work.
            }
        });
        instance = this;
        wake();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (worker == null) return;
        if (e.getEventType() == AccessibilityEvent.TYPE_VIEW_SCROLLED && !canSeeUnderCover()) {
            // Older Android: our own cover hides the next video from us, so a swipe lifts it to look again.
            worker.post(() -> { badPicture = false; refresh(); });
        }
        wake();
    }

    /** Call after the parent changes the list of locked apps. */
    void applyLocks() {
        locked = Prefs.locked(this);
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) return;
        Set<String> all = new HashSet<>(watched);
        all.addAll(locked); // Only to notice that a locked app opened; its screen is never read.
        all.addAll(Guarded.SETTINGS);
        all.addAll(Guarded.testSettings);
        all.add("com.android.vending");
        info.packageNames = all.toArray(new String[0]);
        setServiceInfo(info);
        if (worker != null) wake();
    }

    private void wake() {
        worker.post(() -> {
            if (ticking) return;
            ticking = true;
            tick();
        });
    }

    private void tick() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        String pkg = root == null ? "" : String.valueOf(root.getPackageName());
        if (pkg.equals(getPackageName()) && lockedApp && !MainActivity.visible) {
            worker.postDelayed(this::tick, TICK_MS); // The finger is on our own lock screen.
            return;
        }
        boolean wanted = Prefs.wanted(this);
        lockedApp = false;
        if (wanted && locked.contains(pkg)) {
            lockedApp = true;
            lockText = R.string.app_locked;
        } else if (wanted && Guarded.isSettings(pkg)) {
            lockedApp = System.currentTimeMillis() > settingsOpenUntil
                    && Guarded.dangerous(texts(root), getString(R.string.app_name));
            lockText = R.string.settings_locked;
        } else if (wanted && Guarded.isVideo(pkg)) {
            int stop = timeLock(pkg);
            if (stop != 0) {
                lockedApp = true;
                lockText = stop;
            }
        }
        if (!Guarded.isVideo(pkg)) timedPkg = null;
        if (lockedApp || wanted && Guarded.isSettings(pkg)) {
            badWords = badPicture = false;
            refresh();
            worker.postDelayed(this::tick, TICK_MS);
            return;
        }
        if (!wanted || !watched.contains(pkg) && !pkg.equals("com.android.vending")) {
            ticking = false; // The next event from a watched app starts it again.
            badWords = badPicture = false;
            refresh();
            return;
        }
        badWords = hasBadWords(root);
        refresh();
        if (detector != null && Build.VERSION.SDK_INT >= 30 && (!badPicture || canSeeUnderCover())) {
            boolean stuck = SystemClock.uptimeMillis() - screenshotAskedAt > 5000;
            // With only words covering on older Android the picture is hidden too: nothing to check.
            if ((!screenshotPending || stuck) && (!badWords || canSeeUnderCover())) takePicture(root.getWindowId());
        }
        worker.postDelayed(this::tick, TICK_MS);
    }

    /** Adds up time in video apps; returns the message to show if time is over, else 0. */
    private int timeLock(String pkg) {
        java.util.Calendar now = java.util.Calendar.getInstance();
        int hour = now.get(java.util.Calendar.HOUR_OF_DAY);
        if (Prefs.bedtime(this) && (hour >= 22 || hour < 6)) return R.string.bedtime_lock;
        int limit = Prefs.dailyLimit(this);
        if (usedMs < 0 || savedAt > 0 && Prefs.today() != dayOfSave) usedMs = Prefs.usedToday(this);
        long t = SystemClock.elapsedRealtime();
        if (pkg.equals(timedPkg) && t - timedAt < 3000) usedMs += t - timedAt;
        timedPkg = pkg;
        timedAt = t;
        if (t - savedAt > 10_000) {
            Prefs.setUsedToday(this, usedMs);
            savedAt = t;
            dayOfSave = Prefs.today();
        }
        return limit > 0 && usedMs >= limit * 60_000L ? R.string.time_up : 0;
    }

    private int dayOfSave;

    /** Resets the remembered time, for example after a parent changes the limit. */
    void reloadTime() { if (worker != null) worker.post(() -> usedMs = -1); }

    private java.util.List<String> texts(AccessibilityNodeInfo root) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (root == null) return out;
        ArrayDeque<AccessibilityNodeInfo> todo = new ArrayDeque<>();
        todo.add(root);
        for (int seen = 0; !todo.isEmpty() && seen < MAX_NODES; seen++) {
            AccessibilityNodeInfo n = todo.poll();
            if (!n.isVisibleToUser()) continue;
            if (n.getText() != null) out.add(n.getText().toString());
            if (n.getContentDescription() != null) out.add(n.getContentDescription().toString());
            for (int i = 0; i < n.getChildCount(); i++) {
                AccessibilityNodeInfo child = n.getChild(i);
                if (child != null) todo.add(child);
            }
        }
        return out;
    }

    private static boolean canSeeUnderCover() { return Build.VERSION.SDK_INT >= 34; }

    private boolean hasBadWords(AccessibilityNodeInfo root) {
        boolean swears = Prefs.swears(this);
        ArrayDeque<AccessibilityNodeInfo> todo = new ArrayDeque<>();
        todo.add(root);
        for (int seen = 0; !todo.isEmpty() && seen < MAX_NODES; seen++) {
            AccessibilityNodeInfo n = todo.poll();
            if (!n.isVisibleToUser()) continue;
            if (Words.find(n.getText(), swears) != null
                    || Words.find(n.getContentDescription(), swears) != null) return true;
            for (int i = 0; i < n.getChildCount(); i++) {
                AccessibilityNodeInfo child = n.getChild(i);
                if (child != null) todo.add(child);
            }
        }
        return false;
    }

    @TargetApi(30)
    private void takePicture(int windowId) {
        screenshotPending = true;
        screenshotAskedAt = SystemClock.uptimeMillis();
        TakeScreenshotCallback done = new TakeScreenshotCallback() {
            @Override
            public void onSuccess(ScreenshotResult result) {
                screenshotPending = false;
                try (HardwareBuffer buffer = result.getHardwareBuffer()) {
                    Bitmap hard = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                    if (hard == null) return;
                    Bitmap soft = hard.copy(Bitmap.Config.ARGB_8888, false);
                    hard.recycle();
                    if (soft == null) return;
                    judge(soft);
                    soft.recycle();
                }
            }

            @Override
            public void onFailure(int code) { screenshotPending = false; }
        };
        if (Build.VERSION.SDK_INT >= 34) {
            takeScreenshotOfWindow(windowId, worker::post, done);
        } else {
            takeScreenshot(Display.DEFAULT_DISPLAY, worker::post, done);
        }
    }

    private void judge(Bitmap picture) {
        if (!ticking || detector == null) return; // The user has already left the app.
        try {
            boolean bad = NudityDetector.isBad(detector.scan(picture), blockedClasses, Prefs.strict(this));
            picturesChecked++;
            if (bad) {
                cleanInARow = 0;
                badPicture = true;
            } else if (badPicture && ++cleanInARow >= 2) {
                badPicture = false;
            }
            refresh();
        } catch (ai.onnxruntime.OrtException e) {
            Log.e(TAG, "picture check failed", e);
        }
    }

    private void refresh() {
        boolean lock = lockedApp, hide = badWords || badPicture || lock;
        int text = lock ? lockText : R.string.covered;
        main.post(() -> {
            if (cover != null && (coverIsLock != lock || coverText != text)) removeCover();
            if (hide) showCover(lock, text); else removeCover();
        });
    }

    private void showCover(boolean lock, int text) {
        if (cover != null || instance == null) return;
        Context words = Prefs.localised(this);
        TextView t = new TextView(this);
        t.setText(words.getString(text));
        t.setTextSize(26);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(Color.WHITE);
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER);
        int pad = Math.round(32 * getResources().getDisplayMetrics().density);
        v.setPadding(pad, pad, pad, pad);
        v.setBackgroundColor(Color.rgb(11, 107, 79));
        v.addView(t);
        if (lock) {
            Button home = new Button(this);
            home.setText(words.getString(R.string.go_home));
            home.setAllCaps(false);
            home.setTextSize(20);
            home.setOnClickListener(x -> performGlobalAction(GLOBAL_ACTION_HOME));
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            hp.topMargin = pad;
            v.addView(home, hp);
        }
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                // Swipes pass through a covered video, so the user can move on. A locked app gets no touches.
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | (lock ? 0 : WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.OPAQUE);
        p.setTitle("DecentPhoneCover");
        try {
            getSystemService(WindowManager.class).addView(v, p);
            cover = v;
            coverIsLock = lock;
            coverText = text;
            if (!lock) Prefs.countUp(this, "covered");
            setMuted(true);
        } catch (RuntimeException e) {
            Log.e(TAG, "could not cover the screen", e);
        }
    }

    private void removeCover() {
        if (cover != null) {
            getSystemService(WindowManager.class).removeView(cover);
            cover = null;
        }
        setMuted(false);
    }

    private void setMuted(boolean mute) {
        if (mute == muted) return;
        AudioManager audio = getSystemService(AudioManager.class);
        // Leave the sound alone if the user had already muted it.
        if (mute && audio.isStreamMute(AudioManager.STREAM_MUSIC)) return;
        try {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                    mute ? AudioManager.ADJUST_MUTE : AudioManager.ADJUST_UNMUTE, 0);
            muted = mute;
        } catch (SecurityException e) {
            Log.w(TAG, "sound could not be changed");
        }
    }

    boolean isCovering() { return cover != null; }

    boolean isLocking() { return cover != null && coverIsLock; }

    @Override public void onInterrupt() { }

    @Override
    public void onDestroy() {
        instance = null;
        removeCover();
        if (worker != null) {
            worker.removeCallbacksAndMessages(null);
            worker.post(() -> {
                try { if (detector != null) detector.close(); } catch (Exception ignored) { }
                detector = null;
            });
            thread.quitSafely();
        }
        super.onDestroy();
    }
}
