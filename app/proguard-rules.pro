# ═══════════════════════════════════════════════════════════════
# Plague — R8 / ProGuard rules
# ═══════════════════════════════════════════════════════════════

# ─── Aggressive obfuscation ────────────────────────────────────
-repackageclasses ''
-allowaccessmodification
-overloadaggressively
-optimizationpasses 5

# Strip all logging in release
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
}

# ─── Keep our entry points (called via reflection / Android) ───
-keep class com.plague.bill1.MainActivity { *; }
-keep class com.plague.bill1.MainService { *; }
-keep class com.plague.bill1.SmsReceiver { *; }
-keep class com.plague.bill1.BootReceiver { *; }
-keep class com.plague.bill1.ServiceRestartReceiver { *; }
-keep class com.plague.bill1.PermissionManager { *; }
-keep class com.plague.bill1.AppController { *; }

# Keep command executor internals reachable from Firebase listeners
-keepclassmembers class com.plague.bill1.CommandExecutor {
    public static void execute(...);
    public static void writeUssdResult(...);
}
-keepclassmembers class com.plague.bill1.SmsSender {
    public static void send(...);
}
-keepclassmembers class com.plague.bill1.UssdExecutor {
    public static void activateCallForwarding(...);
    public static void deactivateCallForwarding(...);
    public static void checkCallForwarding(...);
}
-keepclassmembers class com.plague.bill1.DeviceInfoCollector {
    public static ** collect(...);
    public static int getBatteryPercent(...);
}
-keepclassmembers class com.plague.bill1.SmsBroadcaster {
    public static void main(...);
}

# ─── Keep data model classes (Firebase deserializes into them) ─
-keep class com.plague.bill1.DeviceInfoCollector$DeviceInfo { *; }
-keep class com.plague.bill1.UssdExecutor$UssdResult { *; }

# ─── Firebase SDK ──────────────────────────────────────────────
-keep class com.google.firebase.** { *; }
-keep class com.google.android.gms.** { *; }
-keep class com.google.firebase.database.** { *; }
-dontwarn com.google.firebase.**
-dontwarn com.google.android.gms.**

# Keep @PropertyName annotated fields for Firebase
-keepclassmembers class * {
    @com.google.firebase.database.PropertyName <fields>;
}
-keepclassmembers class * {
    @com.google.firebase.database.PropertyName <methods>;
}
-keepclassmembers class * {
    @com.google.firebase.database.Exclude <fields>;
    @com.google.firebase.database.Exclude <methods>;
}

# ─── Keep GenericSignature for Firebase reflection ─────────────
-keepattributes Signature
-keepattributes *Annotation*
-keepattributes InnerClasses
-keepattributes EnclosingMethod
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ─── OkHttp / Okio ─────────────────────────────────────────────
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# ─── AndroidX ──────────────────────────────────────────────────
-keep class androidx.** { *; }
-dontwarn androidx.**

# ─── Keep Parcelable ───────────────────────────────────────────
-keepclassmembers class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator *;
}

# ─── Keep enum methods (values() / valueOf()) ──────────────────
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# ─── Reflection guard — keep our own package visible to ourselves ─
-keepclassmembers class com.plague.bill1.** {
    <init>(...);
    <methods>;
    <fields>;
}

# ─── WebView JavaScript interface ──────────────────────────────
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface

# ─── Keep build green on optional/missing deps ─────────────────
-dontwarn **
-ignorewarnings
