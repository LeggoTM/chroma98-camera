package com.chroma98.camera.ui;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.chroma98.camera.camera.MediaSaver;

/**
 * Full-screen preview modal with press-and-hold Before/After compare and quick Share.
 */
public final class CompareDialog {

    private CompareDialog() {}

    public static void show(Context ctx, MediaSaver.SavedResult result) {
        if (result == null || result.previewGraded == null) return;
        Dialog d = new Dialog(ctx, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(0xFF0A0A0C));
        }

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0A0A0C);

        Typeface mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);

        // Top bar
        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(ctx, 16), dp(ctx, 20), dp(ctx, 16), dp(ctx, 12));

        TextView title = new TextView(ctx);
        title.setText(result.stockName);
        title.setTypeface(mono);
        title.setTextSize(12f);
        title.setTextColor(0xFFF5A623);
        top.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView close = pillButton(ctx, "CLOSE", 0xFF23232A, 0xFFF2F1EC);
        close.setOnClickListener(v -> d.dismiss());
        top.addView(close);
        root.addView(top);

        // Image area with press-to-compare
        FrameLayout imgWrap = new FrameLayout(ctx);
        ImageView iv = new ImageView(ctx);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setImageBitmap(result.previewGraded);
        imgWrap.addView(iv, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        TextView badge = new TextView(ctx);
        badge.setText("GRADED  •  HOLD FOR ORIGINAL");
        badge.setTypeface(mono);
        badge.setTextSize(9.5f);
        badge.setTextColor(0xFFF2F1EC);
        badge.setPadding(dp(ctx, 10), dp(ctx, 5), dp(ctx, 10), dp(ctx, 5));
        GradientDrawable bbg = new GradientDrawable();
        bbg.setColor(0xBB141418);
        bbg.setCornerRadius(dp(ctx, 8));
        badge.setBackground(bbg);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        bp.bottomMargin = dp(ctx, 16);
        imgWrap.addView(badge, bp);

        iv.setOnTouchListener((v, ev) -> {
            if (result.previewOriginal == null) return false;
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                iv.setImageBitmap(result.previewOriginal);
                badge.setText("ORIGINAL (UNGRADED)");
                return true;
            } else if (ev.getActionMasked() == MotionEvent.ACTION_UP
                    || ev.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                iv.setImageBitmap(result.previewGraded);
                badge.setText("GRADED  •  HOLD FOR ORIGINAL");
                return true;
            }
            return false;
        });

        root.addView(imgWrap, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // Bottom bar
        LinearLayout bot = new LinearLayout(ctx);
        bot.setOrientation(LinearLayout.HORIZONTAL);
        bot.setGravity(Gravity.CENTER_VERTICAL);
        bot.setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 16), dp(ctx, 24));

        TextView fileTv = new TextView(ctx);
        fileTv.setText("DCIM/Chroma98/" + result.filename);
        fileTv.setTypeface(mono);
        fileTv.setTextSize(9.5f);
        fileTv.setTextColor(0xFF9B9A94);
        bot.addView(fileTv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (result.gradedUri != null) {
            TextView share = pillButton(ctx, "SHARE", 0xFFF5A623, Color.BLACK);
            share.setOnClickListener(v -> {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("image/jpeg");
                i.putExtra(Intent.EXTRA_STREAM, result.gradedUri);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                ctx.startActivity(Intent.createChooser(i, "Share Chroma98 Photo"));
            });
            bot.addView(share);
        }

        root.addView(bot);
        d.setContentView(root);
        d.show();
    }

    private static TextView pillButton(Context ctx, String text, int bgColor, int fgColor) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        tv.setTextSize(10.5f);
        tv.setTextColor(fgColor);
        tv.setPadding(dp(ctx, 14), dp(ctx, 7), dp(ctx, 14), dp(ctx, 7));
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        gd.setCornerRadius(dp(ctx, 8));
        tv.setBackground(gd);
        return tv;
    }

    private static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
