package com.plague.bill1;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

public class ServiceRestartReceiver extends BroadcastReceiver {

    private static final String TAG = "ServiceRestartReceiver";
    public static final String ACTION_RESTART = "com.plague.bill1.RESTART_SERVICE";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        if (!ACTION_RESTART.equals(intent.getAction())) return;

        Log.i(TAG, "Restart signal received");

        try {
            AppController app = AppController.get(context);
            if (!app.isAllPermissionsGranted()) {
                Log.w(TAG, "Permissions no longer granted — skipping restart");
                return;
            }

            // Small delay so the old process fully exits before we restart
            final Context appCtx = context.getApplicationContext();
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                try {
                    Intent svc = new Intent(appCtx, MainService.class);
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        appCtx.startForegroundService(svc);
                    } else {
                        appCtx.startService(svc);
                    }
                    Log.i(TAG, "MainService restarted");
                } catch (Exception e) {
                    Log.e(TAG, "restart failed", e);
                }
            }, 1500L);

        } catch (Exception e) {
            Log.e(TAG, "ServiceRestartReceiver exception", e);
        }
    }
}
