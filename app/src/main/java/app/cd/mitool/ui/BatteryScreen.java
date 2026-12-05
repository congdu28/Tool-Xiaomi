package app.cd.mitool.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewStub;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;
import java.util.Locale;

import app.cd.mitool.R;
import app.cd.mitool.util.BatteryHelper;
import app.cd.mitool.util.BatteryHistoryHelper;
import app.cd.mitool.util.BatteryUsageHelper;
import app.cd.mitool.util.ChargingTesterHelper;
import app.cd.mitool.util.PreferencesHelper;
import app.cd.mitool.util.ShizukuHelper;
import app.cd.mitool.util.SotHelper;
import app.cd.mitool.util.XiaomiHelper;
import app.cd.mitool.view.BatteryDrainChartView;
import app.cd.mitool.widget.SotAppWidgetProvider;

public final class BatteryScreen {
    private static final long LIVE_REFRESH_MS = 10_000;
    private static final long USAGE_REFRESH_MS = 15_000;
    private static final long HISTORY_REFRESH_MS = 60_000;

    private final AppCompatActivity activity;
    private final PreferencesHelper prefs;
    private final Runnable openWidgetSettings;
    private final MaterialButtonToggleGroup sections;
    private final View now;
    private final ViewStub usageStub;
    private View usage;
    private final NestedScrollView scroll;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean showing;
    private boolean ownsCableTest;
    private long lastHistoryRefresh = -HISTORY_REFRESH_MS;

    private final Runnable refreshTick = new Runnable() {
        @Override public void run() {
            if (!showing) return;
            refreshVisible();
            handler.postDelayed(this, showingUsage() ? USAGE_REFRESH_MS : LIVE_REFRESH_MS);
        }
    };

    // Tab 3: Battery Monitoring Views
    private TextView tvBatteryPercent;
    private TextView tvBatteryPlugType;
    private TextView tvChargeEta;
    private TextView tvBatteryPower;
    private TextView tvBatteryTemp;
    private TextView tvBatteryVoltage;
    private TextView tvBatteryDesignCapacity;
    private TextView tvBatteryActualCapacity;
    private TextView tvBatteryCycleCount;
    private MaterialButton btnOpenBatterySecretInfo;

    // Charging Tester & Protocol Views
    private TextView tvChargingProtocolBadge;
    private TextView tvChargingCurrentLabel;
    private TextView tvChargingCurrentVal;
    private MaterialButton btnTestCable;
    private ProgressBar pbCableTest;
    private LinearLayout layoutCableTestResult;
    private TextView tvCableRatingStars;
    private TextView tvCableRatingDesc;
    private TextView tvCableRatingMetrics;

    // SOT & Battery Drain Monitor Views
    private TextView tvSotDuration;
    private TextView tvSotTotalUsed;
    private TextView tvSotUnplugInfo;
    private TextView tvSotEstimateScreenOn;
    private TextView tvSotEstimateMixed;
    private TextView tvSotDrainRate;
    private BatteryDrainChartView chartBatteryDrain;
    private TextView tvDrainChartSummary;
    private MaterialButton btnResetSot;
    private MaterialButton btnRefreshDrainApps;
    private View layoutDrainPermNeeded;
    private MaterialButton btnDrainGrantShizuku;
    private MaterialButton btnDrainOpenSettings;
    private LinearLayout layoutDrainAppsContainer;
    private TextView tvDrainAppsEmpty;
    private TextView tvDrainAppsSubtitle;
    private int currentDrainFilter = BatteryUsageHelper.FILTER_SINCE_UNPLUG;


    public BatteryScreen(AppCompatActivity activity, Bundle state, Runnable openWidgetSettings,
                         Runnable openBatteryAlerts) {
        this.activity = activity;
        sections = activity.findViewById(R.id.battery_sections);
        now = activity.findViewById(R.id.layout_battery_now);
        usageStub = activity.findViewById(R.id.stub_battery_usage);
        scroll = activity.findViewById(R.id.battery_section_scroll);
        prefs = new PreferencesHelper(activity);
        this.openWidgetSettings = openWidgetSettings;
        bindCurrentBatteryViews();
        setupCurrentBatteryControls();
        int section = R.id.battery_section_now;
        if (state != null) {
            currentDrainFilter = state.getInt("battery_drain_filter", BatteryUsageHelper.FILTER_SINCE_UNPLUG);
            section = state.getInt("battery_section", section);
        }
        sections.check(section);
        showSelectedSection(false);
        sections.addOnButtonCheckedListener((group, id, checked) -> {
            if (checked) showSelectedSection(true);
        });
        activity.findViewById(R.id.btn_battery_alert_settings).setOnClickListener(v -> openBatteryAlerts.run());
    }

    private void bindCurrentBatteryViews() {
        // Battery Views
        tvBatteryPercent = activity.findViewById(R.id.tv_battery_percent);
        tvBatteryPlugType = activity.findViewById(R.id.tv_battery_plug_type);
        tvChargeEta = activity.findViewById(R.id.tv_charge_eta);
        tvBatteryPower = activity.findViewById(R.id.tv_battery_power);
        tvBatteryTemp = activity.findViewById(R.id.tv_battery_temp);
        tvBatteryVoltage = activity.findViewById(R.id.tv_battery_voltage);
        tvBatteryDesignCapacity = activity.findViewById(R.id.tv_battery_design_capacity);
        tvBatteryActualCapacity = activity.findViewById(R.id.tv_battery_actual_capacity);
        tvBatteryCycleCount = activity.findViewById(R.id.tv_battery_cycle_count);
        btnOpenBatterySecretInfo = activity.findViewById(R.id.btn_open_battery_secret_info);

        // Charging Tester & Protocol Views
        tvChargingProtocolBadge = activity.findViewById(R.id.tv_charging_protocol_badge);
        tvChargingCurrentLabel = activity.findViewById(R.id.tv_charging_current_label);
        tvChargingCurrentVal = activity.findViewById(R.id.tv_charging_current_val);
        btnTestCable = activity.findViewById(R.id.btn_test_cable);
        pbCableTest = activity.findViewById(R.id.pb_cable_test);
        layoutCableTestResult = activity.findViewById(R.id.layout_cable_test_result);
        tvCableRatingStars = activity.findViewById(R.id.tv_cable_rating_stars);
        tvCableRatingDesc = activity.findViewById(R.id.tv_cable_rating_desc);
        tvCableRatingMetrics = activity.findViewById(R.id.tv_cable_rating_metrics);

    }

    private void bindUsageViews() {
        tvSotDuration = activity.findViewById(R.id.tv_sot_duration);
        tvSotTotalUsed = activity.findViewById(R.id.tv_sot_total_used);
        tvSotUnplugInfo = activity.findViewById(R.id.tv_sot_unplug_info);
        tvSotEstimateScreenOn = activity.findViewById(R.id.tv_sot_estimate_screen_on);
        tvSotEstimateMixed = activity.findViewById(R.id.tv_sot_estimate_mixed);
        tvSotDrainRate = activity.findViewById(R.id.tv_sot_drain_rate);
        chartBatteryDrain = activity.findViewById(R.id.chart_battery_drain);
        tvDrainChartSummary = activity.findViewById(R.id.tv_drain_chart_summary);
        btnResetSot = activity.findViewById(R.id.btn_reset_sot);
        btnRefreshDrainApps = activity.findViewById(R.id.btn_refresh_drain_apps);
        layoutDrainPermNeeded = activity.findViewById(R.id.layout_drain_perm_needed);
        btnDrainGrantShizuku = activity.findViewById(R.id.btn_drain_grant_shizuku);
        btnDrainOpenSettings = activity.findViewById(R.id.btn_drain_open_settings);
        layoutDrainAppsContainer = activity.findViewById(R.id.layout_drain_apps_container);
        tvDrainAppsEmpty = activity.findViewById(R.id.tv_drain_apps_empty);
        tvDrainAppsSubtitle = activity.findViewById(R.id.tv_drain_apps_subtitle);
    }

    public void saveState(Bundle state) {
        state.putInt("battery_section", sections.getCheckedButtonId());
        state.putInt("battery_drain_filter", currentDrainFilter);
    }

    public void openCurrentBattery() {
        sections.check(R.id.battery_section_now);
    }

    public void openUsage() {
        sections.check(R.id.battery_section_usage);
    }

    private boolean showingUsage() {
        return sections.getCheckedButtonId() == R.id.battery_section_usage;
    }

    private void showSelectedSection(boolean resetScroll) {
        boolean useUsage = showingUsage();
        now.setVisibility(useUsage ? View.GONE : View.VISIBLE);
        if (useUsage && usage == null) {
            usage = usageStub.inflate();
            bindUsageViews();
            setupUsageControls();
        }
        if (usage != null) usage.setVisibility(useUsage ? View.VISIBLE : View.GONE);
        if (resetScroll) scroll.scrollTo(0, 0);
        if (useUsage) cancelCableTest();
        if (showing) show(true);
    }

    public void show(boolean show) {
        showing = show;
        handler.removeCallbacks(refreshTick);
        if (!show) {
            cancelCableTest();
            return;
        }
        if (showingUsage()) loadBatteryDrainApps();
        refreshTick.run();
    }

    private void refreshVisible() {
        if (showingUsage()) updateSotView();
        else if (!ownsCableTest) updateBatteryDisplay();
    }

    public void destroy() {
        show(false);
    }

    private void setupCurrentBatteryControls() {
        btnOpenBatterySecretInfo.setOnClickListener(v -> new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.battery_diagnostics_title)
                .setItems(new CharSequence[]{activity.getString(R.string.battery_diagnostics_cit),
                        activity.getString(R.string.battery_diagnostics_system)}, (dialog, item) -> {
                    if (item == 0) XiaomiHelper.openCITHardwareTest(activity);
                    else XiaomiHelper.openHiddenBatteryInfo(activity);
                })
                .setNegativeButton(R.string.action_close, null)
                .show());
        btnTestCable.setOnClickListener(v -> toggleCableTest());
    }

    private void setupUsageControls() {
        btnResetSot.setOnClickListener(v -> new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.battery_reset_session_title)
                .setMessage(R.string.battery_reset_session_body)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.battery_reset_session_action, (dialog, item) -> {
                    SotHelper.resetSot(activity, BatteryHelper.getBatteryPercentage(activity));
                    updateSotView();
                    loadBatteryDrainApps();
                    SotAppWidgetProvider.updateAllWidgets(activity);
                    Toast.makeText(activity, R.string.message_708508bfdb, Toast.LENGTH_SHORT).show();
                })
                .show());
        activity.findViewById(R.id.btn_customize_sot_widget).setOnClickListener(v -> openWidgetSettings.run());
        btnRefreshDrainApps.setOnClickListener(v -> {
            lastHistoryRefresh = -HISTORY_REFRESH_MS;
            updateSotView();
            loadBatteryDrainApps();
        });

        MaterialButtonToggleGroup drainFilters = activity.findViewById(R.id.battery_drain_filter);
        drainFilters.check(currentDrainFilter == BatteryUsageHelper.FILTER_TODAY
                ? R.id.btn_drain_filter_today : R.id.btn_drain_filter_unplug);
        drainFilters.addOnButtonCheckedListener((group, id, checked) -> {
            if (!checked) return;
            currentDrainFilter = id == R.id.btn_drain_filter_today
                    ? BatteryUsageHelper.FILTER_TODAY : BatteryUsageHelper.FILTER_SINCE_UNPLUG;
            loadBatteryDrainApps();
        });
        btnDrainGrantShizuku.setOnClickListener(v -> {
            if (!ShizukuHelper.hasShizukuPermission()) {
                Toast.makeText(activity, R.string.message_088de068d9, Toast.LENGTH_SHORT).show();
                ShizukuHelper.requestShizukuPermission(activity);
                return;
            }
            ShizukuHelper.grantUsageStats(activity, (success, message) -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
                if (success && showing && showingUsage()) {
                    updateSotView();
                    loadBatteryDrainApps();
                }
            });
        });
        btnDrainOpenSettings.setOnClickListener(v -> BatteryUsageHelper.openUsageAccessSettings(activity));
    }

    private void toggleCableTest() {
        if (ownsCableTest) {
            cancelCableTest();
            return;
        }

        ownsCableTest = true;
        btnTestCable.setText(R.string.battery_cable_cancel);
        pbCableTest.setVisibility(View.VISIBLE);
        pbCableTest.setProgress(0);
        layoutCableTestResult.setVisibility(View.GONE);

        ChargingTesterHelper.startCableTest(activity.getApplicationContext(), new ChargingTesterHelper.CableTestListener() {
            @Override public void onProgress(int sample, int total, BatteryHelper.BatteryInfo live) {
                pbCableTest.setMax(total);
                pbCableTest.setProgress(sample);
                btnTestCable.setText(activity.getString(R.string.battery_cable_progress, sample, total));
                renderChargingState(live);
            }

            @Override public void onComplete(ChargingTesterHelper.CableTestResult result) {
                finishCableTest(R.string.battery_cable_repeat);
                layoutCableTestResult.setVisibility(View.VISIBLE);
                tvCableRatingStars.setText(R.string.battery_cable_result);
                tvCableRatingDesc.setText(R.string.battery_cable_result_desc);
                tvCableRatingMetrics.setText(activity.getString(R.string.battery_cable_result_metrics, result.maxCurrentMa(),
                        result.avgCurrentMa(), result.stabilityPercent(), result.avgPowerW()));
            }

            @Override public void onError(String message) {
                finishCableTest(R.string.battery_cable_start);
                Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void finishCableTest(int buttonText) {
        ownsCableTest = false;
        btnTestCable.setText(buttonText);
        pbCableTest.setVisibility(View.GONE);
    }

    private void cancelCableTest() {
        if (!ownsCableTest) return;
        ChargingTesterHelper.stopCableTest();
        finishCableTest(R.string.battery_cable_start);
    }

    private void updateSotView() {
        if (tvSotDuration == null) return;
        BatteryHelper.BatteryInfo state = BatteryHelper.getBatteryState(activity);
        long sotMillis = SotHelper.getScreenOnTimeMillis(activity);
        tvSotDuration.setText(SotHelper.formatDuration(sotMillis));

        if (tvSotTotalUsed != null) {
            long lastUnplug = prefs.getSotLastUnplugTime();
            long now = System.currentTimeMillis();
            if (lastUnplug <= 0 || lastUnplug > now) {
                tvSotTotalUsed.setText(R.string.copy_message_mainactivity_2449dca);
            } else {
                long diff = now - lastUnplug;
                if (diff < 60000L) {
                    tvSotTotalUsed.setText(R.string.copy_message_mainactivity_86480bc);
                } else if (diff > 7 * 86400000L) {
                    tvSotTotalUsed.setText(R.string.copy_message_mainactivity_8b189ff);
                } else {
                    tvSotTotalUsed.setText(SotHelper.formatDuration(diff));
                }
            }
        }

        if (tvSotUnplugInfo != null) {
            tvSotUnplugInfo.setText(SotHelper.getUnplugSummary(activity, state.level));
        }

        // Update Battery Estimator (On-screen & Mixed duration)
        SotHelper.BatteryEstimate estimate = SotHelper.getBatteryEstimate(activity, state, sotMillis);
        if (tvSotEstimateScreenOn != null) {
            tvSotEstimateScreenOn.setText(estimate.formattedSot);
        }
        if (tvSotEstimateMixed != null) {
            tvSotEstimateMixed.setText(estimate.formattedMixed);
        }
        if (tvSotDrainRate != null) {
            tvSotDrainRate.setText(estimate.formattedRate);
        }

        long now = SystemClock.elapsedRealtime();
        if (now - lastHistoryRefresh >= HISTORY_REFRESH_MS) {
            lastHistoryRefresh = now;
            updateDrainChart(state);
        }
    }

    private void updateDrainChart(BatteryHelper.BatteryInfo state) {
        if (chartBatteryDrain == null) return;
        List<BatteryHistoryHelper.BatteryPoint> history = BatteryHistoryHelper.getHistory(activity, state);
        chartBatteryDrain.setData(history);

        if (tvDrainChartSummary != null) {
            BatteryHistoryHelper.DrainAnalysis analysis = BatteryHistoryHelper.analyzeDrain(history);
            tvDrainChartSummary.setText(analysis.summary);
            if (analysis.hasAbnormalDrain) {
                tvDrainChartSummary.setTextColor(ContextCompat.getColor(activity, R.color.neon_red));
            } else {
                tvDrainChartSummary.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary));
            }
        }
    }

    private boolean drainQueryRunning;
    private boolean drainRefreshQueued;

    private void loadBatteryDrainApps() {
        if (!showing || !showingUsage()) return;
        if (drainQueryRunning) {
            drainRefreshQueued = true;
            return;
        }
        drainRefreshQueued = false;

        if (tvDrainAppsSubtitle != null) {
            if (currentDrainFilter == BatteryUsageHelper.FILTER_SINCE_UNPLUG) {
                tvDrainAppsSubtitle.setText(R.string.copy_message_mainactivity_e8e4966);
            } else {
                tvDrainAppsSubtitle.setText(R.string.copy_message_mainactivity_cc32f60);
            }
        }

        boolean hasPerm = BatteryUsageHelper.hasUsageAccessPermission(activity);
        if (!hasPerm) {
            if (layoutDrainPermNeeded != null) layoutDrainPermNeeded.setVisibility(View.VISIBLE);
            layoutDrainAppsContainer.removeAllViews();
            if (tvDrainAppsEmpty != null) tvDrainAppsEmpty.setVisibility(View.GONE);
            return;
        }

        if (layoutDrainPermNeeded != null) layoutDrainPermNeeded.setVisibility(View.GONE);
        layoutDrainAppsContainer.removeAllViews();
        if (tvDrainAppsEmpty != null) {
            tvDrainAppsEmpty.setVisibility(View.VISIBLE);
            tvDrainAppsEmpty.setText(R.string.copy_message_mainactivity_71d83d4);
        }

        drainQueryRunning = true;
        final int filter = currentDrainFilter;
        Context app = activity.getApplicationContext();
        new Thread(() -> {
            List<BatteryUsageHelper.AppDrainItem> items = BatteryUsageHelper.getDrainApps(app, filter, 12);
            activity.runOnUiThread(() -> {
                drainQueryRunning = false;
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (!showing || !showingUsage()) return;
                if (drainRefreshQueued || filter != currentDrainFilter || !BatteryUsageHelper.hasUsageAccessPermission(activity)) {
                    loadBatteryDrainApps();
                    return;
                }
                renderDrainAppsList(items);
            });
        }).start();
    }

    private void renderDrainAppsList(List<BatteryUsageHelper.AppDrainItem> items) {
        if (layoutDrainAppsContainer == null) return;
        layoutDrainAppsContainer.removeAllViews();

        if (items == null || items.isEmpty()) {
            if (tvDrainAppsEmpty != null) {
                tvDrainAppsEmpty.setVisibility(View.VISIBLE);
                tvDrainAppsEmpty.setText(R.string.copy_message_mainactivity_1212da6);
            }
            return;
        }

        if (tvDrainAppsEmpty != null) {
            tvDrainAppsEmpty.setVisibility(View.GONE);
        }

        LayoutInflater inflater = LayoutInflater.from(activity);

        for (int i = 0; i < items.size(); i++) {
            final BatteryUsageHelper.AppDrainItem item = items.get(i);
            View itemView = inflater.inflate(R.layout.item_battery_drain_app, layoutDrainAppsContainer, false);

            TextView tvRank = itemView.findViewById(R.id.item_tv_rank);
            ImageView ivIcon = itemView.findViewById(R.id.item_iv_icon);
            TextView tvName = itemView.findViewById(R.id.item_tv_name);
            TextView tvDuration = itemView.findViewById(R.id.item_tv_duration);
            TextView tvPercentage = itemView.findViewById(R.id.item_tv_percentage);
            TextView tvEstBattery = itemView.findViewById(R.id.item_tv_est_battery);
            ProgressBar pbProgress = itemView.findViewById(R.id.item_pb_progress);
            MaterialButton btnStop = itemView.findViewById(R.id.item_btn_stop);

            if (tvRank != null) tvRank.setText(Integer.toString(item.rank));

            // App Icon
            if (ivIcon != null) {
                if (item.icon != null) {
                    ivIcon.setImageDrawable(item.icon);
                } else {
                    ivIcon.setImageResource(R.drawable.ic_app_icon);
                }
            }

            // App info
            if (tvName != null) tvName.setText(item.appName);
            if (tvDuration != null) tvDuration.setText(item.formattedTime);
            if (tvPercentage != null) tvPercentage.setText(activity.getString(R.string.battery_app_time_share, item.percentage));
            if (tvEstBattery != null) {
                tvEstBattery.setText(R.string.copy_message_mainactivity_e0fc835);
            }

            // Progress bar
            if (pbProgress != null) {
                pbProgress.setMax(100);
                pbProgress.setProgress(item.percentage);
                int tintRes = item.percentage > 25 ? R.color.mi_orange : R.color.neon_cyan;
                pbProgress.setProgressTintList(ColorStateList.valueOf(ContextCompat.getColor(activity, tintRes)));
            }

            // Stop button (Compact close icon button)
            if (btnStop != null) {
                btnStop.setOnClickListener(v -> new MaterialAlertDialogBuilder(activity)
                        .setTitle(activity.getString(R.string.battery_stop_app_title, item.appName))
                        .setMessage(R.string.battery_stop_app_body)
                        .setNegativeButton(R.string.action_cancel, null)
                        .setPositiveButton(R.string.battery_stop_app_action, (dialog, which) -> {
                            btnStop.setEnabled(false);
                            BatteryUsageHelper.forceStopApp(activity, item.packageName, (success, msg) -> {
                                if (activity.isFinishing() || activity.isDestroyed()) return;
                                Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show();
                                btnStop.setEnabled(!success);
                                if (success) {
                                    btnStop.setIconResource(R.drawable.ic_check_circle);
                                    btnStop.setIconTint(ColorStateList.valueOf(ContextCompat.getColor(activity, R.color.neon_green)));
                                }
                            });
                        })
                        .show());
            }

            layoutDrainAppsContainer.addView(itemView);
        }
    }

    private void updateBatteryDisplay() {
        BatteryHelper.BatteryInfo info = BatteryHelper.getBatteryInfo(activity);
        String unknown = activity.getString(R.string.value_unknown);
        tvBatteryPercent.setText(info.hasLevel ? activity.getString(R.string.overview_percent, info.level) : unknown);
        tvBatteryTemp.setText(info.hasTemperature ? formatted(R.string.message_5b83308024, info.temperature) : unknown);
        tvBatteryVoltage.setText(info.voltageMv > 0 ? formatted(R.string.message_bb89f8fc80, info.voltageMv / 1000f) : unknown);
        tvBatteryPlugType.setText(info.isPlugged ? info.plugTypeName : activity.getString(R.string.battery_on_battery));
        activity.findViewById(R.id.layout_battery_eta).setVisibility(info.isPlugged ? View.VISIBLE : View.GONE);
        tvChargeEta.setText(info.isFull ? activity.getString(R.string.battery_fully_charged) : info.formattedEta);

        if (info.powerWatt > 0 && (info.isCharging || !info.isPlugged)) {
            tvBatteryPower.setText(formatted(R.string.message_c640b6bc35, info.isCharging ? "+" : "−", info.powerWatt));
        } else {
            tvBatteryPower.setText(unknown);
        }
        tvBatteryPower.setTextColor(ContextCompat.getColor(activity, info.isCharging ? R.color.neon_green : R.color.text_primary));
        if (!ownsCableTest) renderChargingState(info);

        BatteryHelper.BatteryCapacityData capacity = BatteryHelper.getBatteryCapacityData(activity);
        tvBatteryDesignCapacity.setText(capacity.designMah > 0
                ? activity.getString(R.string.battery_capacity_mah, capacity.designMah) : unknown);
        tvBatteryActualCapacity.setText(capacity.actualMah > 0
                ? activity.getString(R.string.battery_capacity_mah, capacity.actualMah) : unknown);
        tvBatteryCycleCount.setText(capacity.cycleCount >= 0
                ? Integer.toString(capacity.cycleCount) : unknown);
    }

    private void renderChargingState(BatteryHelper.BatteryInfo state) {
        tvChargingProtocolBadge.setText(R.string.battery_measurement_label);
        tvChargingCurrentLabel.setText(state.isCharging ? R.string.battery_current_charge
                : state.isPlugged ? R.string.battery_current_neutral : R.string.battery_current_discharge);
        boolean hasCurrent = state.currentMa > 0 && (state.isCharging || !state.isPlugged);
        tvChargingCurrentVal.setText(hasCurrent
                ? activity.getString(R.string.battery_current_ma, state.currentMa)
                : activity.getString(R.string.value_unknown));
        tvChargingCurrentVal.setTextColor(ContextCompat.getColor(activity, hasCurrent ? R.color.text_primary : R.color.text_muted));
    }

    private String formatted(int id, Object... values) {
        return String.format(Locale.getDefault(), activity.getString(id), values);
    }
}
