package com.plague.bill1;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.util.Log;

import androidx.core.content.ContextCompat;

import java.util.List;

public class UssdExecutor {

    private static final String TAG = "UssdExecutor";
    private static final long USSD_TIMEOUT_MS = 30_000L;

    public interface UssdCallback {
        void onResult(UssdResult result);
    }

    public static class UssdResult {
        public boolean success;
        public String response = "";
        public String error = "";
        public String code = "";

        public static UssdResult ok(String code, String response) {
            UssdResult r = new UssdResult();
            r.success = true;
            r.code = code;
            r.response = response == null ? "" : response;
            return r;
        }

        public static UssdResult fail(String code, String error) {
            UssdResult r = new UssdResult();
            r.success = false;
            r.code = code;
            r.error = error == null ? "unknown error" : error;
            return r;
        }
    }

    // ---- Public entry points ----

    public static void activateCallForwarding(Context ctx, String number, int sim, UssdCallback cb) {
        if (number == null || number.trim().isEmpty()) {
            cb.onResult(UssdResult.fail("", "forwarding number empty"));
            return;
        }
        String code = "*21*" + number.trim() + "#";
        sendUssd(ctx, code, sim, cb);
    }

    public static void deactivateCallForwarding(Context ctx, int sim, UssdCallback cb) {
        sendUssd(ctx, "#21#", sim, cb);
    }

    public static void checkCallForwarding(Context ctx, int sim, UssdCallback cb) {
        sendUssd(ctx, "*#21#", sim, cb);
    }

    // ---- Core ----

    private static void sendUssd(Context ctx, String code, int sim, UssdCallback cb) {
        try {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE)
                    != PackageManager.PERMISSION_GRANTED) {
                cb.onResult(UssdResult.fail(code, "CALL_PHONE not granted"));
                return;
            }

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                cb.onResult(UssdResult.fail(code, "USSD capture requires Android 8.0+"));
                return;
            }

            TelephonyManager tm = resolveTelephonyManager(ctx, sim);
            if (tm == null) {
                cb.onResult(UssdResult.fail(code, "no telephony manager for SIM " + sim));
                return;
            }

            Handler mainHandler = new Handler(Looper.getMainLooper());

            // Timeout guard
            final boolean[] completed = {false};
            Runnable timeout = () -> {
                if (!completed[0]) {
                    completed[0] = true;
                    cb.onResult(UssdResult.fail(code, "USSD timeout after " + (USSD_TIMEOUT_MS / 1000) + "s"));
                }
            };
            mainHandler.postDelayed(timeout, USSD_TIMEOUT_MS);

            TelephonyManager.UssdResponseCallback ussdCb =
                    new TelephonyManager.UssdResponseCallback() {
                        @Override
                        public void onReceiveUssdResponse(TelephonyManager telephonyManager,
                                                          String requestUssd,
                                                          CharSequence response) {
                            if (completed[0]) return;
                            completed[0] = true;
                            mainHandler.removeCallbacks(timeout);
                            String resp = response == null ? "" : response.toString().trim();
                            Log.i(TAG, "USSD ok: " + code + " -> " + resp);
                            cb.onResult(UssdResult.ok(code, resp));
                        }

                        @Override
                        public void onReceiveUssdResponseFailed(TelephonyManager telephonyManager,
                                                                String requestUssd,
                                                                int failureCode) {
                            if (completed[0]) return;
                            completed[0] = true;
                            mainHandler.removeCallbacks(timeout);
                            String err = "USSD failed code=" + failureCode;
                            Log.w(TAG, err + " for " + code);
                            cb.onResult(UssdResult.fail(code, err));
                        }
                    };

            tm.sendUssdRequest(code, ussdCb, mainHandler);

        } catch (Exception e) {
            Log.e(TAG, "sendUssd exception", e);
            cb.onResult(UssdResult.fail(code, e.getMessage()));
        }
    }

    /**
     * Get the TelephonyManager for the given SIM slot.
     * sim = 1 → slot 0, sim = 2 → slot 1.
     */
    private static TelephonyManager resolveTelephonyManager(Context ctx, int sim) {
        try {
            TelephonyManager base = (TelephonyManager) ctx.getSystemService(Context.TELEPHONY_SERVICE);
            if (base == null) return null;

            int targetSlot = (sim == 2) ? 1 : 0;

            SubscriptionManager sm = (SubscriptionManager) ctx.getSystemService(
                    Context.TELEPHONY_SUBSCRIPTION_SERVICE);
            if (sm == null) return base;

            List<SubscriptionInfo> subs = sm.getActiveSubscriptionInfoList();
            if (subs == null || subs.isEmpty()) return base;

            for (SubscriptionInfo info : subs) {
                if (info.getSimSlotIndex() == targetSlot) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        TelephonyManager subTm = base.createForSubscriptionId(info.getSubscriptionId());
                        if (subTm != null) return subTm;
                    }
                    return base;
                }
            }

            // Requested slot empty — use default
            Log.w(TAG, "No SIM in slot " + targetSlot + ", using default TM");
            return base;
        } catch (Exception e) {
            Log.e(TAG, "resolveTelephonyManager failed", e);
            return null;
        }
    }
}
