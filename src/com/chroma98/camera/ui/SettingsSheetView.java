package com.chroma98.camera.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import com.chroma98.camera.model.CameraState;

/**
 * Clean dark OLED settings dialog showing camera hardware summary and film preferences.
 */
public final class SettingsSheetView {

    private SettingsSheetView() {}

    public static void show(Context ctx, CameraState state, String cameraInfo, Runnable onChanged) {
        Dialog d = new Dialog(ctx);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(0));
            d.getWindow().setGravity(Gravity.CENTER);
        }

        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(ctx, 20), dp(ctx, 18), dp(ctx, 20), dp(ctx, 18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF141418);
        bg.setCornerRadius(dp(ctx, 16));
        bg.setStroke(dp(ctx, 1), 0xFF2D2D35);
        box.setBackground(bg);

        Typeface mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);

        TextView title = new TextView(ctx);
        title.setText("CHROMA98  •  CAMERA SETTINGS");
        title.setTypeface(mono);
        title.setTextSize(12f);
        title.setLetterSpacing(0.08f);
        title.setTextColor(0xFFF5A623);
        box.addView(title);

        TextView hw = new TextView(ctx);
        hw.setText("Active lens: " + cameraInfo + "\nOutput: DCIM/Chroma98 (JPEG 96%, full-res GPU)");
        hw.setTextSize(11.5f);
        hw.setTextColor(0xFF9B9A94);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(ctx, 6);
        hp.bottomMargin = dp(ctx, 12);
        box.addView(hw, hp);

        addToggle(ctx, box, "Save clean original copy", state.saveOriginal, v -> {
            state.saveOriginal = v;
            onChanged.run();
        });
        addToggle(ctx, box, "Show rule-of-thirds grid", state.showGrid, v -> {
            state.showGrid = v;
            onChanged.run();
        });
        addToggle(ctx, box, "Mirror front camera selfies", state.mirrorFront, v -> {
            state.mirrorFront = v;
            onChanged.run();
        });

        TextView tip = new TextView(ctx);
        tip.setText("OnePlus 12 tip: Try 0.6× with Funsaver '98 for disposable party shots, 3× Periscope with Portra 400 for portraits, or 1× with Cine 800T at night for red halation around streetlights.");
        tip.setTextSize(11f);
        tip.setTextColor(0xFF7D7C76);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tp.topMargin = dp(ctx, 12);
        tp.bottomMargin = dp(ctx, 14);
        box.addView(tip, tp);

        TextView done = new TextView(ctx);
        done.setText("DONE");
        done.setTypeface(mono);
        done.setTextSize(11f);
        done.setTextColor(0xFF0A0A0C);
        done.setGravity(Gravity.CENTER);
        done.setPadding(0, dp(ctx, 10), 0, dp(ctx, 10));
        GradientDrawable db = new GradientDrawable();
        db.setColor(0xFFF5A623);
        db.setCornerRadius(dp(ctx, 8));
        done.setBackground(db);
        done.setOnClickListener(v -> d.dismiss());
        box.addView(done, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        d.setContentView(box, new LinearLayout.LayoutParams(dp(ctx, 320), LinearLayout.LayoutParams.WRAP_CONTENT));
        d.show();
    }

    private interface BoolConsumer { void accept(boolean v); }

    private static void addToggle(Context ctx, LinearLayout parent, String label, boolean initial, BoolConsumer onChange) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, 42));
        row.setLayoutParams(rp);

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(13f);
        tv.setTextColor(0xFFF2F1EC);
        row.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Switch sw = new Switch(ctx);
        sw.setChecked(initial);
        sw.setOnCheckedChangeListener((btn, checked) -> onChange.accept(checked));
        row.addView(sw);

        parent.addView(row);
    }

    private static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
