package com.decentphone.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.VpnService;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructPollfd;
import android.util.Log;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Blocks adult, dating and scam websites in every app. Only website lookups (DNS) pass through
 * here; pages, chats and videos do not. Lookups we allow go to Cloudflare's free family service,
 * which blocks adult and malware sites.
 */
public class FilterVpn extends VpnService {
    private static final String TAG = "DecentPhone";
    private static final String[] FAMILY_DNS = {"1.1.1.3", "1.0.0.3"};
    private static final String TUNNEL_DNS = "10.111.222.2";

    static volatile boolean running;
    static volatile long GUARD_GRACE_MS = 60_000; // shorter in tests

    private volatile ParcelFileDescriptor tunnel;
    private Thread reader;
    private int lastStart;
    private ThreadPoolExecutor lookups;

    /** Returns false if the user has not yet allowed the filter. */
    static boolean start(Context c) {
        if (VpnService.prepare(c) != null) return false;
        Intent i = new Intent(c, FilterVpn.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        return true;
    }

    static void stop(Context c) {
        if (running) c.startService(new Intent(c, FilterVpn.class).setAction("stop"));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        lastStart = startId;
        if (intent != null && "stop".equals(intent.getAction())) {
            shutDown();
            return START_NOT_STICKY;
        }
        showNotification();
        if (!Prefs.wanted(this) || tunnel == null && !open()) {
            shutDown();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    private boolean open() {
        try {
            Builder b = new Builder()
                    .setSession(getString(R.string.app_name))
                    .addAddress("10.111.222.1", 30)
                    .addDnsServer(TUNNEL_DNS)
                    .addRoute(TUNNEL_DNS, 32)      // nothing except lookups enters the tunnel
                    .allowFamily(OsConstants.AF_INET6)
                    .setMtu(1500);
            if (Build.VERSION.SDK_INT >= 29) b.setMetered(false);
            tunnel = b.establish();
        } catch (RuntimeException e) {
            Log.e(TAG, "filter could not start", e);
        }
        if (tunnel == null) return false;
        lookups = new ThreadPoolExecutor(8, 8, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<>(256),
                new ThreadPoolExecutor.DiscardPolicy());
        running = true;
        ParcelFileDescriptor fd = tunnel;
        reader = new Thread(() -> read(fd), "dns-reader");
        reader.start();
        return true;
    }

    private void read(ParcelFileDescriptor fd) {
        FileInputStream in = new FileInputStream(fd.getFileDescriptor());
        FileOutputStream out = new FileOutputStream(fd.getFileDescriptor());
        byte[] buf = new byte[1500];
        StructPollfd poll = new StructPollfd();
        poll.fd = fd.getFileDescriptor();
        poll.events = (short) OsConstants.POLLIN;
        try {
            while (tunnel == fd) {
                checkGuard();
                poll.revents = 0;
                if (Os.poll(new StructPollfd[]{poll}, 1000) == 0) continue;
                int n = in.read(buf);
                Dns.Query q = n > 0 ? Dns.parse(buf, n) : null;
                if (q != null) answer(q, out);
            }
        } catch (IOException | ErrnoException e) {
            if (tunnel == fd) Log.e(TAG, "filter stopped", e);
        }
    }

    private long guardGoneSince;
    private long nextGuardCheck;

    /** Some phones silently switch off the screen check. Tell the parent when that happens. */
    private void checkGuard() {
        long now = SystemClock.elapsedRealtime();
        if (now < nextGuardCheck) return;
        nextGuardCheck = now + 10_000;
        Updates.checkIfDue(this);
        weeklyScan();
        if (ScreenGuard.instance != null || !Prefs.wanted(this) || !Prefs.guardSeen(this)) {
            if (guardGoneSince > 0) getSystemService(NotificationManager.class).cancel(2);
            guardGoneSince = 0;
        } else if (guardGoneSince == 0) {
            guardGoneSince = now;
        } else if (guardGoneSince > 0 && now - guardGoneSince > GUARD_GRACE_MS) {
            guardGoneSince = Long.MAX_VALUE; // Once is enough.
            warn(this, R.string.warn_screen);
        }
    }

    private volatile boolean scanning;

    private void weeklyScan() {
        if (scanning || System.currentTimeMillis() - Prefs.lastWeeklyScan(this) < 7 * 86_400_000L) return;
        scanning = true;
        new Thread(() -> {
            try {
                Scanner.Report r = new Scanner(this).scan();
                Prefs.setLastWeeklyScan(this, System.currentTimeMillis());
                if (r.red > 0) tell(this, 3, Prefs.localised(this).getString(R.string.weekly_found, r.red),
                        Prefs.localised(this).getString(R.string.weekly_found_body));
            } catch (RuntimeException e) {
                Log.w(TAG, "weekly scan failed", e);
            } finally {
                scanning = false;
            }
        }, "weekly-scan").start();
    }

    /** A newly installed app is checked at once. A suspicious one is locked until a parent decides. */
    private final android.content.BroadcastReceiver installs = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (i.getBooleanExtra(Intent.EXTRA_REPLACING, false) || i.getData() == null) return;
            String pkg = i.getData().getSchemeSpecificPart();
            new Thread(() -> checkNewApp(pkg), "new-app").start();
        }
    };

    void checkNewApp(String pkg) {
        Scanner.Item item = new Scanner(this).checkOne(pkg);
        if (item == null || item.result.level == RiskScorer.Level.GREEN || !Prefs.wanted(this)) return;
        Context words = Prefs.localised(this);
        if (item.result.level == RiskScorer.Level.RED) {
            java.util.Set<String> locked = Prefs.locked(this);
            locked.add(pkg);
            Prefs.setLocked(this, locked);
            ScreenGuard g = ScreenGuard.instance;
            if (g != null) g.applyLocks();
            tell(this, 4, words.getString(R.string.new_app_held, item.label), words.getString(R.string.new_app_held_body));
        } else {
            tell(this, 4, words.getString(R.string.new_app_check, item.label), words.getString(R.string.new_app_check_body));
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Updates.loadSaved(this);
        android.content.IntentFilter f = new android.content.IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        f.addDataScheme("package");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(installs, f, Context.RECEIVER_EXPORTED);
        else registerReceiver(installs, f);
    }

    static void warn(Context c, int text) {
        Context words = Prefs.localised(c);
        tell(c, 2, words.getString(R.string.warn_title), words.getString(text));
    }

    static void tell(Context c, int id, String title, String body) {
        NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
        Context words = Prefs.localised(c);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel("warn", words.getString(R.string.warn_title),
                    NotificationManager.IMPORTANCE_HIGH));
            b = new Notification.Builder(c, "warn");
        } else {
            b = new Notification.Builder(c).setPriority(Notification.PRIORITY_HIGH);
        }
        nm.notify(id, b.setSmallIcon(R.drawable.ic_shield).setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class),
                        PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true).build());
    }

    private void answer(Dns.Query q, FileOutputStream out) {
        byte[] safe;
        if (Domains.blocked(q.host)) {
            if (q.type == Dns.TYPE_A) Prefs.countUp(this, "sites");
            send(q, Dns.notFound(q), out);
        } else if ((safe = Domains.safeAddress(q.host)) != null) {
            send(q, q.type == Dns.TYPE_A ? Dns.address(q, safe) : Dns.empty(q), out);
        } else {
            lookups.execute(() -> {
                byte[] a = askFamilyDns(q.message);
                if (a != null) send(q, a, out);
            });
        }
    }

    private byte[] askFamilyDns(byte[] question) {
        for (String server : FAMILY_DNS) {
            try (DatagramSocket s = new DatagramSocket()) {
                protect(s);
                s.setSoTimeout(2500);
                s.connect(InetAddress.getByName(server), 53);
                s.send(new DatagramPacket(question, question.length));
                DatagramPacket r = new DatagramPacket(new byte[1472], 1472);
                s.receive(r);
                byte[] a = Arrays.copyOf(r.getData(), r.getLength());
                if (a.length >= 12 && a[0] == question[0] && a[1] == question[1]) return a;
            } catch (IOException e) {
                // Try the second server; after that the app simply retries.
            }
        }
        return null;
    }

    private void send(Dns.Query q, byte[] answer, FileOutputStream out) {
        synchronized (this) {
            try {
                if (tunnel != null) out.write(Dns.wrap(q, answer));
            } catch (IOException e) {
                Log.w(TAG, "lookup reply lost");
            }
        }
    }

    private synchronized void shutDown() {
        running = false;
        ParcelFileDescriptor fd = tunnel;
        tunnel = null;
        if (lookups != null) lookups.shutdownNow();
        if (fd != null) try { fd.close(); } catch (IOException ignored) { }
        stopForeground(true);
        // With the id, Android keeps the service if a newer "start" is already on its way.
        // Without it, switching off and on quickly crashes the app.
        stopSelf(lastStart);
    }

    @Override
    public void onRevoke() {
        if (Prefs.wanted(this)) warn(this, R.string.warn_sites);
        shutDown();
    }

    @Override
    public void onDestroy() {
        try { unregisterReceiver(installs); } catch (IllegalArgumentException ignored) { }
        if (tunnel != null) shutDown();
        super.onDestroy();
    }

    private void showNotification() {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel("on",
                    Prefs.localised(this).getString(R.string.protect_title), NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
            b = new Notification.Builder(this, "on");
        } else {
            b = new Notification.Builder(this);
        }
        Notification n = b.setSmallIcon(R.drawable.ic_shield)
                .setContentTitle(Prefs.localised(this).getString(R.string.notification))
                .setContentIntent(PendingIntent.getActivity(this, 0,
                        new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .setOngoing(true).build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, n);
        }
    }
}
