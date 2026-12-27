package com.hidemydevice.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.core.app.NotificationManagerCompat;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/**
 * Asks GitHub whether a newer release exists and, if so, offers it.
 *
 * <p>This is the only part of the module that touches the network, and it only ever talks to the
 * project's own releases endpoint. Nothing about the device, the spoofed values or the configured
 * apps is sent: the request carries no query, no body and no identifying header. It can be turned
 * off entirely with {@link Prefs#CHECK_UPDATES}, and it is skipped unless a day has passed since
 * the last attempt, so opening the app repeatedly does not mean repeated requests.
 */
final class UpdateChecker {
    private static final String TAG = "HideMyDevice";
    private static final String RELEASES_API =
            "https://api.github.com/repos/imkamaran/HideMyDevice/releases/latest";
    private static final String CHANNEL_ID = "updates";
    private static final int NOTIFICATION_ID = 1;
    private static final long INTERVAL_MS = TimeUnit.DAYS.toMillis(1);
    private static final int TIMEOUT_MS = 10_000;
    private static final int MAX_RESPONSE_BYTES = 256 * 1024;

    /** A release newer than the installed build. */
    static final class Update {
        final long versionCode;
        final String versionName;
        final String url;

        Update(long versionCode, String versionName, String url) {
            this.versionCode = versionCode;
            this.versionName = versionName;
            this.url = url;
        }
    }

    interface Callback {
        void onUpdate(Update update);
    }

    private UpdateChecker() {
    }

    /**
     * Checks in the background and calls {@code callback} on the main thread only when there is a
     * newer release. Does nothing when the check is switched off or ran recently.
     *
     * @param force ignore the once-a-day limit, for a check the user asked for themselves
     */
    static void checkInBackground(Context context, SharedPreferences uiPrefs, boolean force,
            Callback callback) {
        if (!force && !isDue(uiPrefs)) {
            return;
        }
        Context app = context.getApplicationContext();
        new Thread(() -> {
            try {
                Update update = fetch(app);
                uiPrefs.edit().putLong(Prefs.LAST_UPDATE_CHECK, System.currentTimeMillis()).apply();
                if (update == null) {
                    return;
                }
                notify(app, update);
                new Handler(Looper.getMainLooper()).post(() -> callback.onUpdate(update));
            } catch (Throwable t) {
                // Offline, rate limited, GitHub down: all unremarkable, and none of it is worth
                // interrupting the user over.
                Log.i(TAG, "update check failed: " + t);
            }
        }, "update-check").start();
    }

    private static boolean isDue(SharedPreferences uiPrefs) {
        if (!uiPrefs.getBoolean(Prefs.CHECK_UPDATES, true)) {
            return false;
        }
        long last = uiPrefs.getLong(Prefs.LAST_UPDATE_CHECK, 0L);
        return System.currentTimeMillis() - last >= INTERVAL_MS;
    }

    private static Update fetch(Context context) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(RELEASES_API).openConnection();
        String body;
        try {
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            // GitHub rejects requests without one. The app's own name identifies the client and
            // nothing else; it must never carry the user's name or address.
            connection.setRequestProperty("User-Agent", "HideMyDevice");
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                return null;
            }
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int total = 0;
                for (int n; (n = in.read(buffer)) > 0; ) {
                    total += n;
                    if (total > MAX_RESPONSE_BYTES) {
                        return null;
                    }
                    bytes.write(buffer, 0, n);
                }
                body = bytes.toString(StandardCharsets.UTF_8.name());
            }
        } finally {
            connection.disconnect();
        }

        JSONObject json = new JSONObject(body);
        if (json.optBoolean("draft") || json.optBoolean("prerelease")) {
            return null;
        }
        String tag = json.optString("tag_name", "");
        long installedCode = installedVersionCode(context);
        String installedName = installedVersionName(context);
        if (!isNewer(tag, installedCode, installedName)) {
            return null;
        }
        String rawUrl = json.optString("html_url", "");
        String url = isHttpsUrl(rawUrl) ? rawUrl : AboutActivity.SOURCE_URL + "/releases/latest";
        return new Update(versionCodeOf(tag), versionNameOf(tag, json.optString("name", "")), url);
    }

    static boolean isHttpsUrl(String url) {
        if (url == null || url.isEmpty()) {
            return false;
        }
        return url.startsWith("https://");
    }

    /**
     * Supports both {@code <versionCode>-<versionName>} tags (used by Xposed Modules Repo, e.g.
     * {@code 4-1.3.0}) and semver tags (used by GitHub Releases CI, e.g. {@code v1.3.0}).
     */
    static boolean isNewer(String tag, long installedVersionCode, String installedVersionName) {
        if (tag == null || tag.isEmpty()) {
            return false;
        }
        long code = versionCodeOf(tag);
        if (code > 0) {
            return code > installedVersionCode;
        }
        return compareSemver(versionNameOf(tag, tag), installedVersionName) > 0;
    }

    /** Releases may be tagged {@code <versionCode>-<versionName>}, e.g. {@code 4-1.3.0}. */
    static long versionCodeOf(String tag) {
        if (tag == null) {
            return -1L;
        }
        int dash = tag.indexOf('-');
        if (dash <= 0) {
            return -1L;
        }
        try {
            return Long.parseLong(tag.substring(0, dash));
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    static String versionNameOf(String tag, String fallback) {
        if (tag == null) {
            return fallback != null ? fallback : "";
        }
        int dash = tag.indexOf('-');
        if (dash >= 0 && dash + 1 < tag.length() && versionCodeOf(tag) > 0) {
            return tag.substring(dash + 1);
        }
        if (tag.startsWith("v") && tag.length() > 1 && Character.isDigit(tag.charAt(1))) {
            return tag.substring(1);
        }
        return (fallback == null || fallback.isEmpty()) ? tag : fallback;
    }

    /**
     * Compares numeric dot-separated version strings (ignoring leading {@code v} and any trailing
     * suffix after {@code -}). Returns &gt; 0 if {@code candidate} is newer, 0 if equal/unparseable,
     * &lt; 0 if older.
     */
    static int compareSemver(String candidate, String current) {
        int[] a = parseVersionParts(candidate);
        int[] b = parseVersionParts(current);
        if (a == null || b == null) {
            return 0;
        }
        int max = Math.max(a.length, b.length);
        for (int i = 0; i < max; i++) {
            int va = i < a.length ? a[i] : 0;
            int vb = i < b.length ? b[i] : 0;
            if (va != vb) {
                return Integer.compare(va, vb);
            }
        }
        return 0;
    }

    private static int[] parseVersionParts(String version) {
        if (version == null) {
            return null;
        }
        String s = version.trim();
        if (s.startsWith("v") || s.startsWith("V")) {
            s = s.substring(1);
        }
        int dash = s.indexOf('-');
        if (dash >= 0) {
            s = s.substring(0, dash);
        }
        if (s.isEmpty()) {
            return null;
        }
        String[] tokens = s.split("\\.");
        int[] parts = new int[tokens.length];
        for (int i = 0; i < tokens.length; i++) {
            try {
                parts[i] = Integer.parseInt(tokens[i]);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return parts;
    }

    static long installedVersionCode(Context context) {
        try {
            PackageInfo info =
                    context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? info.getLongVersionCode()
                    : legacyVersionCode(info);
        } catch (PackageManager.NameNotFoundException e) {
            return Long.MAX_VALUE;
        }
    }

    static String installedVersionName(Context context) {
        try {
            PackageInfo info =
                    context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return info.versionName != null ? info.versionName : "";
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    @SuppressWarnings("deprecation")
    private static long legacyVersionCode(PackageInfo info) {
        return info.versionCode;
    }

    private static void notify(Context context, Update update) {
        NotificationManagerCompat manager = NotificationManagerCompat.from(context);
        if (!manager.areNotificationsEnabled()) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    context.getString(R.string.update_channel), NotificationManager.IMPORTANCE_LOW);
            channel.setDescription(context.getString(R.string.update_channel_description));
            manager.createNotificationChannel(channel);
        }

        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent open = PendingIntent.getActivity(context, 0,
                new Intent(Intent.ACTION_VIEW, Uri.parse(update.url)), flags);

        Notification notification = new androidx.core.app.NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_info)
                .setContentTitle(context.getString(R.string.update_available_title, update.versionName))
                .setContentText(context.getString(R.string.update_available_text))
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_LOW)
                .setAutoCancel(true)
                .setContentIntent(open)
                .build();
        try {
            manager.notify(NOTIFICATION_ID, notification);
        } catch (SecurityException e) {
            // POST_NOTIFICATIONS withdrawn between the check above and here.
            Log.i(TAG, "notification not permitted: " + e);
        }
    }
}
