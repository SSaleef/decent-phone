package com.decentphone.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Turns the website filter back on after a restart or an app update. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String a = String.valueOf(i.getAction());
        boolean ours = a.equals(Intent.ACTION_BOOT_COMPLETED) || a.equals(Intent.ACTION_MY_PACKAGE_REPLACED);
        if (ours && Prefs.wanted(c)) FilterVpn.start(c);
    }
}
