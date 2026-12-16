package com.decentphone.app;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Process;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Finds which apps opened a screen in the last minutes, so a pop-up can be traced to its app. */
final class Recent {
    static final int MINUTES = 15;

    static final class Item {
        String packageName;
        String label;
        Drawable icon;
        long time;
        boolean cameWithPhone;
    }

    private Recent() {}

    static boolean allowed(Context c) {
        AppOpsManager ops = c.getSystemService(AppOpsManager.class);
        return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName())
                == AppOpsManager.MODE_ALLOWED;
    }

    /** Newest first. Includes apps that came with the phone; leaves out the home screen and this app. */
    static List<Item> list(Context c) {
        PackageManager pm = c.getPackageManager();
        Set<String> skip = new HashSet<>();
        skip.add(c.getPackageName());
        skip.add("com.android.systemui");
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME), 0)) {
            if (!"com.android.settings".equals(r.activityInfo.packageName)) skip.add(r.activityInfo.packageName);
        }
        long now = System.currentTimeMillis();
        UsageEvents events = c.getSystemService(UsageStatsManager.class).queryEvents(now - MINUTES * 60_000L, now);
        Map<String, Long> last = new LinkedHashMap<>();
        UsageEvents.Event e = new UsageEvents.Event();
        while (events != null && events.hasNextEvent()) {
            events.getNextEvent(e);
            if (e.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND && !skip.contains(e.getPackageName())) {
                last.put(e.getPackageName(), e.getTimeStamp());
            }
        }
        List<Item> out = new ArrayList<>();
        for (Map.Entry<String, Long> x : last.entrySet()) {
            try {
                ApplicationInfo a = pm.getApplicationInfo(x.getKey(), 0);
                Item i = new Item();
                i.packageName = x.getKey();
                i.label = String.valueOf(pm.getApplicationLabel(a));
                i.icon = pm.getApplicationIcon(a);
                i.time = x.getValue();
                i.cameWithPhone = (a.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                out.add(i);
            } catch (PackageManager.NameNotFoundException gone) {
                // Already removed.
            }
        }
        out.sort((a, b) -> Long.compare(b.time, a.time));
        return out.size() > 8 ? new ArrayList<>(out.subList(0, 8)) : out;
    }
}
