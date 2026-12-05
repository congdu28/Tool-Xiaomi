package app.cd.mitool.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.service.quicksettings.TileService;

import androidx.core.app.NotificationCompat;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import app.cd.mitool.MainActivity;
import app.cd.mitool.R;
import app.cd.mitool.util.BatteryHelper;
import app.cd.mitool.util.BatteryHistoryHelper;
import app.cd.mitool.util.MonitoringPolicy;
import app.cd.mitool.util.PreferencesHelper;
import app.cd.mitool.util.SotHelper;
import app.cd.mitool.util.VoiceAlertHelper;

/**
 * Real-time Lockscreen Charging & Clock Notification Service.
 * - Shows on Lockscreen (IMPORTANCE_HIGH, VISIBILITY_PUBLIC, completely silent).
 * - Realtime Clock (HH:mm:ss) + Power (W) + Battery % + Temp (°C) + Standard ETA.
 * - Battery alerts remain event driven; seconds rendering is enabled explicitly.
 * - No recurring notification polling while the display is off.
 */
public class NotificationClockService extends Service {

    public static final String ACTION_START = "app.cd.mitool.START_NOTIF_CLOCK";
    public static final String ACTION_STOP = "app.cd.mitool.STOP_NOTIF_CLOCK";
    public static final String ACTION_START_CHARGING = "app.cd.mitool.START_CHARGING";
    public static final String ACTION_UPDATE_BATTERY = "app.cd.mitool.UPDATE_BATTERY";

    // New unique channel ID with IMPORTANCE_HIGH to force Android & Xiaomi HyperOS to show on Lockscreen
    public static final String CHANNEL_ID = "mitool_charging_lockscreen_v4";
    public static final int NOTIF_ID = 4004;

    private NotificationManager notificationManager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private static final long BATTERY_DETAIL_INTERVAL_MS = 10_000;
    private static final long PASSIVE_NOTIFICATION_INTERVAL_MS = 60_000;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            long interval = notificationInterval();
            if (interval == 0) return;
            updateNotification(false);
            handler.postDelayed(this, interval);
        }
    };
    private SimpleDateFormat timeFormat;
    private SimpleDateFormat dateFormat;
    private PendingIntent openSettingsIntent;
    private PendingIntent stopClockIntent;
    private PreferencesHelper prefs;

    private boolean isScreenOn = true;
    private final app.cd.mitool.util.BatteryAlertPolicy alertPolicy = new app.cd.mitool.util.BatteryAlertPolicy();
    private BatteryHelper.BatteryInfo cachedBattery;
    private BatteryNotice batteryNotice;
    private boolean noticeIncludesChargeDetails;
    private long lastBatteryDetails = -BATTERY_DETAIL_INTERVAL_MS;
    private long lastNotificationUpdate;
    private app.cd.mitool.util.PowerConnectionPolicy powerConnection;

    private record BatteryNotice(String summary, String detail, int icon) {}

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            String action = intent.getAction();

            switch (action) {
                case Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED ->
                        handlePowerState(Intent.ACTION_POWER_CONNECTED.equals(action), true,
                                BatteryHelper.getBatteryState(context));
                case Intent.ACTION_SCREEN_OFF -> {
                    isScreenOn = false;
                    SotHelper.onScreenOff(context);
                    handler.removeCallbacks(ticker);
                }
                case Intent.ACTION_SCREEN_ON -> {
                    isScreenOn = true;
                    SotHelper.onScreenOn(context);
                    updateNotification(true);
                    startTicker();
                }
                case Intent.ACTION_BATTERY_CHANGED -> {
                    BatteryHelper.BatteryInfo previous = cachedBattery;
                    BatteryHelper.BatteryInfo info = BatteryHelper.readBatteryState(intent);
                    cachedBattery = info;
                    handlePowerState(info.isPlugged, false, info);
                    checkBatteryAlerts(info);
                    boolean chargingChanged = previous.isPlugged != info.isPlugged
                            || previous.isCharging != info.isCharging || previous.isFull != info.isFull;
                    if (chargingChanged) lastBatteryDetails = -BATTERY_DETAIL_INTERVAL_MS;
                    boolean statusChanged = chargingChanged
                            || previous.hasLevel != info.hasLevel || previous.level != info.level;
                    if (statusChanged && !measuresChargingPower()) lastBatteryDetails = -BATTERY_DETAIL_INTERVAL_MS;
                    updateNotification(statusChanged);
                    if (chargingChanged) startTicker();
                    if (info.hasLevel) BatteryHistoryHelper.recordSnapshot(context, info.level, info.isPlugged);
                }
                default -> {}
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new PreferencesHelper(this);
        android.os.PowerManager power = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        isScreenOn = power != null && power.isInteractive();
        notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        timeFormat = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
        dateFormat = new SimpleDateFormat("EEEE, dd/MM", new Locale("vi", "VN"));

        // Clean up legacy notification channels
        if (notificationManager != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                try {
                    notificationManager.deleteNotificationChannel("mitool_notification_clock");
                    notificationManager.deleteNotificationChannel("mitool_charging_notifications");
                    notificationManager.deleteNotificationChannel("mitool_battery_channel");
                } catch (Exception ignored) {
                }
            }
        }

        cachedBattery = BatteryHelper.getBatteryState(this);
        powerConnection = new app.cd.mitool.util.PowerConnectionPolicy(cachedBattery.isPlugged);
        createNotificationActions();
        createChannel();
        startForeground(NOTIF_ID, buildUnifiedNotification());
        lastNotificationUpdate = SystemClock.elapsedRealtime();
        registerStateReceivers();
        startTicker();
        notifyTileUpdate();

    }

    private void notifyTileUpdate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                TileService.requestListeningState(this, new ComponentName(this, NotificationTileService.class));
            } catch (Exception ignored) {
            }
        }
    }

    private void registerStateReceivers() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_BATTERY_CHANGED);
        filter.addAction(Intent.ACTION_POWER_CONNECTED);
        filter.addAction(Intent.ACTION_POWER_DISCONNECTED);

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(stateReceiver, filter);
            }
        } catch (Exception ignored) {
            try {
                registerReceiver(stateReceiver, filter);
            } catch (Exception ignored2) {
            }
        }
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Thông báo sạc & Màn hình khóa",
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("Hiển thị thông số sạc, công suất W, nhiệt độ và ETA trực tiếp ngoài màn hình khóa");
            channel.setShowBadge(false);
            channel.setSound(null, null); // completely silent, no annoying beeps every second
            channel.enableVibration(false);
            channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            if (notificationManager != null) {
                notificationManager.createNotificationChannel(channel);
            }
        }
    }

    private BatteryNotice buildBatteryNotice() {
        BatteryHelper.BatteryInfo info = cachedBattery;
        boolean measured = measuresChargingPower();
        if (measured) BatteryHelper.measureElectricalData(this, info, true);
        String summaryText;
        StringBuilder bigText = new StringBuilder();

        if (info.isPlugged) {
            String chargingState = getString(info.isFull ? R.string.charging_notif_full
                    : info.isCharging ? R.string.charging_notif_active : R.string.charging_notif_paused);
            String powerStr = measured && info.powerWatt > 0
                    ? String.format(Locale.US, "%.1fW", info.powerWatt) : getString(R.string.charging_notif_power_unknown);
            String etaShort = info.estimatedMinutesToFull > 0 ? ("Còn ~" + info.estimatedMinutesToFull + "p") : info.formattedEta;
            summaryText = "⚡ " + info.level + "% • "
                    + (measured ? powerStr + " • " + String.format(Locale.US, "%.1f°C", info.temperature) + " • " + etaShort
                            : String.format(Locale.US, "%.1f°C", info.temperature) + " • " + chargingState);
            bigText.append(chargingState).append(": ").append(info.level).append("% (").append(info.plugTypeName).append(")");
            if (measured && info.powerWatt > 0) {
                bigText.append(" • Công suất: ").append(String.format(Locale.US, "%.1fW", info.powerWatt));
            }
            bigText.append("\n");

            if (measured || !info.isCharging) bigText.append("⏳ ").append(info.formattedEta).append("\n");

            bigText.append("🌡️ Nhiệt độ pin: ").append(String.format(Locale.US, "%.1f°C", info.temperature));
            if (info.voltageMv > 0) {
                bigText.append(" • ").append(String.format(Locale.US, "%.2fV", info.voltageMv / 1000.0f));
            }
            if (measured && info.currentMa > 0) {
                bigText.append(" • ").append(info.currentMa).append("mA");
            }
        } else {
            summaryText = "🔋 Pin: " + info.level + "% • " + String.format(Locale.US, "%.1f°C", info.temperature) + " • " + info.healthDescription;

            bigText.append("🔋 Dung lượng pin: ").append(info.level).append("% (Đang dùng pin)\n");
            bigText.append("🌡️ Nhiệt độ pin: ").append(String.format(Locale.US, "%.1f°C", info.temperature));
            if (info.voltageMv > 0) {
                bigText.append(" • Điện áp: ").append(String.format(Locale.US, "%.2fV", info.voltageMv / 1000.0f));
            }
            bigText.append("\n🩺 Tình trạng pin: ").append(info.healthDescription);
        }

        return new BatteryNotice(summaryText, bigText.toString(),
                info.isPlugged ? R.drawable.ic_battery_bolt : R.drawable.ic_clock);
    }

    private boolean measuresChargingPower() {
        return isScreenOn && cachedBattery != null && cachedBattery.isCharging && !cachedBattery.isFull
                && (prefs.isLockscreenNotifEnabled() || prefs.isNotifClockEnabled());
    }

    private Notification buildUnifiedNotification() {
        long now = SystemClock.elapsedRealtime();
        boolean includesChargeDetails = measuresChargingPower();
        if (batteryNotice == null || includesChargeDetails != noticeIncludesChargeDetails
                || now - lastBatteryDetails >= BATTERY_DETAIL_INTERVAL_MS) {
            batteryNotice = buildBatteryNotice();
            noticeIncludesChargeDetails = includesChargeDetails;
            lastBatteryDetails = now;
        }
        boolean secondsEnabled = prefs.isNotifClockEnabled();
        String title = "Mi Tool • Theo dõi pin";
        if (secondsEnabled) {
            Date time = new Date();
            title = "🕒 " + timeFormat.format(time) + "  (" + dateFormat.format(time) + ")";
        }

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(batteryNotice.summary())
                .setStyle(new NotificationCompat.BigTextStyle().bigText(batteryNotice.detail()))
                .setSmallIcon(batteryNotice.icon())
                .setContentIntent(openSettingsIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_STATUS);
        if (secondsEnabled) builder.addAction(android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.charging_notif_clock_off), stopClockIntent);
        builder.addAction(android.R.drawable.ic_menu_manage, getString(R.string.charging_notif_open_settings), openSettingsIntent);
        return builder.build();
    }

    private void createNotificationActions() {
        Intent openApp = new Intent(this, MainActivity.class);
        openApp.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        openApp.putExtra("extra_open_battery_alert", true);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        openSettingsIntent = PendingIntent.getActivity(this, NOTIF_ID, openApp, flags);

        Intent stop = new Intent(this, NotificationClockService.class).setAction(ACTION_STOP);
        stopClockIntent = PendingIntent.getService(this, 1, stop, flags);
    }

    private long notificationInterval() {
        return MonitoringPolicy.notificationInterval(isScreenOn, prefs.isNotifClockEnabled(), measuresChargingPower());
    }

    private void updateNotification(boolean force) {
        long now = SystemClock.elapsedRealtime();
        long interval = notificationInterval();
        if (!force && now - lastNotificationUpdate < (interval == 0 ? PASSIVE_NOTIFICATION_INTERVAL_MS : interval)) return;
        if (notificationManager != null) {
            notificationManager.notify(NOTIF_ID, buildUnifiedNotification());
            lastNotificationUpdate = now;
        }
    }

    private void startTicker() {
        handler.removeCallbacks(ticker);
        long interval = notificationInterval();
        if (interval > 0) handler.postDelayed(ticker, interval);
    }

    private void handlePowerState(boolean plugged, boolean explicit, BatteryHelper.BatteryInfo info) {
        if (powerConnection != null && powerConnection.observe(plugged, explicit)) {
            if (!plugged) BatteryHelper.stopAlertTone();
            playAudioEvent(plugged ? app.cd.mitool.util.AlertAudioSettings.CONNECT
                    : app.cd.mitool.util.AlertAudioSettings.DISCONNECT, info);
        }
    }
    private void playAudioEvent(int event, BatteryHelper.BatteryInfo info) {
        int mode = new app.cd.mitool.util.AlertAudioSettings(this).mode(event);
        if (mode == 0) return;
        boolean ring = (mode & app.cd.mitool.util.AlertAudioSettings.RING) != 0;
        android.util.Log.i("MiToolAudio", "event=" + event + " mode=" + mode);
        if (ring) BatteryHelper.playAlertTone(this);
        if ((mode & app.cd.mitool.util.AlertAudioSettings.VOICE) != 0) {
            String text;
            switch (event) {
                case 0: text = "Đã cắm sạc. Pin hiện tại " + info.level + " phần trăm."; break;
                case 1: text = "Đã rút sạc. Pin còn " + info.level + " phần trăm."; break;
                case 2: text = "Pin đã đạt ngưỡng bảo vệ " + prefs.getBatteryAlertLevel() + " phần trăm."; break;
                case 3: text = "Pin đã sạc đầy 100 phần trăm."; break;
                default: text = "Nhiệt độ pin đang cao " + Math.round(info.temperature) + " độ C.";
            }
            VoiceAlertHelper.speak(this, text, ring ? null : () -> BatteryHelper.playAlertTone(this), null);
        }
    }
    private void checkBatteryAlerts(BatteryHelper.BatteryInfo info) {
        app.cd.mitool.util.AlertAudioSettings audio = new app.cd.mitool.util.AlertAudioSettings(this);
        int alerts = alertPolicy.evaluate(info.isPlugged, info.level, info.temperature, prefs.getBatteryAlertLevel(),
                audio.mode(2) != 0, audio.mode(3) != 0, audio.mode(4) != 0);
        if (alerts != 0) {
            int event = (alerts & app.cd.mitool.util.BatteryAlertPolicy.HOT) != 0 ? 4
                    : (alerts & app.cd.mitool.util.BatteryAlertPolicy.FULL) != 0 ? 3 : 2;
            playAudioEvent(event, info);
            BatteryHelper.vibrateDevice(this, event == 4 ? 1500 : event == 3 ? 1200 : 800);
        }
    }

    private void dismissAndStop() {
        handler.removeCallbacks(ticker);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } else {
            stopForeground(true);
        }
        if (notificationManager != null) {
            notificationManager.cancel(NOTIF_ID);
        }
        notifyTileUpdate();
        stopSelf();
    }

    public static void sync(Context context) { sync(context, null); }
    public static void sync(Context context, String powerEvent) {
        PreferencesHelper prefs = new PreferencesHelper(context);
        boolean needed = app.cd.mitool.util.MonitoringPolicy.requiresService(prefs.isNotifClockEnabled(),
                prefs.isLockscreenNotifEnabled(), prefs.isAlert80Enabled(), prefs.isAlert100Enabled(),
                prefs.isAlertTempEnabled(), prefs.isVoiceAlertMasterEnabled())
                || new app.cd.mitool.util.AlertAudioSettings(context).anyEnabled();
        Intent intent = new Intent(context, NotificationClockService.class);
        intent.setAction(ACTION_UPDATE_BATTERY);
        if (powerEvent != null) intent.putExtra("power_event", powerEvent);
        try {
            if (needed) androidx.core.content.ContextCompat.startForegroundService(context, intent);
            else context.stopService(intent);
        } catch (RuntimeException e) {
            android.util.Log.w("MiToolNotification", "System refused battery monitoring start", e);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String action = intent.getAction();
            if (ACTION_STOP.equals(action)) prefs.setNotifClockEnabled(false);
        }
        if (intent != null && ACTION_START.equals(intent.getAction())) prefs.setNotifClockEnabled(true);
        boolean needed = app.cd.mitool.util.MonitoringPolicy.requiresService(prefs.isNotifClockEnabled(),
                prefs.isLockscreenNotifEnabled(), prefs.isAlert80Enabled(), prefs.isAlert100Enabled(),
                prefs.isAlertTempEnabled(), prefs.isVoiceAlertMasterEnabled())
                || new app.cd.mitool.util.AlertAudioSettings(this).anyEnabled();
        if (!needed) {
            dismissAndStop();
            return START_NOT_STICKY;
        }
        if (intent != null && intent.hasExtra("power_event")) {
            String powerEvent = intent.getStringExtra("power_event");
            BatteryHelper.BatteryInfo info = BatteryHelper.getBatteryState(this);
            boolean connected = Intent.ACTION_POWER_CONNECTED.equals(powerEvent);
            if (info.isPlugged == connected) handlePowerState(connected, true, info);
        }
        updateNotification(true);
        startTicker();
        notifyTileUpdate();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        BatteryHelper.stopAlertTone();
        if (!new app.cd.mitool.util.AlertAudioSettings(this).hasVoiceEnabled()) VoiceAlertHelper.destroy();
        handler.removeCallbacks(ticker);
        try {
            unregisterReceiver(stateReceiver);
        } catch (Exception ignored) {
        }
        if (notificationManager != null) {
            notificationManager.cancel(NOTIF_ID);
        }
        notifyTileUpdate();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
