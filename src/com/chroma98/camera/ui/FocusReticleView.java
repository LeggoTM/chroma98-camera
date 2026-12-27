package com.chroma98.camera.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Animated 90s amber rangefinder focus/metering reticle.
 */
public final class FocusReticleView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float fx = -1f;
    private float fy = -1f;
    private float animScale = 1f;
    private float animAlpha = 0f;
    private ValueAnimator animator;

    public FocusReticleView(Context context) {
        super(context);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.8f));
        paint.setColor(0xFFF5A623);
    }

    public void showAt(float x, float y) {
        this.fx = x;
        this.fy = y;
        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(1100);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            if (t < 0.22f) {
                animScale = 1.45f - (t / 0.22f) * 0.45f;
                animAlpha = Math.min(1f, t / 0.10f);
            } else if (t < 0.72f) {
                animScale = 1f;
                animAlpha = 0.92f;
            } else {
                animScale = 1f;
                animAlpha = Math.max(0f, 0.92f * (1f - (t - 0.72f) / 0.28f));
            }
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (animAlpha <= 0.01f || fx < 0f) return;
        paint.setAlpha(Math.round(animAlpha * 255));
        float half = dp(28f) * animScale;
        float corner = dp(9f) * animScale;

        // 4 rangefinder L-brackets
        canvas.drawLine(fx - half, fy - half, fx - half + corner, fy - half, paint);
        canvas.drawLine(fx - half, fy - half, fx - half, fy - half + corner, paint);

        canvas.drawLine(fx + half, fy - half, fx + half - corner, fy - half, paint);
        canvas.drawLine(fx + half, fy - half, fx + half, fy - half + corner, paint);

        canvas.drawLine(fx - half, fy + half, fx - half + corner, fy + half, paint);
        canvas.drawLine(fx - half, fy + half, fx - half, fy + half - corner, paint);

        canvas.drawLine(fx + half, fy + half, fx + half - corner, fy + half, paint);
        canvas.drawLine(fx + half, fy + half, fx + half, fy + half - corner, paint);

        // Center micro-dot
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(fx, fy, dp(2f), paint);
        paint.setStyle(Paint.Style.STROKE);
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }
}
