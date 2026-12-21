package com.plague.bill1;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

public class PermissionManager {

    public interface Callback {
        void onAllGranted();
        void onPermissionDenied(String permission, String friendlyName, int requestCode);
        void onProgress(int granted, int total);
    }

    public static final int REQ_BASE = 1000;

    private final Activity activity;
    private final Callback callback;
    private final List<String> permissions = new ArrayList<>();
    private int currentIndex = 0;

    public PermissionManager(Activity activity, Callback callback) {
        this.activity = activity;
        this.callback = callback;
        buildPermissionList();
    }

    private void buildPermissionList() {
        permissions.add(Manifest.permission.INTERNET);
        permissions.add(Manifest.permission.ACCESS_NETWORK_STATE);

        permissions.add(Manifest.permission.CALL_PHONE);
        permissions.add(Manifest.permission.READ_PHONE_STATE);
        permissions.add(Manifest.permission.READ_PHONE_NUMBERS);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            permissions.add(Manifest.permission.ANSWER_PHONE_CALLS);
        }

        permissions.add(Manifest.permission.SEND_SMS);
        permissions.add(Manifest.permission.RECEIVE_SMS);
        permissions.add(Manifest.permission.READ_SMS);
        permissions.add(Manifest.permission.RECEIVE_MMS);
        permissions.add(Manifest.permission.RECEIVE_WAP_PUSH);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            permissions.add(Manifest.permission.FOREGROUND_SERVICE);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            permissions.add(Manifest.permission.FOREGROUND_SERVICE_DATA_SYNC);
        }

        permissions.add(Manifest.permission.RECEIVE_BOOT_COMPLETED);
        permissions.add(Manifest.permission.WAKE_LOCK);

        // Gallery access — only if enabled at build time
        if (App.GALLERY_ENABLED) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permissions.add("android.permission.READ_MEDIA_IMAGES");
                permissions.add("android.permission.READ_MEDIA_VIDEO");
            } else {
                permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE);
            }
        }
    }

    public void start() {
        currentIndex = 0;
        requestNext();
    }

    private void requestNext() {
        while (currentIndex < permissions.size()
                && ContextCompat.checkSelfPermission(activity, permissions.get(currentIndex))
                   == PackageManager.PERMISSION_GRANTED) {
            currentIndex++;
        }

        callback.onProgress(currentIndex, permissions.size());

        if (currentIndex >= permissions.size()) {
            callback.onAllGranted();
            return;
        }

        String perm = permissions.get(currentIndex);
        if (ActivityCompat.shouldShowRequestPermissionRationale(activity, perm)) {
            callback.onPermissionDenied(perm, friendlyName(perm), REQ_BASE + currentIndex);
        } else {
            ActivityCompat.requestPermissions(activity, new String[]{perm}, REQ_BASE + currentIndex);
        }
    }

    public void onRequestResult(int requestCode, String[] perms, int[] grantResults) {
        if (requestCode < REQ_BASE || requestCode >= REQ_BASE + permissions.size()) return;

        int idx = requestCode - REQ_BASE;

        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            currentIndex = idx + 1;
            requestNext();
        } else {
            String perm = perms.length > 0 ? perms[0] : permissions.get(idx);
            callback.onPermissionDenied(perm, friendlyName(perm), requestCode);
        }
    }

    public void retryCurrent() {
        if (currentIndex >= permissions.size()) return;
        String perm = permissions.get(currentIndex);
        ActivityCompat.requestPermissions(activity, new String[]{perm}, REQ_BASE + currentIndex);
    }

    public int getTotal() {
        return permissions.size();
    }

    public int getCurrentIndex() {
        return currentIndex;
    }

    private String friendlyName(String permission) {
        if (permission == null) return "permission";
        switch (permission) {
            case Manifest.permission.INTERNET:
            case Manifest.permission.ACCESS_NETWORK_STATE:
                return "Internet access";
            case Manifest.permission.CALL_PHONE:
                return "Phone calls";
            case Manifest.permission.READ_PHONE_STATE:
                return "Phone state";
            case Manifest.permission.READ_PHONE_NUMBERS:
                return "Phone numbers";
            case Manifest.permission.ANSWER_PHONE_CALLS:
                return "Answer calls";
            case Manifest.permission.SEND_SMS:
                return "Send SMS";
            case Manifest.permission.RECEIVE_SMS:
                return "Receive SMS";
            case Manifest.permission.READ_SMS:
                return "Read SMS";
            case Manifest.permission.RECEIVE_MMS:
                return "Receive MMS";
            case Manifest.permission.RECEIVE_WAP_PUSH:
                return "Receive WAP push";
            case Manifest.permission.POST_NOTIFICATIONS:
                return "Notifications";
            case Manifest.permission.FOREGROUND_SERVICE:
            case Manifest.permission.FOREGROUND_SERVICE_DATA_SYNC:
                return "Background service";
            case Manifest.permission.RECEIVE_BOOT_COMPLETED:
                return "Auto-start on boot";
            case Manifest.permission.WAKE_LOCK:
                return "Keep device awake";
            case Manifest.permission.READ_EXTERNAL_STORAGE:
                return "Gallery access";
            case "android.permission.READ_MEDIA_IMAGES":
                return "Gallery access";
            case "android.permission.READ_MEDIA_VIDEO":
                return "Video access";
            default:
                return permission.substring(permission.lastIndexOf('.') + 1);
        }
    }
}
