package app.cd.mitool.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

import androidx.core.app.NotificationCompat;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import app.cd.mitool.MainActivity;
import app.cd.mitool.R;
import app.cd.mitool.util.BatteryHelper;
import app.cd.mitool.util.PreferencesHelper;

public class FloatingClockService extends Service {

    public static final String ACTION_RELOAD_SETTINGS = "app.cd.mitool.RELOAD_CLOCK_SETTINGS";
    public static final String ACTION_STOP = "app.cd.mitool.STOP_CLOCK";

    private static final String CHANNEL_ID = "mitool_clock_service";
    private static final int NOTIFICATION_ID = 1001;
    private static final long FRACTION_TICK_MS = 100;

    private WindowManager windowManager;
    private View floatingView;
    private WindowManager.LayoutParams params;

    private TextView tvClock;
    private TextView tvBattery;

    private PreferencesHelper prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable clockRunnable = this::tickClock;

    private SimpleDateFormat sdfStandard;
    private long lastSecond = Long.MIN_VALUE;
    private String timeOfLastSecond;
    private boolean overlayAttached;
    private boolean isScreenOn = true;

    private final android.content.BroadcastReceiver screenReceiver = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            switch (intent.getAction()) {
                case Intent.ACTION_SCREEN_OFF -> {
                    isScreenOn = false;
                    handler.removeCallbacks(clockRunnable);
                }
                case Intent.ACTION_SCREEN_ON -> {
                    isScreenOn = true;
                    startClockTicker();
                }
                case Intent.ACTION_BATTERY_CHANGED -> {
                    if (showsBattery()) updateBatteryLabel(BatteryHelper.readBatteryState(intent));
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
        sdfStandard = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());

        startForegroundServiceNotification();

        if (Settings.canDrawOverlays(this)) {
            initFloatingView();
            registerScreenStateReceiver();
            startClockTicker();
        } else {
            stopSelf();
        }
    }

    private void registerScreenStateReceiver() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_BATTERY_CHANGED);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(screenReceiver, filter);
            }
        } catch (Exception ignored) {
            try {
                registerReceiver(screenReceiver, filter);
            } catch (Exception ignored2) {
            }
        }
    }

    private void startForegroundServiceNotification() {
        createNotificationChannel();

        Intent openAppIntent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(this, 0, openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification notification = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Đồng hồ giây đang hiển thị")
                .setContentText("Chạm để mở cài đặt Mi Tool")
                .setSmallIcon(R.drawable.ic_app_icon)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIFICATION_ID, notification, 0);
            }
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Đồng hồ giây nổi",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Duy trì dịch vụ đồng hồ giây");
            NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    private void initFloatingView() {
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        LayoutInflater inflater = LayoutInflater.from(this);
        floatingView = inflater.inflate(R.layout.layout_floating_clock, null);

        tvClock = floatingView.findViewById(R.id.tv_floating_clock);
        tvBattery = floatingView.findViewById(R.id.tv_floating_battery);

        applyViewCustomizations();

        int layoutType = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;

        if (prefs.isClockStatusBarMode() || prefs.isClockLockPosition()) {
            flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        }

        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                layoutType,
                flags,
                PixelFormat.TRANSLUCENT
        );

        params.gravity = Gravity.TOP | Gravity.START;
        int sbHeight = getStatusBarHeight();
        int initialX = prefs.getClockX();
        int initialY = prefs.getClockY();
        if (initialX < 0) initialX = 16;
        if (initialY < 0) initialY = sbHeight + 4;

        if (prefs.isClockStatusBarMode()) {
            params.x = initialX;
            params.y = Math.max(0, (sbHeight - (int) (18 * getResources().getDisplayMetrics().density)) / 2);
        } else {
            params.x = initialX;
            params.y = initialY;
        }

        setupTouchListener();

        try {
            windowManager.addView(floatingView, params);
            overlayAttached = true;
        } catch (RuntimeException e) {
            stopSelf();
        }
    }

    private int getStatusBarHeight() {
        int result = 0;
        int resourceId = getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resourceId > 0) {
            result = getResources().getDimensionPixelSize(resourceId);
        }
        if (result <= 0) {
            result = (int) (28 * getResources().getDisplayMetrics().density);
        }
        return result;
    }

    private void setupTouchListener() {
        floatingView.setOnTouchListener(new View.OnTouchListener() {
            private int initialX;
            private int initialY;
            private float initialTouchX;
            private float initialTouchY;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (prefs.isClockLockPosition() || prefs.isClockStatusBarMode()) {
                    return false;
                }

                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = params.x;
                        initialY = params.y;
                        initialTouchX = event.getRawX();
                        initialTouchY = event.getRawY();
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        int targetX = initialX + (int) (event.getRawX() - initialTouchX);
                        int targetY = initialY + (int) (event.getRawY() - initialTouchY);
                        if (targetX < 0) targetX = 0;
                        if (targetY < 0) targetY = 0;
                        params.x = targetX;
                        params.y = targetY;
                        try {
                            windowManager.updateViewLayout(floatingView, params);
                        } catch (Exception ignored) {
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                        prefs.setClockX(params.x);
                        prefs.setClockY(params.y);
                        prefs.setFloatingClockPreset(3); // Marked as Custom / Free position
                        return true;
                }
                return false;
            }
        });
    }

    private void applyViewCustomizations() {
        if (tvClock == null || floatingView == null) return;

        View root = floatingView.findViewById(R.id.clock_root);
        if (root != null) {
            if (prefs.isClockTransparentBg() || prefs.isClockStatusBarMode()) {
                root.setBackgroundColor(Color.TRANSPARENT);
                root.setPadding(0, 0, 0, 0);
            } else {
                root.setBackgroundResource(R.drawable.bg_floating_capsule);
                int pHoriz = (int) (10 * getResources().getDisplayMetrics().density);
                int pVert = (int) (5 * getResources().getDisplayMetrics().density);
                root.setPadding(pHoriz, pVert, pHoriz, pVert);
            }
        }

        // Size
        float textSize = 15f;
        int sizePref = prefs.getClockSize();
        if (sizePref == 0) textSize = 12f;
        else if (sizePref == 1) textSize = 15f;
        else if (sizePref == 2) textSize = 18f;
        tvClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize);

        // Color
        int color = Color.WHITE;
        int colorPref = prefs.getClockColor();
        if (colorPref == 1) color = Color.parseColor("#00E676"); // Neon green
        else if (colorPref == 2) color = Color.parseColor("#FF6900"); // Xiaomi orange
        tvClock.setTextColor(color);

        // Show battery
        if (tvBattery != null) {
            tvBattery.setVisibility((prefs.isClockShowBattery() && !prefs.isClockStatusBarMode()) ? View.VISIBLE : View.GONE);
        }
    }

    private void startClockTicker() {
        handler.removeCallbacks(clockRunnable);
        if (isScreenOn && overlayAttached) handler.post(clockRunnable);
    }

    private void tickClock() {
        if (!isScreenOn || !overlayAttached) return;
        long now = System.currentTimeMillis();
        long second = now / 1000;
        if (lastSecond != second) {
            lastSecond = second;
            timeOfLastSecond = sdfStandard.format(new Date(now));
        }
        boolean showFraction = prefs.isClockShowMs();
        int hundredths = (int) ((now % 1000) / 10);
        String text = showFraction ? timeOfLastSecond + (hundredths < 10 ? ".0" : ".") + hundredths : timeOfLastSecond;
        if (tvClock != null && !TextUtils.equals(tvClock.getText(), text)) tvClock.setText(text);
        long interval = showFraction ? FRACTION_TICK_MS : 1000;
        handler.postDelayed(clockRunnable, Math.max(15, interval - (now % interval)));
    }

    private boolean showsBattery() {
        return tvBattery != null && tvBattery.getVisibility() == View.VISIBLE;
    }

    private void updateBatteryLabel(BatteryHelper.BatteryInfo battery) {
        String label = battery.hasLevel ? getString(R.string.overview_percent, battery.level)
                : getString(R.string.value_unknown);
        if (!TextUtils.equals(tvBattery.getText(), label)) tvBattery.setText(label);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String action = intent.getAction();
            if (ACTION_STOP.equals(action)) {
                stopSelf();
                return START_NOT_STICKY;
            }
        }

        // Always reload customizations and update window layout on any startCommand
        applyViewCustomizations();
        if (floatingView != null && windowManager != null && params != null) {
            int windowFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            if (prefs.isClockStatusBarMode() || prefs.isClockLockPosition()) {
                windowFlags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            }
            params.flags = windowFlags;

            int sbHeight = getStatusBarHeight();
            int posX = prefs.getClockX();
            int posY = prefs.getClockY();
            if (posX < 0) posX = 16;
            if (posY < 0) posY = sbHeight + 4;

            if (prefs.isClockStatusBarMode()) {
                params.x = posX;
                params.y = Math.max(0, (sbHeight - (int) (18 * getResources().getDisplayMetrics().density)) / 2);
            } else {
                params.x = posX;
                params.y = posY;
            }

            try {
                windowManager.updateViewLayout(floatingView, params);
            } catch (Exception ignored) {
            }
        }

        if (showsBattery()) updateBatteryLabel(BatteryHelper.getBatteryState(this));
        startClockTicker();

        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        overlayAttached = false;
        handler.removeCallbacks(clockRunnable);
        try {
            unregisterReceiver(screenReceiver);
        } catch (Exception ignored) {
        }
        if (floatingView != null && windowManager != null) {
            try {
                windowManager.removeView(floatingView);
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
