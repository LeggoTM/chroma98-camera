package com.chroma98.camera.model;

/**
 * Immutable snapshot of the active film stock and user tuning passed safely
 * from the UI thread to background capture/export threads.
 */
public final class CaptureSettings {
    public final FilmStock stock;
    public final CameraState.AspectRatio aspectRatio;
    public final CameraState.DateStampMode dateStampMode;
    public final CameraState.BorderMode borderMode;
    public final boolean saveOriginal;
    public final boolean mirrorHorizontal;
    public final int deviceOrientationDeg;
    public final float intensity;
    public final float grainScale;
    public final float halationScale;
    public final float vignetteScale;
    public final float fadeOffset;
    public final float warmthOffset;
    public final long seed;

    public CaptureSettings(
            FilmStock stock,
            CameraState.AspectRatio aspectRatio,
            CameraState.DateStampMode dateStampMode,
            CameraState.BorderMode borderMode,
            boolean saveOriginal,
            boolean mirrorHorizontal,
            int deviceOrientationDeg,
            float intensity,
            float grainScale,
            float halationScale,
            float vignetteScale,
            float fadeOffset,
            float warmthOffset,
            long seed
    ) {
        this.stock = stock;
        this.aspectRatio = aspectRatio;
        this.dateStampMode = dateStampMode;
        this.borderMode = borderMode;
        this.saveOriginal = saveOriginal;
        this.mirrorHorizontal = mirrorHorizontal;
        this.deviceOrientationDeg = deviceOrientationDeg;
        this.intensity = intensity;
        this.grainScale = grainScale;
        this.halationScale = halationScale;
        this.vignetteScale = vignetteScale;
        this.fadeOffset = fadeOffset;
        this.warmthOffset = warmthOffset;
        this.seed = seed;
    }
}
