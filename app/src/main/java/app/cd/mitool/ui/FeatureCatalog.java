package app.cd.mitool.ui;

import android.content.res.ColorStateList;
import android.os.Build;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.function.Consumer;

import app.cd.mitool.R;
import app.cd.mitool.util.AlertAudioSettings;
import app.cd.mitool.util.DebloatHelper;
import app.cd.mitool.util.DeviceInfoHelper;
import app.cd.mitool.util.GameThermalPolicy;
import app.cd.mitool.util.GamingFpsHelper;
import app.cd.mitool.util.PreferencesHelper;
import app.cd.mitool.util.PrivateDnsHelper;
import app.cd.mitool.util.RefreshRateHelper;

public final class FeatureCatalog {
    public enum Category {
        ALL(R.string.tool_filter_all, 0),
        PERFORMANCE(R.string.tool_filter_performance, R.string.group_gaming),
        BATTERY(R.string.tool_filter_battery, R.string.group_battery),
        CONNECTIONS(R.string.tool_filter_network, R.string.group_connections),
        DISPLAY(R.string.tool_filter_display, R.string.group_display),
        SYSTEM(R.string.tool_filter_system, R.string.group_advanced);

        final int filter;
        final int title;

        Category(int filter, int title) {
            this.filter = filter;
            this.title = title;
        }
    }

    public enum Feature {
        GAMING(Category.PERFORMANCE, R.id.card_tool_game_fps, R.string.feature_gaming,
                R.string.feature_gaming_desc, R.drawable.ic_feature_gaming, R.color.ios_indigo, R.string.tool_alias_game),
        MEMORY(Category.PERFORMANCE, R.id.card_tool_ram, R.string.feature_memory,
                R.string.feature_memory_desc, R.drawable.ic_feature_memory, R.color.ios_green, R.string.tool_alias_ram),
        ALERTS(Category.BATTERY, R.id.card_tool_battery_alert, R.string.feature_alerts,
                R.string.feature_alerts_desc, R.drawable.ic_feature_battery, R.color.ios_orange, R.string.tool_alias_alerts),
        NOTIFICATIONS(Category.BATTERY, R.id.card_tool_notif_fix, R.string.feature_notifications,
                R.string.feature_notifications_desc, R.drawable.ic_feature_notifications, R.color.ios_red, R.string.tool_alias_notifications),
        DNS(Category.CONNECTIONS, R.id.card_tool_private_dns, R.string.feature_dns,
                R.string.feature_dns_desc, R.drawable.ic_feature_dns, R.color.ios_blue, R.string.tool_alias_dns),
        CALLS(Category.CONNECTIONS, R.id.card_tool_volte, R.string.feature_calls,
                R.string.feature_calls_desc, R.drawable.ic_feature_calls, R.color.ios_green, R.string.tool_alias_calls),
        REFRESH_RATE(Category.DISPLAY, R.id.card_tool_hz, R.string.feature_display,
                R.string.feature_display_desc, R.drawable.ic_feature_display, R.color.ios_teal, R.string.tool_alias_hz),
        CLOCK(Category.DISPLAY, R.id.card_tool_clock, R.string.feature_clock,
                R.string.feature_clock_desc, R.drawable.ic_feature_clock, R.color.ios_purple, R.string.tool_alias_clock),
        SYSTEM_SHORTCUTS(Category.SYSTEM, R.id.card_tool_miui_utils, R.string.feature_system,
                R.string.feature_system_desc, R.drawable.ic_feature_system, R.color.ios_gray, R.string.tool_alias_system),
        PACKAGES(Category.SYSTEM, R.id.card_tool_debloater, R.string.feature_packages,
                R.string.feature_packages_desc, R.drawable.ic_feature_packages, R.color.ios_orange, R.string.tool_alias_debloat);

        final Category category;
        final int id;
        final int title;
        final int description;
        final int icon;
        final int badgeColor;
        final int aliases;

        Feature(Category category, int id, int title, int description, int icon, int badgeColor, int aliases) {
            this.category = category;
            this.id = id;
            this.title = title;
            this.description = description;
            this.icon = icon;
            this.badgeColor = badgeColor;
            this.aliases = aliases;
        }
    }

    private record Row(View view, TextView description, String searchIndex) {}
    private record Group(Category category, View container, List<Row> rows) {}

    private final AppCompatActivity activity;
    private final EditText search;
    private final View searchClear;
    private final View noResults;
    private final View resultScroll;
    private final ChipGroup filters;
    private final EnumMap<Category, Integer> filterIds = new EnumMap<>(Category.class);
    private final EnumMap<Feature, Row> features = new EnumMap<>(Feature.class);
    private final List<Group> groups = new ArrayList<>();
    private Category selectedCategory = Category.ALL;

    public FeatureCatalog(AppCompatActivity activity, Consumer<Feature> openFeature) {
        this.activity = activity;
        search = activity.findViewById(R.id.et_tool_search);
        searchClear = activity.findViewById(R.id.btn_tool_search_clear);
        noResults = activity.findViewById(R.id.layout_tool_search_empty);
        resultScroll = activity.findViewById(R.id.tool_result_scroll);
        filters = activity.findViewById(R.id.tool_category_filters);
        LinearLayout container = activity.findViewById(R.id.layout_tool_groups);
        LayoutInflater inflater = activity.getLayoutInflater();

        for (Category category : Category.values()) {
            Chip chip = (Chip) inflater.inflate(R.layout.item_tool_filter, filters, false);
            chip.setId(View.generateViewId());
            chip.setText(category.filter);
            chip.setCheckable(true);
            chip.setEnsureMinTouchTargetSize(true);
            filters.addView(chip);
            filterIds.put(category, chip.getId());
            chip.setOnClickListener(view -> select(category));

            if (category == Category.ALL) continue;
            View group = inflater.inflate(R.layout.item_feature_group, container, false);
            TextView heading = group.findViewById(R.id.feature_group_title);
            heading.setText(category.title);
            LinearLayout rows = group.findViewById(R.id.feature_group_rows);
            List<Row> groupRows = new ArrayList<>();
            for (Feature feature : Feature.values()) {
                if (feature.category != category) continue;
                View view = inflater.inflate(R.layout.item_feature, rows, false);
                view.setId(feature.id);
                TextView title = view.findViewById(R.id.feature_name);
                title.setText(feature.title);
                TextView description = view.findViewById(R.id.feature_description);
                description.setText(feature.description);
                ImageView icon = view.findViewById(R.id.feature_icon);
                icon.setImageResource(feature.icon);
                View iconBg = view.findViewById(R.id.feature_icon_bg);
                if (iconBg != null) {
                    iconBg.setBackgroundTintList(ColorStateList.valueOf(
                            ContextCompat.getColor(activity, feature.badgeColor)));
                }

                String index = FeatureSearch.normalize(activity.getString(feature.title) + " "
                        + activity.getString(feature.description) + " " + activity.getString(feature.aliases));
                Row row = new Row(view, description, index);
                features.put(feature, row);
                groupRows.add(row);
                rows.addView(view);
                view.setOnClickListener(v -> {
                    hideKeyboard();
                    openFeature.accept(feature);
                });
            }
            container.addView(group);
            groups.add(new Group(category, group, groupRows));
        }

        searchClear.setOnClickListener(v -> search.setText(""));
        activity.findViewById(R.id.btn_reset_tool_filters).setOnClickListener(v -> {
            select(Category.ALL);
            search.setText("");
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable input) {
                searchClear.setVisibility(input.length() == 0 ? View.GONE : View.VISIBLE);
                applyFilters();
            }
        });
        search.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            hideKeyboard();
            return true;
        });
        select(Category.ALL);
    }

    public void select(Category category) {
        selectedCategory = category;
        filters.check(filterIds.get(category));
        applyFilters();
    }

    public Category selectedCategory() {
        return selectedCategory;
    }

    public String query() {
        return search.getText().toString();
    }

    public void restoreSearch(Category category, String query) {
        select(category);
        search.setText(query);
    }

    public void focusSearch() {
        search.requestFocus();
        search.post(() -> {
            if (search.hasFocus()) hideOrShowKeyboard(true);
        });
    }

    public void hideKeyboard() {
        if (!search.hasFocus()) return;
        hideOrShowKeyboard(false);
        search.clearFocus();
    }

    private void hideOrShowKeyboard(boolean show) {
        var keyboard = ViewCompat.getWindowInsetsController(search);
        if (keyboard == null) return;
        if (show) keyboard.show(WindowInsetsCompat.Type.ime());
        else keyboard.hide(WindowInsetsCompat.Type.ime());
    }

    public void refreshSummaries(PreferencesHelper prefs) {
        int currentHz = RefreshRateHelper.getCurrentRefreshRate(activity);
        int targetHz = prefs.getTargetRefreshRate();
        setSummary(Feature.REFRESH_RATE, targetHz == 0
                ? activity.getString(R.string.summary_hz_system, currentHz)
                : activity.getString(R.string.summary_hz_selected, targetHz, currentHz));

        int gameSummary = R.string.summary_game_choices;
        if (GamingFpsHelper.checkJoyoseStatus(activity) == GamingFpsHelper.JoyoseStatus.DISABLED_UNLOCKED) {
            gameSummary = R.string.summary_game_joyose_off;
        } else if (GameThermalPolicy.Preset.BALANCED_90.name().equals(prefs.getGameOptPreset())) {
            gameSummary = R.string.summary_game_balanced;
        } else if (GameThermalPolicy.Preset.CUSTOM.name().equals(prefs.getGameOptPreset())) {
            gameSummary = R.string.summary_game_custom;
        }
        setSummary(Feature.GAMING, activity.getString(gameSummary));

        int installed = 0;
        int frozen = 0;
        for (DebloatHelper.BloatwareApp candidate : DebloatHelper.SAFE_BLOATWARE_LIST) {
            if (!DebloatHelper.isInstalled(activity, candidate.pkg)) continue;
            installed++;
            if (DebloatHelper.isFrozen(activity, candidate.pkg)) frozen++;
        }
        setSummary(Feature.PACKAGES, frozen > 0
                ? activity.getString(R.string.summary_packages_frozen, frozen, installed)
                : activity.getString(R.string.summary_packages_available, installed));
        setSummary(Feature.DNS, dnsSummary());

        DeviceInfoHelper.MemoryStats ram = DeviceInfoHelper.getRamStats(activity);
        setSummary(Feature.MEMORY, activity.getString(R.string.summary_memory, ram.usedGb, ram.totalGb));
        boolean notificationClock = prefs.isNotifClockEnabled();
        boolean floatingClock = prefs.isFloatingClockEnabled();
        int clockSummary = notificationClock
                ? (floatingClock ? R.string.copy_message_mainactivity_2fc4691 : R.string.copy_message_mainactivity_d26bc7a)
                : (floatingClock ? R.string.copy_message_mainactivity_20e430c : R.string.summary_clock_off);
        setSummary(Feature.CLOCK, activity.getString(clockSummary));

        int alerts = (prefs.isLockscreenNotifEnabled() ? 1 : 0) + (prefs.isLockscreenAmbientEnabled() ? 1 : 0);
        AlertAudioSettings audio = new AlertAudioSettings(activity);
        for (int event = AlertAudioSettings.CONNECT; event <= AlertAudioSettings.HOT; event++) {
            if (audio.mode(event) != AlertAudioSettings.OFF) alerts++;
        }
        setSummary(Feature.ALERTS, alerts > 0
                ? activity.getString(R.string.summary_alert_count, alerts)
                : activity.getString(R.string.summary_alert_off));
        setSummary(Feature.NOTIFICATIONS, activity.getString(prefs.getNotifFixLastApplied() > 0
                ? R.string.copy_message_mainactivity_6f422b1 : R.string.feature_notifications_desc));
    }

    private String dnsSummary() {
        if (Build.VERSION.SDK_INT < 28) return activity.getString(R.string.summary_dns_unsupported);
        String mode = PrivateDnsHelper.getCurrentDnsMode(activity);
        String host = PrivateDnsHelper.getCurrentDnsSpecifier(activity);
        if (PrivateDnsHelper.MODE_HOSTNAME.equalsIgnoreCase(mode) && !host.isEmpty()) {
            return activity.getString(R.string.summary_dns_configured, host);
        }
        return activity.getString(PrivateDnsHelper.MODE_OFF.equalsIgnoreCase(mode)
                ? R.string.copy_message_mainactivity_2e79cfe : R.string.copy_message_mainactivity_24a63f5);
    }

    private void setSummary(Feature feature, CharSequence summary) {
        features.get(feature).description().setText(summary);
    }

    private void applyFilters() {
        String[] terms = FeatureSearch.terms(search.getText().toString());
        boolean hasResults = false;
        for (Group group : groups) {
            boolean visibleCategory = selectedCategory == Category.ALL || selectedCategory == group.category();
            boolean hasRows = false;
            for (Row row : group.rows()) {
                boolean visible = visibleCategory && FeatureSearch.matchesTerms(terms, row.searchIndex());
                row.view().setVisibility(visible ? View.VISIBLE : View.GONE);
                hasRows |= visible;
            }
            group.container().setVisibility(hasRows ? View.VISIBLE : View.GONE);
            hasResults |= hasRows;
        }
        noResults.setVisibility(hasResults ? View.GONE : View.VISIBLE);
        resultScroll.scrollTo(0, 0);
    }
}
