package app.cd.mitool.ui;

import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;

import app.cd.mitool.R;

public final class SheetUi {
    private static final int MAX_WIDTH_DP = 600;
    private static final float WINDOW_HEIGHT_FRACTION = 0.92f;

    private SheetUi() {}

    public static void configure(BottomSheetDialog dialog) {
        var display = dialog.getContext().getResources().getDisplayMetrics();
        BottomSheetBehavior<FrameLayout> behavior = dialog.getBehavior();
        behavior.setMaxWidth(Math.round(MAX_WIDTH_DP * display.density));
        behavior.setMaxHeight(Math.round(display.heightPixels * WINDOW_HEIGHT_FRACTION));
        behavior.setSkipCollapsed(true);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        dialog.setOnShowListener(ignored -> {
            FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) sheet.setBackgroundResource(android.R.color.transparent);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            View close = dialog.findViewById(R.id.sheet_close);
            if (close != null) close.setOnClickListener(v -> dialog.dismiss());
        });
    }

    static void bindExpandableSection(MaterialButton toggleButton, View contentView, int showRes, int hideRes) {
        if (toggleButton == null || contentView == null) return;
        toggleButton.setOnClickListener(v -> {
            boolean expanding = contentView.getVisibility() != View.VISIBLE;
            contentView.setVisibility(expanding ? View.VISIBLE : View.GONE);
            toggleButton.setText(expanding ? hideRes : showRes);
        });
    }
}
