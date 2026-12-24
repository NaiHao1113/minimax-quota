package com.naihao.minimaxquota;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) {
            return;
        }
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            return;
        }
        SharedPreferences prefs = context.getSharedPreferences(
                QuotaService.PREFS, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(QuotaService.KEY_ENABLED, false)) {
            return;
        }
        if (prefs.getString(QuotaService.KEY_API, "").trim().isEmpty()) {
            return;
        }
        Intent service = new Intent(context, QuotaService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(service);
            } else {
                context.startService(service);
            }
        } catch (Exception ignored) {
            // Some vendor ROMs block background starts at boot.
        }
    }
}
