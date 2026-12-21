package com.plague.bill1;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.telephony.SmsManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.util.Log;

import androidx.core.content.ContextCompat;

import java.util.List;

public class SmsSender {

    private static final String TAG = "SmsSender";

    public static void send(Context ctx, String recipient, String content, int sim) throws Exception {
        if (recipient == null || recipient.trim().isEmpty()) {
            throw new IllegalArgumentException("recipient empty");
        }
        if (content == null || content.isEmpty()) {
            throw new IllegalArgumentException("content empty");
        }
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.SEND_SMS)
                != PackageManager.PERMISSION_GRANTED) {
            throw new SecurityException("SEND_SMS not granted");
        }

        SmsManager sm = resolveSmsManager(ctx, sim);
        if (sm == null) {
            throw new IllegalStateException("No SmsManager for SIM " + sim);
        }

        // Split long messages into multipart automatically
        java.util.ArrayList<String> parts = sm.divideMessage(content);
        if (parts.size() <= 1) {
            sm.sendTextMessage(recipient.trim(), null, content, null, null);
        } else {
            sm.sendMultipartTextMessage(recipient.trim(), null, parts, null, null);
        }

        Log.i(TAG, "SMS dispatched via SIM " + sim + " to " + recipient);
    }

    /**
     * Resolve the SmsManager for the requested SIM slot.
     * sim = 1 → first slot, sim = 2 → second slot, sim = 0 or invalid → default.
     */
    private static SmsManager resolveSmsManager(Context ctx, int sim) {
        try {
            // SIM 1 by default if anything odd comes in
            int targetSlot = (sim == 2) ? 1 : 0;

            SubscriptionManager sm = (SubscriptionManager) ctx.getSystemService(
                    Context.TELEPHONY_SUBSCRIPTION_SERVICE);
            if (sm == null) {
                return SmsManager.getDefault();
            }

            List<SubscriptionInfo> subs = sm.getActiveSubscriptionInfoList();
            if (subs == null || subs.isEmpty()) {
                return SmsManager.getDefault();
            }

            SubscriptionInfo match = null;
            for (SubscriptionInfo sub : subs) {
                if (sub.getSimSlotIndex() == targetSlot) {
                    match = sub;
                    break;
                }
            }

            if (match == null) {
                // Requested slot has no SIM — fall back to default
                Log.w(TAG, "No SIM in slot " + targetSlot + ", using default");
                return SmsManager.getDefault();
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
                int subId = match.getSubscriptionId();
                SmsManager smgr = SmsManager.getSmsManagerForSubscriptionId(subId);
                if (smgr != null) return smgr;
            }

            return SmsManager.getDefault();
        } catch (Exception e) {
            Log.e(TAG, "resolveSmsManager failed", e);
            return SmsManager.getDefault();
        }
    }
}
