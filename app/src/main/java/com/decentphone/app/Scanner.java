package com.decentphone.app;

import android.Manifest;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.AppOpsManager;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.accessibility.AccessibilityManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Reads the installed apps. Works offline and changes nothing on the phone. */
final class Scanner {
    private static final Set<String> STORES = new HashSet<>(Arrays.asList(
            "com.android.vending", "com.sec.android.app.samsungapps", "com.xiaomi.mipicks",
            "com.oppo.market", "com.heytap.market", "com.vivo.appstore", "com.huawei.appmarket",
            "com.hihonor.appmarket", "com.transsnet.store", "com.amazon.venezia", "org.fdroid.fdroid"));

    static final class Item {
        final String packageName;
        final String label;
        final Drawable icon;
        final RiskScorer.Result result;

        Item(String packageName, String label, Drawable icon, RiskScorer.Result result) {
            this.packageName = packageName;
            this.label = label;
            this.icon = icon;
            this.result = result;
        }
    }

    static final class Report {
        int checked;
        int red;
        int yellow;
        final List<Item> flagged = new ArrayList<>();
    }

    private final Context context;
    private final PackageManager pm;

    Scanner(Context context) {
        this.context = context;
        this.pm = context.getPackageManager();
    }

    Report scan() {
        Set<String> accessibility = accessibilityPackages();
        Set<String> admins = adminPackages();
        Report report = new Report();

        Set<String> vpns = vpnPackages();
        for (PackageInfo p : pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)) {
            Item item = check(p, accessibility, admins, vpns);
            if (item == null) continue;
            report.checked++;
            if (item.result.level == RiskScorer.Level.GREEN) continue;
            if (item.result.level == RiskScorer.Level.RED) report.red++; else report.yellow++;
            report.flagged.add(item);
        }
        report.flagged.sort((a, b) -> Integer.compare(b.result.score, a.result.score));
        return report;
    }

    /** One newly installed app, or null if it is gone or came with the phone. */
    Item checkOne(String pkg) {
        try {
            return check(pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS), accessibilityPackages(),
                    adminPackages(), vpnPackages());
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private Item check(PackageInfo p, Set<String> accessibility, Set<String> admins, Set<String> vpns) {
        {
            ApplicationInfo app = p.applicationInfo;
            if (app == null || p.packageName.equals(context.getPackageName())) return null;
            if ((app.flags & ApplicationInfo.FLAG_SYSTEM) != 0) return null;

            AppFacts f = new AppFacts();
            f.packageName = p.packageName;
            f.label = String.valueOf(pm.getApplicationLabel(app));
            f.fromStore = STORES.contains(String.valueOf(installer(p.packageName)));
            f.hasIcon = pm.getLaunchIntentForPackage(p.packageName) != null;
            Set<String> asked = p.requestedPermissions == null
                    ? new HashSet<>() : new HashSet<>(Arrays.asList(p.requestedPermissions));
            f.overlayRequested = asked.contains(Manifest.permission.SYSTEM_ALERT_WINDOW);
            f.overlayAllowed = f.overlayRequested && overlayAllowed(app);
            f.fullScreen = asked.contains("android.permission.USE_FULL_SCREEN_INTENT");
            f.startsAtBoot = asked.contains(Manifest.permission.RECEIVE_BOOT_COMPLETED);
            f.readsCalls = pm.checkPermission(Manifest.permission.READ_PHONE_STATE, p.packageName)
                    == PackageManager.PERMISSION_GRANTED;
            f.installsApps = asked.contains("android.permission.REQUEST_INSTALL_PACKAGES");
            f.accessibilityOn = accessibility.contains(p.packageName);
            f.deviceAdmin = admins.contains(p.packageName);
            f.vpn = vpns.contains(p.packageName);
            return new Item(p.packageName, f.label, pm.getApplicationIcon(app), RiskScorer.score(f));
        }
    }

    /** Apps that can run their own VPN, which would switch off our website blocking. */
    private Set<String> vpnPackages() {
        Set<String> out = new HashSet<>();
        for (android.content.pm.ResolveInfo r : pm.queryIntentServices(new android.content.Intent("android.net.VpnService"), 0)) {
            out.add(r.serviceInfo.packageName);
        }
        return out;
    }

    private String installer(String pkg) {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                return pm.getInstallSourceInfo(pkg).getInstallingPackageName();
            }
            return pm.getInstallerPackageName(pkg);
        } catch (PackageManager.NameNotFoundException | IllegalArgumentException e) {
            return null;
        }
    }

    private boolean overlayAllowed(ApplicationInfo app) {
        AppOpsManager ops = (AppOpsManager) context.getSystemService(Context.APP_OPS_SERVICE);
        try {
            int mode = ops.checkOpNoThrow(
                    AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, app.uid, app.packageName);
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (SecurityException e) {
            return false; // Some brands refuse this check; "requested" still counts a little.
        }
    }

    private Set<String> accessibilityPackages() {
        Set<String> out = new HashSet<>();
        AccessibilityManager am =
                (AccessibilityManager) context.getSystemService(Context.ACCESSIBILITY_SERVICE);
        for (AccessibilityServiceInfo s : am.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            out.add(s.getResolveInfo().serviceInfo.packageName);
        }
        return out;
    }

    private Set<String> adminPackages() {
        Set<String> out = new HashSet<>();
        DevicePolicyManager dpm =
                (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        List<ComponentName> admins = dpm.getActiveAdmins();
        if (admins != null) for (ComponentName c : admins) out.add(c.getPackageName());
        return out;
    }
}
