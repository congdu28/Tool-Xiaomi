package app.cd.mitool.ui;

import android.os.Build;
import android.util.Log;
import android.view.View;
import android.view.ViewStub;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;

import java.util.Locale;

import app.cd.mitool.R;
import app.cd.mitool.util.BatteryHelper;
import app.cd.mitool.util.DeviceInfoHelper;
import app.cd.mitool.util.ShizukuHelper;

public final class DeviceOverview {
    private final AppCompatActivity activity;
    private final ViewStub detailsStub;
    private final MaterialButton detailsButton;
    private View details;
    private String marketName = Build.MODEL;
    private String osVersion = DeviceInfoHelper.getAndroidVersionDisplay();
    private boolean detailsRequested;

    public DeviceOverview(AppCompatActivity activity, boolean detailsExpanded) {
        this.activity = activity;
        detailsStub = activity.findViewById(R.id.stub_device_details);
        detailsButton = activity.findViewById(R.id.btn_toggle_device_details);
        detailsButton.setOnClickListener(v -> {
            setDetailsExpanded(!isDetailsExpanded());
            if (isDetailsExpanded()) refresh();
        });

        text(R.id.tv_device_model_header, marketName);
        text(R.id.tv_device_os_header, osVersion);
        new Thread(() -> {
            try {
                String model = DeviceInfoHelper.getDeviceMarketName();
                String os = DeviceInfoHelper.getOsVersionDisplay();
                String android = DeviceInfoHelper.getAndroidVersionDisplay();
                String header = android.startsWith(os) ? android
                        : activity.getString(R.string.overview_device_os, os, android);
                activity.runOnUiThread(() -> {
                    if (!isActive()) return;
                    marketName = model;
                    osVersion = os;
                    text(R.id.tv_device_model_header, model);
                    text(R.id.tv_device_os_header, header);
                    if (details != null) renderIdentityDetails();
                });
            } catch (RuntimeException e) {
                Log.w("MiTool", "Cannot read device identity", e);
            }
        }, "mi-tool-device-identity").start();

        setDetailsExpanded(detailsExpanded);
        refreshShizuku();
    }

    public boolean isDetailsExpanded() {
        return details != null && details.getVisibility() == View.VISIBLE;
    }

    private void setDetailsExpanded(boolean expanded) {
        if (expanded && details == null) {
            details = detailsStub.inflate();
            renderIdentityDetails();
        }
        if (details != null) details.setVisibility(expanded ? View.VISIBLE : View.GONE);
        detailsButton.setText(expanded ? R.string.details_hide : R.string.details_show);
        if (expanded) requestHardwareDetails();
    }

    private void renderIdentityDetails() {
        text(R.id.tv_spec_model, marketName);
        text(R.id.tv_spec_os, osVersion);
    }

    public void refreshShizuku() {
        int status = R.string.shizuku_missing_short;
        if (ShizukuHelper.hasShizukuPermission()) {
            status = R.string.shizuku_ready_short;
        } else if (ShizukuHelper.isShizukuRunning()) {
            status = R.string.shizuku_pending_short;
        } else if (ShizukuHelper.isShizukuInstalled(activity)) {
            status = R.string.shizuku_inactive_short;
        }
        TextView shizuku = activity.findViewById(R.id.tv_device_shizuku_badge);
        if (shizuku != null) shizuku.setText(status);
    }

    public void refresh() {
        refreshBattery(BatteryHelper.getBatteryState(activity));
        DeviceInfoHelper.MemoryStats ram = DeviceInfoHelper.getRamStats(activity);
        text(R.id.tv_overview_memory, activity.getString(R.string.overview_percent, ram.percentUsed));
        if (!isDetailsExpanded()) return;

        DeviceInfoHelper.DisplayStats display = DeviceInfoHelper.getDisplayStats(activity);
        text(R.id.tv_spec_display_size, formatted(R.string.message_0f5b5fc30d, display.screenInches, display.aspectRatio));
        text(R.id.tv_spec_display_res, display.resolutionStandard);
        text(R.id.tv_spec_display_hz, activity.getString(R.string.overview_hz, display.refreshRate));
        text(R.id.tv_spec_display_dpi, activity.getString(R.string.overview_dpi, display.dpi));
        text(R.id.tv_spec_display_tech, display.displayTechnology);
        text(R.id.tv_spec_ram_text, formatted(R.string.message_57c7d8030e, ram.usedGb, ram.totalGb, ram.freeGb, ram.percentUsed));
        progress(R.id.pb_spec_ram, ram.percentUsed);

        DeviceInfoHelper.MemoryStats storage = DeviceInfoHelper.getInternalStorageStats();
        text(R.id.tv_spec_storage_text, formatted(R.string.message_746f383fc5, storage.usedGb, storage.totalGb));
        text(R.id.tv_spec_storage_sub, formatted(R.string.message_4921cf7858, storage.freeGb, storage.percentUsed));
        progress(R.id.pb_spec_storage, storage.percentUsed);

        BatteryHelper.BatteryCapacityData capacity = BatteryHelper.getBatteryCapacityData(activity);
        text(R.id.tv_spec_battery_capacity, capacity.designMah > 0
                ? activity.getString(R.string.overview_design_capacity, capacity.designMah)
                : activity.getString(R.string.overview_design_unavailable));
        text(R.id.tv_spec_battery_cycles, capacity.cycleCount >= 0
                ? activity.getString(R.string.overview_cycle_count, capacity.cycleCount)
                : activity.getString(R.string.copy_message_mainactivity_5c35654));
        text(R.id.tv_spec_battery_health, capacity.healthDescription);
    }

    public void refreshBattery(BatteryHelper.BatteryInfo battery) {
        String unknown = activity.getString(R.string.value_unknown);
        String percent = battery.hasLevel ? activity.getString(R.string.overview_percent, battery.level) : unknown;
        text(R.id.tv_overview_battery, percent);
        text(R.id.tv_overview_temperature, battery.hasTemperature
                ? formatted(R.string.message_5b83308024, battery.temperature) : unknown);
        if (!isDetailsExpanded()) return;
        String powerSource = battery.isPlugged ? battery.plugTypeName : activity.getString(R.string.battery_on_battery);
        text(R.id.tv_spec_battery_percent, activity.getString(R.string.overview_battery_detail, percent, powerSource));
        text(R.id.tv_spec_battery_temp_voltage, battery.hasTemperature && battery.voltageMv > 0
                ? formatted(R.string.message_30f6ffc400, battery.temperature, battery.voltageMv / 1000.0f) : unknown);
    }

    private void requestHardwareDetails() {
        if (detailsRequested) return;
        detailsRequested = true;
        new Thread(() -> {
            try {
                String vendor = DeviceInfoHelper.getCpuVendor();
                String cpu = DeviceInfoHelper.getCpuModel();
                String platform = DeviceInfoHelper.getCpuPlatform();
                String frequency = DeviceInfoHelper.getCpuFrequencySummary();
                DeviceInfoHelper.ZramStats zram = DeviceInfoHelper.getZramStats();
                activity.runOnUiThread(() -> {
                    if (!isActive()) return;
                    text(R.id.tv_spec_codename, DeviceInfoHelper.getDeviceCodename());
                    text(R.id.tv_spec_brand, Build.MANUFACTURER);
                    text(R.id.tv_spec_android, DeviceInfoHelper.getAndroidVersionDisplay());
                    text(R.id.tv_spec_security, DeviceInfoHelper.getSecurityPatch());
                    text(R.id.tv_spec_cpu_vendor, vendor);
                    text(R.id.tv_spec_cpu_model, cpu);
                    text(R.id.tv_spec_cpu_platform, platform);
                    text(R.id.tv_spec_cpu_cores, frequency);
                    text(R.id.tv_spec_cpu_arch, DeviceInfoHelper.getCpuArchitecture());
                    text(R.id.tv_spec_zram_text, zram.isEnabled && zram.totalGb > 0
                            ? formatted(R.string.message_20245d5ec1, zram.usedGb, zram.totalGb, zram.percentUsed)
                            : activity.getString(R.string.copy_message_mainactivity_48458e4));
                    progress(R.id.pb_spec_zram, zram.percentUsed);
                });
            } catch (RuntimeException e) {
                Log.w("MiTool", "Cannot read hardware details", e);
                activity.runOnUiThread(() -> detailsRequested = false);
            }
        }, "mi-tool-device-details").start();
    }

    private boolean isActive() {
        return !activity.isFinishing() && !activity.isDestroyed();
    }

    private void text(int id, CharSequence content) {
        TextView view = activity.findViewById(id);
        if (view != null) view.setText(content);
    }

    private void progress(int id, int value) {
        ProgressBar view = activity.findViewById(id);
        if (view != null) view.setProgress(value);
    }

    private String formatted(int id, Object... args) {
        return String.format(Locale.getDefault(), activity.getString(id), args);
    }
}
