package app.cd.mitool.ui;

import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import app.cd.mitool.service.FloatingGameHudService;
import app.cd.mitool.service.GameHudTileService;
import app.cd.mitool.util.GamingFpsHelper;
import app.cd.mitool.util.PreferencesHelper;
import app.cd.mitool.util.RefreshRateHelper;
import app.cd.mitool.util.ShizukuHelper;
import rikka.shizuku.Shizuku;
import app.cd.mitool.R;

public final class GameToolsSheet {
    private final AppCompatActivity activity;
    private final PreferencesHelper prefs;
    private final Consumer<Runnable> openRamCleaner;
    private final Runnable onChange;
    private Runnable refreshState;

    public GameToolsSheet(AppCompatActivity activity, PreferencesHelper prefs,
                          Consumer<Runnable> openRamCleaner, Runnable onChange) {
        this.activity = activity;
        this.prefs = prefs;
        this.openRamCleaner = openRamCleaner;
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
        View view = LayoutInflater.from(activity).inflate(R.layout.bottom_sheet_game_fps, null);
        bs.setContentView(view);
        SheetUi.configure(bs);

        TextView tvStatus = view.findViewById(R.id.bs_tv_joyose_status);
        TextView tvShizukuStatus = view.findViewById(R.id.bs_tv_shizuku_status);
        TextView tvScreenHzStatus = view.findViewById(R.id.bs_tv_screen_hz_status);
        MaterialButton btnShizukuAction = view.findViewById(R.id.bs_btn_shizuku_action);
        MaterialButton btnAutoUnlock = view.findViewById(R.id.bs_btn_auto_unlock_120);
        MaterialButton btnAutoRestore = view.findViewById(R.id.bs_btn_auto_restore_joyose);
        MaterialButton btnStep1Shizuku = view.findViewById(R.id.bs_btn_step1_shizuku);
        MaterialButton btnDisableJoyose = view.findViewById(R.id.bs_btn_copy_disable_joyose);
        MaterialButton btnEnableJoyose = view.findViewById(R.id.bs_btn_copy_enable_joyose);
        MaterialButton btnClearPk = view.findViewById(R.id.bs_btn_clear_powerkeeper);
        MaterialButton btnClearPkManual = view.findViewById(R.id.bs_btn_clear_pk_manual);
        MaterialButton btnAov = view.findViewById(R.id.bs_btn_launch_aov);

        Runnable updateFpsSheetDisplay = () -> {
            // 1. Shizuku Status
            if (tvShizukuStatus != null) {
                if (ShizukuHelper.hasShizukuPermission()) {
                    tvShizukuStatus.setText(R.string.copy_message_mainactivity_56cb3a2);
                    tvShizukuStatus.setTextColor(ContextCompat.getColor(activity, R.color.neon_green));
                    if (btnShizukuAction != null) {
                        btnShizukuAction.setVisibility(View.GONE);
                    }
                    if (btnStep1Shizuku != null) {
                        btnStep1Shizuku.setText(R.string.copy_message_mainactivity_02a192f);
                        btnStep1Shizuku.setTextColor(ContextCompat.getColor(activity, R.color.neon_green));
                    }
                } else if (ShizukuHelper.isShizukuRunning()) {
                    tvShizukuStatus.setText(R.string.copy_message_mainactivity_08f7af5);
                    tvShizukuStatus.setTextColor(ContextCompat.getColor(activity, R.color.mi_orange));
                    if (btnShizukuAction != null) {
                        btnShizukuAction.setVisibility(View.VISIBLE);
                        btnShizukuAction.setText(R.string.copy_bottom_sheet_game_fps_bs_btn_shizu_a973201);
                        btnShizukuAction.setOnClickListener(v -> ShizukuHelper.requestShizukuPermission(activity));
                    }
                    if (btnStep1Shizuku != null) {
                        btnStep1Shizuku.setText(R.string.copy_message_mainactivity_c18218b);
                        btnStep1Shizuku.setTextColor(ContextCompat.getColor(activity, R.color.mi_orange));
                    }
                } else {
                    tvShizukuStatus.setText(R.string.copy_message_mainactivity_acf5220);
                    tvShizukuStatus.setTextColor(ContextCompat.getColor(activity, R.color.neon_red));
                    if (btnShizukuAction != null) {
                        btnShizukuAction.setVisibility(View.VISIBLE);
                        btnShizukuAction.setText(ShizukuHelper.isShizukuInstalled(activity) ? "🚀 Mở Shizuku" : "📥 Tải Shizuku");
                        btnShizukuAction.setOnClickListener(v -> {
                            if (ShizukuHelper.isShizukuInstalled(activity)) {
                                ShizukuHelper.openShizukuApp(activity);
                            } else {
                                ShizukuHelper.openShizukuDownload(activity);
                            }
                        });
                    }
                    if (btnStep1Shizuku != null) {
                        btnStep1Shizuku.setText(ShizukuHelper.isShizukuInstalled(activity) ? "🚀 Khởi chạy Shizuku" : "📥 Tải Shizuku");
                        btnStep1Shizuku.setTextColor(ContextCompat.getColor(activity, R.color.neon_cyan));
                    }
                }
            }

            // 2. Joyose Status
            if (tvStatus != null) {
                GamingFpsHelper.JoyoseStatus joyoseStatus = GamingFpsHelper.checkJoyoseStatus(activity);
                if (joyoseStatus == GamingFpsHelper.JoyoseStatus.DISABLED_UNLOCKED) {
                    tvStatus.setText(R.string.copy_message_mainactivity_27168af);
                    tvStatus.setTextColor(ContextCompat.getColor(activity, R.color.neon_green));
                } else if (joyoseStatus == GamingFpsHelper.JoyoseStatus.ACTIVE_LOCKED) {
                    tvStatus.setText(R.string.copy_message_mainactivity_6759b0d);
                    tvStatus.setTextColor(ContextCompat.getColor(activity, R.color.mi_orange));
                } else {
                    tvStatus.setText(R.string.copy_message_mainactivity_50e8ff6);
                    tvStatus.setTextColor(ContextCompat.getColor(activity, R.color.neon_cyan));
                }
            }

            // 3. Screen Refresh Rate
            if (tvScreenHzStatus != null) {
                int curHz = RefreshRateHelper.getCurrentRefreshRate(activity);
                tvScreenHzStatus.setText("Màn hình: " + curHz + " Hz");
            }
        };

        final Runnable[] refreshThermalUi = {null};
        Runnable refreshAllSheetState = () -> {
            updateFpsSheetDisplay.run();
            if (refreshThermalUi[0] != null) refreshThermalUi[0].run();
        };

        Runnable updateGame = () -> {
            updateFpsSheetDisplay.run();
            onChange.run();
        };
        refreshThermalUi[0] = GameThermalUi.bind(activity, view, updateGame,
                () -> openRamCleaner.accept(updateFpsSheetDisplay));

        refreshState = refreshAllSheetState;
        bs.setOnDismissListener(dialog -> refreshState = null);
        updateFpsSheetDisplay.run();

        // 1-Tap Auto Unlock 120 FPS (Unrestricted - may increase heat)
        if (btnAutoUnlock != null) {
            btnAutoUnlock.setOnClickListener(v -> confirmChange("Xóa dữ liệu Pin và Hiệu suất?", "Thao tác sẽ tắt Joyose (gỡ kiểm soát nhiệt của Xiaomi) và xóa dữ liệu ứng dụng Pin và Hiệu suất. Chơi Liên Quân khi tắt Joyose có thể gây nóng máy nhanh và tụt FPS khi quá nhiệt. Bật lại Joyose không phục hồi dữ liệu đã xóa.", "Tắt Joyose và xóa dữ liệu", () -> {
                btnAutoUnlock.setEnabled(false);
                btnAutoUnlock.setText(R.string.copy_message_mainactivity_09dba51);
                GamingFpsHelper.autoUnlock120Fps(activity, (success, message) -> {
                    btnAutoUnlock.setEnabled(true);
                    btnAutoUnlock.setText(R.string.copy_message_mainactivity_9d3cb73);
                    Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
                    updateFpsSheetDisplay.run();
                    onChange.run();
                    if (success) {
                        showPostUnlockSuccessDialog();
                    }
                });
            }));
        }

        // 1-Tap Auto Restore Joyose
        if (btnAutoRestore != null) {
            btnAutoRestore.setOnClickListener(v -> {
                btnAutoRestore.setEnabled(false);
                btnAutoRestore.setText(R.string.copy_message_mainactivity_594801d);
                GamingFpsHelper.autoRestoreJoyose(activity, (success, message) -> {
                    btnAutoRestore.setEnabled(true);
                    btnAutoRestore.setText(R.string.copy_message_mainactivity_2157d19);
                    Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
                    updateFpsSheetDisplay.run();
                    onChange.run();
                });
            });
        }

        // Step 1: Shizuku
        if (btnStep1Shizuku != null) {
            btnStep1Shizuku.setOnClickListener(v -> {
                if (ShizukuHelper.hasShizukuPermission()) {
                    Toast.makeText(activity, R.string.message_afc322642c, Toast.LENGTH_SHORT).show();
                } else if (ShizukuHelper.isShizukuRunning()) {
                    ShizukuHelper.requestShizukuPermission(activity);
                } else if (ShizukuHelper.isShizukuInstalled(activity)) {
                    ShizukuHelper.openShizukuApp(activity);
                } else {
                    ShizukuHelper.openShizukuDownload(activity);
                }
            });
        }

        // Step 2: Disable / Enable Joyose
        if (btnDisableJoyose != null) {
            btnDisableJoyose.setOnClickListener(v -> confirmChange("Tắt dịch vụ Joyose?", "Thay đổi có thể ảnh hưởng quản lý trò chơi và hiệu năng của ROM. Bạn có thể bật lại dịch vụ sau đó.", "Tắt Joyose", () -> {
                GamingFpsHelper.disableJoyose(activity, (success, message) -> {
                    Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
                    updateFpsSheetDisplay.run();
                    onChange.run();
                });
            }));
        }

        if (btnEnableJoyose != null) {
            btnEnableJoyose.setOnClickListener(v -> {
                GamingFpsHelper.enableJoyose(activity, (success, message) -> {
                    Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
                    updateFpsSheetDisplay.run();
                    onChange.run();
                });
            });
        }

        // Step 3: Clear PowerKeeper (Shizuku 1-tap or App Settings)
        if (btnClearPk != null) {
            btnClearPk.setOnClickListener(v -> confirmChange("Xóa dữ liệu Pin và Hiệu suất?", "Dữ liệu và tùy chỉnh của ứng dụng này sẽ bị xóa. Mi Tool không có bản sao để khôi phục.", "Xóa dữ liệu", () -> {
                GamingFpsHelper.clearPowerKeeper(activity, (success, message) -> {
                    Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
                });
            }));
        }

        if (btnClearPkManual != null) {
            btnClearPkManual.setOnClickListener(v -> {
                GamingFpsHelper.openPowerKeeperAppInfo(activity);
            });
        }

        // Step 4: Launch Game
        if (btnAov != null) {
            btnAov.setOnClickListener(v -> {
                boolean launched = GamingFpsHelper.launchLienQuanMobile(activity);
                if (!launched) {
                    Toast.makeText(activity, R.string.message_e0bf52937b, Toast.LENGTH_SHORT).show();
                }
            });
        }

        // Collapsible advanced sections to keep sheet clean
        SheetUi.bindExpandableSection(
                view.findViewById(R.id.bs_btn_toggle_hud_custom),
                view.findViewById(R.id.bs_layout_hud_customization),
                R.string.game_thermal_hud_customize_show,
                R.string.game_thermal_hud_customize_hide
        );
        SheetUi.bindExpandableSection(
                view.findViewById(R.id.bs_btn_toggle_manual_steps),
                view.findViewById(R.id.bs_layout_manual_steps),
                R.string.game_thermal_manual_show,
                R.string.game_thermal_manual_hide
        );

        // Mini Game HUD controls
        MaterialSwitch switchGameHud = view.findViewById(R.id.bs_switch_game_hud);
        MaterialButton btnAddHudTile = view.findViewById(R.id.bs_btn_add_hud_qs_tile);

        final boolean[] isUpdatingHudSwitch = {false};

        Runnable syncHudSwitchState = () -> {
            isUpdatingHudSwitch[0] = true;
            boolean enabled = prefs.isGameHudEnabled() && Settings.canDrawOverlays(activity);
            if (switchGameHud != null) switchGameHud.setChecked(enabled);
            isUpdatingHudSwitch[0] = false;
        };

        if (switchGameHud != null) {
            syncHudSwitchState.run();
            switchGameHud.setOnCheckedChangeListener((btn, isChecked) -> {
                if (isUpdatingHudSwitch[0]) return;
                if (isChecked) {
                    switchGameHud.setEnabled(false);
                    enableGameHud(enabled -> {
                        if (!bs.isShowing()) return;
                        switchGameHud.setEnabled(true);
                        syncHudSwitchState.run();
                        if (enabled) Toast.makeText(activity, R.string.message_e642e9cac1, Toast.LENGTH_SHORT).show();
                    });
                } else {
                    prefs.setGameHudEnabled(false);
                    stopFloatingGameHudService();
                    syncHudSwitchState.run();
                    Toast.makeText(activity, R.string.message_84696a9c8b, Toast.LENGTH_SHORT).show();
                }
            });
        }

        if (btnAddHudTile != null) {
            btnAddHudTile.setOnClickListener(v -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    StatusBarManager sbm = activity.getSystemService(StatusBarManager.class);
                    if (sbm != null) {
                        sbm.requestAddTileService(
                                new ComponentName(activity, GameHudTileService.class),
                                activity.getString(R.string.tile_game_hud_label),
                                Icon.createWithResource(activity, R.drawable.ic_gamepad),
                                activity.getMainExecutor(),
                                result -> Toast.makeText(activity,
                                        result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ? "Đã thêm phím Game HUD thành công!" : "Đã hủy hoặc phím đã có sẵn",
                                        Toast.LENGTH_SHORT).show()
                        );
                        return;
                    }
                }
                Toast.makeText(activity, R.string.message_b52ccc075c, Toast.LENGTH_LONG).show();
            });
        }

        // --- HUD Customization Controls (Scale, Opacity, Metrics) ---
        TextView tvScaleVal = view.findViewById(R.id.bs_tv_hud_scale_val);
        SeekBar sbScale = view.findViewById(R.id.bs_sb_hud_scale);
        MaterialButton btnScaleSmall = view.findViewById(R.id.bs_btn_scale_small);
        MaterialButton btnScaleStandard = view.findViewById(R.id.bs_btn_scale_standard);
        MaterialButton btnScaleLarge = view.findViewById(R.id.bs_btn_scale_large);

        MaterialSwitch swHudFps = view.findViewById(R.id.bs_switch_hud_fps);
        MaterialSwitch swHudTemp = view.findViewById(R.id.bs_switch_hud_temp);
        MaterialSwitch swHudCpu = view.findViewById(R.id.bs_switch_hud_cpu);
        MaterialSwitch swHudRam = view.findViewById(R.id.bs_switch_hud_ram);
        MaterialSwitch swHudPower = view.findViewById(R.id.bs_switch_hud_power);

        // 1. Scale
        int currentScale = prefs.getGameHudScale();
        if (tvScaleVal != null) {
            tvScaleVal.setText(currentScale + "%" + (currentScale == 100 ? " (Chuẩn)" : ""));
        }
        if (sbScale != null) {
            sbScale.setProgress(Math.max(0, Math.min(70, currentScale - 70)));
            sbScale.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    int scale = 70 + progress;
                    if (tvScaleVal != null) {
                        tvScaleVal.setText(scale + "%" + (scale == 100 ? " (Chuẩn)" : ""));
                    }
                    if (fromUser) {
                        prefs.setGameHudScale(scale);
                        reloadGameHudSettings();
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {}
            });
        }

        if (btnScaleSmall != null) {
            btnScaleSmall.setOnClickListener(v -> {
                prefs.setGameHudScale(80);
                if (sbScale != null) sbScale.setProgress(10);
                if (tvScaleVal != null) tvScaleVal.setText(R.string.copy_message_mainactivity_81007b4);
                reloadGameHudSettings();
            });
        }
        if (btnScaleStandard != null) {
            btnScaleStandard.setOnClickListener(v -> {
                prefs.setGameHudScale(100);
                if (sbScale != null) sbScale.setProgress(30);
                if (tvScaleVal != null) tvScaleVal.setText(R.string.copy_bottom_sheet_game_fps_bs_tv_hud_sc_77c6cd9);
                reloadGameHudSettings();
            });
        }
        if (btnScaleLarge != null) {
            btnScaleLarge.setOnClickListener(v -> {
                prefs.setGameHudScale(120);
                if (sbScale != null) sbScale.setProgress(50);
                if (tvScaleVal != null) tvScaleVal.setText(R.string.copy_message_mainactivity_8cb1b2b);
                reloadGameHudSettings();
            });
        }

        // 2. Background Opacity (Nền HUD độc lập)
        TextView tvBgOpacityVal = view.findViewById(R.id.bs_tv_hud_bg_opacity_val);
        SeekBar sbBgOpacity = view.findViewById(R.id.bs_sb_hud_bg_opacity);
        MaterialButton btnBgTransparent = view.findViewById(R.id.bs_btn_bg_transparent);
        MaterialButton btnBgGlass = view.findViewById(R.id.bs_btn_bg_glass);
        MaterialButton btnBgDark = view.findViewById(R.id.bs_btn_bg_dark);

        int currentBgOpacity = prefs.getGameHudBgOpacity();
        if (tvBgOpacityVal != null) {
            String label = currentBgOpacity == 0 ? " (Không nền)" : (currentBgOpacity <= 50 ? " (Kính mờ)" : " (Đậm)");
            tvBgOpacityVal.setText(currentBgOpacity + "%" + label);
        }
        if (sbBgOpacity != null) {
            sbBgOpacity.setProgress(Math.max(0, Math.min(100, currentBgOpacity)));
            sbBgOpacity.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (tvBgOpacityVal != null) {
                        String label = progress == 0 ? " (Không nền)" : (progress <= 50 ? " (Kính mờ)" : " (Đậm)");
                        tvBgOpacityVal.setText(progress + "%" + label);
                    }
                    if (fromUser) {
                        prefs.setGameHudBgOpacity(progress);
                        reloadGameHudSettings();
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {}
            });
        }

        if (btnBgTransparent != null) {
            btnBgTransparent.setOnClickListener(v -> {
                prefs.setGameHudBgOpacity(0);
                if (sbBgOpacity != null) sbBgOpacity.setProgress(0);
                if (tvBgOpacityVal != null) tvBgOpacityVal.setText(R.string.copy_message_mainactivity_67d50dc);
                reloadGameHudSettings();
            });
        }
        if (btnBgGlass != null) {
            btnBgGlass.setOnClickListener(v -> {
                prefs.setGameHudBgOpacity(50);
                if (sbBgOpacity != null) sbBgOpacity.setProgress(50);
                if (tvBgOpacityVal != null) tvBgOpacityVal.setText(R.string.copy_message_mainactivity_09c2a3e);
                reloadGameHudSettings();
            });
        }
        if (btnBgDark != null) {
            btnBgDark.setOnClickListener(v -> {
                prefs.setGameHudBgOpacity(85);
                if (sbBgOpacity != null) sbBgOpacity.setProgress(85);
                if (tvBgOpacityVal != null) tvBgOpacityVal.setText(R.string.copy_message_mainactivity_d25ed2f);
                reloadGameHudSettings();
            });
        }

        // 3. Text / Content Opacity (Chữ & Biểu tượng HUD độc lập)
        TextView tvTextOpacityVal = view.findViewById(R.id.bs_tv_hud_text_opacity_val);
        SeekBar sbTextOpacity = view.findViewById(R.id.bs_sb_hud_text_opacity);
        MaterialButton btnTextDim = view.findViewById(R.id.bs_btn_text_dim);
        MaterialButton btnTextBright = view.findViewById(R.id.bs_btn_text_bright);

        int currentTextOpacity = prefs.getGameHudTextOpacity();
        if (tvTextOpacityVal != null) {
            tvTextOpacityVal.setText(currentTextOpacity + "%" + (currentTextOpacity == 100 ? " (Sắc nét)" : ""));
        }
        if (sbTextOpacity != null) {
            sbTextOpacity.setProgress(Math.max(0, Math.min(70, currentTextOpacity - 30)));
            sbTextOpacity.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    int op = 30 + progress;
                    if (tvTextOpacityVal != null) {
                        tvTextOpacityVal.setText(op + "%" + (op == 100 ? " (Sắc nét)" : ""));
                    }
                    if (fromUser) {
                        prefs.setGameHudTextOpacity(op);
                        reloadGameHudSettings();
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {}
            });
        }

        if (btnTextDim != null) {
            btnTextDim.setOnClickListener(v -> {
                prefs.setGameHudTextOpacity(65);
                if (sbTextOpacity != null) sbTextOpacity.setProgress(35);
                if (tvTextOpacityVal != null) tvTextOpacityVal.setText(R.string.copy_message_mainactivity_6355aa1);
                reloadGameHudSettings();
            });
        }
        if (btnTextBright != null) {
            btnTextBright.setOnClickListener(v -> {
                prefs.setGameHudTextOpacity(100);
                if (sbTextOpacity != null) sbTextOpacity.setProgress(70);
                if (tvTextOpacityVal != null) tvTextOpacityVal.setText(R.string.copy_bottom_sheet_game_fps_bs_tv_hud_te_ce055f4);
                reloadGameHudSettings();
            });
        }

        // 3. Metrics toggles
        if (swHudFps != null) {
            swHudFps.setChecked(prefs.isGameHudShowFps());
            swHudFps.setOnCheckedChangeListener((btn, isChecked) -> {
                prefs.setGameHudShowFps(isChecked);
                reloadGameHudSettings();
            });
        }
        if (swHudTemp != null) {
            swHudTemp.setChecked(prefs.isGameHudShowTemp());
            swHudTemp.setOnCheckedChangeListener((btn, isChecked) -> {
                prefs.setGameHudShowTemp(isChecked);
                reloadGameHudSettings();
            });
        }
        if (swHudCpu != null) {
            swHudCpu.setChecked(prefs.isGameHudShowCpu());
            swHudCpu.setOnCheckedChangeListener((btn, isChecked) -> {
                prefs.setGameHudShowCpu(isChecked);
                reloadGameHudSettings();
            });
        }
        if (swHudRam != null) {
            swHudRam.setChecked(prefs.isGameHudShowRam());
            swHudRam.setOnCheckedChangeListener((btn, isChecked) -> {
                prefs.setGameHudShowRam(isChecked);
                reloadGameHudSettings();
            });
        }
        if (swHudPower != null) {
            swHudPower.setChecked(prefs.isGameHudShowPower());
            swHudPower.setOnCheckedChangeListener((btn, isChecked) -> {
                prefs.setGameHudShowPower(isChecked);
                reloadGameHudSettings();
            });
        }

        // Custom Game Library controls
        MaterialButton btnAddGame = view.findViewById(R.id.bs_btn_add_custom_game);
        LinearLayout layoutGameList = view.findViewById(R.id.bs_layout_game_list);
        TextView tvNoGames = view.findViewById(R.id.bs_tv_no_games);

        Runnable refreshGameList = new Runnable() {
            @Override
            public void run() {
                if (layoutGameList == null) return;
                layoutGameList.removeAllViews();

                java.util.Set<String> savedPkgs = prefs.getCustomGamePackages();

                // If empty on first launch, auto-populate with detected installed games
                if (savedPkgs.isEmpty()) {
                    java.util.List<String> detected = GamingFpsHelper.detectInstalledGames(activity);
                    if (!detected.isEmpty()) {
                        savedPkgs.addAll(detected);
                        prefs.setCustomGamePackages(savedPkgs);
                    }
                }

                if (savedPkgs.isEmpty()) {
                    if (tvNoGames != null) tvNoGames.setVisibility(View.VISIBLE);
                    return;
                }

                if (tvNoGames != null) tvNoGames.setVisibility(View.GONE);

                LayoutInflater inflater = LayoutInflater.from(activity);
                for (String pkg : savedPkgs) {
                    GamingFpsHelper.GameEntry entry = GamingFpsHelper.getGameEntry(activity, pkg);
                    if (entry == null) continue;

                    View itemView = inflater.inflate(R.layout.item_game_hud_entry, layoutGameList, false);
                    ImageView ivIcon = itemView.findViewById(R.id.iv_game_icon);
                    TextView tvTitle = itemView.findViewById(R.id.tv_game_title);
                    TextView tvPkg = itemView.findViewById(R.id.tv_game_package);
                    MaterialButton btnLaunch = itemView.findViewById(R.id.btn_launch_game_with_hud);
                    ImageView btnDelete = itemView.findViewById(R.id.btn_delete_game);

                    if (entry.icon != null) {
                        ivIcon.setImageDrawable(entry.icon);
                    } else {
                        ivIcon.setImageResource(R.drawable.ic_gamepad);
                    }
                    tvTitle.setText(entry.title);
                    tvPkg.setText(entry.packageName);

                    // 1-Tap Launch & Open HUD
                    btnLaunch.setOnClickListener(vLaunch -> {
                        enableGameHud(enabled -> {
                            if (!enabled || !bs.isShowing()) return;
                            boolean launched = GamingFpsHelper.launchGame(activity, entry.packageName);
                            if (launched) {
                                Toast.makeText(activity, "⚔️ Đang mở " + entry.title + " với Game HUD", Toast.LENGTH_SHORT).show();
                                bs.dismiss();
                            } else {
                                Toast.makeText(activity, "Không thể mở ứng dụng " + entry.title, Toast.LENGTH_SHORT).show();
                            }
                        });
                    });

                    // Remove Game from Library
                    btnDelete.setOnClickListener(vDel -> {
                        prefs.removeCustomGamePackage(entry.packageName);
                        Toast.makeText(activity, "Đã xóa " + entry.title + " khỏi thư viện game", Toast.LENGTH_SHORT).show();
                        run(); // refresh list
                    });

                    layoutGameList.addView(itemView);
                }
            }
        };

        refreshGameList.run();

        if (btnAddGame != null) {
            btnAddGame.setOnClickListener(v -> showAddGameAppPickerDialog(refreshGameList));
        }

        bs.show();
    }

    private void enableGameHud(Consumer<Boolean> done) {
        if (Settings.canDrawOverlays(activity)) {
            done.accept(startFloatingGameHudService());
        } else if (ShizukuHelper.hasShizukuPermission()) {
            ShizukuHelper.grantOverlayPermission(activity, (success, message) -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (success && Settings.canDrawOverlays(activity)) {
                    done.accept(startFloatingGameHudService());
                } else {
                    openOverlaySettings();
                    done.accept(false);
                }
            });
        } else {
            openOverlaySettings();
            done.accept(false);
        }
    }

    private void openOverlaySettings() {
        try {
            Intent settings = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(settings);
        } catch (android.content.ActivityNotFoundException ignored) {
        }
        Toast.makeText(activity, R.string.message_8768842a81, Toast.LENGTH_LONG).show();
    }

    private void showPostUnlockSuccessDialog() {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        boolean isAovInstalled = GamingFpsHelper.isLienQuanInstalled(activity);
        new AlertDialog.Builder(activity)
                .setTitle(R.string.success_system_changes)
                .setMessage(R.string.success_joyose_body)
                .setPositiveButton(isAovInstalled ? activity.getString(R.string.action_open_game) : activity.getString(android.R.string.ok), (dialog, which) -> {
                    if (isAovInstalled) {
                        GamingFpsHelper.launchLienQuanMobile(activity);
                    }
                })
                .setNegativeButton(R.string.action_close, null)
                .show();
    }

    private void showAddGameAppPickerDialog(Runnable onGameAdded) {
        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_pick_game_app, null);
        dialog.setContentView(view);
        SheetUi.configure(dialog);

        ImageView btnClose = view.findViewById(R.id.btn_game_picker_close);
        EditText etSearch = view.findViewById(R.id.et_game_picker_search);
        ProgressBar pbLoading = view.findViewById(R.id.pb_game_picker_loading);
        LinearLayout layoutList = view.findViewById(R.id.layout_game_picker_list);
        TextView tvEmpty = view.findViewById(R.id.tv_game_picker_empty);

        if (btnClose != null) btnClose.setOnClickListener(v -> dialog.dismiss());

        class AppPickerItem {
            String packageName;
            String label;
            Drawable icon;
            boolean isGame;
        }

        final List<AppPickerItem> allApps = new ArrayList<>();
        final List<View> renderedViews = new ArrayList<>();

        new Thread(() -> {
            PackageManager pm = activity.getPackageManager();
            List<ApplicationInfo> installedApps = pm.getInstalledApplications(PackageManager.GET_META_DATA);
            List<AppPickerItem> temp = new ArrayList<>();

            for (ApplicationInfo ai : installedApps) {
                if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0 && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0) {
                    continue; // Skip non-updated system apps
                }
                if (ai.packageName.equals(activity.getPackageName())) continue;

                AppPickerItem item = new AppPickerItem();
                item.packageName = ai.packageName;
                CharSequence cs = pm.getApplicationLabel(ai);
                item.label = cs != null ? cs.toString() : ai.packageName;
                item.icon = pm.getApplicationIcon(ai);

                boolean isGame = false;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    if (ai.category == ApplicationInfo.CATEGORY_GAME) isGame = true;
                }
                if ((ai.flags & ApplicationInfo.FLAG_IS_GAME) != 0) isGame = true;
                for (String popular : GamingFpsHelper.POPULAR_GAME_PACKAGES) {
                    if (popular.equalsIgnoreCase(ai.packageName)) {
                        isGame = true;
                        break;
                    }
                }
                item.isGame = isGame;
                temp.add(item);
            }

            // Sort: Games first, then safely alphabetically by name
            try {
                Collections.sort(temp, (a, b) -> {
                    if (a.isGame != b.isGame) {
                        return a.isGame ? -1 : 1;
                    }
                    String l1 = a.label != null ? a.label : "";
                    String l2 = b.label != null ? b.label : "";
                    return l1.compareToIgnoreCase(l2);
                });
            } catch (Throwable ignored) {
            }

            activity.runOnUiThread(() -> {
                if (pbLoading != null) pbLoading.setVisibility(View.GONE);
                allApps.addAll(temp);

                LayoutInflater inflater = LayoutInflater.from(activity);
                for (AppPickerItem app : allApps) {
                    View itemView = inflater.inflate(R.layout.item_pick_game_entry, layoutList, false);
                    itemView.setTag(app);

                    ImageView ivIcon = itemView.findViewById(R.id.iv_pick_game_icon);
                    TextView tvName = itemView.findViewById(R.id.tv_pick_game_name);
                    TextView tvBadge = itemView.findViewById(R.id.tv_pick_game_badge);
                    TextView tvPkg = itemView.findViewById(R.id.tv_pick_game_pkg);

                    if (app.icon != null) ivIcon.setImageDrawable(app.icon);
                    tvName.setText(app.label);
                    tvPkg.setText(app.packageName);
                    if (app.isGame) {
                        tvBadge.setVisibility(View.VISIBLE);
                    } else {
                        tvBadge.setVisibility(View.GONE);
                    }

                    itemView.setOnClickListener(v -> {
                        prefs.addCustomGamePackage(app.packageName);
                        Toast.makeText(activity, "Đã thêm " + app.label + " vào thư viện game!", Toast.LENGTH_SHORT).show();
                        dialog.dismiss();
                        if (onGameAdded != null) onGameAdded.run();
                    });

                    layoutList.addView(itemView);
                    renderedViews.add(itemView);
                }

                if (allApps.isEmpty() && tvEmpty != null) {
                    tvEmpty.setVisibility(View.VISIBLE);
                }
            });
        }).start();

        // Search filtering
        if (etSearch != null) {
            etSearch.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override
                public void afterTextChanged(Editable s) {
                    String query = s != null ? s.toString().trim().toLowerCase(Locale.getDefault()) : "";
                    int visibleCount = 0;
                    for (View v : renderedViews) {
                        Object tag = v.getTag();
                        if (tag instanceof AppPickerItem) {
                            AppPickerItem it = (AppPickerItem) tag;
                            boolean match = query.isEmpty() ||
                                    it.label.toLowerCase(Locale.getDefault()).contains(query) ||
                                    it.packageName.toLowerCase(Locale.getDefault()).contains(query);
                            v.setVisibility(match ? View.VISIBLE : View.GONE);
                            if (match) visibleCount++;
                        }
                    }
                    if (tvEmpty != null) {
                        tvEmpty.setVisibility(visibleCount == 0 ? View.VISIBLE : View.GONE);
                    }
                }
            });
        }

        dialog.show();
    }

    // --- BottomSheet 3: Private DNS ---
    private void confirmChange(String title, String message, String action, Runnable apply) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        new MaterialAlertDialogBuilder(activity).setTitle(title).setMessage(message)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(action, (dialog, which) -> apply.run()).show();
    }

    private boolean startFloatingGameHudService() {
        prefs.setGameHudEnabled(true);
        try {
            Intent intent = new Intent(activity, FloatingGameHudService.class);
            ContextCompat.startForegroundService(activity, intent);
            return true;
        } catch (RuntimeException e) {
            prefs.setGameHudEnabled(false);
            Toast.makeText(activity, "Không thể khởi động Game HUD: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    private void stopFloatingGameHudService() {
        try {
            Intent intent = new Intent(activity, FloatingGameHudService.class);
            intent.setAction(FloatingGameHudService.ACTION_STOP);
            activity.startService(intent);
        } catch (Throwable ignored) {
        }
    }

    private void reloadGameHudSettings() {
        if (prefs != null && prefs.isGameHudEnabled()) {
            try {
                Intent intent = new Intent(activity, FloatingGameHudService.class);
                intent.setAction(FloatingGameHudService.ACTION_RELOAD_SETTINGS);
                activity.startService(intent);
            } catch (Throwable ignored) {
            }
        }
    }
}
