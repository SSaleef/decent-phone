package com.decentphone.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.net.VpnService;
import android.speech.tts.TextToSpeech;
import android.telecom.TelecomManager;
import android.text.InputFilter;
import android.text.InputType;
import android.text.format.DateFormat;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;

/** One screen: protection on top, then the pop-up scanner. */
public class MainActivity extends Activity {
    private static final int GREEN = Color.rgb(11, 107, 79);
    private static final int RED = Color.rgb(179, 38, 30);
    private static final int AMBER = Color.rgb(138, 90, 0);
    private static final int INK = Color.rgb(28, 32, 30);
    private static final int PAGE = Color.rgb(243, 246, 244);

    private static final int ASK_VPN = 7;

    private LinearLayout protection;
    private LinearLayout results;
    private TextView status;
    private Button scan;
    private boolean scanned;
    private boolean running;
    static volatile boolean visible;
    private boolean shownSites;
    private TextToSpeech voice;
    private LinearLayout popups;
    private LinearLayout update;
    private boolean shownScreen;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Prefs.localised(base)); // Urdu first; the choice is remembered.
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = column();
        page.setPadding(dp(20), dp(16), dp(20), dp(32));

        Button language = button(R.string.other_language, Color.WHITE, GREEN);
        language.setOnClickListener(v -> switchLanguage());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.END;
        page.addView(language, lp);

        page.addView(text(getString(R.string.app_name), 34, GREEN, true));
        page.addView(text(getString(R.string.tagline), 19, INK, false));

        update = card();
        update.setVisibility(View.GONE);
        page.addView(update, spaced());
        protection = card();
        page.addView(protection, spaced());

        page.addView(text(getString(R.string.clean_title), 24, INK, true), spaced());
        scan = button(R.string.scan, GREEN, Color.WHITE);
        scan.setTextSize(22);
        scan.setMinHeight(dp(72));
        scan.setOnClickListener(v -> startScan());
        page.addView(scan, spaced());

        status = text("", 18, INK, true);
        page.addView(status);
        results = column();
        page.addView(results);

        LinearLayout finder = card();
        finder.addView(text(getString(R.string.popup_title), 19, INK, true));
        finder.addView(text(getString(R.string.popup_body), 17, INK, false));
        Button find = button(R.string.popup_button, PAGE, GREEN);
        find.setOnClickListener(v -> findPopup());
        finder.addView(find, spaced());
        popups = column();
        finder.addView(popups);
        page.addView(finder, spaced());

        LinearLayout web = card();
        web.addView(text(getString(R.string.web_title), 19, INK, true));
        web.addView(text(getString(R.string.web_body), 17, INK, false));
        Button open = button(R.string.web_button, PAGE, GREEN);
        open.setOnClickListener(v -> openChromeNotifications());
        web.addView(open, spaced());
        page.addView(web, spaced());
        page.addView(text(getString(R.string.limits), 14, INK, false));

        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.setBackgroundColor(PAGE);
        scroll.setLayoutDirection(getResources().getConfiguration().getLayoutDirection());
        scroll.addView(page);
        setContentView(scroll);

        if (state != null && state.getBoolean("scanned")) scanned = true; // onResume rescans
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("scanned", scanned);
    }

    @Override
    protected void onResume() {
        super.onResume();
        visible = true;
        if (Prefs.wanted(this) && !FilterVpn.running) FilterVpn.start(this);
        Updates.checkIfDue(this);
        showUpdate();
        showProtection();
        scan.postDelayed(watch, 500);
        if (scanned) startScan(); // Refresh after the user deletes an app.
    }

    /** The services start and stop on their own time, so keep the ticks on screen correct. */
    private final Runnable watch = new Runnable() {
        @Override
        public void run() {
            if (shownSites != sitesOn() || shownScreen != screenOn()) showProtection();
            scan.postDelayed(this, 500);
        }
    };

    @Override
    protected void onPause() {
        super.onPause();
        visible = false;
        if (voice != null) voice.stop();
        scan.removeCallbacks(watch);
    }

    private boolean sitesOn() { return Prefs.wanted(this) && FilterVpn.running; }

    private boolean screenOn() { return Prefs.wanted(this) && ScreenGuard.instance != null; }

    private void showProtection() {
        if (isDestroyed()) return;
        boolean sites = sitesOn(), screen = screenOn(), wanted = Prefs.wanted(this);
        shownSites = sites;
        shownScreen = screen;
        protection.removeAllViews();
        protection.addView(text(getString(R.string.protect_title), 24, INK, true));
        Button listen = button(R.string.listen, PAGE, GREEN);
        listen.setOnClickListener(v -> speak());
        protection.addView(listen);
        if (sites && screen) protection.addView(text(getString(R.string.protected_now), 20, GREEN, true));
        else protection.addView(text(getString(R.string.protect_body), 17, INK, false));
        if (wanted) {
            row(sites, R.string.row_sites);
            row(screen, R.string.row_screen);
            if (Build.VERSION.SDK_INT < 30) protection.addView(text(getString(R.string.old_android), 16, AMBER, false));
            if ("hostname".equals(Settings.Global.getString(getContentResolver(), "private_dns_mode"))) {
                protection.addView(text(getString(R.string.private_dns), 16, AMBER, false));
            }
        }
        if (!sites || !screen) {
            Button on = button(wanted ? R.string.continue_setup : R.string.turn_on, GREEN, Color.WHITE);
            on.setTextSize(22);
            on.setMinHeight(dp(72));
            on.setOnClickListener(v -> turnOn());
            protection.addView(on, spaced());
        }
        if (wanted && !screen && Build.VERSION.SDK_INT >= 33) {
            Button help = button(R.string.restricted_help, PAGE, AMBER);
            help.setTextSize(16);
            help.setOnClickListener(v -> openSettingsFor3Minutes(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null))));
            protection.addView(help, spaced());
        }
        if (sites && screen) {
            protection.addView(text(getString(R.string.week_title), 19, INK, true), spaced());
            protection.addView(text(getString(R.string.week_body, Prefs.weekCount(this, "covered"),
                    Prefs.weekCount(this, "sites")), 16, INK, false));
        }
        if (sites && screen) showKeepOn();
        if (wanted) {
            boolean swears = Prefs.swears(this);
            choice(R.string.swears_title, swears ? R.string.swears_on : R.string.swears_off,
                    swears ? R.string.strict_allow : R.string.strict_cover, () -> {
                if (swears) askPin(false, () -> setSwears(false)); else setSwears(true);
            });
            int limit = Prefs.dailyLimit(this);
            protection.addView(text(getString(R.string.time_title), 19, INK, true), spaced());
            protection.addView(text(limit == 0 ? getString(R.string.time_off)
                    : getString(R.string.time_on, limit, (int) (Prefs.usedToday(this) / 60_000)), 16, INK, false));
            Button time = button(R.string.time_change, PAGE, GREEN);
            time.setOnClickListener(v -> askPin(false, this::chooseLimit));
            protection.addView(time, spaced());
            boolean night = Prefs.bedtime(this);
            choice(R.string.bedtime_title, night ? R.string.bedtime_on : R.string.bedtime_off,
                    night ? R.string.strict_allow : R.string.strict_cover, () -> {
                if (night) askPin(false, () -> setBedtime(false)); else setBedtime(true);
            });
            protection.addView(text(getString(R.string.settings_pass_title), 19, INK, true), spaced());
            protection.addView(text(getString(R.string.settings_pass_body), 16, INK, false));
            Button pass = button(R.string.settings_pass, PAGE, GREEN);
            pass.setOnClickListener(v -> askPin(false, () -> {
                ScreenGuard.settingsOpenUntil = System.currentTimeMillis() + 5 * 60_000L;
                Toast.makeText(this, R.string.settings_pass_on, Toast.LENGTH_LONG).show();
            }));
            protection.addView(pass, spaced());
            int n = Prefs.locked(this).size();
            choice(R.string.lock_title, n == 0 ? R.string.lock_none : R.string.lock_some, R.string.lock_button,
                    () -> askPin(false, this::chooseLocked));
        }
        if (wanted && Build.VERSION.SDK_INT >= 30) {
            boolean strict = Prefs.strict(this);
            protection.addView(text(getString(R.string.strict_title), 19, INK, true), spaced());
            protection.addView(text(getString(strict ? R.string.strict_is_on : R.string.strict_is_off), 16, INK, false));
            Button change = button(strict ? R.string.strict_allow : R.string.strict_cover, PAGE, GREEN);
            change.setOnClickListener(v -> {
                // Making protection weaker needs the PIN; making it stronger does not.
                if (strict) askPin(false, () -> setStrict(false)); else setStrict(true);
            });
            protection.addView(change, spaced());
        }
        if (wanted) {
            Button off = button(R.string.turn_off, PAGE, RED);
            off.setOnClickListener(v -> askPin(false, this::turnOff));
            protection.addView(off, spaced());
        }
    }

    private void choice(int title, int state, int action, Runnable tap) {
        protection.addView(text(getString(title), 19, INK, true), spaced());
        protection.addView(text(getString(state, Prefs.locked(this).size()), 16, INK, false));
        Button b = button(action, PAGE, GREEN);
        b.setOnClickListener(v -> tap.run());
        protection.addView(b, spaced());
    }

    /** Steps that stop the phone from closing this app. Shown only while something is left to do. */
    private void showKeepOn() {
        boolean battery = KeepOn.batteryFree(this);
        int brand = Prefs.brandDone(this) ? 0 : KeepOn.help(KeepOn.brand());
        boolean notify = Build.VERSION.SDK_INT < 33 || checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                == PackageManager.PERMISSION_GRANTED;
        if (battery && brand == 0 && notify) return;
        protection.addView(text(getString(R.string.keep_title), 19, AMBER, true), spaced());
        protection.addView(text(getString(R.string.keep_body), 16, INK, false));
        if (!notify) {
            Button b = button(R.string.keep_notify, GREEN, Color.WHITE);
            b.setOnClickListener(v -> requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 8));
            protection.addView(b, spaced());
        } else if (!battery) {
            Button b = button(R.string.keep_battery, GREEN, Color.WHITE);
            b.setOnClickListener(v -> open(KeepOn.askBattery(this)));
            protection.addView(b, spaced());
        } else {
            protection.addView(text(getString(brand), 17, INK, false));
            Button b = button(R.string.keep_open, GREEN, Color.WHITE);
            b.setOnClickListener(v -> {
                ScreenGuard.settingsOpenUntil = System.currentTimeMillis() + 3 * 60_000L;
                KeepOn.openBrandScreen(this);
            });
            protection.addView(b, spaced());
            Button done = button(R.string.keep_done, PAGE, GREEN);
            done.setOnClickListener(v -> { Prefs.setBrandDone(this); showProtection(); });
            protection.addView(done, spaced());
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        super.onRequestPermissionsResult(code, names, results);
        if (results.length > 0 && results[0] != PackageManager.PERMISSION_GRANTED) {
            // Android may not ask twice, so open the page where it can be switched on.
            open(new Intent("android.settings.APP_NOTIFICATION_SETTINGS")
                    .putExtra("android.provider.extra.APP_PACKAGE", getPackageName()));
        }
        showProtection();
    }

    private void showUpdate() {
        String latest = Prefs.latest(this);
        update.removeAllViews();
        boolean show = Updates.newer(latest, BuildConfig.VERSION_NAME);
        update.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        update.addView(text(getString(R.string.update_title), 19, GREEN, true));
        update.addView(text(getString(R.string.update_body, latest), 16, INK, false));
        Button b = button(R.string.update_button, GREEN, Color.WHITE);
        b.setOnClickListener(v -> open(new Intent(Intent.ACTION_VIEW, Uri.parse(Updates.DOWNLOAD))));
        update.addView(b, spaced());
    }

    private void chooseLimit() {
        int[] minutes = {0, 30, 60, 90, 120, 180};
        String[] names = new String[minutes.length];
        for (int i = 0; i < minutes.length; i++) {
            names[i] = minutes[i] == 0 ? getString(R.string.time_off) : getString(R.string.time_minutes, minutes[i]);
        }
        new AlertDialog.Builder(this).setTitle(R.string.time_title).setItems(names, (d, i) -> {
            Prefs.setDailyLimit(this, minutes[i]);
            if (ScreenGuard.instance != null) ScreenGuard.instance.reloadTime();
            showProtection();
        }).setNegativeButton(R.string.cancel, null).show();
    }

    private void setBedtime(boolean on) {
        Prefs.setBedtime(this, on);
        showProtection();
    }

    private void setSwears(boolean on) {
        Prefs.setSwears(this, on);
        showProtection();
    }

    /** Every app with an icon, except the ones a phone is unusable or unsafe without. */
    private void chooseLocked() {
        PackageManager pm = getPackageManager();
        Set<String> skip = new HashSet<>(Arrays.asList(getPackageName(), "com.android.settings",
                "com.android.phone", "com.google.android.dialer", "com.samsung.android.dialer", "com.android.contacts"));
        String dialer = getSystemService(TelecomManager.class).getDefaultDialerPackage();
        if (dialer != null) skip.add(dialer);
        TreeMap<String, String> byName = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            String p = r.activityInfo.packageName, name = String.valueOf(r.loadLabel(pm));
            if (!skip.contains(p)) byName.put(byName.containsKey(name) ? name + " (" + p + ")" : name, p);
        }
        String[] names = byName.keySet().toArray(new String[0]);
        String[] packages = byName.values().toArray(new String[0]);
        Set<String> locked = Prefs.locked(this);
        boolean[] ticks = new boolean[names.length];
        for (int i = 0; i < names.length; i++) ticks[i] = locked.contains(packages[i]);
        new AlertDialog.Builder(this).setTitle(R.string.lock_pick)
                .setMultiChoiceItems(names, ticks, (d, i, on) -> {
                    if (on) locked.add(packages[i]); else locked.remove(packages[i]);
                })
                .setPositiveButton(R.string.ok, (d, w) -> {
                    Prefs.setLocked(this, locked);
                    if (ScreenGuard.instance != null) ScreenGuard.instance.applyLocks();
                    showProtection();
                })
                .setNegativeButton(R.string.cancel, null).show();
    }

    private void findPopup() {
        if (!Recent.allowed(this)) {
            new AlertDialog.Builder(this).setTitle(R.string.usage_title).setMessage(R.string.usage_body)
                    .setPositiveButton(R.string.agree, (d, w) -> open(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)))
                    .setNegativeButton(R.string.cancel, null).show();
            return;
        }
        // Android can report the newest app a few seconds late, so look again for a short while.
        scan.removeCallbacks(lookAgain);
        looksLeft = 10;
        shownPopups = null;
        lookAgain.run();
    }

    private int looksLeft;
    private String shownPopups;
    private final Runnable lookAgain = new Runnable() {
        @Override
        public void run() {
            if (isDestroyed()) return;
            List<Recent.Item> items = Recent.list(MainActivity.this);
            StringBuilder key = new StringBuilder();
            for (Recent.Item i : items) key.append(i.packageName).append(i.time);
            if (!key.toString().equals(shownPopups)) {
                shownPopups = key.toString();
                showPopups(items);
            }
            if (--looksLeft > 0) scan.postDelayed(this, 2000);
        }
    };

    private void showPopups(List<Recent.Item> items) {
        popups.removeAllViews();
        popups.addView(text(getString(items.isEmpty() ? R.string.popup_none : R.string.popup_found), 17, INK, true));
        for (Recent.Item i : items) {
            LinearLayout head = new LinearLayout(this);
            head.setGravity(Gravity.CENTER_VERTICAL);
            ImageView icon = new ImageView(this);
            icon.setImageDrawable(i.icon);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(40), dp(40));
            ip.setMarginEnd(dp(12));
            head.addView(icon, ip);
            head.addView(text(i.label + "\n" + DateFormat.getTimeFormat(this).format(new Date(i.time)), 17, INK, false),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            popups.addView(head, spaced());
            Uri pkg = Uri.fromParts("package", i.packageName, null);
            // Apps that came with the phone cannot be deleted, only disabled on their settings page.
            Button b = button(i.cameWithPhone ? R.string.settings : R.string.delete, PAGE, i.cameWithPhone ? GREEN : RED);
            b.setOnClickListener(v -> open(new Intent(i.cameWithPhone
                    ? Settings.ACTION_APPLICATION_DETAILS_SETTINGS : Intent.ACTION_DELETE, pkg)));
            popups.addView(b, spaced());
        }
    }

    /** Reads the next step aloud for people who do not read easily. */
    private void speak() {
        int step = !Prefs.wanted(this) ? R.string.say_start : !sitesOn() ? R.string.say_sites
                : !screenOn() ? R.string.say_screen : R.string.say_done;
        if (voice != null) voice.shutdown();
        voice = new TextToSpeech(getApplicationContext(), ok -> runOnUiThread(() -> {
            Locale lang = Prefs.language(this).equals("ur") ? new Locale("ur", "PK") : Locale.ENGLISH;
            if (ok != TextToSpeech.SUCCESS || voice == null || voice.setLanguage(lang) < TextToSpeech.LANG_AVAILABLE) {
                if (!isDestroyed()) Toast.makeText(this, R.string.no_voice, Toast.LENGTH_LONG).show();
                return;
            }
            voice.speak(getString(step), TextToSpeech.QUEUE_FLUSH, null, "step");
        }));
    }

    @Override
    protected void onDestroy() {
        if (voice != null) voice.shutdown();
        voice = null;
        super.onDestroy();
    }

    private void setStrict(boolean on) {
        Prefs.setStrict(this, on);
        showProtection();
    }

    private void openSettingsFor3Minutes(Intent i) {
        ScreenGuard.settingsOpenUntil = System.currentTimeMillis() + 3 * 60_000L;
        open(i);
    }

    private void row(boolean on, int name) {
        protection.addView(text(getString(on ? R.string.state_on : R.string.state_off, getString(name)),
                18, on ? GREEN : RED, true));
    }

    /** Each tap moves to the next missing step: PIN, website filter, screen check. */
    private void turnOn() {
        if (!Prefs.hasPin(this)) { askPin(true, this::turnOn); return; }
        Prefs.setWanted(this, true);
        Intent ask = VpnService.prepare(this);
        if (ask != null) {
            try {
                startActivityForResult(ask, ASK_VPN);
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, R.string.cannot_open, Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (!FilterVpn.running) FilterVpn.start(this);
        if (ScreenGuard.instance == null) askScreenCheck();
        showProtection();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == ASK_VPN && result == RESULT_OK) turnOn();
    }

    private void askScreenCheck() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.disclosure_title)
                .setMessage(R.string.disclosure)
                .setPositiveButton(R.string.agree, (d, w) ->
                        open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void askPin(boolean create, Runnable then) {
        EditText box = new EditText(this);
        box.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        box.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        box.setTextSize(28);
        box.setGravity(Gravity.CENTER);
        new AlertDialog.Builder(this)
                .setMessage(create ? R.string.pin_new : R.string.pin_ask)
                .setView(box)
                .setPositiveButton(R.string.ok, (d, w) -> {
                    String pin = box.getText().toString();
                    if (create && pin.length() < 4) {
                        Toast.makeText(this, R.string.pin_short, Toast.LENGTH_LONG).show();
                        askPin(true, then);
                    } else if (create) {
                        Prefs.setPin(this, pin);
                        then.run();
                    } else if (Prefs.checkPin(this, pin)) {
                        then.run();
                    } else {
                        Toast.makeText(this, R.string.pin_wrong, Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void turnOff() {
        Prefs.setWanted(this, false);
        Prefs.setGuardSeen(this, false);
        FilterVpn.stop(this);
        ScreenGuard guard = ScreenGuard.instance;
        if (guard != null) guard.disableSelf();
        showProtection();
    }

    private void startScan() {
        if (running) return;
        running = true;
        scan.setEnabled(false);
        status.setText(R.string.scanning);
        new Thread(() -> {
            Scanner.Report report = null;
            try {
                report = new Scanner(this).scan();
            } catch (RuntimeException e) {
                android.util.Log.e("DecentPhone", "scan failed", e);
            }
            final Scanner.Report done = report;
            runOnUiThread(() -> show(done));
        }).start();
    }

    private void show(Scanner.Report report) {
        running = false;
        if (isDestroyed()) return;
        scan.setEnabled(true);
        results.removeAllViews();
        if (report == null) {
            status.setText(R.string.scan_failed);
            return;
        }
        scanned = true;
        status.setText(report.flagged.isEmpty() ? getString(R.string.all_clear)
                : getString(R.string.summary, report.checked, report.red, report.yellow));
        for (Scanner.Item item : report.flagged) results.addView(appCard(item), spaced());
    }

    private View appCard(Scanner.Item item) {
        boolean red = item.result.level == RiskScorer.Level.RED;
        LinearLayout card = card();

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(item.icon);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(48), dp(48));
        ip.setMarginEnd(dp(12));
        head.addView(icon, ip);
        head.addView(text(item.label, 20, INK, true), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.addView(head);

        card.addView(text(getString(red ? R.string.level_red : R.string.level_yellow),
                17, red ? RED : AMBER, true));
        for (RiskScorer.Reason r : item.result.reasons) {
            card.addView(text("• " + getString(reasonText(r)), 16, INK, false));
        }

        Uri pkg = Uri.fromParts("package", item.packageName, null);
        Button delete = button(R.string.delete, red ? RED : PAGE, red ? Color.WHITE : RED);
        delete.setOnClickListener(v -> open(new Intent(Intent.ACTION_DELETE, pkg)));
        card.addView(delete, spaced());
        Button settings = button(R.string.settings, PAGE, GREEN);
        settings.setOnClickListener(v -> open(
                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)));
        card.addView(settings, spaced());
        return card;
    }

    private static int reasonText(RiskScorer.Reason r) {
        switch (r) {
            case FAKE: return R.string.r_fake;
            case VPN: return R.string.r_vpn;
            case ADULT: return R.string.r_adult;
            case HIDDEN: return R.string.r_hidden;
            case OVERLAY: return R.string.r_overlay;
            case FULLSCREEN: return R.string.r_fullscreen;
            case CALL: return R.string.r_call;
            case ACCESSIBILITY: return R.string.r_accessibility;
            case ADMIN: return R.string.r_admin;
            case OUTSIDE: return R.string.r_outside;
            case INSTALLER: return R.string.r_installer;
            default: return R.string.r_boot;
        }
    }

    private void openChromeNotifications() {
        String chrome = "com.android.chrome";
        if (Build.VERSION.SDK_INT >= 26) {
            open(new Intent("android.settings.APP_NOTIFICATION_SETTINGS")
                    .putExtra("android.provider.extra.APP_PACKAGE", chrome));
        } else {
            open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", chrome, null)));
        }
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.cannot_open, Toast.LENGTH_LONG).show();
        }
    }

    private void switchLanguage() {
        Prefs.setLanguage(this, Prefs.language(this).equals("ur") ? "en" : "ur");
        recreate();
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout card() {
        LinearLayout l = column();
        l.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(12));
        l.setBackground(bg);
        return l;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setPadding(0, dp(4), 0, dp(4));
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button button(int label, int background, int foreground) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(18);
        b.setTextColor(foreground);
        b.setMinHeight(dp(56));
        b.setBackgroundTintList(ColorStateList.valueOf(background));
        return b;
    }

    private LinearLayout.LayoutParams spaced() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(10);
        return p;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
