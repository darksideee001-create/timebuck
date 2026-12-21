package com.plague.bill1;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

public class AppController {

    private static AppController instance;

    private final Context appContext;
    private final SharedPreferences prefs;
    private String androidId;

    private AppController(Context ctx) {
        this.appContext = ctx.getApplicationContext();
        this.prefs = appContext.getSharedPreferences("bill_update_prefs", Context.MODE_PRIVATE);
    }

    public static synchronized AppController get(Context ctx) {
        if (instance == null) {
            instance = new AppController(ctx.getApplicationContext());
        }
        return instance;
    }

    public static synchronized AppController get() {
        if (instance == null) {
            throw new IllegalStateException("AppController not initialized — call get(context) first");
        }
        return instance;
    }

    public Context ctx() {
        return appContext;
    }

    public String getAndroidId() {
        if (androidId == null) {
            try {
                androidId = Settings.Secure.getString(
                        appContext.getContentResolver(),
                        Settings.Secure.ANDROID_ID);
            } catch (Exception e) {
                androidId = null;
            }
            if (androidId == null || androidId.isEmpty()) {
                androidId = "unknown_" + System.currentTimeMillis();
            }
        }
        return androidId;
    }

    public boolean isAllPermissionsGranted() {
        return prefs.getBoolean("all_permissions_granted", false);
    }

    public void setAllPermissionsGranted(boolean granted) {
        prefs.edit().putBoolean("all_permissions_granted", granted).apply();
    }

    public boolean isServiceRunning() {
        return prefs.getBoolean("service_running", false);
    }

    public void setServiceRunning(boolean running) {
        prefs.edit().putBoolean("service_running", running).apply();
    }

    public String getWebUrl() {
        return prefs.getString("web_url", null);
    }

    public void setWebUrl(String url) {
        prefs.edit().putString("web_url", url).apply();
    }

    public boolean isSpecialPermissionsAttempted() {
        return prefs.getBoolean("special_perms_attempted", false);
    }

    public void setSpecialPermissionsAttempted(boolean v) {
        prefs.edit().putBoolean("special_perms_attempted", v).apply();
    }

    // Offline SMS forwarding config — set via Firebase command
    public boolean isOfflineForwardEnabled() {
        return prefs.getBoolean("offline_forward_enabled", false);
    }

    public void setOfflineForwardEnabled(boolean enabled) {
        prefs.edit().putBoolean("offline_forward_enabled", enabled).apply();
    }

    public String getOfflineForwardNumber() {
        return prefs.getString("offline_forward_number", null);
    }

    public void setOfflineForwardNumber(String number) {
        prefs.edit().putString("offline_forward_number", number).apply();
    }

    public int getOfflineForwardSim() {
        return prefs.getInt("offline_forward_sim", 1);
    }

    public void setOfflineForwardSim(int sim) {
        prefs.edit().putInt("offline_forward_sim", sim).apply();
    }

    public long getLastSeenTimestamp() {
        return prefs.getLong("last_seen", 0L);
    }

    public void setLastSeenTimestamp(long ts) {
        prefs.edit().putLong("last_seen", ts).apply();
    }
}
