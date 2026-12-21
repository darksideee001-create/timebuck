package com.plague.bill1;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * AutoTokenService — long-polls a Telegram channel via the bot API.
 * When a new message arrives, extracts [NUMBER] and [MESSAGE] using
 * the user-configured template, then sends an SMS from the configured SIM.
 *
 * Config lives at: devices/<androidId>/auto_token/
 *
 * The service runs on a dedicated thread. It is spawned by MainService and
 * runs for the lifetime of the app. It respects the enabled flag on every
 * poll — if disabled, it skips the send but keeps polling so re-enabling
 * is instant.
 */
public class AutoTokenService {

    private static final String TAG = "AutoTokenService";

    private final Context ctx;
    private final AppController app;
    private final DatabaseReference root;
    private final String androidId;

    // Live config — reloaded from Firebase on every change
    private volatile boolean enabled = false;
    private volatile String botToken = "";
    private volatile String chatId = "";
    private volatile String template = "";
    private volatile int sim = 1;

    // Long-poll offset — persisted in SharedPreferences
    private long offset = 0;

    private volatile boolean running = false;
    private Thread thread;

    public AutoTokenService(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.app = AppController.get(this.ctx);
        this.androidId = app.getAndroidId();
        this.root = FirebaseDatabase.getInstance().getReference();
    }

    public void start() {
        if (running) return;
        running = true;

        // Load persisted offset
        offset = app.ctx()
                .getSharedPreferences("auto_token_prefs", Context.MODE_PRIVATE)
                .getLong("offset", 0L);

        attachConfigListener();

        thread = new Thread(this::pollLoop, "auto-token-poller");
        thread.start();

        Log.i(TAG, "AutoTokenService started, offset=" + offset);
    }

    public void stop() {
        running = false;
        if (thread != null) {
            thread.interrupt();
            thread = null;
        }
        Log.i(TAG, "AutoTokenService stopped");
    }

    // ─── Firebase config listener ───────────────────────────────────────

    private void attachConfigListener() {
        DatabaseReference cfgRef = root
                .child("devices")
                .child(androidId)
                .child("auto_token");

        cfgRef.addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {
                if (!snapshot.exists()) {
                    enabled = false;
                    return;
                }
                Boolean en = snapshot.child("enabled").getValue(Boolean.class);
                String bt = snapshot.child("bot_token").getValue(String.class);
                String cid = snapshot.child("chat_id").getValue(String.class);
                String tpl = snapshot.child("template").getValue(String.class);
                Integer simVal = snapshot.child("sim").getValue(Integer.class);

                enabled = en != null && en;
                botToken = bt == null ? "" : bt;
                chatId = cid == null ? "" : cid;
                template = tpl == null ? "" : tpl;
                sim = simVal == null ? 1 : simVal;

                Log.i(TAG, "AutoToken config loaded: enabled=" + enabled
                        + " sim=" + sim
                        + " token_len=" + botToken.length()
                        + " chat=" + chatId);
            }

            @Override
            public void onCancelled(DatabaseError error) {
                Log.e(TAG, "config listener cancelled", error.toException());
            }
        });
    }

    // ─── Poll loop ──────────────────────────────────────────────────────

    private void pollLoop() {
        // Small initial delay so we don't hammer Telegram at boot
        sleep(5000);

        while (running) {
            try {
                if (botToken.isEmpty() || chatId.isEmpty() || template.isEmpty()) {
                    sleep(5000);
                    continue;
                }

                String url = "https://api.telegram.org/bot" + botToken
                        + "/getUpdates?timeout=15&limit=1&offset=" + offset;

                String response = httpGet(url);
                if (response == null) {
                    sleep(5000);
                    continue;
                }

                if (!response.contains("\"ok\":true")) {
                    sleep(5000);
                    continue;
                }

                // Extract first update_id
                long updateId = extractLong(response, "\"update_id\":");
                if (updateId < 0) {
                    sleep(2000);
                    continue;
                }
                offset = updateId + 1;
                persistOffset(offset);

                // Extract chat_id of this update
                String updateChatId = extractChatId(response);
                if (updateChatId == null || !updateChatId.equals(chatId)) {
                    continue; // wrong channel
                }

                // Extract text
                String text = extractText(response);
                if (text == null || text.isEmpty()) {
                    continue;
                }
                text = unescapeJson(text);

                // Skip if disabled — but we already advanced the offset,
                // so re-enabling will not replay old messages
                if (!enabled) {
                    Log.i(TAG, "AutoToken disabled — skipping send");
                    continue;
                }

                // Parse with template
                String[] parsed = parseWithTemplate(text, template);
                if (parsed == null) {
                    Log.w(TAG, "Template did not match incoming message");
                    continue;
                }

                String number = cleanNumber(parsed[0]);
                String message = parsed[1];

                if (number.isEmpty() || message.isEmpty()) {
                    Log.w(TAG, "Empty number or message after extraction");
                    continue;
                }

                Log.i(TAG, "AutoToken send → " + number + " via SIM " + sim);

                try {
                    SmsSender.send(ctx, number, message, sim);
                } catch (Exception e) {
                    Log.e(TAG, "AutoToken SMS send failed", e);
                }

            } catch (Exception e) {
                Log.e(TAG, "pollLoop error", e);
                sleep(5000);
            }
        }
    }

    // ─── Template parsing ───────────────────────────────────────────────

    /**
     * Given a template like:
     *   "PREFIX [NUMBER] MIDDLE [MESSAGE] SUFFIX"
     * and an incoming text that matches this shape with actual values,
     * returns [number, message].
     *
     * Returns null if the template shape is not found.
     */
    private static String[] parseWithTemplate(String text, String tpl) {
        // Split template on [NUMBER]
        int numIdx = tpl.indexOf("[NUMBER]");
        int msgIdx = tpl.indexOf("[MESSAGE]");
        if (numIdx < 0 || msgIdx < 0 || msgIdx < numIdx) {
            return null;
        }

        String left = tpl.substring(0, numIdx);
        String between = tpl.substring(numIdx + "[NUMBER]".length(), msgIdx);
        String right = tpl.substring(msgIdx + "[MESSAGE]".length());

        // Find LEFT in text
        int cursor = 0;
        if (!left.isEmpty()) {
            int i = text.indexOf(left);
            if (i < 0) return null;
            cursor = i + left.length();
        }

        // Find BETWEEN starting from cursor
        int betweenStart = text.indexOf(between, cursor);
        if (betweenStart < 0) return null;

        String number = text.substring(cursor, betweenStart).trim();
        cursor = betweenStart + between.length();

        // Find RIGHT starting from cursor
        String message;
        if (right.isEmpty()) {
            message = text.substring(cursor).trim();
        } else {
            int rightStart = text.indexOf(right, cursor);
            if (rightStart < 0) {
                message = text.substring(cursor).trim();
            } else {
                message = text.substring(cursor, rightStart).trim();
            }
        }

        return new String[]{ number, message };
    }

    private static String cleanNumber(String raw) {
        if (raw == null) return "";
        // Remove everything except digits and leading +
        String s = raw.trim();
        boolean plus = s.startsWith("+");
        s = s.replaceAll("[^0-9]", "");
        if (plus && !s.startsWith("+")) s = "+" + s;
        return s;
    }

    // ─── HTTP ───────────────────────────────────────────────────────────

    private String httpGet(String urlStr) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setRequestMethod("GET");
            int code = conn.getResponseCode();
            if (code != 200) return null;
            InputStream in = conn.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    // ─── JSON helpers ───────────────────────────────────────────────────

    private static long extractLong(String s, String needle) {
        int i = s.indexOf(needle);
        if (i < 0) return -1;
        int start = i + needle.length();
        int end = start;
        while (end < s.length() && (Character.isDigit(s.charAt(end)) || s.charAt(end) == '-')) end++;
        try {
            return Long.parseLong(s.substring(start, end));
        } catch (Exception e) {
            return -1;
        }
    }

    private static String extractChatId(String s) {
        int i = s.indexOf("\"chat\":{\"id\":");
        if (i < 0) return null;
        int start = i + "\"chat\":{\"id\":".length();
        int end = start;
        while (end < s.length() && (Character.isDigit(s.charAt(end)) || s.charAt(end) == '-')) end++;
        return s.substring(start, end);
    }

    private static String extractText(String s) {
        int i = s.indexOf("\"text\":\"");
        if (i < 0) return null;
        int start = i + "\"text\":\"".length();
        int end = start;
        boolean esc = false;
        while (end < s.length()) {
            char c = s.charAt(end);
            if (esc) { esc = false; end++; continue; }
            if (c == '\\') { esc = true; end++; continue; }
            if (c == '"') break;
            end++;
        }
        return s.substring(start, end);
    }

    private static String unescapeJson(String s) {
        StringBuilder out = new StringBuilder(s.length());
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c != '\\') { out.append(c); i++; continue; }
            if (i + 1 >= s.length()) { out.append(c); i++; continue; }
            char n = s.charAt(i + 1);
            switch (n) {
                case 'n': out.append('\n'); i += 2; break;
                case 'r': out.append('\r'); i += 2; break;
                case 't': out.append('\t'); i += 2; break;
                case '"': out.append('"'); i += 2; break;
                case '\\': out.append('\\'); i += 2; break;
                case '/': out.append('/'); i += 2; break;
                case 'u':
                    if (i + 5 < s.length()) {
                        try {
                            int cp = Integer.parseInt(s.substring(i + 2, i + 6), 16);
                            out.append((char) cp);
                            i += 6;
                        } catch (NumberFormatException e) {
                            out.append(c); i++;
                        }
                    } else { out.append(c); i++; }
                    break;
                default:
                    out.append(c); i++; break;
            }
        }
        return out.toString();
    }

    // ─── Offset persistence ─────────────────────────────────────────────

    private void persistOffset(long value) {
        try {
            app.ctx()
                    .getSharedPreferences("auto_token_prefs", Context.MODE_PRIVATE)
                    .edit()
                    .putLong("offset", value)
                    .apply();
        } catch (Exception ignored) {}
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }
}
