package com.chroma98.camera.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.OvershootInterpolator;

/**
 * Tactile analog-style mechanical shutter button with outer brushed ring and inner plunger.
 */
public final class ShutterButtonView extends View {
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint innerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float pressScale = 1f;
    private boolean busy = false;
    private Runnable onShutterClick;

    public ShutterButtonView(Context context) {
        super(context);
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(dp(3.2f));
        ringPaint.setColor(0xFFF2F1EC);

        innerPaint.setStyle(Paint.Style.FILL);
        innerPaint.setColor(0xFFF2F1EC);

        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(0xFFD93829);
    }

    public void setOnShutterClick(Runnable listener) {
        this.onShutterClick = listener;
    }

    public void setBusy(boolean busy) {
        this.busy = busy;
        invalidate();
    }

    public void setAccentColor(int color) {
        dotPaint.setColor(color);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int size = Math.round(dp(74f));
        setMeasuredDimension(size, size);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                animateScale(0.86f, 80);
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                return true;
            case MotionEvent.ACTION_UP:
                animateScale(1f, 220);
                if (!busy && onShutterClick != null) {
                    performHapticFeedback(HapticFeedbackConstants.CONFIRM);
                    onShutterClick.run();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                animateScale(1f, 160);
                return true;
        }
        return super.onTouchEvent(event);
    }

    private void animateScale(float target, long duration) {
        ValueAnimator a = ValueAnimator.ofFloat(pressScale, target);
        a.setDuration(duration);
        a.setInterpolator(new OvershootInterpolator(1.6f));
        a.addUpdateListener(an -> {
            pressScale = (float) an.getAnimatedValue();
            invalidate();
        });
        a.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float cx = getWidth() * 0.5f;
        float cy = getHeight() * 0.5f;
        float outerR = Math.min(cx, cy) - dp(3f);
        ringPaint.setAlpha(busy ? 140 : 255);
        canvas.drawCircle(cx, cy, outerR, ringPaint);

        float innerR = (outerR - dp(6.5f)) * pressScale;
        innerPaint.setColor(busy ? 0xFF7D7B74 : 0xFFF2F1EC);
        canvas.drawCircle(cx, cy, innerR, innerPaint);

        // Signature rangefinder shutter center dimple
        canvas.drawCircle(cx, cy, dp(5.5f) * pressScale, dotPaint);
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }
}
