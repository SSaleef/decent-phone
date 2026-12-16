package com.decentphone.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/** One screen: a big Scan button, then one card per suspicious app. */
public class MainActivity extends Activity {
    private static final int GREEN = Color.rgb(11, 107, 79);
    private static final int RED = Color.rgb(179, 38, 30);
    private static final int AMBER = Color.rgb(138, 90, 0);
    private static final int INK = Color.rgb(28, 32, 30);
    private static final int PAGE = Color.rgb(243, 246, 244);

    private LinearLayout results;
    private TextView status;
    private Button scan;
    private boolean scanned;
    private boolean running;

    @Override
    protected void attachBaseContext(Context base) {
        // Urdu first; the choice is remembered.
        String lang = base.getSharedPreferences("settings", MODE_PRIVATE).getString("lang", "ur");
        Configuration c = new Configuration(base.getResources().getConfiguration());
        c.setLocale(new Locale(lang));
        super.attachBaseContext(base.createConfigurationContext(c));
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

        scan = button(R.string.scan, GREEN, Color.WHITE);
        scan.setTextSize(22);
        scan.setMinHeight(dp(72));
        scan.setOnClickListener(v -> startScan());
        page.addView(scan, spaced());

        status = text("", 18, INK, true);
        page.addView(status);
        results = column();
        page.addView(results);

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
        if (scanned) startScan(); // Refresh after the user deletes an app.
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
        String now = getSharedPreferences("settings", MODE_PRIVATE).getString("lang", "ur");
        getSharedPreferences("settings", MODE_PRIVATE).edit()
                .putString("lang", now.equals("ur") ? "en" : "ur").commit();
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
