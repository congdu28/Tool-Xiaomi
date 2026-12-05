package app.cd.mitool.util;

import android.Manifest;
import android.app.AlarmManager;
import android.app.DownloadManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.cd.mitool.MainActivity;
import app.cd.mitool.R;
import app.cd.mitool.receiver.UpdateCheckReceiver;

public final class UpdateHelper {
    private static final String RELEASE_API = "https://api.github.com/repos/congdu28/Tool-Xiaomi/releases/latest";
    private static final String PREFS = "mi_tool_update";
    private static final String CHECKED_AT = "checked_at";
    private static final String ATTEMPTED_AT = "attempted_at";
    private static final String TAG = "tag";
    private static final String NOTES = "notes";
    private static final String APK_BYTES = "apk_bytes";
    private static final String ETAG = "etag";
    private static final String POSTED_TAG = "posted_tag";
    private static final String DOWNLOAD_TAG = "download_tag";
    private static final String DOWNLOAD_ID = "download_id";
    private static final String CHANNEL_ID = "mitool_update_channel";
    private static final int UPDATE_NOTIFICATION = 8802;
    public static final String EXTRA_OPEN_UPDATE_DIALOG = "open_update_dialog";

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final List<CheckListener> waiting = new ArrayList<>();
    private static boolean checking;

    public enum Check { FOREGROUND, BACKGROUND, MANUAL }
    public enum Download { NONE, ACTIVE, READY, FAILED }
    public record CheckResult(UpdateRelease available, long checkedAt, boolean failed) {}
    public interface CheckListener { void onResult(CheckResult result); }

    private UpdateHelper() {}

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String getCurrentVersion(Context context) {
        try {
            return UpdateRelease.normalizeTag(context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0).versionName);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    public static long lastCheckedAt(Context context) {
        return preferences(context).getLong(CHECKED_AT, 0);
    }

    private static UpdateRelease cachedRelease(SharedPreferences prefs) {
        String tag = UpdateRelease.normalizeTag(prefs.getString(TAG, null));
        return tag == null ? null : new UpdateRelease(tag, prefs.getString(NOTES, ""), prefs.getLong(APK_BYTES, 0));
    }

    public static CheckResult cachedResult(Context context) {
        SharedPreferences prefs = preferences(context);
        long checked = prefs.getLong(CHECKED_AT, 0);
        return cachedResult(context, prefs, prefs.getLong(ATTEMPTED_AT, 0) > checked);
    }

    private static CheckResult cachedResult(Context context, SharedPreferences prefs, boolean failed) {
        UpdateRelease latest = cachedRelease(prefs);
        UpdateRelease available = latest != null && latest.isNewerThan(getCurrentVersion(context)) ? latest : null;
        return new CheckResult(available, prefs.getLong(CHECKED_AT, 0), failed);
    }

    public static void check(Context context, Check source, CheckListener listener) {
        Context app = context.getApplicationContext();
        MAIN.post(() -> {
            if (checking) {
                if (listener != null) waiting.add(listener);
                return;
            }
            SharedPreferences prefs = preferences(app);
            long now = System.currentTimeMillis();
            if (source != Check.MANUAL && !UpdatePolicy.shouldCheck(source == Check.FOREGROUND, now,
                    prefs.getLong(CHECKED_AT, 0), prefs.getLong(ATTEMPTED_AT, 0))) {
                CheckResult result = cachedResult(app);
                publishNotification(app, result.available());
                if (listener != null) listener.onResult(result);
                return;
            }

            checking = true;
            if (listener != null) waiting.add(listener);
            // Store the attempt before starting I/O so rapid resumes and background triggers coalesce.
            prefs.edit().putLong(ATTEMPTED_AT, now).apply();
            WORKER.execute(() -> {
                boolean failed = false;
                try {
                    fetchRelease(prefs);
                } catch (IOException | org.json.JSONException | RuntimeException e) {
                    Log.w("MiToolUpdate", "Release check failed", e);
                    failed = true;
                }
                CheckResult result = cachedResult(app, prefs, failed);
                MAIN.post(() -> {
                    checking = false;
                    List<CheckListener> listeners = new ArrayList<>(waiting);
                    waiting.clear();
                    publishNotification(app, result.available());
                    for (CheckListener callback : listeners) callback.onResult(result);
                });
            });
        });
    }

    private static void fetchRelease(SharedPreferences prefs) throws IOException, org.json.JSONException {
        HttpURLConnection connection = (HttpURLConnection) new URL(RELEASE_API).openConnection();
        try {
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setRequestProperty("User-Agent", "MiTool-Android");
            connection.setRequestProperty("Cache-Control", "no-cache");
            connection.setConnectTimeout(4_000);
            connection.setReadTimeout(5_000);
            UpdateRelease cached = cachedRelease(prefs);
            String etag = prefs.getString(ETAG, "");
            if (cached != null && !etag.isEmpty()) connection.setRequestProperty("If-None-Match", etag);

            int code = connection.getResponseCode();
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED && cached != null) {
                prefs.edit().putLong(CHECKED_AT, System.currentTimeMillis()).apply();
                return;
            }
            if (code != HttpURLConnection.HTTP_OK) throw new IOException("Release API returned " + code);

            StringBuilder response = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
                char[] buffer = new char[4096];
                int count;
                while ((count = reader.read(buffer)) != -1) {
                    if (response.length() + count > 512_000) throw new IOException("Release metadata too large");
                    response.append(buffer, 0, count);
                }
            }

            JSONObject json = new JSONObject(response.toString());
            String tag = UpdateRelease.normalizeTag(json.optString("tag_name"));
            if (tag == null || json.optBoolean("draft") || json.optBoolean("prerelease")) {
                throw new IOException("Invalid stable release metadata");
            }
            UpdateRelease release = new UpdateRelease(tag, UpdateRelease.readableNotes(json.optString("body")), 0);
            long apkBytes = 0;
            JSONArray assets = json.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject asset = assets.optJSONObject(i);
                    if (asset != null && release.apkName().equals(asset.optString("name"))
                            && release.apkUrl().equals(asset.optString("browser_download_url"))
                            && "uploaded".equals(asset.optString("state"))) {
                        apkBytes = Math.max(0, asset.optLong("size"));
                        break;
                    }
                }
            }
            prefs.edit().putString(TAG, tag).putString(NOTES, release.notes()).putLong(APK_BYTES, apkBytes)
                    .putString(ETAG, connection.getHeaderField("ETag"))
                    .putLong(CHECKED_AT, System.currentTimeMillis()).apply();
        } finally {
            connection.disconnect();
        }
    }

    private static void publishNotification(Context context, UpdateRelease release) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;
        try {
            if (release == null) {
                manager.cancel(UPDATE_NOTIFICATION);
                return;
            }
            SharedPreferences prefs = preferences(context);
            if (release.tag().equals(prefs.getString(POSTED_TAG, "")) || !manager.areNotificationsEnabled()) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ContextCompat.checkSelfPermission(context,
                    Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                        context.getString(R.string.update_channel), NotificationManager.IMPORTANCE_DEFAULT);
                manager.createNotificationChannel(channel);
                NotificationChannel installed = manager.getNotificationChannel(CHANNEL_ID);
                if (installed == null || installed.getImportance() == NotificationManager.IMPORTANCE_NONE) return;
            }
            Intent open = new Intent(context, MainActivity.class)
                    .setAction(Intent.ACTION_VIEW)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(EXTRA_OPEN_UPDATE_DIALOG, true);
            PendingIntent click = PendingIntent.getActivity(context, UPDATE_NOTIFICATION, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            manager.notify(UPDATE_NOTIFICATION, new NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_update)
                    .setContentTitle(context.getString(R.string.update_banner_title, release.tag()))
                    .setContentText(context.getString(R.string.update_notification_summary))
                    .setContentIntent(click).setAutoCancel(true).setOnlyAlertOnce(true).build());
            prefs.edit().putString(POSTED_TAG, release.tag()).apply();
        } catch (RuntimeException e) {
            Log.w("MiToolUpdate", "Could not display the update notification", e);
        }
    }

    private static long downloadId(Context context, UpdateRelease release) {
        SharedPreferences prefs = preferences(context);
        return release.tag().equals(prefs.getString(DOWNLOAD_TAG, "")) ? prefs.getLong(DOWNLOAD_ID, -1L) : -1L;
    }

    public static Download downloadState(Context context, UpdateRelease release) {
        long id = downloadId(context, release);
        if (id < 0) return Download.NONE;
        DownloadManager manager = context.getSystemService(DownloadManager.class);
        if (manager == null) return Download.FAILED;
        try (Cursor cursor = manager.query(new DownloadManager.Query().setFilterById(id))) {
            if (cursor == null || !cursor.moveToFirst()) return Download.FAILED;
            int status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            if (status == DownloadManager.STATUS_SUCCESSFUL) {
                return manager.getUriForDownloadedFile(id) != null ? Download.READY : Download.FAILED;
            }
            return status == DownloadManager.STATUS_FAILED ? Download.FAILED : Download.ACTIVE;
        } catch (RuntimeException e) {
            return Download.FAILED;
        }
    }

    public static void startDownload(Context context, UpdateRelease release) {
        Download state = downloadState(context, release);
        if (!release.hasApk() || state == Download.ACTIVE || state == Download.READY) return;
        DownloadManager manager = context.getSystemService(DownloadManager.class);
        if (manager == null) throw new IllegalStateException("DownloadManager unavailable");
        long previous = downloadId(context, release);
        if (previous >= 0) manager.remove(previous);
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(release.apkUrl()))
                .setTitle(context.getString(R.string.update_download_title, release.tag()))
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, release.apkName());
        long id = manager.enqueue(request);
        preferences(context).edit().putString(DOWNLOAD_TAG, release.tag()).putLong(DOWNLOAD_ID, id).apply();
    }

    public static boolean handleDownloadComplete(Context context, UpdateRelease release, Intent intent) {
        long id = downloadId(context, release);
        return id >= 0 && id == intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L);
    }

    public static boolean requestInstallPermission(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.getPackageManager().canRequestPackageInstalls()) return false;
        context.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + context.getPackageName())));
        return true;
    }

    public static void installDownload(Context context, UpdateRelease release) {
        if (downloadState(context, release) != Download.READY) throw new IllegalStateException("Download is unavailable");
        DownloadManager manager = context.getSystemService(DownloadManager.class);
        Uri apk = manager.getUriForDownloadedFile(downloadId(context, release));
        if (apk == null) throw new IllegalStateException("Download is unavailable");
        context.startActivity(new Intent(Intent.ACTION_VIEW)
                .setDataAndType(apk, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }

    public static void schedulePeriodicCheck(Context context, boolean afterBoot) {
        AlarmManager manager = context.getSystemService(AlarmManager.class);
        if (manager == null) return;
        Intent intent = new Intent(context, UpdateCheckReceiver.class);
        int immutable = PendingIntent.FLAG_IMMUTABLE;
        if (!afterBoot && PendingIntent.getBroadcast(context, 8888, intent,
                PendingIntent.FLAG_NO_CREATE | immutable) != null) return;
        PendingIntent alarm = PendingIntent.getBroadcast(context, 8888, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | immutable);
        manager.setInexactRepeating(AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + 15 * 60_000L, 2 * 60 * 60_000L, alarm);
    }
}
