package com.chroma98.camera.ui;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import com.chroma98.camera.model.CameraState;

import java.util.ArrayList;
import java.util.List;

/**
 * Collapsible live color-science tuning tray (Intensity, Grain, Halation, Vignette, Fade, Warmth).
 */
public final class TuningSheetView extends LinearLayout {
    private final CameraState state;
    private final Runnable onChanged;
    private final List<Runnable> syncers = new ArrayList<>();

    public TuningSheetView(Context context, CameraState state, Runnable onChanged) {
        super(context);
        this.state = state;
        this.onChanged = onChanged;
        setOrientation(VERTICAL);
        setPadding(dp(16), dp(12), dp(16), dp(14));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0121216);
        bg.setCornerRadii(new float[]{dp(16), dp(16), dp(16), dp(16), 0, 0, 0, 0});
        bg.setStroke(dp(1), 0xFF2D2D35);
        setBackground(bg);

        Typeface mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);

        // Header row
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(context);
        title.setText("COLOR LAB  •  LIVE TUNING");
        title.setTypeface(mono);
        title.setTextSize(10.5f);
        title.setLetterSpacing(0.08f);
        title.setTextColor(0xFFF5A623);
        header.addView(title, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        TextView reset = new TextView(context);
        reset.setText("RESET");
        reset.setTypeface(mono);
        reset.setTextSize(10.5f);
        reset.setTextColor(0xFFF2F1EC);
        reset.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable rbg = new GradientDrawable();
        rbg.setCornerRadius(dp(6));
        rbg.setColor(0xFF24242C);
        reset.setBackground(rbg);
        reset.setOnClickListener(v -> {
            state.resetTuning();
            syncFromState();
            notifyChange();
        });
        header.addView(reset);
        addView(header);

        addSlider("INTENSITY", 0, 100,
                () -> Math.round(state.intensity * 100f),
                p -> state.intensity = p / 100f,
                p -> p + "%");

        addSlider("GRAIN", 0, 200,
                () -> Math.round(state.grainScale * 100f),
                p -> state.grainScale = p / 100f,
                p -> p + "%");

        addSlider("HALATION", 0, 200,
                () -> Math.round(state.halationScale * 100f),
                p -> state.halationScale = p / 100f,
                p -> p + "%");

        addSlider("VIGNETTE", 0, 200,
                () -> Math.round(state.vignetteScale * 100f),
                p -> state.vignetteScale = p / 100f,
                p -> p + "%");

        addSlider("BLACK FADE", 0, 140,
                () -> Math.round((state.fadeOffset + 0.04f) * 1000f),
                p -> state.fadeOffset = p / 1000f - 0.04f,
                p -> String.format("%+d", Math.round((p / 10f) - 4f)));

        addSlider("WARMTH", 0, 70,
                () -> Math.round((state.warmthOffset + 0.35f) * 100f),
                p -> state.warmthOffset = p / 100f - 0.35f,
                p -> String.format("%+d", p - 35));
    }

    private interface IntSupplier { int get(); }
    private interface IntConsumer { void accept(int v); }
    private interface LabelFormatter { String format(int v); }

    private void addSlider(String label, int min, int max, IntSupplier getter, IntConsumer setter, LabelFormatter fmt) {
        Context ctx = getContext();
        Typeface mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LayoutParams rp = new LayoutParams(LayoutParams.MATCH_PARENT, dp(32));
        rp.topMargin = dp(4);
        row.setLayoutParams(rp);

        TextView name = new TextView(ctx);
        name.setText(label);
        name.setTypeface(mono);
        name.setTextSize(9.5f);
        name.setTextColor(0xFFB5B4AE);
        row.addView(name, new LayoutParams(dp(84), LayoutParams.WRAP_CONTENT));

        SeekBar sb = new SeekBar(ctx);
        sb.setMax(max - min);
        sb.getProgressDrawable().setColorFilter(0xFFF5A623, PorterDuff.Mode.SRC_IN);
        sb.getThumb().setColorFilter(0xFFF2F1EC, PorterDuff.Mode.SRC_IN);
        row.addView(sb, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        TextView val = new TextView(ctx);
        val.setTypeface(mono);
        val.setTextSize(9.5f);
        val.setTextColor(0xFFF2F1EC);
        val.setGravity(Gravity.END);
        row.addView(val, new LayoutParams(dp(44), LayoutParams.WRAP_CONTENT));

        Runnable sync = () -> {
            int cur = Math.max(min, Math.min(max, getter.get()));
            sb.setProgress(cur - min);
            val.setText(fmt.format(cur));
        };
        sync.run();
        syncers.add(sync);

        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int v = min + progress;
                val.setText(fmt.format(v));
                if (fromUser) {
                    setter.accept(v);
                    notifyChange();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        addView(row);
    }

    public void syncFromState() {
        for (Runnable r : syncers) r.run();
    }

    private void notifyChange() {
        if (onChanged != null) onChanged.run();
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
