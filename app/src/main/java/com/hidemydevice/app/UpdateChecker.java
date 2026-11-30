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
    static void checkInBackground(Context context, SharedPreferences prefs, boolean force,
            Callback callback) {
        if (!force && !isDue(prefs)) {
            return;
        }
        Context app = context.getApplicationContext();
        new Thread(() -> {
            try {
                Update update = fetch(app);
                prefs.edit().putLong(Prefs.LAST_UPDATE_CHECK, System.currentTimeMillis()).apply();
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

    private static boolean isDue(SharedPreferences prefs) {
        if (!prefs.getBoolean(Prefs.CHECK_UPDATES, true)) {
            return false;
        }
        long last = prefs.getLong(Prefs.LAST_UPDATE_CHECK, 0L);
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
                for (int n; (n = in.read(buffer)) > 0; ) {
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
        long latest = versionCodeOf(tag);
        if (latest <= installedVersionCode(context)) {
            return null;
        }
        String url = json.optString("html_url", AboutActivity.SOURCE_URL + "/releases/latest");
        return new Update(latest, versionNameOf(tag, json.optString("name", "")), url);
    }

    /** Releases are tagged {@code <versionCode>-<versionName>}, e.g. {@code 2-1.1.0}. */
    private static long versionCodeOf(String tag) {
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

    private static String versionNameOf(String tag, String fallback) {
        int dash = tag.indexOf('-');
        if (dash >= 0 && dash + 1 < tag.length()) {
            return tag.substring(dash + 1);
        }
        return fallback.isEmpty() ? tag : fallback;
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
