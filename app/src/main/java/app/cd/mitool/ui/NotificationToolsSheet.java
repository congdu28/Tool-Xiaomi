package app.cd.mitool.ui;

import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import app.cd.mitool.util.NotificationFixHelper;
import app.cd.mitool.util.ShizukuHelper;
import rikka.shizuku.Shizuku;
import app.cd.mitool.R;

public final class NotificationToolsSheet {
    private final AppCompatActivity activity;
    private final Runnable onChange;
    private Runnable refreshState;

    public NotificationToolsSheet(AppCompatActivity activity, Runnable onChange) {
        this.activity = activity;
        this.onChange = onChange;
    }

    public void refresh() {
        if (refreshState != null) refreshState.run();
    }

    public void destroy() {
        refreshState = null;
    }

    public void show() {
        BottomSheetDialog bs = new BottomSheetDialog(activity);
        View view = LayoutInflater.from(activity).inflate(R.layout.bottom_sheet_notif_fix, null);
        bs.setContentView(view);
        SheetUi.configure(bs);
        SheetUi.bindExpandableSection(view.findViewById(R.id.btn_notif_manual),
                view.findViewById(R.id.layout_notif_manual), R.string.notif_manual_show, R.string.notif_manual_hide);

        ImageView ivShizukuIcon = view.findViewById(R.id.bs_iv_notif_shizuku_icon);
        TextView tvShizukuStatus = view.findViewById(R.id.bs_tv_notif_shizuku_status);
        TextView tvShizukuDesc = view.findViewById(R.id.bs_tv_notif_shizuku_desc);
        MaterialButton btnGrantShizuku = view.findViewById(R.id.bs_btn_grant_shizuku);
        MaterialButton btnBatchFix = view.findViewById(R.id.bs_btn_batch_fix);
        MaterialButton btnOpenAutostart = view.findViewById(R.id.bs_btn_open_autostart);
        MaterialButton btnOpenPowerKeeper = view.findViewById(R.id.bs_btn_open_powerkeeper);
        MaterialButton btnOpenFcmDiag = view.findViewById(R.id.bs_btn_open_fcm_diag);
        TextView tvSelectedCount = view.findViewById(R.id.bs_tv_notif_selected_count);
        TextView tvSelectAll = view.findViewById(R.id.bs_tv_select_all);
        EditText etSearch = view.findViewById(R.id.bs_et_search_apps);
        ImageView ivClearSearch = view.findViewById(R.id.bs_iv_clear_search);
        TextView chipFilterAll = view.findViewById(R.id.bs_chip_filter_all);
        TextView chipFilterRecommended = view.findViewById(R.id.bs_chip_filter_recommended);
        TextView chipFilterSelected = view.findViewById(R.id.bs_chip_filter_selected);
        TextView chipFilterUnoptimized = view.findViewById(R.id.bs_chip_filter_unoptimized);
        ProgressBar pbLoading = view.findViewById(R.id.bs_pb_loading_apps);
        LinearLayout layoutApps = view.findViewById(R.id.bs_layout_notif_apps);
        TextView tvEmpty = view.findViewById(R.id.bs_tv_notif_empty);

        Runnable updatePermissionState = () -> {
            boolean hasShizuku = ShizukuHelper.hasShizukuPermission();
            if (hasShizuku) {
                if (ivShizukuIcon != null) {
                    ivShizukuIcon.setImageResource(R.drawable.ic_shield_check);
                    ivShizukuIcon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(activity, R.color.neon_green)));
                }
                if (tvShizukuStatus != null) {
                    tvShizukuStatus.setText(R.string.copy_message_mainactivity_eb8243d);
                    tvShizukuStatus.setTextColor(ContextCompat.getColor(activity, R.color.neon_green));
                }
                if (tvShizukuDesc != null) {
                    tvShizukuDesc.setText(R.string.copy_message_mainactivity_12d80e0);
                }
                if (btnGrantShizuku != null) {
                    btnGrantShizuku.setVisibility(View.GONE);
                }
                if (btnBatchFix != null) {
                    btnBatchFix.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(activity, R.color.neon_green)));
                    btnBatchFix.setTextColor(0xFF0D1117);
                }
            } else {
                if (ivShizukuIcon != null) {
                    ivShizukuIcon.setImageResource(R.drawable.ic_shield_alert);
                    ivShizukuIcon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(activity, R.color.mi_orange)));
                }
                if (tvShizukuStatus != null) {
                    tvShizukuStatus.setText(R.string.copy_message_mainactivity_6b1207c);
                    tvShizukuStatus.setTextColor(ContextCompat.getColor(activity, R.color.mi_orange));
                }
                if (tvShizukuDesc != null) {
                    tvShizukuDesc.setText(R.string.copy_message_mainactivity_ea74838);
                }
                if (btnGrantShizuku != null) {
                    btnGrantShizuku.setVisibility(View.VISIBLE);
                    btnGrantShizuku.setOnClickListener(v -> ShizukuHelper.requestShizukuPermission(activity));
                }
                if (btnBatchFix != null) {
                    btnBatchFix.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(activity, R.color.card_highlight)));
                    btnBatchFix.setTextColor(ContextCompat.getColor(activity, R.color.text_primary));
                }
            }

        };
        updatePermissionState.run();

        btnBatchFix.setEnabled(false);
        final List<NotificationFixHelper.TargetApp> apps = new ArrayList<>();
        final int[] activeFilter = {0}; // 0: all, 1: recommended, 2: selected, 3: unoptimized
        final String[] currentQuery = {""};

        Runnable updateSelectedCounter = () -> {
            int selected = 0;
            for (NotificationFixHelper.TargetApp a : apps) {
                if (a.isSelected) selected++;
            }
            if (tvSelectedCount != null) {
                tvSelectedCount.setText("(Đã chọn " + selected + "/" + apps.size() + ")");
            }
            if (btnBatchFix != null) btnBatchFix.setEnabled(selected > 0);
            if (tvSelectAll != null) {
                tvSelectAll.setText(selected == apps.size() && !apps.isEmpty() ? "Bỏ chọn tất cả" : "Chọn tất cả");
            }
        };

        Runnable applyFilter = () -> {
            String q = currentQuery[0].trim().toLowerCase(Locale.ROOT);
            int visibleCount = 0;
            int mode = activeFilter[0];

            for (int i = 0; i < layoutApps.getChildCount(); i++) {
                View itemView = layoutApps.getChildAt(i);
                NotificationFixHelper.TargetApp app = (NotificationFixHelper.TargetApp) itemView.getTag();
                if (app == null) continue;

                boolean matchMode = true;
                if (mode == 1) {
                    matchMode = app.isRecommended;
                } else if (mode == 2) {
                    matchMode = app.isSelected;
                } else if (mode == 3) {
                    matchMode = !app.isOptimized;
                }

                boolean matchQuery = true;
                if (!q.isEmpty()) {
                    String name = (app.label != null) ? app.label.toLowerCase(Locale.ROOT) : "";
                    String pkg = (app.packageName != null) ? app.packageName.toLowerCase(Locale.ROOT) : "";
                    matchQuery = name.contains(q) || pkg.contains(q);
                }

                boolean visible = matchMode && matchQuery;
                itemView.setVisibility(visible ? View.VISIBLE : View.GONE);
                if (visible) visibleCount++;
            }

            if (tvEmpty != null) {
                tvEmpty.setVisibility(visibleCount == 0 ? View.VISIBLE : View.GONE);
            }
        };

        Runnable updateChipStyles = () -> {
            TextView[] chips = {chipFilterAll, chipFilterRecommended, chipFilterSelected, chipFilterUnoptimized};
            for (int i = 0; i < chips.length; i++) {
                if (chips[i] == null) continue;
                if (i == activeFilter[0]) {
                    chips[i].setBackgroundResource(R.drawable.bg_badge_cyan);
                    chips[i].setTextColor(ContextCompat.getColor(activity, R.color.neon_cyan));
                } else {
                    chips[i].setBackgroundResource(R.drawable.bg_card_rounded);
                    chips[i].setTextColor(ContextCompat.getColor(activity, R.color.text_secondary));
                }
            }
        };

        if (chipFilterAll != null) chipFilterAll.setOnClickListener(v -> { activeFilter[0] = 0; updateChipStyles.run(); applyFilter.run(); });
        if (chipFilterRecommended != null) chipFilterRecommended.setOnClickListener(v -> { activeFilter[0] = 1; updateChipStyles.run(); applyFilter.run(); });
        if (chipFilterSelected != null) chipFilterSelected.setOnClickListener(v -> { activeFilter[0] = 2; updateChipStyles.run(); applyFilter.run(); });
        if (chipFilterUnoptimized != null) chipFilterUnoptimized.setOnClickListener(v -> { activeFilter[0] = 3; updateChipStyles.run(); applyFilter.run(); });

        if (etSearch != null) {
            etSearch.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    currentQuery[0] = (s != null) ? s.toString() : "";
                    if (ivClearSearch != null) {
                        ivClearSearch.setVisibility(currentQuery[0].isEmpty() ? View.GONE : View.VISIBLE);
                    }
                    applyFilter.run();
                }

                @Override
                public void afterTextChanged(Editable s) {}
            });
        }

        if (ivClearSearch != null) {
            ivClearSearch.setOnClickListener(v -> {
                if (etSearch != null) etSearch.setText("");
            });
        }

        // Async load all installed applications to eliminate the 12-app limitation and prevent any UI freeze
        if (pbLoading != null) pbLoading.setVisibility(View.VISIBLE);
        if (tvEmpty != null) tvEmpty.setVisibility(View.GONE);

        new Thread(() -> {
            final List<NotificationFixHelper.TargetApp> loaded = NotificationFixHelper.getAllInstalledApps(activity);
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed() || !bs.isShowing()) return;
                if (pbLoading != null) pbLoading.setVisibility(View.GONE);
                apps.clear();
                apps.addAll(loaded);

                if (apps.isEmpty()) {
                    if (tvEmpty != null) tvEmpty.setVisibility(View.VISIBLE);
                    if (tvSelectedCount != null) tvSelectedCount.setText(R.string.copy_message_mainactivity_772d33b);
                    return;
                }

                LayoutInflater inflater = LayoutInflater.from(activity);
                for (NotificationFixHelper.TargetApp app : apps) {
                    View itemView = inflater.inflate(R.layout.item_notif_app, layoutApps, false);
                    itemView.setTag(app);
                    MaterialCheckBox cb = itemView.findViewById(R.id.cb_app_select);
                    ImageView ivIcon = itemView.findViewById(R.id.iv_app_icon);
                    TextView tvName = itemView.findViewById(R.id.tv_app_name);
                    TextView tvBadge = itemView.findViewById(R.id.tv_app_status_badge);
                    TextView tvCategory = itemView.findViewById(R.id.tv_app_category);
                    MaterialButton btnAction = itemView.findViewById(R.id.btn_app_action);

                    if (app.icon != null) ivIcon.setImageDrawable(app.icon);
                    tvName.setText(app.label != null ? app.label : app.defaultName);
                    tvCategory.setText(app.category + " • " + app.packageName);

                    Runnable updateAppBadge = () -> {
                        if (app.isOptimized) {
                            tvBadge.setText(R.string.copy_message_mainactivity_bab641b);
                            tvBadge.setTextColor(ContextCompat.getColor(activity, R.color.neon_green));
                            tvBadge.setBackgroundResource(R.drawable.bg_badge_green);
                        } else {
                            tvBadge.setText(R.string.copy_bottom_sheet_notif_fix_bs_chip_fil_77faa82);
                            tvBadge.setTextColor(ContextCompat.getColor(activity, R.color.mi_orange));
                            tvBadge.setBackgroundResource(R.drawable.bg_badge_orange);
                        }
                    };
                    updateAppBadge.run();

                    cb.setChecked(app.isSelected);
                    cb.setOnCheckedChangeListener((b, isChecked) -> {
                        app.isSelected = isChecked;
                        updateSelectedCounter.run();
                        if (activeFilter[0] == 2) applyFilter.run();
                    });

                    // Tap anywhere on card to toggle selection
                    itemView.setOnClickListener(v -> cb.setChecked(!cb.isChecked()));

                    btnAction.setOnClickListener(v -> {
                        boolean hasShizuku = ShizukuHelper.hasShizukuPermission();
                        String[] options = hasShizuku
                                ? new String[]{
                                        "⚡ Tối ưu ngay bằng Shizuku (1-Chạm)",
                                        "🔋 Tiết kiệm pin MIUI (Không giới hạn)",
                                        "🚀 Tự khởi chạy MIUI (Autostart)",
                                        "🔔 Quyền thông báo",
                                        "⚙️ Thông tin ứng dụng"
                                }
                                : new String[]{
                                        "🔋 Tiết kiệm pin MIUI (Không giới hạn)",
                                        "🚀 Tự khởi chạy MIUI (Autostart)",
                                        "🔔 Quyền thông báo",
                                        "⚙️ Thông tin ứng dụng"
                                };

                        new MaterialAlertDialogBuilder(activity)
                                .setTitle(app.label != null ? app.label : app.defaultName)
                                .setItems(options, (dialog, which) -> {
                                    if (hasShizuku && which == 0) {
                                        NotificationFixHelper.fixSingleApp(activity, app.packageName, (success, msg) -> {
                                            Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show();
                                            app.isOptimized = NotificationFixHelper.isIgnoringBatteryOptimizations(activity, app.packageName);
                                            updateAppBadge.run();
                                            onChange.run();
                                        });
                                    } else {
                                        int actionIndex = hasShizuku ? which - 1 : which;
                                        if (actionIndex == 0) {
                                            NotificationFixHelper.openAppBatterySaver(activity, app.packageName);
                                        } else if (actionIndex == 1) {
                                            NotificationFixHelper.openMiuiAutostart(activity);
                                        } else if (actionIndex == 2) {
                                            NotificationFixHelper.openAppNotificationSettings(activity, app.packageName);
                                        } else {
                                            NotificationFixHelper.openAppDetails(activity, app.packageName);
                                        }
                                    }
                                })
                                .setNegativeButton(R.string.action_close, null)
                                .show();
                    });

                    layoutApps.addView(itemView);
                }

                updateSelectedCounter.run();
                applyFilter.run();
            });
        }).start();

        if (tvSelectAll != null) {
            tvSelectAll.setOnClickListener(v -> {
                boolean anyVisibleUnchecked = false;
                for (int i = 0; i < layoutApps.getChildCount(); i++) {
                    View child = layoutApps.getChildAt(i);
                    if (child.getVisibility() == View.VISIBLE) {
                        NotificationFixHelper.TargetApp a = (NotificationFixHelper.TargetApp) child.getTag();
                        if (a != null && !a.isSelected) {
                            anyVisibleUnchecked = true;
                            break;
                        }
                    }
                }
                boolean targetState = anyVisibleUnchecked;
                for (int i = 0; i < layoutApps.getChildCount(); i++) {
                    View child = layoutApps.getChildAt(i);
                    if (child.getVisibility() == View.VISIBLE) {
                        MaterialCheckBox cb = child.findViewById(R.id.cb_app_select);
                        if (cb != null) cb.setChecked(targetState);
                    }
                }
            });
        }

        btnBatchFix.setOnClickListener(v -> {
            List<String> selectedPkgs = new ArrayList<>();
            for (NotificationFixHelper.TargetApp app : apps) {
                if (app.isSelected) selectedPkgs.add(app.packageName);
            }

            if (selectedPkgs.isEmpty()) {
                Toast.makeText(activity, R.string.message_f7def66603, Toast.LENGTH_SHORT).show();
                return;
            }

            if (!ShizukuHelper.hasShizukuPermission()) {
                new MaterialAlertDialogBuilder(activity)
                        .setTitle(R.string.copy_message_mainactivity_bca2ab6)
                        .setMessage(R.string.copy_message_mainactivity_bcdcfff)
                        .setPositiveButton(R.string.copy_action_5ba8778, (dialog, which) -> {
                            ShizukuHelper.requestShizukuPermission(activity);
                        })
                        .setNeutralButton(R.string.copy_action_737ae56, (dialog, which) -> {
                            NotificationFixHelper.openMiuiAutostart(activity);
                        })
                        .setNegativeButton(R.string.action_close, null)
                        .show();
                return;
            }

            btnBatchFix.setEnabled(false);
            btnBatchFix.setText(R.string.copy_message_mainactivity_3e1f8a7);

            NotificationFixHelper.applyBatchFix(activity, selectedPkgs, new NotificationFixHelper.FixCallback() {
                @Override
                public void onProgress(int current, int total, String appName) {
                    btnBatchFix.setText("⏳ Đang xử lý (" + current + "/" + total + ")...");
                }

                @Override
                public void onComplete(boolean success, int count, String message) {
                    btnBatchFix.setEnabled(true);
                    btnBatchFix.setText(R.string.notif_fix_btn_batch);
                    Toast.makeText(activity, message, Toast.LENGTH_LONG).show();

                    // Refresh all item badges on the screen in-place
                    for (int i = 0; i < layoutApps.getChildCount(); i++) {
                        View item = layoutApps.getChildAt(i);
                        NotificationFixHelper.TargetApp target = (NotificationFixHelper.TargetApp) item.getTag();
                        if (target != null) {
                            target.isOptimized = NotificationFixHelper.isIgnoringBatteryOptimizations(activity, target.packageName);
                            TextView badge = item.findViewById(R.id.tv_app_status_badge);
                            if (badge != null) {
                                if (target.isOptimized) {
                                    badge.setText(R.string.copy_message_mainactivity_bab641b);
                                    badge.setTextColor(ContextCompat.getColor(activity, R.color.neon_green));
                                    badge.setBackgroundResource(R.drawable.bg_badge_green);
                                } else {
                                    badge.setText(R.string.copy_bottom_sheet_notif_fix_bs_chip_fil_77faa82);
                                    badge.setTextColor(ContextCompat.getColor(activity, R.color.mi_orange));
                                    badge.setBackgroundResource(R.drawable.bg_badge_orange);
                                }
                            }
                        }
                    }

                    onChange.run();
                }
            });
        });

        btnOpenAutostart.setOnClickListener(v -> NotificationFixHelper.openMiuiAutostart(activity));
        btnOpenPowerKeeper.setOnClickListener(v -> NotificationFixHelper.openMiuiBatterySaverList(activity));
        if (btnOpenFcmDiag != null) {
            btnOpenFcmDiag.setOnClickListener(v -> NotificationFixHelper.openFcmDiagnostics(activity));
        }

        refreshState = () -> {
            updatePermissionState.run();
            for (int i = 0; i < layoutApps.getChildCount(); i++) {
                View item = layoutApps.getChildAt(i);
                NotificationFixHelper.TargetApp target = (NotificationFixHelper.TargetApp) item.getTag();
                target.isOptimized = NotificationFixHelper.isIgnoringBatteryOptimizations(activity, target.packageName);
                TextView badge = item.findViewById(R.id.tv_app_status_badge);
                if (badge != null) {
                    badge.setText(target.isOptimized ? "✓ Được miễn Doze" : "⚠️ Chưa miễn Doze");
                    badge.setTextColor(ContextCompat.getColor(activity, target.isOptimized ? R.color.neon_green : R.color.mi_orange));
                    badge.setBackgroundResource(target.isOptimized ? R.drawable.bg_badge_green : R.drawable.bg_badge_orange);
                }
            }
            applyFilter.run();
        };
        bs.setOnDismissListener(dialog -> refreshState = null);
        bs.show();
    }

    // =========================================================================
    // REFRESH RATE & PRIVATE DNS & DEBLOATER CORE LOGIC
    // =========================================================================
}
