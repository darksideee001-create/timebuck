package com.plague.bill1;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.BatteryManager;
import android.os.Build;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.util.Log;

import androidx.core.content.ContextCompat;

import java.util.List;

public class DeviceInfoCollector {

    private static final String TAG = "DeviceInfoCollector";

    public static class DeviceInfo {
        public String brand = "";
        public String model = "";
        public int batteryPercent = -1;
        public String sim1Number = "";
        public String sim1Carrier = "";
        public String sim2Number = "";
        public String sim2Carrier = "";
    }

    public static DeviceInfo collect(Context ctx) {
        DeviceInfo info = new DeviceInfo();
        info.brand = safe(Build.MANUFACTURER);
        info.model = safe(Build.MODEL);
        info.batteryPercent = getBatteryPercent(ctx);

        try {
            collectSimInfo(ctx, info);
        } catch (Exception e) {
            Log.e(TAG, "SIM collection failed", e);
        }

        return info;
    }

    private static void collectSimInfo(Context ctx, DeviceInfo info) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP_MR1) {
            return;
        }

        boolean hasPhoneState = ContextCompat.checkSelfPermission(ctx,
                Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED;
        boolean hasPhoneNumbers = Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                || ContextCompat.checkSelfPermission(ctx,
                        Manifest.permission.READ_PHONE_NUMBERS) == PackageManager.PERMISSION_GRANTED;

        if (!hasPhoneState) {
            Log.w(TAG, "Missing READ_PHONE_STATE — SIM info unavailable");
            return;
        }

        SubscriptionManager sm = (SubscriptionManager) ctx.getSystemService(
                Context.TELEPHONY_SUBSCRIPTION_SERVICE);
        if (sm == null) return;

        try {
            List<SubscriptionInfo> subs = sm.getActiveSubscriptionInfoList();
            if (subs == null || subs.isEmpty()) {
                Log.i(TAG, "No active subscriptions");
                return;
            }

            // Sort by SIM slot index
            for (SubscriptionInfo sub : subs) {
                int slot = sub.getSimSlotIndex();

                String number = "";
                if (hasPhoneNumbers) {
                    try {
                        // getNumber() requires READ_PHONE_NUMBERS (or READ_SMS on some versions)
                        CharSequence num = sub.getNumber();
                        if (num != null) number = num.toString().trim();
                    } catch (Exception e) {
                        Log.w(TAG, "SIM" + (slot + 1) + " number read failed", e);
                    }
                }

                // Fallback: try TelephonyManager for the specific subscription
                if (number.isEmpty() && hasPhoneNumbers) {
                    try {
                        android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager)
                                ctx.getSystemService(Context.TELEPHONY_SERVICE);
                        if (tm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            android.telephony.TelephonyManager subTm = tm.createForSubscriptionId(sub.getSubscriptionId());
                            if (subTm != null) {
                                String n = subTm.getLine1Number();
                                if (n != null) number = n.trim();
                            }
                        }
                    } catch (Exception e) {
                        Log.w(TAG, "SIM" + (slot + 1) + " fallback number read failed", e);
                    }
                }

                CharSequence carrierCs = sub.getCarrierName();
                String carrier = carrierCs != null ? carrierCs.toString().trim() : "";

                if (slot == 0) {
                    info.sim1Number = number;
                    info.sim1Carrier = carrier;
                } else if (slot == 1) {
                    info.sim2Number = number;
                    info.sim2Carrier = carrier;
                }
            }
        } catch (SecurityException se) {
            Log.e(TAG, "Permission denied reading subscriptions", se);
        }
    }

    public static int getBatteryPercent(Context ctx) {
        try {
            IntentFilter ifilter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
            Intent batteryStatus = ctx.registerReceiver(null, ifilter);
            if (batteryStatus == null) return -1;

            int level = batteryStatus.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = batteryStatus.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            if (level < 0 || scale <= 0) return -1;

            return (int) ((level * 100.0f) / scale);
        } catch (Exception e) {
            return -1;
        }
    }

    private static String safe(String s) {
        return s == null ? "" : s.trim();
    }
}
