package app.cd.mitool.ui;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.text.format.DateUtils;
import android.text.format.Formatter;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;

import app.cd.mitool.R;
import app.cd.mitool.util.UpdateHelper;
import app.cd.mitool.util.UpdateRelease;

public final class UpdateUi {
    private final Activity activity;
    private final View banner;
    private final TextView bannerTitle;
    private final String installed;
    private final BroadcastReceiver downloadReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (sheetRelease != null && UpdateHelper.handleDownloadComplete(context, sheetRelease, intent)) {
                renderDownload();
            }
        }
    };

    private TextView settingsStatus;
    private TextView lastCheck;
    private MaterialButton viewUpdate;
    private MaterialButton checkNow;
    private BottomSheetDialog sheet;
    private UpdateRelease sheetRelease;
    private UpdateHelper.CheckResult result;
    private boolean resumed;
    private boolean destroyed;
    private boolean manualChecking;
    private boolean foregroundChecking;
    private boolean openAfterCheck;
    private boolean openWhenResumed;
    private boolean watchingDownload;

    public UpdateUi(Activity activity) {
        this.activity = activity;
        String version = UpdateHelper.getCurrentVersion(activity);
        installed = version == null ? activity.getString(R.string.update_version_unknown) : version;
        banner = activity.findViewById(R.id.update_banner);
        bannerTitle = banner.findViewById(R.id.update_banner_title);
        banner.setOnClickListener(v -> showResult());
        result = UpdateHelper.cachedResult(activity);
        render();
    }

    public void bindSettings() {
        TextView current = activity.findViewById(R.id.tv_settings_current_version);
        current.setText(installed);
        settingsStatus = activity.findViewById(R.id.tv_settings_update_badge);
        lastCheck = activity.findViewById(R.id.tv_settings_last_check);
        viewUpdate = activity.findViewById(R.id.btn_settings_view_update);
        checkNow = activity.findViewById(R.id.btn_check_update_now);
        viewUpdate.setOnClickListener(v -> showResult());
        checkNow.setOnClickListener(v -> manualCheck());
        render();
    }

    public void openFromNotification() {
        result = UpdateHelper.cachedResult(activity);
        render();
        if (result.available() != null) {
            requestResult();
        } else {
            openAfterCheck = true;
            if (resumed) foregroundCheck();
        }
    }

    public void onResume() {
        resumed = true;
        result = UpdateHelper.cachedResult(activity);
        render();
        if (openWhenResumed) requestResult();
        if (sheetRelease != null) {
            watchDownload(true);
            renderDownload();
        }
        foregroundCheck();
    }

    private void foregroundCheck() {
        if (manualChecking || foregroundChecking) return;
        foregroundChecking = true;
        UpdateHelper.check(activity, UpdateHelper.Check.FOREGROUND, checked -> {
            if (destroyed) return;
            foregroundChecking = false;
            result = checked;
            render();
            if (openAfterCheck && !manualChecking) {
                openAfterCheck = false;
                requestResult();
            }
        });
    }

    public void onPause() {
        resumed = false;
        watchDownload(false);
    }

    public void destroy() {
        destroyed = true;
        watchDownload(false);
        if (sheet != null) sheet.dismiss();
    }

    private void manualCheck() {
        if (manualChecking) return;
        manualChecking = true;
        render();
        UpdateHelper.check(activity, UpdateHelper.Check.MANUAL, checked -> {
            if (destroyed) return;
            manualChecking = false;
            openAfterCheck = false;
            result = checked;
            render();
            requestResult();
        });
    }

    private void requestResult() {
        openWhenResumed = !resumed;
        if (resumed) showResult();
    }

    private void render() {
        UpdateRelease available = result.available();
        if (available != null) bannerTitle.setText(activity.getString(R.string.update_banner_title, available.tag()));
        banner.setVisibility(available == null ? View.GONE : View.VISIBLE);
        if (settingsStatus == null) return;

        if (available != null) {
            settingsStatus.setText(activity.getString(R.string.update_status_available, available.tag()));
        } else {
            int status = result.failed() ? R.string.update_status_failed
                    : result.checkedAt() > 0 ? R.string.update_status_current : R.string.update_status_unknown;
            settingsStatus.setText(status);
        }
        settingsStatus.setTextColor(ContextCompat.getColor(activity,
                available != null ? R.color.mi_orange : R.color.text_secondary));

        lastCheck.setVisibility(result.checkedAt() > 0 ? View.VISIBLE : View.GONE);
        if (result.checkedAt() > 0) {
            String time = DateUtils.formatDateTime(activity, result.checkedAt(),
                    DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_NUMERIC_DATE);
            lastCheck.setText(activity.getString(R.string.update_checked_at, time));
        }
        viewUpdate.setVisibility(available == null ? View.GONE : View.VISIBLE);
        checkNow.setEnabled(!manualChecking);
        checkNow.setText(manualChecking ? R.string.update_status_checking : R.string.update_check_now);
    }

    private void showResult() {
        if (!resumed || destroyed || activity.isFinishing()) return;
        watchDownload(false);
        if (sheet != null) sheet.dismiss();
        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        dialog.setContentView(R.layout.bottom_sheet_update);
        sheet = dialog;
        sheetRelease = result.available();
        ((TextView) dialog.findViewById(R.id.bs_update_current_ver)).setText(installed);
        MaterialButton action = dialog.findViewById(R.id.bs_update_btn_action);
        MaterialButton dismiss = dialog.findViewById(R.id.bs_update_btn_dismiss);
        TextView title = dialog.findViewById(R.id.bs_update_title);
        TextView notes = dialog.findViewById(R.id.bs_update_changelog);
        View changesHeading = dialog.findViewById(R.id.bs_update_changes_heading);
        ViewCompat.setAccessibilityHeading(title, true);
        ViewCompat.setAccessibilityHeading(changesHeading, true);

        if (sheetRelease != null) {
            title.setText(R.string.update_title_available);
            ((TextView) dialog.findViewById(R.id.bs_update_new_ver)).setText(sheetRelease.tag());
            notes.setText(sheetRelease.notes().isEmpty() ? activity.getString(R.string.update_no_notes) : sheetRelease.notes());
            dismiss.setOnClickListener(v -> dialog.dismiss());
            action.setOnClickListener(v -> performDownloadAction());
        } else {
            boolean failed = result.failed() || result.checkedAt() == 0;
            title.setText(failed ? R.string.update_title_failed : R.string.update_title_current);
            dialog.findViewById(R.id.bs_update_arrow).setVisibility(View.GONE);
            dialog.findViewById(R.id.bs_update_new_version).setVisibility(View.GONE);
            changesHeading.setVisibility(View.GONE);
            notes.setVisibility(failed ? View.VISIBLE : View.GONE);
            notes.setText(R.string.update_failed_detail);
            dismiss.setVisibility(failed ? View.VISIBLE : View.GONE);
            dismiss.setText(R.string.action_close);
            dismiss.setOnClickListener(v -> dialog.dismiss());
            action.setText(failed ? R.string.update_try_again : R.string.action_close);
            action.setOnClickListener(v -> {
                dialog.dismiss();
                if (failed) manualCheck();
            });
        }
        dialog.setOnDismissListener(ignored -> {
            if (sheet != dialog) return;
            watchDownload(false);
            sheet = null;
            sheetRelease = null;
        });
        SheetUi.configure(dialog);
        dialog.show();
        if (sheetRelease != null) {
            watchDownload(true);
            renderDownload();
        }
    }

    private void watchDownload(boolean watch) {
        if (watch == watchingDownload) return;
        if (watch) {
            ContextCompat.registerReceiver(activity, downloadReceiver,
                    new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), ContextCompat.RECEIVER_EXPORTED);
        } else {
            activity.unregisterReceiver(downloadReceiver);
        }
        watchingDownload = watch;
    }

    private void renderDownload() {
        MaterialButton action = sheet.findViewById(R.id.bs_update_btn_action);
        TextView status = sheet.findViewById(R.id.bs_update_download_status);
        UpdateHelper.Download state = UpdateHelper.downloadState(activity, sheetRelease);
        action.setEnabled(state != UpdateHelper.Download.ACTIVE);
        int feedback = 0;
        if (!sheetRelease.hasApk()) {
            action.setText(R.string.update_open_release);
            feedback = R.string.update_download_detail;
        } else {
            switch (state) {
                case NONE -> action.setText(activity.getString(R.string.update_download,
                        Formatter.formatShortFileSize(activity, sheetRelease.apkBytes())));
                case ACTIVE -> action.setText(R.string.update_download_in_progress);
                case READY -> {
                    action.setText(R.string.update_install);
                    feedback = R.string.update_download_ready;
                }
                case FAILED -> {
                    action.setText(R.string.update_download_retry);
                    feedback = R.string.update_download_failed;
                }
            }
        }
        status.setVisibility(feedback == 0 ? View.GONE : View.VISIBLE);
        if (feedback != 0) status.setText(feedback);
    }

    private void performDownloadAction() {
        if (!sheetRelease.hasApk()) {
            try {
                activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(sheetRelease.releaseUrl())));
            } catch (RuntimeException e) {
                toast(R.string.update_open_release_failed);
            }
            return;
        }
        if (UpdateHelper.downloadState(activity, sheetRelease) == UpdateHelper.Download.READY) {
            try {
                if (UpdateHelper.requestInstallPermission(activity)) toast(R.string.update_install_permission);
                else UpdateHelper.installDownload(activity, sheetRelease);
            } catch (RuntimeException e) {
                toast(R.string.update_install_failed);
            }
        } else {
            try {
                UpdateHelper.startDownload(activity, sheetRelease);
            } catch (RuntimeException e) {
                toast(R.string.update_download_failed);
            }
        }
        renderDownload();
    }

    private void toast(int message) {
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
    }
}
