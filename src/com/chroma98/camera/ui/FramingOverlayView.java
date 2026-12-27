package com.chroma98.camera.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import com.chroma98.camera.camera.MediaSaver;
import com.chroma98.camera.model.CameraState;

/**
 * Draws aspect ratio crop matte, optional rule-of-thirds grid, live glowing quartz
 * date stamp preview, and mechanical shutter flash blink.
 */
public final class FramingOverlayView extends View {
    private final CameraState state;
    private final Paint mattePaint = new Paint();
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dateGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dateCorePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flashPaint = new Paint();
    private final RectF frame = new RectF();

    private float shutterAlpha = 0f;

    public FramingOverlayView(Context context, CameraState state) {
        super(context);
        this.state = state;
        setLayerType(LAYER_TYPE_SOFTWARE, null); // enables BlurMaskFilter for LED date preview

        mattePaint.setColor(0xD609090B);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(dp(1f));
        borderPaint.setColor(0x44F2F1EC);

        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(dp(0.8f));
        gridPaint.setColor(0x36FFFFFF);

        Typeface mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
        dateGlowPaint.setTypeface(mono);
        dateGlowPaint.setLetterSpacing(0.14f);
        dateGlowPaint.setColor(0xFFFF4D00);
        dateGlowPaint.setTextAlign(Paint.Align.RIGHT);

        dateCorePaint.setTypeface(mono);
        dateCorePaint.setLetterSpacing(0.14f);
        dateCorePaint.setColor(0xFFFF9538);
        dateCorePaint.setTextAlign(Paint.Align.RIGHT);

        flashPaint.setColor(0xFF0A0A0C);
    }

    public void triggerShutterBlink() {
        ValueAnimator anim = ValueAnimator.ofFloat(0.92f, 0f);
        anim.setDuration(190);
        anim.addUpdateListener(a -> {
            shutterAlpha = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float target = state.aspectRatio.portraitWH;
        float viewAspect = (float) w / (float) h;
        float fw = w;
        float fh = h;
        if (viewAspect > target) {
            fw = h * target;
        } else {
            fh = w / target;
        }
        float left = (w - fw) * 0.5f;
        float top = (h - fh) * 0.5f;
        frame.set(left, top, left + fw, top + fh);

        // Aspect matte bars
        if (top > 1f) {
            canvas.drawRect(0, 0, w, top, mattePaint);
            canvas.drawRect(0, frame.bottom, w, h, mattePaint);
        }
        if (left > 1f) {
            canvas.drawRect(0, frame.top, left, frame.bottom, mattePaint);
            canvas.drawRect(frame.right, frame.top, w, frame.bottom, mattePaint);
        }
        canvas.drawRect(frame, borderPaint);

        // Rule-of-thirds grid
        if (state.showGrid) {
            float dx = fw / 3f;
            float dy = fh / 3f;
            canvas.drawLine(frame.left + dx, frame.top, frame.left + dx, frame.bottom, gridPaint);
            canvas.drawLine(frame.left + dx * 2f, frame.top, frame.left + dx * 2f, frame.bottom, gridPaint);
            canvas.drawLine(frame.left, frame.top + dy, frame.right, frame.top + dy, gridPaint);
            canvas.drawLine(frame.left, frame.top + dy * 2f, frame.right, frame.top + dy * 2f, gridPaint);
        }

        // Live orange quartz date stamp preview
        if (state.dateStampMode != CameraState.DateStampMode.OFF) {
            String text = MediaSaver.formatDateStamp(state.dateStampMode);
            float ts = Math.max(dp(12f), Math.min(fw, fh) * 0.044f);
            dateGlowPaint.setTextSize(ts);
            dateGlowPaint.setMaskFilter(new BlurMaskFilter(ts * 0.28f, BlurMaskFilter.Blur.NORMAL));
            dateCorePaint.setTextSize(ts);
            float x = frame.right - fw * 0.055f;
            float y = frame.bottom - fh * 0.052f;
            canvas.drawText(text, x, y, dateGlowPaint);
            canvas.drawText(text, x, y, dateCorePaint);
        }

        // Shutter blink
        if (shutterAlpha > 0.01f) {
            flashPaint.setAlpha(Math.round(shutterAlpha * 255));
            canvas.drawRect(0, 0, w, h, flashPaint);
        }
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }
}
