package com.decentphone.app;

import android.annotation.SuppressLint;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

import java.util.Locale;

/** Many phones close background apps to save battery. This finds the right settings for each brand. */
final class KeepOn {
    enum Brand { XIAOMI, OPPO, VIVO, SAMSUNG, TRANSSION, HUAWEI, OTHER }

    private KeepOn() {}

    static Brand brand() { return brand(Build.MANUFACTURER + " " + Build.BRAND); }

    static Brand brand(String maker) {
        String m = maker.toLowerCase(Locale.ROOT);
        if (m.matches(".*(xiaomi|redmi|poco).*")) return Brand.XIAOMI;
        if (m.matches(".*(oppo|realme|oneplus).*")) return Brand.OPPO;
        if (m.matches(".*(vivo|iqoo).*")) return Brand.VIVO;
        if (m.contains("samsung")) return Brand.SAMSUNG;
        if (m.matches(".*(infinix|tecno|itel|transsion).*")) return Brand.TRANSSION;
        if (m.matches(".*(huawei|honor).*")) return Brand.HUAWEI;
        return Brand.OTHER;
    }

    static int help(Brand b) {
        switch (b) {
            case XIAOMI: return R.string.keep_xiaomi;
            case OPPO: return R.string.keep_oppo;
            case VIVO: return R.string.keep_vivo;
            case SAMSUNG: return R.string.keep_samsung;
            case TRANSSION: return R.string.keep_transsion;
            case HUAWEI: return R.string.keep_huawei;
            default: return 0;
        }
    }

    static boolean batteryFree(Context c) {
        PowerManager pm = c.getSystemService(PowerManager.class);
        return pm.isIgnoringBatteryOptimizations(c.getPackageName());
    }

    @SuppressLint("BatteryLife") // A protection app has to keep running; the user decides on Android's own screen.
    static Intent askBattery(Context c) {
        return new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + c.getPackageName()));
    }

    /** Opens the maker's own screen if this phone has it, else the normal app settings page. */
    static void openBrandScreen(Context c) {
        String[][] screens = {
                {"com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"},
                {"com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
                {"com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"},
                {"com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"},
                {"com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"},
                {"com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"},
                {"com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"},
                {"com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"},
                {"com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"}};
        for (String[] s : screens) {
            try {
                c.startActivity(new Intent().setComponent(new ComponentName(s[0], s[1])));
                return;
            } catch (RuntimeException e) {
                // Not on this phone, or not open to other apps. Try the next one.
            }
        }
        c.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", c.getPackageName(), null)));
    }
}
