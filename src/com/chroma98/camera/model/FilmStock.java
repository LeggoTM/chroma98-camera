package com.chroma98.camera.model;

/**
 * Color science definitions for 90s/2000s 35mm film stocks, 2000s CCD digicams,
 * and classic monochrome emulsions.
 *
 * All parameters feed directly into the shared GLSL ES 3.00 pipeline in FilmShaders,
 * ensuring the live 60fps viewfinder and full-resolution export match identically.
 */
public final class FilmStock {

    public enum Family {
        FILM_90S("35MM FILM", 0xFFE8A33D),
        CCD_2000S("CCD DIGICAM", 0xFF45C4D6),
        MONOCHROME("B&W", 0xFFD8D8D2);

        public final String label;
        public final int accentColor;

        Family(String label, int accentColor) {
            this.label = label;
            this.accentColor = accentColor;
        }
    }

    public final String id;
    public final String shortName;
    public final String fullName;
    public final String era;
    public final String description;
    public final Family family;
    public final int badgeColor;
    public final int isoTag;

    // Color science parameters
    public final float exposureBias;       // EV stops (-1..+1)
    public final float temperature;        // -1 cool blue .. +1 warm amber
    public final float tint;               // -1 green .. +1 magenta
    public final float contrast;           // midtone S-curve contrast (0.6..1.6)
    public final float fade;               // shadow toe lift / milky blacks (0..0.18)
    public final float shoulder;           // highlight roll-off compression (0..1; 0=crisp CCD clip, 1=soft film)
    public final float saturation;         // global saturation (0 = B&W, 1 = neutral)
    public final float vibrance;           // skin-safe saturation boost (-0.5..+0.8)

    // Split toning (RGB offsets scaled in linear/gamma space)
    public final float[] shadowTint;       // RGB shift in shadows
    public final float[] highlightTint;    // RGB shift in highlights

    // Film dye crosstalk / color matrix (row-major 3x3 applied in working space)
    public final float[] colorMatrix;

    // Optical & emulsion texture
    public final float grainAmount;        // silver-halide / sensor noise intensity (0..0.18)
    public final float grainSize;          // relative grain clump size (0.7..2.2)
    public final float chromaNoise;        // 0 = pure film grain, >0 = CCD color noise
    public final float halationAmount;     // highlight bloom/halation intensity (0..1)
    public final float halationWarmth;     // 1.0 = red-orange CineStill halation, 0.0 = neutral CCD bloom
    public final float vignetteAmount;     // corner falloff (0..0.85)
    public final float chromaAberration;   // lateral red/cyan edge fringing (0..1)
    public final float sharpenAmount;      // >0 = CCD crisp micro-sharpening, <0 = plastic lens softness

    // Monochrome channel mixer weights (used when monochrome == true)
    public final boolean monochrome;
    public final float[] bwWeights;

    // Optional HSV-like hue nudges: green shift, blue shift, red shift (film dye emulation)
    public final float greenShift;         // negative = emerald/cyan Fuji, positive = olive/warm Kodak
    public final float skinWarmth;         // gentle warm boost around skin hues

    public FilmStock(
            String id,
            String shortName,
            String fullName,
            String era,
            String description,
            Family family,
            int badgeColor,
            int isoTag,
            float exposureBias,
            float temperature,
            float tint,
            float contrast,
            float fade,
            float shoulder,
            float saturation,
            float vibrance,
            float[] shadowTint,
            float[] highlightTint,
            float[] colorMatrix,
            float grainAmount,
            float grainSize,
            float chromaNoise,
            float halationAmount,
            float halationWarmth,
            float vignetteAmount,
            float chromaAberration,
            float sharpenAmount,
            boolean monochrome,
            float[] bwWeights,
            float greenShift,
            float skinWarmth
    ) {
        this.id = id;
        this.shortName = shortName;
        this.fullName = fullName;
        this.era = era;
        this.description = description;
        this.family = family;
        this.badgeColor = badgeColor;
        this.isoTag = isoTag;
        this.exposureBias = exposureBias;
        this.temperature = temperature;
        this.tint = tint;
        this.contrast = contrast;
        this.fade = fade;
        this.shoulder = shoulder;
        this.saturation = saturation;
        this.vibrance = vibrance;
        this.shadowTint = shadowTint;
        this.highlightTint = highlightTint;
        this.colorMatrix = colorMatrix;
        this.grainAmount = grainAmount;
        this.grainSize = grainSize;
        this.chromaNoise = chromaNoise;
        this.halationAmount = halationAmount;
        this.halationWarmth = halationWarmth;
        this.vignetteAmount = vignetteAmount;
        this.chromaAberration = chromaAberration;
        this.sharpenAmount = sharpenAmount;
        this.monochrome = monochrome;
        this.bwWeights = bwWeights;
        this.greenShift = greenShift;
        this.skinWarmth = skinWarmth;
    }

    private static final float[] IDENTITY = {
            1.0f, 0.0f, 0.0f,
            0.0f, 1.0f, 0.0f,
            0.0f, 0.0f, 1.0f
    };

    private static final float[] DEFAULT_BW = {0.299f, 0.587f, 0.114f};

    public static final FilmStock[] ALL = new FilmStock[] {
            // ── 90s / 2000s 35mm Film ────────────────────────────────────────────
            new FilmStock(
                    "gold200", "GOLD 200", "Kodak-style Gold 200", "1996",
                    "Warm golden afternoon tones, creamy highlights, nostalgic consumer 35mm.",
                    Family.FILM_90S, 0xFFF2B63D, 200,
                    0.08f, 0.24f, -0.02f, 1.06f, 0.032f, 0.68f, 1.08f, 0.14f,
                    new float[]{0.012f, 0.004f, -0.016f},
                    new float[]{0.052f, 0.024f, -0.030f},
                    new float[]{
                            1.04f, 0.02f, -0.03f,
                            0.01f, 0.99f, 0.00f,
                            -0.02f, 0.03f, 0.94f
                    },
                    0.042f, 1.15f, 0.06f, 0.18f, 0.80f, 0.24f, 0.15f, -0.10f,
                    false, DEFAULT_BW, 0.08f, 0.18f
            ),
            new FilmStock(
                    "superia400", "SUPERIA", "Fuji-style Superia 400", "1998",
                    "Signature emerald-green shadows, crisp magenta-kissed midtones, lively reds.",
                    Family.FILM_90S, 0xFF39B56A, 400,
                    0.03f, -0.06f, 0.06f, 1.10f, 0.028f, 0.62f, 1.10f, 0.18f,
                    new float[]{-0.022f, 0.026f, 0.016f},
                    new float[]{0.022f, 0.010f, -0.012f},
                    new float[]{
                            0.99f, -0.02f, 0.03f,
                            -0.02f, 1.03f, -0.01f,
                            0.00f, 0.03f, 0.99f
                    },
                    0.055f, 1.25f, 0.10f, 0.15f, 0.65f, 0.26f, 0.20f, -0.08f,
                    false, DEFAULT_BW, -0.22f, 0.08f
            ),
            new FilmStock(
                    "portra400", "PORTRA", "Soft Portrait 400", "2001",
                    "Airy wide dynamic range, peach-warm skin, gentle pastel shadows.",
                    Family.FILM_90S, 0xFFE8B090, 400,
                    0.14f, 0.14f, 0.03f, 0.95f, 0.044f, 0.84f, 0.94f, 0.12f,
                    new float[]{0.008f, 0.008f, 0.018f},
                    new float[]{0.038f, 0.022f, -0.014f},
                    new float[]{
                            1.02f, 0.03f, -0.02f,
                            0.02f, 0.99f, 0.00f,
                            -0.01f, 0.02f, 0.96f
                    },
                    0.032f, 1.00f, 0.04f, 0.12f, 0.75f, 0.18f, 0.10f, -0.06f,
                    false, DEFAULT_BW, 0.06f, 0.26f
            ),
            new FilmStock(
                    "velvia50", "VELVIA 50", "Vivid Slide 50", "1995",
                    "Saturated daylight reversal slide, deep ink blacks, dramatic greens & blues.",
                    Family.FILM_90S, 0xFFE34B5E, 50,
                    -0.06f, -0.02f, 0.08f, 1.28f, 0.006f, 0.44f, 1.32f, 0.22f,
                    new float[]{-0.010f, -0.004f, 0.020f},
                    new float[]{0.026f, -0.004f, -0.008f},
                    new float[]{
                            1.06f, -0.04f, 0.00f,
                            -0.03f, 1.06f, -0.02f,
                            0.02f, -0.02f, 1.05f
                    },
                    0.020f, 0.85f, 0.02f, 0.08f, 0.60f, 0.30f, 0.08f, 0.08f,
                    false, DEFAULT_BW, -0.14f, 0.10f
            ),
            new FilmStock(
                    "cine800t", "CINE 800T", "Tungsten Cinema 800T", "2000",
                    "Night-street teal shadows, warm sodium highlights, red-orange halation glow.",
                    Family.FILM_90S, 0xFFFF5938, 800,
                    0.04f, -0.32f, -0.02f, 1.12f, 0.034f, 0.72f, 1.04f, 0.16f,
                    new float[]{-0.028f, 0.012f, 0.042f},
                    new float[]{0.058f, 0.014f, -0.022f},
                    new float[]{
                            0.98f, 0.00f, 0.03f,
                            -0.02f, 1.00f, 0.03f,
                            0.01f, 0.04f, 1.06f
                    },
                    0.068f, 1.30f, 0.14f, 0.62f, 1.00f, 0.28f, 0.24f, -0.10f,
                    false, DEFAULT_BW, -0.18f, 0.10f
            ),
            new FilmStock(
                    "funsaver98", "FNSVR '98", "Disposable Flash '98", "1998",
                    "Lifted green-cast shadows, warm faded prints, punchy plastic-lens grain & vignette.",
                    Family.FILM_90S, 0xFF9AC93C, 800,
                    0.06f, 0.18f, -0.10f, 1.02f, 0.068f, 0.56f, 1.02f, 0.10f,
                    new float[]{-0.016f, 0.036f, -0.010f},
                    new float[]{0.046f, 0.026f, -0.036f},
                    new float[]{
                            1.02f, 0.04f, -0.04f,
                            0.00f, 1.04f, -0.02f,
                            -0.03f, 0.05f, 0.90f
                    },
                    0.095f, 1.65f, 0.24f, 0.30f, 0.72f, 0.58f, 0.65f, -0.35f,
                    false, DEFAULT_BW, 0.12f, 0.12f
            ),

            // ── 2000s CCD Digicams ───────────────────────────────────────────────
            new FilmStock(
                    "cyber03", "CYBER '03", "Cyber-shot CCD 2003", "2003",
                    "Cool cyan-silver Sony CCD tone, crisp edge sharpening, magenta shadow hint.",
                    Family.CCD_2000S, 0xFF45C4D6, 200,
                    -0.02f, -0.14f, 0.06f, 1.18f, 0.014f, 0.18f, 1.12f, 0.14f,
                    new float[]{0.008f, -0.004f, 0.024f},
                    new float[]{-0.010f, 0.012f, 0.022f},
                    new float[]{
                            0.97f, 0.00f, 0.02f,
                            0.00f, 1.01f, 0.01f,
                            0.02f, 0.01f, 1.04f
                    },
                    0.042f, 1.10f, 0.65f, 0.28f, 0.08f, 0.20f, 0.38f, 0.52f,
                    false, DEFAULT_BW, -0.10f, 0.04f
            ),
            new FilmStock(
                    "ixus05", "IXUS '05", "IXUS Glow CCD 2005", "2005",
                    "Rosy Canon compact CCD skin tones, glowing clipped whites, nostalgic warmth.",
                    Family.CCD_2000S, 0xFFF0788C, 100,
                    0.10f, 0.12f, 0.08f, 1.14f, 0.020f, 0.24f, 1.16f, 0.20f,
                    new float[]{0.014f, -0.004f, 0.008f},
                    new float[]{0.036f, 0.018f, 0.006f},
                    new float[]{
                            1.04f, 0.01f, -0.01f,
                            -0.01f, 1.00f, 0.02f,
                            0.01f, 0.00f, 1.02f
                    },
                    0.038f, 1.05f, 0.58f, 0.42f, 0.18f, 0.16f, 0.28f, 0.40f,
                    false, DEFAULT_BW, 0.02f, 0.24f
            ),
            new FilmStock(
                    "cool02", "COOL '02", "Coolpix Y2K Flash", "2002",
                    "Early Y2K compact punch: cool greenish highlights, crunchy contrast, party snapshot vibe.",
                    Family.CCD_2000S, 0xFF7FD970, 400,
                    -0.04f, -0.18f, -0.08f, 1.24f, 0.016f, 0.14f, 1.06f, 0.08f,
                    new float[]{-0.012f, 0.014f, 0.016f},
                    new float[]{-0.004f, 0.020f, -0.008f},
                    new float[]{
                            0.96f, 0.02f, 0.00f,
                            -0.01f, 1.04f, -0.01f,
                            0.01f, 0.02f, 0.99f
                    },
                    0.056f, 1.35f, 0.78f, 0.24f, 0.04f, 0.28f, 0.46f, 0.68f,
                    false, DEFAULT_BW, -0.08f, 0.00f
            ),
            new FilmStock(
                    "grccd", "GR-CCD", "High-Contrast CCD", "2006",
                    "Cult street-compact CCD: deep ink shadows, muted earthy greens, crisp micro-contrast.",
                    Family.CCD_2000S, 0xFF8AA3B5, 400,
                    -0.08f, 0.04f, -0.02f, 1.26f, 0.010f, 0.48f, 0.88f, 0.06f,
                    new float[]{-0.010f, 0.002f, 0.010f},
                    new float[]{0.022f, 0.016f, -0.012f},
                    new float[]{
                            1.02f, 0.01f, -0.02f,
                            0.00f, 1.00f, 0.00f,
                            -0.02f, 0.01f, 0.95f
                    },
                    0.062f, 1.15f, 0.22f, 0.14f, 0.35f, 0.34f, 0.18f, 0.54f,
                    false, DEFAULT_BW, 0.14f, 0.08f
            ),

            // ── Classic Monochrome ───────────────────────────────────────────────
            new FilmStock(
                    "trix400", "TRI-X 400", "Classic Tri-X 400", "1994",
                    "Punchy pushed silver gelatin B&W, dramatic skies, gritty cubic grain.",
                    Family.MONOCHROME, 0xFFE6E6E0, 400,
                    -0.02f, 0.00f, 0.00f, 1.32f, 0.024f, 0.58f, 0.00f, 0.00f,
                    new float[]{0.004f, 0.002f, 0.000f},
                    new float[]{0.010f, 0.006f, -0.004f},
                    IDENTITY,
                    0.082f, 1.40f, 0.00f, 0.18f, 0.15f, 0.30f, 0.00f, 0.18f,
                    true, new float[]{0.44f, 0.44f, 0.12f}, 0.0f, 0.0f
            ),
            new FilmStock(
                    "hp5", "HP5 400", "Documentary HP5 400", "1999",
                    "Matte lifted charcoal shadows, creamy midtone grays, forgiving fine grain.",
                    Family.MONOCHROME, 0xFF9EA3A8, 400,
                    0.06f, 0.00f, 0.00f, 1.04f, 0.062f, 0.78f, 0.00f, 0.00f,
                    new float[]{0.000f, 0.002f, 0.006f},
                    new float[]{0.010f, 0.008f, 0.002f},
                    IDENTITY,
                    0.060f, 1.22f, 0.00f, 0.10f, 0.10f, 0.22f, 0.00f, -0.06f,
                    true, new float[]{0.32f, 0.54f, 0.14f}, 0.0f, 0.0f
            )
    };

    public static FilmStock byId(String id) {
        for (FilmStock s : ALL) {
            if (s.id.equals(id)) return s;
        }
        return ALL[0];
    }
}
