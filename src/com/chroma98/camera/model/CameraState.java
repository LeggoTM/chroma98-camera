package com.chroma98.camera.model;

/**
 * Mutable camera UI & tuning state shared across controls.
 */
public final class CameraState {

    public enum FlashMode {
        OFF("OFF"),
        AUTO("AUTO"),
        ON("ON"),
        TORCH("TORCH");

        public final String label;
        FlashMode(String label) { this.label = label; }
        public FlashMode next() {
            FlashMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public enum AspectRatio {
        RATIO_4_3("4:3", 3f / 4f),
        RATIO_3_2("3:2", 2f / 3f),
        RATIO_1_1("1:1", 1f),
        RATIO_16_9("16:9", 9f / 16f);

        public final String label;
        /** Width / Height in portrait orientation. */
        public final float portraitWH;

        AspectRatio(String label, float portraitWH) {
            this.label = label;
            this.portraitWH = portraitWH;
        }

        public AspectRatio next() {
            AspectRatio[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        /** Return target width / height accounting for device rotation. */
        public float targetAspectForOrientation(int orientationDeg) {
            if (this == RATIO_1_1) return 1f;
            boolean landscape = (orientationDeg == 90 || orientationDeg == 270);
            return landscape ? (1f / portraitWH) : portraitWH;
        }
    }

    public enum DateStampMode {
        OFF("OFF"),
        TODAY("LIVE"),
        RETRO_98("'98"),
        RETRO_04("'04");

        public final String label;
        DateStampMode(String label) { this.label = label; }
        public DateStampMode next() {
            DateStampMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public enum BorderMode {
        NONE("FULL"),
        FILM_35MM("35MM"),
        INSTANT("INSTANT");

        public final String label;
        BorderMode(String label) { this.label = label; }
        public BorderMode next() {
            BorderMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public FilmStock currentStock = FilmStock.ALL[0];
    public FlashMode flashMode = FlashMode.OFF;
    public AspectRatio aspectRatio = AspectRatio.RATIO_4_3;
    public DateStampMode dateStampMode = DateStampMode.TODAY;
    public BorderMode borderMode = BorderMode.NONE;

    public boolean showGrid = true;
    public boolean saveOriginal = false;
    public boolean mirrorFront = true;
    public float evOffset = 0.0f;           // -2.0 .. +2.0 EV

    // User tuning multipliers / offsets (0 = stock default for offsets, 1 = stock default for scales)
    public float intensity = 1.0f;          // 0.0 .. 1.0
    public float grainScale = 1.0f;         // 0.0 .. 2.0
    public float halationScale = 1.0f;      // 0.0 .. 2.0
    public float vignetteScale = 1.0f;      // 0.0 .. 2.0
    public float fadeOffset = 0.0f;         // -0.04 .. +0.10
    public float warmthOffset = 0.0f;       // -0.35 .. +0.35

    public void resetTuning() {
        intensity = 1.0f;
        grainScale = 1.0f;
        halationScale = 1.0f;
        vignetteScale = 1.0f;
        fadeOffset = 0.0f;
        warmthOffset = 0.0f;
    }

    public CaptureSettings snapshot(boolean isFrontCamera, int deviceOrientationDeg, long seed) {
        return new CaptureSettings(
                currentStock,
                aspectRatio,
                dateStampMode,
                borderMode,
                saveOriginal,
                mirrorFront && isFrontCamera,
                deviceOrientationDeg,
                intensity,
                grainScale,
                halationScale,
                vignetteScale,
                fadeOffset,
                warmthOffset,
                seed
        );
    }
}
