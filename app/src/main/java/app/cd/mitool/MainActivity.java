package app.cd.mitool;

import android.Manifest;
import android.app.NotificationManager;
import android.app.StatusBarManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.Icon;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import app.cd.mitool.service.FloatingClockService;
import app.cd.mitool.service.FloatingClockTileService;
import app.cd.mitool.service.NotificationClockService;
import app.cd.mitool.service.RefreshRateTileService;
import app.cd.mitool.util.BatteryHelper;
import app.cd.mitool.util.DebloatHelper;
import app.cd.mitool.util.PreferencesHelper;
import app.cd.mitool.util.PrivateDnsHelper;
import app.cd.mitool.util.RamBoosterHelper;
import app.cd.mitool.util.RefreshRateHelper;
import app.cd.mitool.util.ShizukuHelper;
import app.cd.mitool.util.SotHelper;
import app.cd.mitool.util.SystemClockHelper;
import app.cd.mitool.util.UpdateHelper;
import app.cd.mitool.util.VoiceAlertHelper;
import app.cd.mitool.util.VoLteHelper;
import app.cd.mitool.util.XiaomiHelper;
import app.cd.mitool.ui.BatteryScreen;
import app.cd.mitool.ui.DeviceOverview;
import app.cd.mitool.ui.FeatureCatalog;
import app.cd.mitool.ui.GameToolsSheet;
import app.cd.mitool.ui.NotificationToolsSheet;
import app.cd.mitool.ui.MainNavigation;
import rikka.shizuku.Shizuku;

public class MainActivity extends AppCompatActivity {

    private static final int REQ_NOTIF_PERM = 101;
    private static final int REQ_PICK_RINGTONE = 7701;

    private PreferencesHelper prefs;

    private MainNavigation navigation;
    private DeviceOverview overview;
    private FeatureCatalog catalog;
    private BatteryScreen battery;
    private Bundle batteryState;
    private int savedToolCategory;
    private String savedToolQuery = "";
    private boolean resumed;

    // Tab 4: Settings Views
    private TextView tvSettingsCurrentVersion;
    private TextView tvSettingsUpdateBadge;
    private TextView tvSettingsLastCheck;
    private MaterialButton btnCheckUpdateNow;
    private View btnPermAutostart;
    private View btnPermBatterySaver;
    private TextView tvShizukuStatus;
    private MaterialButton btnShizukuGrantAuto;
    private MaterialButton btnShizukuOpen;

    private BroadcastReceiver batteryReceiver;
    private GameToolsSheet gameTools;
    private Runnable refreshDnsSheetState;
    private Runnable refreshHzSheetState;
    private Runnable refreshBatteryAlertPermissionState;
    private NotificationToolsSheet notificationTools;
    private boolean dnsApplying;
    private boolean grantingSecureSettings;

    private final Shizuku.OnRequestPermissionResultListener shizukuPermissionListener = (requestCode, grantResult) -> {
        if (requestCode != ShizukuHelper.SHIZUKU_REQ_CODE) return;
        Toast.makeText(this, grantResult == PackageManager.PERMISSION_GRANTED
                ? R.string.message_83254efbe7 : R.string.message_78d0bb6782, Toast.LENGTH_SHORT).show();
        refreshShizukuConnections();
    };

    private final Shizuku.OnBinderReceivedListener shizukuBinderReceivedListener =
            () -> runOnUiThread(this::refreshShizukuConnections);

    private final Shizuku.OnBinderDeadListener shizukuBinderDeadListener =
            () -> runOnUiThread(this::refreshShizukuConnections);

    private void refreshShizukuConnections() {
        if (isFinishing() || isDestroyed()) return;
        overview.refreshShizuku();
        updateShizukuDisplay();
        updateToolsCardSummaries();
        refreshOpenSheets();
        if (battery != null && navigation.selected() == R.id.nav_battery && resumed) battery.show(true);
    }

    private void refreshOpenSheets() {
        if (refreshBatteryAlertPermissionState != null) refreshBatteryAlertPermissionState.run();
        if (refreshDnsSheetState != null) refreshDnsSheetState.run();
        if (refreshHzSheetState != null) refreshHzSheetState.run();
        notificationTools.refresh();
        gameTools.refresh();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        prefs = new PreferencesHelper(this);
        applyAppTheme(prefs.getAppThemeMode());
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Cancel old legacy notification IDs from previous versions
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.cancel(2002);
            nm.cancel(3003);
        }

        SotHelper.ensureInitialized(this);
        overview = new DeviceOverview(this, savedInstanceState != null
                && savedInstanceState.getBoolean("device_details_expanded"));
        navigation = new MainNavigation(this, () -> catalog.hideKeyboard(), () -> catalog.focusSearch(),
                this::onDestinationSelected);
        gameTools = new GameToolsSheet(this, prefs, () -> {
            updateToolsCardSummaries();
            updateDeviceSpecsDisplay();
        });
        notificationTools = new NotificationToolsSheet(this, this::updateToolsCardSummaries);
        setupOverviewActions();
        if (savedInstanceState != null) {
            savedToolCategory = savedInstanceState.getInt("tool_category");
            savedToolQuery = savedInstanceState.getString("tool_query", "");
            batteryState = savedInstanceState.getBundle("battery_state");
            navigation.select(savedInstanceState.getInt("active_tab_id", R.id.nav_home));
        }

        try {
            Shizuku.addRequestPermissionResultListener(shizukuPermissionListener);
            Shizuku.addBinderReceivedListenerSticky(shizukuBinderReceivedListener);
            Shizuku.addBinderDeadListener(shizukuBinderDeadListener);
        } catch (Throwable ignored) {
        }

        NotificationClockService.sync(this);

        // Auto check for updates from GitHub in background & schedule periodic alarm
        UpdateHelper.schedulePeriodicCheck(this);
        if (savedInstanceState == null) handleIncomingIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null) return;
        if (intent.getBooleanExtra("extra_open_battery_alert", false)) {
            navigation.select(R.id.nav_tools);
            openFeature(FeatureCatalog.Feature.ALERTS);
        } else if (intent.getBooleanExtra("extra_open_memory", false)) {
            navigation.select(R.id.nav_tools);
            openFeature(FeatureCatalog.Feature.MEMORY);
        } else if (intent.getIntExtra("extra_tab_index", -1) == 1) {
            navigation.select(R.id.nav_battery);
            battery.openUsage();
        }
        if (intent.getBooleanExtra(UpdateHelper.EXTRA_OPEN_UPDATE_DIALOG, false)) {
            String tag = intent.getStringExtra(UpdateHelper.EXTRA_UPDATE_TAG);
            String body = intent.getStringExtra(UpdateHelper.EXTRA_UPDATE_BODY);
            String url = intent.getStringExtra(UpdateHelper.EXTRA_UPDATE_URL);
            if (tag != null && url != null) {
                UpdateHelper.showUpdateBottomSheet(this, tag, body, url);
            }
        }
    }

    private void initSettingsViews() {
        // Settings Views
        tvSettingsCurrentVersion = findViewById(R.id.tv_settings_current_version);
        tvSettingsUpdateBadge = findViewById(R.id.tv_settings_update_badge);
        tvSettingsLastCheck = findViewById(R.id.tv_settings_last_check);
        btnCheckUpdateNow = findViewById(R.id.btn_check_update_now);
        btnPermAutostart = findViewById(R.id.btn_perm_autostart);
        btnPermBatterySaver = findViewById(R.id.btn_perm_battery_saver);

        // Shizuku Views
        tvShizukuStatus = findViewById(R.id.tv_shizuku_status);
        btnShizukuGrantAuto = findViewById(R.id.btn_shizuku_grant_auto);
        btnShizukuOpen = findViewById(R.id.btn_shizuku_open);

        updateSettingsVersionDisplay();
    }

    private void onDestinationSelected(int destination) {
        if (destination == R.id.nav_battery && battery == null) {
            battery = new BatteryScreen(this, batteryState, this::showWidgetCustomizeDialog, this::showBatteryAlertBottomSheet);
            batteryState = null;
        }
        if (battery != null) battery.show(resumed && destination == R.id.nav_battery);
        if (destination == R.id.nav_home) overview.refresh();
        if (destination == R.id.nav_tools) {
            if (catalog == null) {
                catalog = new FeatureCatalog(this, this::openFeature);
                catalog.restoreSearch(FeatureCatalog.Category.values()[savedToolCategory], savedToolQuery);
            }
            updateToolsCardSummaries();
        }
        if (destination == R.id.nav_settings) {
            if (tvShizukuStatus == null) {
                initSettingsViews();
                setupSettingsControls();
                setupShizukuControls();
            }
            updateShizukuDisplay();
            updateSettingsVersionDisplay();
        }
    }

    private void setupOverviewActions() {
        bindQuickAction(R.id.btn_quick_game_mode, FeatureCatalog.Feature.GAMING);
        bindQuickAction(R.id.btn_quick_hz, FeatureCatalog.Feature.REFRESH_RATE);
        bindQuickAction(R.id.btn_quick_dns, FeatureCatalog.Feature.DNS);
        bindQuickAction(R.id.btn_quick_notifications, FeatureCatalog.Feature.NOTIFICATIONS);
        bindQuickAction(R.id.card_overview_memory, FeatureCatalog.Feature.MEMORY);
        findViewById(R.id.btn_quick_security_center)
                .setOnClickListener(v -> XiaomiHelper.openSecurityCenter(this));
        findViewById(R.id.btn_all_tools).setOnClickListener(v -> navigation.select(R.id.nav_tools));
        findViewById(R.id.card_overview_battery).setOnClickListener(v -> {
            navigation.select(R.id.nav_battery);
            battery.openCurrentBattery();
        });
        findViewById(R.id.tv_device_shizuku_badge).setOnClickListener(v -> navigation.select(R.id.nav_settings));
    }

    private void bindQuickAction(int viewId, FeatureCatalog.Feature feature) {
        findViewById(viewId).setOnClickListener(v -> openFeature(feature));
    }

    private void openFeature(FeatureCatalog.Feature feature) {
        switch (feature) {
            case GAMING -> gameTools.show();
            case MEMORY -> showRamBottomSheet();
            case ALERTS -> showBatteryAlertBottomSheet();
            case NOTIFICATIONS -> notificationTools.show();
            case DNS -> showPrivateDnsBottomSheet();
            case CALLS -> showVoLteBottomSheet();
            case REFRESH_RATE -> showHzBottomSheet();
            case CLOCK -> showClockBottomSheet();
            case SYSTEM_SHORTCUTS -> showMiuiUtilsBottomSheet();
            case PACKAGES -> showDebloaterDialog();
        }
    }

    private void updateToolsCardSummaries() {
        if (!isDestroyed() && catalog != null && navigation.selected() == R.id.nav_tools) catalog.refreshSummaries(prefs);
    }

    private void updateDeviceSpecsDisplay() {
        if (!isDestroyed() && navigation.selected() == R.id.nav_home) overview.refresh();
    }

    private void configureBottomSheet(BottomSheetDialog bs) {
        app.cd.mitool.ui.SheetUi.configure(bs);
    }

    // --- BottomSheet 1: Refresh Rate ---
    private void showHzBottomSheet() {
        BottomSheetDialog bs = new BottomSheetDialog(this);
        View view = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_hz, null);
        bs.setContentView(view);
        configureBottomSheet(bs);

        TextView tvHz = view.findViewById(R.id.bs_tv_current_hz);
        MaterialButton btnAuto = view.findViewById(R.id.bs_btn_hz_auto);
        MaterialButton btn60 = view.findViewById(R.id.bs_btn_hz_60);
        MaterialButton btn90 = view.findViewById(R.id.bs_btn_hz_90);
        MaterialButton btn120 = view.findViewById(R.id.bs_btn_hz_120);
        MaterialButton btn144 = view.findViewById(R.id.bs_btn_hz_144);
        MaterialButton btnCustom = view.findViewById(R.id.bs_btn_hz_custom);
        MaterialButton btnAddTile = view.findViewById(R.id.bs_btn_add_hz_tile);
        MaterialButton btnSettings = view.findViewById(R.id.bs_btn_open_hz_settings);

        int currentHz = RefreshRateHelper.getCurrentRefreshRate(this);
        if (tvHz != null) tvHz.setText(currentHz + " Hz");

        List<Integer> supp = RefreshRateHelper.getSupportedRefreshRates(this);
        if (btn90 != null && !supp.contains(90)) {
            btn90.setEnabled(false);
            btn90.setAlpha(0.35f);
        }
        if (btn120 != null && !supp.contains(120)) {
            btn120.setEnabled(false);
            btn120.setAlpha(0.35f);
        }
        if (btn144 != null && !supp.contains(144)) {
            btn144.setEnabled(false);
            btn144.setAlpha(0.35f);
        }

        updateHzButtonsHighlight(view, prefs.getTargetRefreshRate());

        if (btnAuto != null) {
            btnAuto.setOnClickListener(v -> {
                applyRefreshRate(0);
                scheduleHzRefresh(tvHz);
            });
        }
        if (btn60 != null) {
            btn60.setOnClickListener(v -> {
                applyRefreshRate(60);
                scheduleHzRefresh(tvHz);
            });
        }
        if (btn90 != null) {
            btn90.setOnClickListener(v -> {
                applyRefreshRate(90);
                scheduleHzRefresh(tvHz);
            });
        }
        if (btn120 != null) {
            btn120.setOnClickListener(v -> {
                applyRefreshRate(120);
                scheduleHzRefresh(tvHz);
            });
        }
        if (btn144 != null) {
            btn144.setOnClickListener(v -> {
                applyRefreshRate(144);
                scheduleHzRefresh(tvHz);
            });
        }
        if (btnCustom != null) {
            btnCustom.setOnClickListener(v -> showCustomHzDialog(view, tvHz));
        }

        if (btnAddTile != null) {
            btnAddTile.setOnClickListener(v -> {
                requestAddHzTile();
                bs.dismiss();
            });
        }

        if (btnSettings != null) {
            btnSettings.setOnClickListener(v -> {
                RefreshRateHelper.openRefreshRateSettings(MainActivity.this);
                bs.dismiss();
            });
        }

        refreshHzSheetState = () -> {
            updateHzButtonsHighlight(view, prefs.getTargetRefreshRate());
            tvHz.setText(RefreshRateHelper.getCurrentRefreshRate(this) + " Hz");
        };
        bs.setOnDismissListener(dialog -> refreshHzSheetState = null);
        bs.show();
    }

    private void scheduleHzRefresh(final TextView tvHz) {
        if (tvHz == null) return;
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            int hz = RefreshRateHelper.getCurrentRefreshRate(MainActivity.this);
            tvHz.setText(hz + " Hz");
        }, 500);
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            int hz = RefreshRateHelper.getCurrentRefreshRate(MainActivity.this);
            tvHz.setText(hz + " Hz");
        }, 1200);
    }

    private void updateHzButtonsHighlight(View view, int selectedRate) {
        if (view == null) return;
        MaterialButton btnAuto = view.findViewById(R.id.bs_btn_hz_auto);
        MaterialButton btn60 = view.findViewById(R.id.bs_btn_hz_60);
        MaterialButton btn90 = view.findViewById(R.id.bs_btn_hz_90);
        MaterialButton btn120 = view.findViewById(R.id.bs_btn_hz_120);
        MaterialButton btn144 = view.findViewById(R.id.bs_btn_hz_144);
        MaterialButton btnCustom = view.findViewById(R.id.bs_btn_hz_custom);
        TextView tvMode = view.findViewById(R.id.bs_tv_hz_current_mode);

        MaterialButton[] allBtns = new MaterialButton[]{btnAuto, btn60, btn90, btn120, btn144, btnCustom};
        int activeColor = ContextCompat.getColor(this, R.color.neon_cyan);
        int normalColor = ContextCompat.getColor(this, R.color.text_primary);
        int strokeW = (int) (1.5f * getResources().getDisplayMetrics().density);

        for (MaterialButton b : allBtns) {
            if (b != null) {
                b.setStrokeWidth(0);
                b.setTextColor(normalColor);
            }
        }

        MaterialButton targetBtn = btnAuto;
        String modeText = "Chế độ đã chọn: Tự động (Auto - Mặc định hệ thống)";

        if (selectedRate == 0) {
            targetBtn = btnAuto;
            modeText = "Chế độ đã chọn: Tự động (Auto - Mặc định hệ thống)";
        } else if (selectedRate == 60) {
            targetBtn = btn60;
            modeText = "Chế độ đã chọn: Cố định 60 Hz";
        } else if (selectedRate == 90) {
            targetBtn = btn90;
            modeText = "Chế độ đã chọn: Cố định 90 Hz";
        } else if (selectedRate == 120) {
            targetBtn = btn120;
            modeText = "Chế độ đã chọn: Cố định 120 Hz";
        } else if (selectedRate == 144) {
            targetBtn = btn144;
            modeText = "Chế độ đã chọn: Cố định 144 Hz";
        } else if (selectedRate > 0) {
            targetBtn = btnCustom;
            if (btnCustom != null) btnCustom.setText(selectedRate + " Hz");
            modeText = "Chế độ đã chọn: Tùy chỉnh " + selectedRate + " Hz";
        }

        if (targetBtn != null) {
            targetBtn.setStrokeWidth(strokeW);
            targetBtn.setStrokeColor(ColorStateList.valueOf(activeColor));
            targetBtn.setTextColor(activeColor);
        }

        if (tvMode != null) {
            tvMode.setText(modeText);
        }
    }

    private void showCustomHzDialog(View view, TextView tvHz) {
        showValueDialog("Tần số quét tùy chỉnh", "Chỉ áp dụng mức màn hình hỗ trợ: " + RefreshRateHelper.getSupportedRefreshRates(this),
                prefs.getTargetRefreshRate() > 0 ? Integer.toString(prefs.getTargetRefreshRate()) : "", "Ví dụ: 90", true,
                value -> {
                    try { return RefreshRateHelper.getSupportedRefreshRates(this).contains(Integer.parseInt(value)) ? null : "Thiết bị chưa báo hỗ trợ mức Hz này."; }
                    catch (NumberFormatException error) { return "Nhập một số Hz hợp lệ."; }
                }, value -> applyRefreshRate(Integer.parseInt(value)));
    }

    private void showValueDialog(String title, String help, String value, String hint, boolean numeric,
            java.util.function.Function<String, String> validate, java.util.function.Consumer<String> apply) {
        com.google.android.material.textfield.TextInputLayout inputLayout = new com.google.android.material.textfield.TextInputLayout(this);
        inputLayout.setBoxBackgroundMode(com.google.android.material.textfield.TextInputLayout.BOX_BACKGROUND_OUTLINE);
        inputLayout.setHint(hint);
        EditText input = new com.google.android.material.textfield.TextInputEditText(inputLayout.getContext());
        input.setId(R.id.dialog_value_input);
        input.setSingleLine(true);
        input.setMinHeight((int) (56 * getResources().getDisplayMetrics().density));
        input.setInputType(numeric ? android.text.InputType.TYPE_CLASS_NUMBER : android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        input.setText(value); input.setSelection(value.length());
        input.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        input.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));
        FrameLayout frame = new FrameLayout(this);
        int gap = (int) (24 * getResources().getDisplayMetrics().density);
        frame.setPadding(gap, gap / 2, gap, gap / 2);
        inputLayout.addView(input);
        frame.addView(inputLayout);
        AlertDialog dialog = new MaterialAlertDialogBuilder(this).setTitle(title).setMessage(help).setView(frame)
                .setPositiveButton(R.string.action_apply, null).setNegativeButton(R.string.action_cancel, null).create();
        dialog.setOnShowListener(ignored -> {
            input.requestFocus();
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            String text = input.getText().toString().trim();
            String error = validate.apply(text);
            if (error != null) { inputLayout.setError(error); input.requestFocus(); return; }
            dialog.dismiss(); apply.accept(text);
            });
        });
        dialog.show();
    }

    private void confirmChange(String title, String message, String action, Runnable apply) {
        if (isFinishing() || isDestroyed()) return;
        new MaterialAlertDialogBuilder(this).setTitle(title).setMessage(message)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(action, (dialog, which) -> apply.run()).show();
    }

    private void setChoiceSelected(MaterialButton button, boolean selected) {
        if (button == null) return;
        button.setStrokeColor(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.mi_orange)));
        button.setStrokeWidth(selected ? (int) (2 * getResources().getDisplayMetrics().density) : 0);
        button.setSelected(selected);
    }

    private void showPrivateDnsBottomSheet() {
        BottomSheetDialog bs = new BottomSheetDialog(this);
        View view = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_private_dns, null);
        bs.setContentView(view);
        configureBottomSheet(bs);

        TextView tvStatus = view.findViewById(R.id.bs_tv_private_dns_status);
        MaterialButton btnAdguard = view.findViewById(R.id.bs_btn_dns_adguard);
        MaterialButton btnFamily = view.findViewById(R.id.bs_btn_dns_cloudflare_family);
        MaterialButton btnCf = view.findViewById(R.id.bs_btn_dns_cloudflare);
        MaterialButton btnGoogle = view.findViewById(R.id.bs_btn_dns_google);
        MaterialButton btnQuad9 = view.findViewById(R.id.bs_btn_dns_quad9);
        MaterialButton btnCustom = view.findViewById(R.id.bs_btn_dns_custom);
        MaterialButton btnAuto = view.findViewById(R.id.bs_btn_dns_auto);
        MaterialButton btnOff = view.findViewById(R.id.bs_btn_dns_off);
        MaterialButton btnOpenSettings = view.findViewById(R.id.bs_btn_open_dns_settings);

        refreshDnsSheetState = () -> {
            tvStatus.setText(dnsApplying ? "⏳ Đang áp dụng và xác minh DNS..." : PrivateDnsHelper.getDnsDescription(this));
            tvStatus.setTextColor(ContextCompat.getColor(this, R.color.neon_cyan));
            String selectedMode = PrivateDnsHelper.getCurrentDnsMode(this);
            String selectedHost = PrivateDnsHelper.getCurrentDnsSpecifier(this);
            MaterialButton[] providers = {btnAdguard, btnFamily, btnCf, btnGoogle, btnQuad9};
            String[] hosts = {PrivateDnsHelper.DNS_ADGUARD, PrivateDnsHelper.DNS_CLOUDFLARE_FAMILY,
                    PrivateDnsHelper.DNS_CLOUDFLARE, PrivateDnsHelper.DNS_GOOGLE, PrivateDnsHelper.DNS_QUAD9};
            boolean knownProvider = false;
            for (int i = 0; i < providers.length; i++) {
                boolean selected = PrivateDnsHelper.MODE_HOSTNAME.equals(selectedMode) && hosts[i].equalsIgnoreCase(selectedHost);
                knownProvider |= selected;
                setChoiceSelected(providers[i], selected);
            }
            setChoiceSelected(btnAuto, PrivateDnsHelper.MODE_AUTO.equals(selectedMode));
            setChoiceSelected(btnOff, PrivateDnsHelper.MODE_OFF.equals(selectedMode));
            setChoiceSelected(btnCustom, PrivateDnsHelper.MODE_HOSTNAME.equals(selectedMode) && !knownProvider);
        };
        refreshDnsSheetState.run();
        bs.setOnDismissListener(dialog -> refreshDnsSheetState = null);

        btnAdguard.setOnClickListener(v -> {
            applyPrivateDns(PrivateDnsHelper.MODE_HOSTNAME, PrivateDnsHelper.DNS_ADGUARD, "AdGuard DNS (Chặn QC)");
        });

        btnFamily.setOnClickListener(v -> {
            applyPrivateDns(PrivateDnsHelper.MODE_HOSTNAME, PrivateDnsHelper.DNS_CLOUDFLARE_FAMILY, "Cloudflare Family (Chặn Web Độc)");
        });

        btnCf.setOnClickListener(v -> {
            applyPrivateDns(PrivateDnsHelper.MODE_HOSTNAME, PrivateDnsHelper.DNS_CLOUDFLARE, "Cloudflare 1.1.1.1");
        });

        if (btnGoogle != null) {
            btnGoogle.setOnClickListener(v -> {
                applyPrivateDns(PrivateDnsHelper.MODE_HOSTNAME, PrivateDnsHelper.DNS_GOOGLE, "Google DNS");
            });
        }

        if (btnQuad9 != null) {
            btnQuad9.setOnClickListener(v -> {
                applyPrivateDns(PrivateDnsHelper.MODE_HOSTNAME, PrivateDnsHelper.DNS_QUAD9, "Quad9 DNS (Bảo mật)");
            });
        }

        if (btnCustom != null) {
            btnCustom.setOnClickListener(v -> showCustomDnsInputDialog(bs));
        }

        if (btnAuto != null) {
            btnAuto.setOnClickListener(v -> {
                applyPrivateDns(PrivateDnsHelper.MODE_AUTO, "", "DNS Tự Động (Nhà mạng)");
            });
        }

        btnOff.setOnClickListener(v -> {
            applyPrivateDns(PrivateDnsHelper.MODE_OFF, "", "Tắt DNS Riêng Tư");
        });

        btnOpenSettings.setOnClickListener(v -> {
            PrivateDnsHelper.openPrivateDnsSettings(MainActivity.this);
        });

        bs.show();
    }

    private void showCustomDnsInputDialog(BottomSheetDialog parent) {
        showValueDialog("DNS tùy chỉnh", "Nhập tên máy chủ DNS-over-TLS. Không dùng địa chỉ IP.",
                PrivateDnsHelper.getCurrentDnsSpecifier(this), "Ví dụ: dns.google", false,
                value -> app.cd.mitool.util.DnsConfig.isValidHostname(PrivateDnsHelper.cleanHostname(value)) ? null : "Tên máy chủ chưa hợp lệ. Ví dụ: dns.google",
                value -> applyPrivateDns(PrivateDnsHelper.MODE_HOSTNAME, PrivateDnsHelper.cleanHostname(value), "DNS tùy chỉnh"));
    }

    // --- BottomSheet 4: VoLTE & VoWiFi ---
    private void showVoLteBottomSheet() {
        BottomSheetDialog bs = new BottomSheetDialog(this);
        View view = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_volte, null);
        bs.setContentView(view);
        configureBottomSheet(bs);

        MaterialButton btnVolte = view.findViewById(R.id.bs_btn_unlock_volte);
        MaterialButton btnVowifi = view.findViewById(R.id.bs_btn_unlock_vowifi);
        MaterialButton btnTesting = view.findViewById(R.id.bs_btn_open_radio_testing);
        MaterialButton btnSim = view.findViewById(R.id.bs_btn_open_sim_settings);

        btnVolte.setOnClickListener(v -> {
            VoLteHelper.triggerSecretCode(MainActivity.this, VoLteHelper.CODE_VOLTE, "Mở khóa VoLTE");
            bs.dismiss();
        });

        btnVowifi.setOnClickListener(v -> {
            VoLteHelper.triggerSecretCode(MainActivity.this, VoLteHelper.CODE_VOWIFI, "Mở khóa VoWiFi");
            bs.dismiss();
        });

        btnTesting.setOnClickListener(v -> {
            VoLteHelper.triggerSecretCode(MainActivity.this, VoLteHelper.CODE_TESTING, "Kiểm tra sóng");
            bs.dismiss();
        });

        btnSim.setOnClickListener(v -> {
            VoLteHelper.openMobileNetworkSettings(MainActivity.this);
            bs.dismiss();
        });

        bs.show();
    }

    // --- BottomSheet 5: RAM Booster ---
    private void showRamBottomSheet() {
        BottomSheetDialog bs = new BottomSheetDialog(this);
        View view = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_ram, null);
        bs.setContentView(view);
        configureBottomSheet(bs);

        TextView tvShizukuStatus = view.findViewById(R.id.bs_tv_shizuku_status);
        TextView tvLevelDesc = view.findViewById(R.id.bs_tv_ram_level_desc);
        TextView tvPercent = view.findViewById(R.id.bs_tv_ram_percent);
        ProgressBar pbUsage = view.findViewById(R.id.bs_pb_ram_usage);
        TextView tvUsed = view.findViewById(R.id.bs_tv_ram_used);
        TextView tvFree = view.findViewById(R.id.bs_tv_ram_free);
        TextView tvTotal = view.findViewById(R.id.bs_tv_ram_total);

        View layoutResult = view.findViewById(R.id.bs_layout_boost_result);
        TextView tvResultTitle = view.findViewById(R.id.bs_tv_boost_result_title);
        TextView tvResultDesc = view.findViewById(R.id.bs_tv_boost_result_desc);

        MaterialButton btnBoost = view.findViewById(R.id.bs_btn_boost_ram);
        MaterialButton btnTurbo = view.findViewById(R.id.bs_btn_open_game_turbo);
        MaterialButton btnRunningApps = view.findViewById(R.id.bs_btn_open_running_apps);

        if (tvShizukuStatus != null) tvShizukuStatus.setText(R.string.message_cfe33d4f06);

        Runnable updateRamUi = () -> {
            RamBoosterHelper.MemoryStats stats = RamBoosterHelper.getMemoryStats(MainActivity.this);
            float usedGb = stats.usedMb / 1024.0f;
            float freeGb = stats.availMb / 1024.0f;
            float totalGb = stats.totalMb / 1024.0f;
            int pct = stats.percentUsed;

            if (tvPercent != null) tvPercent.setText(pct + "%");
            if (pbUsage != null) {
                pbUsage.setProgress(pct);
                int tintColor;
                if (pct < 60) tintColor = R.color.neon_green;
                else if (pct < 80) tintColor = R.color.neon_yellow;
                else tintColor = R.color.neon_red;
                pbUsage.setProgressTintList(ColorStateList.valueOf(ContextCompat.getColor(MainActivity.this, tintColor)));
            }
            if (tvLevelDesc != null) {
                if (pct < 60) {
                    tvLevelDesc.setText(R.string.copy_message_mainactivity_aad8975);
                    tvLevelDesc.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.neon_green));
                } else if (pct < 80) {
                    tvLevelDesc.setText(R.string.copy_message_mainactivity_61e9e1f);
                    tvLevelDesc.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.neon_yellow));
                } else {
                    tvLevelDesc.setText(R.string.copy_message_mainactivity_ca35242);
                    tvLevelDesc.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.neon_red));
                }
            }
            if (tvUsed != null) tvUsed.setText(String.format(Locale.getDefault(), getString(R.string.message_1cedd1517f), usedGb));
            if (tvFree != null) tvFree.setText(String.format(Locale.getDefault(), getString(R.string.message_1cedd1517f), freeGb));
            if (tvTotal != null) tvTotal.setText(String.format(Locale.getDefault(), getString(R.string.message_1cedd1517f), totalGb));
        };

        updateRamUi.run();

        btnBoost.setOnClickListener(v -> {
            app.cd.mitool.ui.RamCleanerUi.show(this, () -> {
                updateRamUi.run();
                updateToolsCardSummaries();
                app.cd.mitool.widget.RamBoostAppWidgetProvider.updateAllWidgets(this);
            });
        });

        view.findViewById(R.id.bs_btn_refresh_ram).setOnClickListener(v -> {
            updateRamUi.run(); updateToolsCardSummaries();
        });

        btnTurbo.setOnClickListener(v -> {
            XiaomiHelper.openGameTurbo(MainActivity.this);
            bs.dismiss();
        });

        if (btnRunningApps != null) {
            btnRunningApps.setOnClickListener(v -> {
                try {
                    Intent it = new Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS);
                    startActivity(it);
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, R.string.message_b4881168f6, Toast.LENGTH_SHORT).show();
                }
            });
        }

        bs.show();
    }

    // --- BottomSheet 6: Clock Options ---
    private void showClockBottomSheet() {
        BottomSheetDialog bs = new BottomSheetDialog(this);
        View view = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_clock, null);
        bs.setContentView(view);
        configureBottomSheet(bs);

        MaterialSwitch swNotif = view.findViewById(R.id.bs_switch_notif_clock);
        MaterialSwitch swFloat = view.findViewById(R.id.bs_switch_floating_clock);
        View subOptions = view.findViewById(R.id.bs_layout_floating_sub_options);

        MaterialButton btnTopLeft = view.findViewById(R.id.bs_btn_preset_top_left);
        MaterialButton btnBeside = view.findViewById(R.id.bs_btn_preset_beside);
        MaterialButton btnNotch = view.findViewById(R.id.bs_btn_preset_notch);
        MaterialButton btnFree = view.findViewById(R.id.bs_btn_preset_free);

        MaterialSwitch swTrans = view.findViewById(R.id.bs_switch_clock_transparent);
        MaterialSwitch swLock = view.findViewById(R.id.bs_switch_clock_lock);
        MaterialSwitch swMs = view.findViewById(R.id.bs_switch_clock_ms);

        swNotif.setChecked(prefs.isNotifClockEnabled());
        swNotif.setOnCheckedChangeListener((btn, isChecked) -> {
            prefs.setNotifClockEnabled(isChecked);
            if (isChecked) startNotificationClockService();
            else stopNotificationClockService();
            updateToolsCardSummaries();
        });

        boolean floatOn = prefs.isFloatingClockEnabled();
        swFloat.setChecked(floatOn);
        subOptions.setVisibility(floatOn ? View.VISIBLE : View.GONE);
        swFloat.setOnCheckedChangeListener((btn, isChecked) -> {
            if (isChecked) {
                if (!XiaomiHelper.canDrawOverlays(MainActivity.this)) {
                    XiaomiHelper.openOverlaySettings(MainActivity.this);
                    swFloat.setChecked(false);
                    return;
                }
                prefs.setFloatingClockEnabled(true);
                startFloatingClockService();
                subOptions.setVisibility(View.VISIBLE);
            } else {
                prefs.setFloatingClockEnabled(false);
                stopFloatingClockService();
                subOptions.setVisibility(View.GONE);
            }
            updateToolsCardSummaries();
        });

        int activePreset = prefs.getFloatingClockPreset();
        updatePresetButtonsHighlight(btnTopLeft, btnBeside, btnNotch, btnFree, activePreset);

        btnTopLeft.setOnClickListener(v -> {
            applyFloatingPreset(0);
            updatePresetButtonsHighlight(btnTopLeft, btnBeside, btnNotch, btnFree, 0);
        });
        btnBeside.setOnClickListener(v -> {
            applyFloatingPreset(1);
            updatePresetButtonsHighlight(btnTopLeft, btnBeside, btnNotch, btnFree, 1);
        });
        btnNotch.setOnClickListener(v -> {
            applyFloatingPreset(2);
            updatePresetButtonsHighlight(btnTopLeft, btnBeside, btnNotch, btnFree, 2);
        });
        btnFree.setOnClickListener(v -> {
            applyFloatingPreset(3);
            updatePresetButtonsHighlight(btnTopLeft, btnBeside, btnNotch, btnFree, 3);
        });

        MaterialButton btnAddClockTile = view.findViewById(R.id.bs_btn_add_clock_tile);
        if (btnAddClockTile != null) {
            btnAddClockTile.setOnClickListener(v -> requestAddClockTile());
        }

        swTrans.setChecked(prefs.isFloatingClockTransparent());
        swTrans.setOnCheckedChangeListener((btn, isChecked) -> {
            prefs.setFloatingClockTransparent(isChecked);
            if (prefs.isFloatingClockEnabled()) startFloatingClockService();
        });

        swLock.setChecked(prefs.isFloatingClockLocked());
        swLock.setOnCheckedChangeListener((btn, isChecked) -> {
            prefs.setFloatingClockLocked(isChecked);
            if (prefs.isFloatingClockEnabled()) startFloatingClockService();
        });

        swMs.setChecked(prefs.isFloatingClockMs());
        swMs.setOnCheckedChangeListener((btn, isChecked) -> {
            prefs.setFloatingClockMs(isChecked);
            if (prefs.isFloatingClockEnabled()) startFloatingClockService();
        });

        bs.show();
    }

    // --- BottomSheet 7: Battery Alerts & Ambient HUD ---
    private void showBatteryAlertBottomSheet() {
        BottomSheetDialog bs = new BottomSheetDialog(this);
        View view = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_battery_alert, null);
        bs.setContentView(view);
        configureBottomSheet(bs);

        TextView notificationPermission = view.findViewById(R.id.bs_tv_notification_permission);
        refreshBatteryAlertPermissionState = () -> {
            boolean allowed = androidx.core.app.NotificationManagerCompat.from(this).areNotificationsEnabled();
            boolean channelBlocked = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                android.app.NotificationChannel channel = manager != null
                        ? manager.getNotificationChannel(NotificationClockService.CHANNEL_ID) : null;
                channelBlocked = channel != null && channel.getImportance() == NotificationManager.IMPORTANCE_NONE;
            }
            notificationPermission.setText(!allowed ? R.string.charging_notif_blocked
                    : channelBlocked ? R.string.charging_notif_channel_blocked : R.string.charging_notif_allowed);
        };
        refreshBatteryAlertPermissionState.run();
        MaterialSwitch chargingNotification = view.findViewById(R.id.bs_switch_charging_notification);
        chargingNotification.setChecked(prefs.isLockscreenNotifEnabled());
        chargingNotification.setOnCheckedChangeListener((button, enabled) -> {
            prefs.setLockscreenNotifEnabled(enabled);
            syncNotificationMonitoring();
            updateToolsCardSummaries();
        });
        view.findViewById(R.id.bs_btn_notification_settings).setOnClickListener(v -> {
            try {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + getPackageName())));
                    return;
                }
                Intent settings = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                settings.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                startActivity(settings);
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())));
            }
        });

        Runnable audioHealth = app.cd.mitool.ui.BatterySoundUi.bind(this, view, () -> {
            syncNotificationMonitoring(); updateToolsCardSummaries();
        }, () -> {
            Intent picker = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
            picker.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION | RingtoneManager.TYPE_RINGTONE);
            picker.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
            startActivityForResult(picker, REQ_PICK_RINGTONE); bs.dismiss();
        });
        audioHealth.run();
        Runnable permissionHealth = refreshBatteryAlertPermissionState;
        refreshBatteryAlertPermissionState = () -> { permissionHealth.run(); audioHealth.run(); };

        MaterialButton btnViewSot = view.findViewById(R.id.bs_btn_view_sot_stats);
        if (btnViewSot != null) {
            btnViewSot.setOnClickListener(v -> {
                bs.dismiss();
                BottomNavigationView bnv = findViewById(R.id.bottom_navigation);
                if (bnv != null) {
                    bnv.setSelectedItemId(R.id.nav_battery);
                }
            });
        }

        bs.setOnDismissListener(dialog -> {
            BatteryHelper.stopPreviewTone(); refreshBatteryAlertPermissionState = null;
            if (!new app.cd.mitool.util.AlertAudioSettings(this).hasVoiceEnabled()) VoiceAlertHelper.destroy();
        });
        bs.show();
    }

    // --- BottomSheet: Widget SOT & Battery Customization ---
    private void showWidgetCustomizeDialog() {
        BottomSheetDialog bs = new BottomSheetDialog(this);
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_customize_widget, null);
        bs.setContentView(view);
        configureBottomSheet(bs);

        PreferencesHelper prefs = new PreferencesHelper(this);

        RadioButton rbStyleHyperos = view.findViewById(R.id.rb_style_hyperos);
        RadioButton rbStyleMinimal = view.findViewById(R.id.rb_style_minimal);
        RadioButton rbStyleDashboard = view.findViewById(R.id.rb_style_dashboard);

        int currentStyle = prefs.getWidgetStyle();
        if (currentStyle == PreferencesHelper.WIDGET_STYLE_MINIMAL) {
            rbStyleMinimal.setChecked(true);
        } else if (currentStyle == PreferencesHelper.WIDGET_STYLE_HYPEROS) {
            rbStyleHyperos.setChecked(true);
        } else {
            rbStyleDashboard.setChecked(true);
        }

        RadioButton rbThemeSystem = view.findViewById(R.id.rb_theme_system);
        RadioButton rbThemeDark = view.findViewById(R.id.rb_theme_dark);
        RadioButton rbThemeLight = view.findViewById(R.id.rb_theme_light);

        int currentTheme = prefs.getWidgetThemeMode();
        if (currentTheme == PreferencesHelper.WIDGET_THEME_DARK) {
            rbThemeDark.setChecked(true);
        } else if (currentTheme == PreferencesHelper.WIDGET_THEME_LIGHT) {
            rbThemeLight.setChecked(true);
        } else {
            rbThemeSystem.setChecked(true);
        }

        RadioButton rbInterval15 = view.findViewById(R.id.rb_interval_15);
        RadioButton rbInterval30 = view.findViewById(R.id.rb_interval_30);
        RadioButton rbInterval60 = view.findViewById(R.id.rb_interval_60);
        RadioButton rbIntervalEvent = view.findViewById(R.id.rb_interval_event);

        int currentInterval = prefs.getWidgetRefreshInterval();
        if (currentInterval == 15) {
            rbInterval15.setChecked(true);
        } else if (currentInterval == 60) {
            rbInterval60.setChecked(true);
        } else if (currentInterval == 0) {
            rbIntervalEvent.setChecked(true);
        } else {
            rbInterval30.setChecked(true);
        }

        MaterialSwitch swShowTemp = view.findViewById(R.id.sw_widget_show_temp);
        MaterialSwitch swShowEstimate = view.findViewById(R.id.sw_widget_show_estimate);

        if (swShowTemp != null) swShowTemp.setChecked(prefs.isWidgetShowTemp());
        if (swShowEstimate != null) swShowEstimate.setChecked(prefs.isWidgetShowEstimate());

        View btnSave = view.findViewById(R.id.btn_widget_save);
        View btnClose = view.findViewById(R.id.btn_widget_close);

        if (btnClose != null) {
            btnClose.setOnClickListener(v -> bs.dismiss());
        }

        if (btnSave != null) {
            btnSave.setOnClickListener(v -> {
                int selectedStyle = PreferencesHelper.WIDGET_STYLE_HYPEROS;
                if (rbStyleMinimal.isChecked()) {
                    selectedStyle = PreferencesHelper.WIDGET_STYLE_MINIMAL;
                } else if (rbStyleDashboard.isChecked()) {
                    selectedStyle = PreferencesHelper.WIDGET_STYLE_DASHBOARD;
                }
                prefs.setWidgetStyle(selectedStyle);

                int selectedTheme = PreferencesHelper.WIDGET_THEME_SYSTEM;
                if (rbThemeDark.isChecked()) {
                    selectedTheme = PreferencesHelper.WIDGET_THEME_DARK;
                } else if (rbThemeLight.isChecked()) {
                    selectedTheme = PreferencesHelper.WIDGET_THEME_LIGHT;
                }
                prefs.setWidgetThemeMode(selectedTheme);

                int selectedInterval = 30;
                if (rbInterval15.isChecked()) {
                    selectedInterval = 15;
                } else if (rbInterval60.isChecked()) {
                    selectedInterval = 60;
                } else if (rbIntervalEvent.isChecked()) {
                    selectedInterval = 0;
                }
                prefs.setWidgetRefreshInterval(selectedInterval);

                if (swShowTemp != null) prefs.setWidgetShowTemp(swShowTemp.isChecked());
                if (swShowEstimate != null) prefs.setWidgetShowEstimate(swShowEstimate.isChecked());

                app.cd.mitool.widget.SotWidgetScheduler.scheduleNext(this);
                app.cd.mitool.widget.SotAppWidgetProvider.updateAllWidgets(this);

                Toast.makeText(this, R.string.message_e601c57420, Toast.LENGTH_SHORT).show();
                bs.dismiss();
            });
        }

        bs.show();
    }

    // --- BottomSheet 8: Hidden MIUI / HyperOS Utils ---
    private void showMiuiUtilsBottomSheet() {
        BottomSheetDialog bs = new BottomSheetDialog(this);
        View view = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_miui_utils, null);
        bs.setContentView(view);
        configureBottomSheet(bs);

        MaterialButton btnSecurity = view.findViewById(R.id.bs_btn_open_security_center);
        MaterialButton btnDeepClean = view.findViewById(R.id.bs_btn_open_deep_clean);
        MaterialButton btnCit = view.findViewById(R.id.bs_btn_open_cit_test);
        MaterialButton btnRadio = view.findViewById(R.id.bs_btn_open_radio_info);
        MaterialButton btnMsa = view.findViewById(R.id.bs_btn_open_msa_settings);
        MaterialButton btnAd = view.findViewById(R.id.bs_btn_open_ad_service_settings);

        if (btnSecurity != null) {
            btnSecurity.setOnClickListener(v -> {
                XiaomiHelper.openSecurityCenter(MainActivity.this);
                bs.dismiss();
            });
        }

        btnDeepClean.setOnClickListener(v -> {
            XiaomiHelper.openDeepClean(MainActivity.this);
            bs.dismiss();
        });

        btnCit.setOnClickListener(v -> {
            XiaomiHelper.openCITHardwareTest(MainActivity.this);
            bs.dismiss();
        });

        btnRadio.setOnClickListener(v -> {
            XiaomiHelper.openHiddenBatteryInfo(MainActivity.this);
            bs.dismiss();
        });

        btnMsa.setOnClickListener(v -> {
            XiaomiHelper.openAuthorizationAndRevocation(MainActivity.this);
            bs.dismiss();
        });

        btnAd.setOnClickListener(v -> {
            XiaomiHelper.openAdServicesSettings(MainActivity.this);
            bs.dismiss();
        });

        bs.show();
    }

    private boolean refreshRateApplying;
    private void applyRefreshRate(final int targetRate) {
        if (refreshRateApplying) return;
        refreshRateApplying = true;
        RefreshRateHelper.applyAsync(this, targetRate, (success, message) -> {
            refreshRateApplying = false;
            if (refreshHzSheetState != null) refreshHzSheetState.run();
            if (isFinishing() || isDestroyed()) return;
            if (success) {
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.preferredRefreshRate = targetRate;
                getWindow().setAttributes(lp);
            }
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
            updateToolsCardSummaries();
            updateDeviceSpecsDisplay();
        });
    }

    private void requestAddHzTile() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                android.app.StatusBarManager sbm = getSystemService(android.app.StatusBarManager.class);
                if (sbm != null) {
                    sbm.requestAddTileService(
                            new ComponentName(this, RefreshRateTileService.class),
                            getString(R.string.tile_hz_label),
                            android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_tile_hz),
                            getMainExecutor(),
                            result -> {
                                if (result == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) {
                                    Toast.makeText(MainActivity.this, R.string.message_93f3108c10, Toast.LENGTH_SHORT).show();
                                }
                            }
                    );
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.copy_bottom_sheet_hz_bs_btn_add_hz_tile_57a4cca)
                .setMessage("Để thêm nút chuyển 60Hz / 120Hz vào thanh trạng thái kéo xuống của HyperOS / MIUI:\n\n"
                        + "1. Kéo thanh trạng thái (Trung tâm điều khiển) xuống.\n"
                        + "2. Bấm vào biểu tượng Sửa / Cây bút (chỉnh sửa ô chức năng).\n"
                        + "3. Tìm ô 'Tần số quét Hz' của Mi Tool ở bên dưới và kéo lên thanh chính.")
                .setPositiveButton(R.string.copy_action_f46981b, null)
                .show();
    }

    private void applyPrivateDns(String mode, String hostname, final String label) {
        if (dnsApplying) return;
        dnsApplying = true;
        if (refreshDnsSheetState != null) refreshDnsSheetState.run();
        PrivateDnsHelper.setPrivateDns(this, mode, hostname, (success, needsPermission, message) -> {
            dnsApplying = false;
            if (isFinishing() || isDestroyed()) return;
            if (refreshDnsSheetState != null) refreshDnsSheetState.run();
            updateToolsCardSummaries();
            if (success || !needsPermission) {
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                return;
            }
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Cần quyền để áp dụng " + label)
                    .setMessage(message + "\n\nCấp quyền Shizuku rồi chọn lại DNS. Với cách thủ công, chọn mục DNS riêng tư trong Cài đặt và dán tên máy chủ, sau đó bấm Lưu.")
                    .setPositiveButton(R.string.copy_action_5ba8778, (d, w) -> ShizukuHelper.requestShizukuPermission(this))
                    .setNeutralButton(R.string.copy_action_07f0877, (d, w) -> {
                        PrivateDnsHelper.copyHostname(this, hostname);
                        boolean opened = PrivateDnsHelper.openPrivateDnsSettings(this);
                        Toast.makeText(this, opened ? (hostname.isEmpty() ? "Chọn chế độ DNS mong muốn trong Cài đặt."
                                : "Đã sao chép " + hostname + ". Dán vào tên máy chủ DNS riêng tư và bấm Lưu.")
                                : "Không mở được Cài đặt. Vui lòng tìm DNS riêng tư trong Cài đặt hệ thống.", Toast.LENGTH_LONG).show();
                    })
                    .setNegativeButton(R.string.action_cancel, null).show();
        });
    }

    private void handleDebloatFreezeRecommended(Runnable after) {
        List<String> toFreeze = new ArrayList<>();
        for (DebloatHelper.BloatwareApp app : DebloatHelper.SAFE_BLOATWARE_LIST) {
            if (app.recommended && DebloatHelper.isInstalled(this, app.pkg) && !DebloatHelper.isFrozen(this, app.pkg)) {
                toFreeze.add(app.pkg);
            }
        }
        if (toFreeze.isEmpty()) {
            Toast.makeText(this, R.string.message_abc5582eee, Toast.LENGTH_SHORT).show();
            return;
        }
        DebloatHelper.batchFreeze(this, toFreeze, new ShizukuHelper.CommandCallback() {
            @Override
            public void onComplete(boolean success, final String output) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(MainActivity.this, output, Toast.LENGTH_LONG).show();
                        updateToolsCardSummaries();
                        if (!isFinishing() && !isDestroyed()) after.run();
                    }
                });
            }
        });
    }

    private void handleDebloatRestoreAll(Runnable after) {
        List<String> toRestore = new ArrayList<>();
        for (DebloatHelper.BloatwareApp app : DebloatHelper.SAFE_BLOATWARE_LIST) {
            if (DebloatHelper.isInstalled(this, app.pkg) && DebloatHelper.isFrozen(this, app.pkg)) {
                toRestore.add(app.pkg);
            }
        }
        if (toRestore.isEmpty()) {
            Toast.makeText(this, R.string.message_64dea7ba2f, Toast.LENGTH_SHORT).show();
            return;
        }
        DebloatHelper.batchRestore(this, toRestore, new ShizukuHelper.CommandCallback() {
            @Override
            public void onComplete(boolean success, final String output) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(MainActivity.this, output, Toast.LENGTH_LONG).show();
                        updateToolsCardSummaries();
                        if (!isFinishing() && !isDestroyed()) after.run();
                    }
                });
            }
        });
    }

    private void showDebloaterDialog() {
        BottomSheetDialog bs = new BottomSheetDialog(this);
        View view = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_debloater, null);
        bs.setContentView(view);
        configureBottomSheet(bs);

        final LinearLayout itemsContainer = view.findViewById(R.id.bs_layout_debloat_items);
        final TextView tvSummary = view.findViewById(R.id.bs_tv_debloat_summary);
        MaterialButton btnFreezeRec = view.findViewById(R.id.bs_btn_debloat_freeze_rec);
        MaterialButton btnRestoreAll = view.findViewById(R.id.bs_btn_debloat_restore_all);
        MaterialButton btnClose = view.findViewById(R.id.bs_btn_debloat_close);

        btnFreezeRec.setOnClickListener(v -> {
            confirmChange("Đóng băng các ứng dụng đề xuất?", "Xem tên và mô tả trong danh sách trước khi áp dụng. Thay đổi có thể ảnh hưởng chức năng hệ thống.", "Đóng băng", () -> handleDebloatFreezeRecommended(() -> populateDebloatList(itemsContainer, tvSummary)));
        });

        btnRestoreAll.setOnClickListener(v -> {
            handleDebloatRestoreAll(() -> populateDebloatList(itemsContainer, tvSummary));
        });

        btnClose.setOnClickListener(v -> bs.dismiss());

        populateDebloatList(itemsContainer, tvSummary);
        bs.show();
    }

    private void populateDebloatList(final LinearLayout itemsContainer, final TextView tvSummary) {
        if (itemsContainer == null) return;
        itemsContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);

        int totalFound = 0;
        int activeCount = 0;
        int frozenCount = 0;

        for (final DebloatHelper.BloatwareApp app : DebloatHelper.SAFE_BLOATWARE_LIST) {
            boolean installed = DebloatHelper.isInstalled(this, app.pkg);
            if (!installed) continue;

            totalFound++;
            final boolean frozen = DebloatHelper.isFrozen(this, app.pkg);
            if (frozen) {
                frozenCount++;
            } else {
                activeCount++;
            }

            View itemView = inflater.inflate(R.layout.dialog_debloater_item, itemsContainer, false);

            TextView tvName = itemView.findViewById(R.id.tv_debloat_app_name);
            TextView tvPkg = itemView.findViewById(R.id.tv_debloat_pkg);
            TextView tvBadge = itemView.findViewById(R.id.tv_debloat_status_badge);
            TextView tvDesc = itemView.findViewById(R.id.tv_debloat_desc);
            final MaterialButton btnToggle = itemView.findViewById(R.id.btn_toggle_freeze);

            tvName.setText(app.name + (app.recommended ? " • Khuyên tắt" : " • Tùy chọn"));
            tvPkg.setText(app.pkg);
            tvDesc.setText(app.desc);

            if (frozen) {
                tvBadge.setText(R.string.copy_message_mainactivity_763ac5b);
                tvBadge.setTextColor(ContextCompat.getColor(this, R.color.neon_cyan));
                btnToggle.setText(R.string.copy_message_mainactivity_65bbd97);
                btnToggle.setTextColor(ContextCompat.getColor(this, R.color.neon_green));
                btnToggle.setStrokeColor(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.neon_green)));
            } else {
                tvBadge.setText(R.string.copy_message_mainactivity_f03738a);
                tvBadge.setTextColor(ContextCompat.getColor(this, R.color.mi_orange));
                btnToggle.setText(R.string.feature_packages);
                btnToggle.setTextColor(ContextCompat.getColor(this, R.color.neon_cyan));
                btnToggle.setStrokeColor(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.neon_cyan)));
            }

            btnToggle.setOnClickListener(v -> {
                boolean freeze = !DebloatHelper.isFrozen(this, app.pkg);
                Runnable action = () -> {
                    btnToggle.setEnabled(false);
                    DebloatHelper.setPackageState(this, app.pkg, freeze, (success, message) -> {
                        if (isFinishing() || isDestroyed()) return;
                        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                        populateDebloatList(itemsContainer, tvSummary);
                        updateToolsCardSummaries();
                    });
                };
                if (freeze) confirmChange("Đóng băng " + app.name + "?", app.desc + "\n\nThay đổi có thể ảnh hưởng chức năng liên quan. Bạn có thể thử bật lại sau đó.", "Đóng băng ứng dụng", action);
                else action.run();
            });

            itemsContainer.addView(itemView);
        }

        if (tvSummary != null) {
            tvSummary.setText(String.format(Locale.getDefault(), getString(R.string.message_bd05147d75), totalFound, activeCount, frozenCount));
        }

        if (itemsContainer.getChildCount() == 0) {
            TextView emptyTv = new TextView(this);
            emptyTv.setText(R.string.copy_message_mainactivity_4a3f2a8);
            emptyTv.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            emptyTv.setPadding(0, 30, 0, 30);
            itemsContainer.addView(emptyTv);
        }
    }

    private void applyFloatingPreset(int index) {
        prefs.setFloatingClockPreset(index);
        int statusBarHeight = getStatusBarHeight();
        switch (index) {
            case 0:
                prefs.setFloatingClockX(16);
                prefs.setFloatingClockY(statusBarHeight + 4);
                break;
            case 1:
                prefs.setFloatingClockX(140);
                prefs.setFloatingClockY(statusBarHeight + 4);
                break;
            case 2:
                DisplayMetrics dm = getResources().getDisplayMetrics();
                prefs.setFloatingClockX((dm.widthPixels / 2) - 100);
                prefs.setFloatingClockY(statusBarHeight + 6);
                break;
            case 3:
                prefs.setFloatingClockLocked(false);
                break;
        }
        if (prefs.isFloatingClockEnabled()) {
            startFloatingClockService();
        }
    }

    private void updatePresetButtonsHighlight(MaterialButton b0, MaterialButton b1, MaterialButton b2, MaterialButton b3, int active) {
        MaterialButton[] btns = {b0, b1, b2, b3};
        int activeColor = ContextCompat.getColor(this, R.color.neon_green);
        int inactiveColor = ContextCompat.getColor(this, R.color.text_secondary);
        int activeBg = ContextCompat.getColor(this, R.color.card_highlight);
        int normalBg = ContextCompat.getColor(this, R.color.card_dark);
        int strokeWidth = (int) (1.5f * getResources().getDisplayMetrics().density);

        for (int i = 0; i < btns.length; i++) {
            if (btns[i] == null) continue;
            boolean isCur = (i == active);
            btns[i].setTextColor(isCur ? activeColor : inactiveColor);
            btns[i].setBackgroundTintList(ColorStateList.valueOf(isCur ? activeBg : normalBg));
            btns[i].setStrokeColor(ColorStateList.valueOf(isCur ? activeColor : normalBg));
            btns[i].setStrokeWidth(isCur ? strokeWidth : 0);
        }
    }

    private void requestAddClockTile() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            StatusBarManager sbm = getSystemService(StatusBarManager.class);
            if (sbm != null) {
                sbm.requestAddTileService(
                        new ComponentName(this, FloatingClockTileService.class),
                        getString(R.string.tile_clock_label),
                        Icon.createWithResource(this, R.drawable.ic_tile_clock),
                        getMainExecutor(),
                        resultCode -> {
                            if (resultCode == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) {
                                Toast.makeText(this, R.string.message_6a3685d30f, Toast.LENGTH_SHORT).show();
                            }
                        }
                );
                return;
            }
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.copy_message_mainactivity_ba13368)
                .setMessage(R.string.copy_message_mainactivity_8dab4ae)
                .setPositiveButton(R.string.copy_action_f46981b, null)
                .show();
    }

    private int getStatusBarHeight() {
        int result = 0;
        int resourceId = getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resourceId > 0) {
            result = getResources().getDimensionPixelSize(resourceId);
        }
        return result;
    }

    private void registerBatteryMonitorReceiver() {
        if (batteryReceiver != null) return;
        batteryReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                int destination = navigation.selected();
                if (destination == R.id.nav_home) overview.refresh();
                if (destination == R.id.nav_battery) battery.refreshVisible();
            }
        };
        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        filter.addAction(Intent.ACTION_POWER_CONNECTED);
        filter.addAction(Intent.ACTION_POWER_DISCONNECTED);
        registerReceiver(batteryReceiver, filter);
    }

    private void unregisterBatteryMonitorReceiver() {
        if (batteryReceiver == null) return;
        unregisterReceiver(batteryReceiver);
        batteryReceiver = null;
    }

    // =========================================================================
    // TAB 4: SETTINGS & SHIZUKU
    // =========================================================================

    private void setupSettingsControls() {
        setupThemeSelection();
        updateSettingsVersionDisplay();

        if (btnCheckUpdateNow != null) {
            btnCheckUpdateNow.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    btnCheckUpdateNow.setEnabled(false);
                    btnCheckUpdateNow.setText(R.string.copy_message_mainactivity_567d2ed);
                    UpdateHelper.checkForUpdate(MainActivity.this, true, new UpdateHelper.UpdateCheckListener() {
                        @Override
                        public void onStart() {
                        }

                        @Override
                        public void onFinished(final boolean hasUpdate, final boolean success) {
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    btnCheckUpdateNow.setEnabled(true);
                                    btnCheckUpdateNow.setText(R.string.copy_activity_main_btn_check_update_now_36ad101);
                                    if (success) {
                                        prefs.setLastUpdateCheckTime(System.currentTimeMillis());
                                        updateSettingsVersionDisplay();
                                    }
                                }
                            });
                        }
                    });
                }
            });
        }

        if (btnPermAutostart != null) {
            btnPermAutostart.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    XiaomiHelper.openAutostartSettings(MainActivity.this);
                }
            });
        }

        if (btnPermBatterySaver != null) {
            btnPermBatterySaver.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    XiaomiHelper.openBatterySaverSettings(MainActivity.this);
                }
            });
        }
    }

    private void setupThemeSelection() {
        MaterialButtonToggleGroup theme = findViewById(R.id.settings_theme_group);
        int buttonId = switch (prefs.getAppThemeMode()) {
            case PreferencesHelper.THEME_MODE_LIGHT -> R.id.btn_theme_light;
            case PreferencesHelper.THEME_MODE_DARK -> R.id.btn_theme_dark;
            default -> R.id.btn_theme_system;
        };
        theme.check(buttonId);
        theme.addOnButtonCheckedListener((group, id, checked) -> {
            if (!checked) return;
            int mode = id == R.id.btn_theme_light ? PreferencesHelper.THEME_MODE_LIGHT
                    : id == R.id.btn_theme_dark ? PreferencesHelper.THEME_MODE_DARK : PreferencesHelper.THEME_MODE_SYSTEM;
            prefs.setAppThemeMode(mode);
            applyAppTheme(mode);
        });
        findViewById(R.id.btn_settings_customize_widget).setOnClickListener(v -> showWidgetCustomizeDialog());
    }

    private void updateSettingsVersionDisplay() {
        if (tvSettingsCurrentVersion != null) {
            tvSettingsCurrentVersion.setText("v" + UpdateHelper.getCurrentVersion(this));
        }
        if (tvSettingsUpdateBadge != null) {
            tvSettingsUpdateBadge.setText(R.string.copy_activity_main_tv_settings_update_b_7493fae);
            tvSettingsUpdateBadge.setTextColor(ContextCompat.getColor(this, R.color.neon_green));
        }
        if (tvSettingsLastCheck != null) {
            long last = prefs.getLastUpdateCheckTime();
            if (last > 0) {
                java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("HH:mm - dd/MM", java.util.Locale.getDefault());
                tvSettingsLastCheck.setText(sdf.format(new java.util.Date(last)));
            } else {
                tvSettingsLastCheck.setText(R.string.copy_activity_main_tv_settings_last_che_332d45e);
            }
        }
    }

    private void applyAppTheme(int themeMode) {
        int nightMode;
        switch (themeMode) {
            case PreferencesHelper.THEME_MODE_LIGHT:
                nightMode = AppCompatDelegate.MODE_NIGHT_NO;
                break;
            case PreferencesHelper.THEME_MODE_DARK:
                nightMode = AppCompatDelegate.MODE_NIGHT_YES;
                break;
            case PreferencesHelper.THEME_MODE_SYSTEM:
            default:
                nightMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
                break;
        }
        if (AppCompatDelegate.getDefaultNightMode() != nightMode) {
            AppCompatDelegate.setDefaultNightMode(nightMode);
        }
    }

    private void setupShizukuControls() {
        btnShizukuGrantAuto.setOnClickListener(v -> {
            if (!ShizukuHelper.isShizukuRunning()) {
                updateShizukuDisplay();
                return;
            }
            if (!ShizukuHelper.hasShizukuPermission()) {
                ShizukuHelper.requestShizukuPermission(this);
                return;
            }

            grantingSecureSettings = true;
            updateShizukuDisplay();
            ShizukuHelper.grantSecureSettings(this, (success, message) -> runOnUiThread(() -> {
                grantingSecureSettings = false;
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                refreshShizukuConnections();
            }));
        });
        btnShizukuOpen.setOnClickListener(v -> {
            if (ShizukuHelper.isShizukuInstalled(this)) ShizukuHelper.openShizukuApp(this);
            else ShizukuHelper.openShizukuDownload(this);
        });
    }

    private void updateShizukuDisplay() {
        if (tvShizukuStatus == null) return;
        boolean installed = ShizukuHelper.isShizukuInstalled(this);
        boolean running = ShizukuHelper.isShizukuRunning();
        boolean authorized = ShizukuHelper.hasShizukuPermission();
        boolean secure = authorized && SystemClockHelper.hasSecureSettingsPermission(this);

        int status;
        int statusColor;
        if (authorized) {
            status = secure ? R.string.shizuku_all_ready : R.string.shizuku_status_granted;
            statusColor = R.color.neon_green;
        } else if (running) {
            status = R.string.shizuku_status_running_no_perm;
            statusColor = R.color.neon_yellow;
        } else {
            status = installed ? R.string.shizuku_inactive_short : R.string.shizuku_not_installed;
            statusColor = R.color.text_secondary;
        }
        tvShizukuStatus.setText(status);
        tvShizukuStatus.setTextColor(ContextCompat.getColor(this, statusColor));

        btnShizukuGrantAuto.setVisibility(running && !secure ? View.VISIBLE : View.GONE);
        btnShizukuGrantAuto.setEnabled(!grantingSecureSettings);
        btnShizukuGrantAuto.setText(grantingSecureSettings ? R.string.copy_message_mainactivity_03b2957
                : authorized ? R.string.shizuku_grant_secure_btn : R.string.shizuku_grant_app_access);
        btnShizukuOpen.setText(installed ? R.string.btn_shizuku_open : R.string.shizuku_install_action);
    }

    private void syncNotificationMonitoring() {
        if (prefs.isNotifClockEnabled() || prefs.isLockscreenNotifEnabled() || prefs.isAlert80Enabled() || prefs.isAlert100Enabled()
                || prefs.isAlertTempEnabled() || prefs.isVoiceAlertMasterEnabled()
                || new app.cd.mitool.util.AlertAudioSettings(this).anyEnabled()) requestNotificationPermissionIfNeeded();
        NotificationClockService.sync(this);
    }

    private void startNotificationClockService() {
        requestNotificationPermissionIfNeeded();
        Intent intent = new Intent(this, NotificationClockService.class);
        intent.setAction(NotificationClockService.ACTION_START);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
    }

    private void stopNotificationClockService() {
        NotificationClockService.sync(this);

    }

    private void startFloatingClockService() {
        Intent intent = new Intent(this, FloatingClockService.class);
        intent.setAction(FloatingClockService.ACTION_RELOAD_SETTINGS);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
    }

    private void stopFloatingClockService() {
        Intent intent = new Intent(this, FloatingClockService.class);
        intent.setAction(FloatingClockService.ACTION_STOP);
        startService(intent);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIF_PERM) {
            if (refreshBatteryAlertPermissionState != null) refreshBatteryAlertPermissionState.run();
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED)
                NotificationClockService.sync(this);
            else Toast.makeText(this, R.string.charging_notif_permission_denied, Toast.LENGTH_LONG).show();
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(
                        this,
                        new String[]{Manifest.permission.POST_NOTIFICATIONS},
                        REQ_NOTIF_PERM
                    );
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_RINGTONE && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
            if (uri != null) {
                String title = RingtoneManager.getRingtone(this, uri).getTitle(this);
                prefs.setCustomAlertToneUri(uri.toString());
                prefs.setCustomAlertToneTitle(title);
                Toast.makeText(this, "Đã chọn âm báo: " + title, Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        onDestinationSelected(navigation.selected());
        refreshOpenSheets();
        registerBatteryMonitorReceiver();

        if (prefs != null && System.currentTimeMillis() - prefs.getLastUpdateCheckTime() > 30 * 60 * 1000L) {
            UpdateHelper.checkForUpdate(this, false);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        unregisterBatteryMonitorReceiver();
        if (battery != null) battery.show(false);
        BatteryHelper.stopPreviewTone();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (battery != null) battery.destroy();
        refreshBatteryAlertPermissionState = null;
        refreshDnsSheetState = null;
        refreshHzSheetState = null;
        notificationTools.destroy();
        gameTools.destroy();
        try {
            Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener);
            Shizuku.removeBinderReceivedListener(shizukuBinderReceivedListener);
            Shizuku.removeBinderDeadListener(shizukuBinderDeadListener);
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("active_tab_id", navigation.selected());
        outState.putInt("tool_category", catalog == null ? savedToolCategory : catalog.selectedCategory().ordinal());
        outState.putString("tool_query", catalog == null ? savedToolQuery : catalog.query());
        outState.putBoolean("device_details_expanded", overview.isDetailsExpanded());
        Bundle state = batteryState == null ? new Bundle() : batteryState;
        if (battery != null) battery.saveState(state);
        outState.putBundle("battery_state", state);
    }
}
