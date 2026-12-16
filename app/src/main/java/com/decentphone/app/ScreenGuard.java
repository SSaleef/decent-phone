package com.decentphone.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.annotation.TargetApi;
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
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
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
    private Set<String> watched = new HashSet<>();

    // Used on the worker thread only.
    private boolean ticking;
    private boolean screenshotPending;
    private long screenshotAskedAt;
    private boolean badWords;
    private boolean badPicture;
    private int cleanInARow;

    // Used on the main thread only.
    private TextView cover;
    private boolean muted;

    @Override
    protected void onServiceConnected() {
        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null && info.packageNames != null) watched = new HashSet<>(Arrays.asList(info.packageNames));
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
        if (!Prefs.wanted(this) || !watched.contains(pkg)) {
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

    private static boolean canSeeUnderCover() { return Build.VERSION.SDK_INT >= 34; }

    private boolean hasBadWords(AccessibilityNodeInfo root) {
        ArrayDeque<AccessibilityNodeInfo> todo = new ArrayDeque<>();
        todo.add(root);
        for (int seen = 0; !todo.isEmpty() && seen < MAX_NODES; seen++) {
            AccessibilityNodeInfo n = todo.poll();
            if (!n.isVisibleToUser()) continue;
            if (Words.find(n.getText()) != null || Words.find(n.getContentDescription()) != null) return true;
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
            float score = NudityDetector.worst(detector.scan(picture), blockedClasses);
            picturesChecked++;
            if (score >= NudityDetector.LIMIT) {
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
        boolean hide = badWords || badPicture;
        main.post(() -> { if (hide) showCover(); else removeCover(); });
    }

    private void showCover() {
        if (cover != null || instance == null) return;
        TextView v = new TextView(this);
        v.setText(Prefs.localised(this).getString(R.string.covered));
        v.setTextSize(26);
        v.setGravity(Gravity.CENTER);
        v.setTextColor(Color.WHITE);
        v.setBackgroundColor(Color.rgb(11, 107, 79));
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                // Swipes pass through, so the user can move to the next video or go back.
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.OPAQUE);
        p.setTitle("DecentPhoneCover");
        try {
            getSystemService(WindowManager.class).addView(v, p);
            cover = v;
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
