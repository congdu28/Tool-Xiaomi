package app.cd.mitool.ui;

import android.view.View;
import android.view.ViewStub;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.bottomnavigation.BottomNavigationView;

import java.util.function.IntConsumer;

import app.cd.mitool.R;

public final class MainNavigation {
    private static final int[] ITEMS = {R.id.nav_home, R.id.nav_tools, R.id.nav_battery, R.id.nav_settings};
    private static final int[] PAGES = {
            R.id.tab_device_scroll, R.id.stub_tools, R.id.stub_battery, R.id.stub_settings
    };

    private final BottomNavigationView bar;
    private int selected = R.id.nav_home;

    public MainNavigation(AppCompatActivity activity, Runnable closeToolSearch, Runnable focusToolSearch,
                          IntConsumer onSelect) {
        bar = activity.findViewById(R.id.bottom_navigation);
        View[] pages = new View[PAGES.length];
        for (int i = 0; i < PAGES.length; i++) {
            pages[i] = activity.findViewById(PAGES[i]);
        }
        OnBackPressedCallback back = new OnBackPressedCallback(false) {
            @Override public void handleOnBackPressed() {
                select(R.id.nav_home);
            }
        };
        activity.getOnBackPressedDispatcher().addCallback(activity, back);
        bar.setOnItemSelectedListener(item -> {
            int target = item.getItemId();
            if (target == selected) return true;
            if (selected == R.id.nav_tools) closeToolSearch.run();
            selected = target;
            for (int i = 0; i < ITEMS.length; i++) {
                boolean active = ITEMS[i] == target;
                if (active && pages[i] instanceof ViewStub stub) pages[i] = stub.inflate();
                pages[i].setVisibility(active ? View.VISIBLE : View.GONE);
            }
            back.setEnabled(target != R.id.nav_home);
            onSelect.accept(target);
            return true;
        });
        View findTool = activity.findViewById(R.id.action_find_tool);
        findTool.setOnClickListener(v -> {
            select(R.id.nav_tools);
            focusToolSearch.run();
        });

        View root = activity.findViewById(R.id.main_root_container);
        View divider = activity.findViewById(R.id.main_nav_divider);
        View topBar = activity.findViewById(R.id.main_top_bar);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets visible = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            view.setPadding(visible.left, visible.top, visible.right, visible.bottom);
            boolean keyboardVisible = insets.isVisible(WindowInsetsCompat.Type.ime());
            int navigationVisibility = keyboardVisible ? View.GONE : View.VISIBLE;
            bar.setVisibility(navigationVisibility);
            divider.setVisibility(navigationVisibility);
            int searchChromeVisibility = keyboardVisible && selected == R.id.nav_tools ? View.GONE : View.VISIBLE;
            topBar.setVisibility(searchChromeVisibility);
            View toolsTitle = activity.findViewById(R.id.tools_page_title);
            if (toolsTitle != null) toolsTitle.setVisibility(searchChromeVisibility);
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.requestApplyInsets(root);
    }

    public void select(int itemId) {
        bar.setSelectedItemId(itemId);
    }

    public int selected() {
        return selected;
    }
}
