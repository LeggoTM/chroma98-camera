package com.chroma98.camera.gl;

import android.opengl.GLES30;
import com.chroma98.camera.model.FilmStock;

/**
 * Shared GLSL ES 3.00 color science shaders for both the live Camera2 viewfinder
 * (samplerExternalOES) and full-resolution offscreen GPU export (sampler2D).
 */
public final class FilmShaders {

    private FilmShaders() {}

    public static String vertexShader() {
        return "#version 300 es\n"
                + "in vec4 aPosition;\n"
                + "in vec2 aTexCoord;\n"
                + "uniform mat4 uTexMatrix;\n"
                + "out vec2 vUv;\n"
                + "out vec2 vRawUv;\n"
                + "void main() {\n"
                + "    gl_Position = aPosition;\n"
                + "    vRawUv = aTexCoord;\n"
                + "    vUv = (uTexMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;\n"
                + "}\n";
    }

    public static String fragmentShader(boolean externalOes) {
        String header = externalOes
                ? "#version 300 es\n"
                  + "#extension GL_OES_EGL_image_external_essl3 : require\n"
                  + "precision highp float;\n"
                  + "uniform samplerExternalOES uTex;\n"
                : "#version 300 es\n"
                  + "precision highp float;\n"
                  + "uniform sampler2D uTex;\n";

        return header
                + "in vec2 vUv;\n"
                + "in vec2 vRawUv;\n"
                + "out vec4 fragColor;\n"
                + "\n"
                + "uniform vec2 uTexelSize;\n"
                + "uniform vec2 uResolution;\n"
                + "uniform float uTime;\n"
                + "uniform float uIntensity;\n"
                + "\n"
                + "// Color science uniforms\n"
                + "uniform float uExposureBias;\n"
                + "uniform float uTemperature;\n"
                + "uniform float uTint;\n"
                + "uniform float uContrast;\n"
                + "uniform float uFade;\n"
                + "uniform float uShoulder;\n"
                + "uniform float uSaturation;\n"
                + "uniform float uVibrance;\n"
                + "uniform vec3 uShadowTint;\n"
                + "uniform vec3 uHighlightTint;\n"
                + "uniform mat3 uColorMatrix;\n"
                + "uniform float uGreenShift;\n"
                + "uniform float uSkinWarmth;\n"
                + "\n"
                + "// Texture & optics uniforms\n"
                + "uniform float uGrainAmount;\n"
                + "uniform float uGrainSize;\n"
                + "uniform float uChromaNoise;\n"
                + "uniform float uHalationAmount;\n"
                + "uniform float uHalationWarmth;\n"
                + "uniform float uVignetteAmount;\n"
                + "uniform float uChromaAberration;\n"
                + "uniform float uSharpenAmount;\n"
                + "uniform int uMonochrome;\n"
                + "uniform vec3 uBwWeights;\n"
                + "\n"
                + "float hash12(vec2 p) {\n"
                + "    vec3 p3 = fract(vec3(p.xyx) * 0.1031);\n"
                + "    p3 += dot(p3, p3.yzx + 33.33);\n"
                + "    return fract((p3.x + p3.y) * p3.z);\n"
                + "}\n"
                + "\n"
                + "float valueNoise(vec2 p) {\n"
                + "    vec2 i = floor(p);\n"
                + "    vec2 f = fract(p);\n"
                + "    vec2 u = f * f * (3.0 - 2.0 * f);\n"
                + "    float a = hash12(i);\n"
                + "    float b = hash12(i + vec2(1.0, 0.0));\n"
                + "    float c = hash12(i + vec2(0.0, 1.0));\n"
                + "    float d = hash12(i + vec2(1.0, 1.0));\n"
                + "    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);\n"
                + "}\n"
                + "\n"
                + "float lumaOf(vec3 c) {\n"
                + "    return dot(c, vec3(0.2126, 0.7152, 0.0722));\n"
                + "}\n"
                + "\n"
                + "vec3 sampleClamped(vec2 uv) {\n"
                + "    return texture(uTex, clamp(uv, 0.001, 0.999)).rgb;\n"
                + "}\n"
                + "\n"
                + "// Filmic H&D toe/midtone/shoulder curve per channel\n"
                + "vec3 applyFilmCurve(vec3 c, float contrast, float fade, float shoulder) {\n"
                + "    // Soft highlight shoulder roll-off (strong for 35mm, minimal for crisp CCD)\n"
                + "    vec3 rolled = c / (1.0 + shoulder * 0.42 * max(c - 0.52, vec3(0.0)));\n"
                + "    vec3 mixHigh = mix(c, rolled * (1.0 + shoulder * 0.19), shoulder);\n"
                + "    mixHigh = clamp(mixHigh, 0.0, 1.0);\n"
                + "    // Symmetric S-curve contrast centered around mid-gray\n"
                + "    vec3 curved = mixHigh - 0.5;\n"
                + "    vec3 s = smoothstep(0.0, 1.0, mixHigh);\n"
                + "    float sAmt = clamp((contrast - 1.0) * 1.15, -0.45, 0.75);\n"
                + "    if (sAmt >= 0.0) {\n"
                + "        mixHigh = mix(mixHigh, s, sAmt);\n"
                + "    } else {\n"
                + "        mixHigh = clamp(0.5 + curved * (1.0 + sAmt * 0.65), 0.0, 1.0);\n"
                + "    }\n"
                + "    // Matte shadow toe lift (film black point)\n"
                + "    mixHigh = fade + mixHigh * (1.0 - fade * 0.85);\n"
                + "    return clamp(mixHigh, 0.0, 1.0);\n"
                + "}\n"
                + "\n"
                + "void main() {\n"
                + "    vec2 centered = vRawUv - 0.5;\n"
                + "    float radial = length(centered);\n"
                + "\n"
                + "    // 1. Subtle lateral chromatic aberration (disposable / compact CCD lens fringing)\n"
                + "    vec2 caOffset = centered * (uChromaAberration * 0.0042 * radial * uIntensity);\n"
                + "    vec3 original = sampleClamped(vUv);\n"
                + "    vec3 src;\n"
                + "    if (uChromaAberration > 0.01 && uIntensity > 0.01) {\n"
                + "        src.r = sampleClamped(vUv + caOffset).r;\n"
                + "        src.g = original.g;\n"
                + "        src.b = sampleClamped(vUv - caOffset).b;\n"
                + "    } else {\n"
                + "        src = original;\n"
                + "    }\n"
                + "\n"
                + "    // 2. Micro-sharpening (2000s CCD crispness) or soft plastic-lens blur (disposable)\n"
                + "    if (abs(uSharpenAmount) > 0.02) {\n"
                + "        vec2 stepPx = uTexelSize * (uSharpenAmount < 0.0 ? 2.2 : 1.15);\n"
                + "        vec3 blur = (\n"
                + "            sampleClamped(vUv + vec2(stepPx.x, 0.0)) +\n"
                + "            sampleClamped(vUv - vec2(stepPx.x, 0.0)) +\n"
                + "            sampleClamped(vUv + vec2(0.0, stepPx.y)) +\n"
                + "            sampleClamped(vUv - vec2(0.0, stepPx.y))\n"
                + "        ) * 0.25;\n"
                + "        if (uSharpenAmount > 0.0) {\n"
                + "            // Unsharp mask clamped to avoid harsh ringing halos on hair/foliage\n"
                + "            vec3 detail = clamp(src - blur, vec3(-0.18), vec3(0.18));\n"
                + "            src = clamp(src + detail * (uSharpenAmount * 1.15), 0.0, 1.0);\n"
                + "        } else {\n"
                + "            src = mix(src, blur, clamp(-uSharpenAmount * 0.9, 0.0, 0.55));\n"
                + "        }\n"
                + "    }\n"
                + "\n"
                + "    // 3. Highlight halation (CineStill red-orange glow / IXUS soft highlight bloom)\n"
                + "    vec3 halation = vec3(0.0);\n"
                + "    if (uHalationAmount > 0.01) {\n"
                + "        float minDim = min(uResolution.x, uResolution.y);\n"
                + "        // Scale cleanly for both preview and full-res buffers\n"
                + "        vec2 r1 = uTexelSize * max(3.5, minDim * 0.0085);\n"
                + "        vec2 r2 = uTexelSize * max(8.0, minDim * 0.022);\n"
                + "        vec3 acc = vec3(0.0);\n"
                + "        for (int i = 0; i < 8; i++) {\n"
                + "            float ang = float(i) * 0.78539816;\n"
                + "            vec2 dir = vec2(cos(ang), sin(ang));\n"
                + "            vec3 s1 = sampleClamped(vUv + dir * r1);\n"
                + "            vec3 s2 = sampleClamped(vUv + dir * r2);\n"
                + "            float m1 = smoothstep(0.68, 0.99, lumaOf(s1));\n"
                + "            float m2 = smoothstep(0.72, 1.00, lumaOf(s2));\n"
                + "            acc += s1 * m1 * 0.65 + s2 * m2 * 0.35;\n"
                + "        }\n"
                + "        acc *= 0.125;\n"
                + "        vec3 warmHalo = vec3(1.00, 0.32, 0.11);\n"
                + "        vec3 ccdBloom = vec3(0.92, 0.96, 1.00);\n"
                + "        vec3 haloTint = mix(ccdBloom, warmHalo, uHalationWarmth);\n"
                + "        halation = acc * haloTint * (uHalationAmount * 0.92);\n"
                + "    }\n"
                + "\n"
                + "    // 4. Work in approximate linear light for exposure, WB & dye crosstalk\n"
                + "    vec3 lin = pow(max(src, vec3(0.0)), vec3(2.2));\n"
                + "    lin *= exp2(uExposureBias);\n"
                + "\n"
                + "    // Temperature & tint white-balance multipliers\n"
                + "    vec3 wb = vec3(\n"
                + "        1.0 + uTemperature * 0.24 + uTint * 0.06,\n"
                + "        1.0 - uTint * 0.12,\n"
                + "        1.0 - uTemperature * 0.24 + uTint * 0.06\n"
                + "    );\n"
                + "    lin = max(lin * wb, vec3(0.0));\n"
                + "\n"
                + "    // Film dye crosstalk / color matrix\n"
                + "    vec3 gradedLin = clamp(uColorMatrix * lin, 0.0, 4.0);\n"
                + "    vec3 col = pow(max(gradedLin, vec3(0.0)), vec3(1.0 / 2.2));\n"
                + "\n"
                + "    // 5. Monochrome conversion if active\n"
                + "    if (uMonochrome == 1) {\n"
                + "        float g = dot(col, uBwWeights);\n"
                + "        col = vec3(g);\n"
                + "    } else {\n"
                + "        // Subtle emulsion dye hue shifts (Fuji emerald greens, Kodak warm skin)\n"
                + "        float greenMask = clamp((col.g - max(col.r, col.b) * 0.88) * 3.0, 0.0, 1.0);\n"
                + "        col.r += greenMask * uGreenShift * 0.09;\n"
                + "        col.b -= greenMask * uGreenShift * 0.11;\n"
                + "        float skinMask = clamp((col.r - col.b) * 2.2, 0.0, 1.0)\n"
                + "                       * clamp(1.0 - abs(col.g - mix(col.r, col.b, 0.45)) * 3.0, 0.0, 1.0);\n"
                + "        col.r += skinMask * uSkinWarmth * 0.055;\n"
                + "        col.g += skinMask * uSkinWarmth * 0.022;\n"
                + "        col.b -= skinMask * uSkinWarmth * 0.026;\n"
                + "    }\n"
                + "\n"
                + "    // 6. Filmic H&D characteristic curve (toe fade, S-curve contrast, highlight shoulder)\n"
                + "    col = applyFilmCurve(col, uContrast, uFade, uShoulder);\n"
                + "\n"
                + "    // 7. Split toning (distinct shadow & highlight dye casts)\n"
                + "    float l = lumaOf(col);\n"
                + "    float shadowWeight = pow(max(1.0 - l, 0.0), 1.65);\n"
                + "    float highWeight = pow(max(l, 0.0), 1.55);\n"
                + "    col += uShadowTint * shadowWeight + uHighlightTint * highWeight;\n"
                + "    col = clamp(col, 0.0, 1.0);\n"
                + "\n"
                + "    // 8. Saturation & skin-safe vibrance\n"
                + "    if (uMonochrome == 0) {\n"
                + "        float gray = lumaOf(col);\n"
                + "        float satLevel = max(col.r, max(col.g, col.b)) - min(col.r, min(col.g, col.b));\n"
                + "        float vibBoost = uVibrance * (1.0 - satLevel);\n"
                + "        col = mix(vec3(gray), col, max(0.0, uSaturation + vibBoost));\n"
                + "        col = clamp(col, 0.0, 1.0);\n"
                + "    }\n"
                + "\n"
                + "    // 9. Add halation / CCD bloom before grain so grain sits on top of the glow\n"
                + "    col = 1.0 - (1.0 - col) * (1.0 - clamp(halation, 0.0, 0.92));\n"
                + "\n"
                + "    // 10. Luminance-weighted organic film grain & optional CCD chroma noise\n"
                + "    if (uGrainAmount > 0.001) {\n"
                + "        float refScale = max(0.65, min(uResolution.x, uResolution.y) / 1080.0);\n"
                + "        vec2 gCoord = (vRawUv * uResolution) / (refScale * uGrainSize * 1.15);\n"
                + "        float n1 = valueNoise(gCoord + vec2(uTime * 17.3, uTime * 9.7)) - 0.5;\n"
                + "        float n2 = hash12(floor(gCoord * 1.35) + vec2(uTime * 31.1, uTime * 13.9)) - 0.5;\n"
                + "        float lumaGrain = (n1 * 0.65 + n2 * 0.35);\n"
                + "        // Film grain peaks in shadows/midtones, softens in deep blacks & bright whites\n"
                + "        float grainMask = 0.35 + 0.65 * (1.0 - abs(l * 2.0 - 0.85));\n"
                + "        grainMask = clamp(grainMask, 0.2, 1.0);\n"
                + "        vec3 grainVec = vec3(lumaGrain);\n"
                + "        if (uChromaNoise > 0.01 && uMonochrome == 0) {\n"
                + "            float nr = hash12(floor(gCoord * 0.9) + vec2(12.3 + uTime * 7.1, 4.7)) - 0.5;\n"
                + "            float nb = hash12(floor(gCoord * 0.9) + vec2(51.9, 29.3 + uTime * 5.3)) - 0.5;\n"
                + "            grainVec = mix(grainVec, vec3(lumaGrain + nr * 0.7, lumaGrain * 0.85, lumaGrain + nb * 0.7), uChromaNoise * 0.65);\n"
                + "        }\n"
                + "        col = clamp(col + grainVec * (uGrainAmount * 1.45 * grainMask), 0.0, 1.0);\n"
                + "    }\n"
                + "\n"
                + "    // 11. Optical corner vignette\n"
                + "    if (uVignetteAmount > 0.005) {\n"
                + "        float vig = smoothstep(0.32, 0.92, radial);\n"
                + "        col *= 1.0 - vig * uVignetteAmount * 0.68;\n"
                + "    }\n"
                + "\n"
                + "    // Blend with original based on Intensity slider\n"
                + "    vec3 finalCol = mix(original, clamp(col, 0.0, 1.0), clamp(uIntensity, 0.0, 1.0));\n"
                + "    fragColor = vec4(finalCol, 1.0);\n"
                + "}\n";
    }

    /** Cached uniform locations for zero-allocation per-frame rendering. */
    public static final class Uniforms {
        public final int aPosition;
        public final int aTexCoord;
        public final int uTexMatrix;
        public final int uTex;
        public final int uTexelSize;
        public final int uResolution;
        public final int uTime;
        public final int uIntensity;
        public final int uExposureBias;
        public final int uTemperature;
        public final int uTint;
        public final int uContrast;
        public final int uFade;
        public final int uShoulder;
        public final int uSaturation;
        public final int uVibrance;
        public final int uShadowTint;
        public final int uHighlightTint;
        public final int uColorMatrix;
        public final int uGreenShift;
        public final int uSkinWarmth;
        public final int uGrainAmount;
        public final int uGrainSize;
        public final int uChromaNoise;
        public final int uHalationAmount;
        public final int uHalationWarmth;
        public final int uVignetteAmount;
        public final int uChromaAberration;
        public final int uSharpenAmount;
        public final int uMonochrome;
        public final int uBwWeights;

        private final float[] colMajorMatrix = new float[9];

        public Uniforms(int program) {
            aPosition = GLES30.glGetAttribLocation(program, "aPosition");
            aTexCoord = GLES30.glGetAttribLocation(program, "aTexCoord");
            uTexMatrix = GLES30.glGetUniformLocation(program, "uTexMatrix");
            uTex = GLES30.glGetUniformLocation(program, "uTex");
            uTexelSize = GLES30.glGetUniformLocation(program, "uTexelSize");
            uResolution = GLES30.glGetUniformLocation(program, "uResolution");
            uTime = GLES30.glGetUniformLocation(program, "uTime");
            uIntensity = GLES30.glGetUniformLocation(program, "uIntensity");
            uExposureBias = GLES30.glGetUniformLocation(program, "uExposureBias");
            uTemperature = GLES30.glGetUniformLocation(program, "uTemperature");
            uTint = GLES30.glGetUniformLocation(program, "uTint");
            uContrast = GLES30.glGetUniformLocation(program, "uContrast");
            uFade = GLES30.glGetUniformLocation(program, "uFade");
            uShoulder = GLES30.glGetUniformLocation(program, "uShoulder");
            uSaturation = GLES30.glGetUniformLocation(program, "uSaturation");
            uVibrance = GLES30.glGetUniformLocation(program, "uVibrance");
            uShadowTint = GLES30.glGetUniformLocation(program, "uShadowTint");
            uHighlightTint = GLES30.glGetUniformLocation(program, "uHighlightTint");
            uColorMatrix = GLES30.glGetUniformLocation(program, "uColorMatrix");
            uGreenShift = GLES30.glGetUniformLocation(program, "uGreenShift");
            uSkinWarmth = GLES30.glGetUniformLocation(program, "uSkinWarmth");
            uGrainAmount = GLES30.glGetUniformLocation(program, "uGrainAmount");
            uGrainSize = GLES30.glGetUniformLocation(program, "uGrainSize");
            uChromaNoise = GLES30.glGetUniformLocation(program, "uChromaNoise");
            uHalationAmount = GLES30.glGetUniformLocation(program, "uHalationAmount");
            uHalationWarmth = GLES30.glGetUniformLocation(program, "uHalationWarmth");
            uVignetteAmount = GLES30.glGetUniformLocation(program, "uVignetteAmount");
            uChromaAberration = GLES30.glGetUniformLocation(program, "uChromaAberration");
            uSharpenAmount = GLES30.glGetUniformLocation(program, "uSharpenAmount");
            uMonochrome = GLES30.glGetUniformLocation(program, "uMonochrome");
            uBwWeights = GLES30.glGetUniformLocation(program, "uBwWeights");
        }

        public void applyStock(
                FilmStock s,
                float width,
                float height,
                float timeSeed,
                float intensity,
                float grainScale,
                float halationScale,
                float vignetteScale,
                float fadeOffset,
                float warmthOffset
        ) {
            GLES30.glUniform2f(uTexelSize, 1f / Math.max(1f, width), 1f / Math.max(1f, height));
            GLES30.glUniform2f(uResolution, width, height);
            GLES30.glUniform1f(uTime, timeSeed);
            GLES30.glUniform1f(uIntensity, intensity);
            GLES30.glUniform1f(uExposureBias, s.exposureBias);
            GLES30.glUniform1f(uTemperature, s.temperature + warmthOffset);
            GLES30.glUniform1f(uTint, s.tint);
            GLES30.glUniform1f(uContrast, s.contrast);
            GLES30.glUniform1f(uFade, Math.max(0f, Math.min(0.22f, s.fade + fadeOffset)));
            GLES30.glUniform1f(uShoulder, s.shoulder);
            GLES30.glUniform1f(uSaturation, s.saturation);
            GLES30.glUniform1f(uVibrance, s.vibrance);
            GLES30.glUniform3f(uShadowTint, s.shadowTint[0], s.shadowTint[1], s.shadowTint[2]);
            GLES30.glUniform3f(uHighlightTint, s.highlightTint[0], s.highlightTint[1], s.highlightTint[2]);

            // Convert row-major FilmStock 3x3 to GLSL column-major mat3
            float[] m = s.colorMatrix;
            colMajorMatrix[0] = m[0]; colMajorMatrix[1] = m[3]; colMajorMatrix[2] = m[6];
            colMajorMatrix[3] = m[1]; colMajorMatrix[4] = m[4]; colMajorMatrix[5] = m[7];
            colMajorMatrix[6] = m[2]; colMajorMatrix[7] = m[5]; colMajorMatrix[8] = m[8];
            GLES30.glUniformMatrix3fv(uColorMatrix, 1, false, colMajorMatrix, 0);

            GLES30.glUniform1f(uGreenShift, s.greenShift);
            GLES30.glUniform1f(uSkinWarmth, s.skinWarmth);
            GLES30.glUniform1f(uGrainAmount, s.grainAmount * grainScale);
            GLES30.glUniform1f(uGrainSize, s.grainSize);
            GLES30.glUniform1f(uChromaNoise, s.chromaNoise);
            GLES30.glUniform1f(uHalationAmount, s.halationAmount * halationScale);
            GLES30.glUniform1f(uHalationWarmth, s.halationWarmth);
            GLES30.glUniform1f(uVignetteAmount, s.vignetteAmount * vignetteScale);
            GLES30.glUniform1f(uChromaAberration, s.chromaAberration);
            GLES30.glUniform1f(uSharpenAmount, s.sharpenAmount);
            GLES30.glUniform1i(uMonochrome, s.monochrome ? 1 : 0);
            GLES30.glUniform3f(uBwWeights, s.bwWeights[0], s.bwWeights[1], s.bwWeights[2]);
        }
    }
}
