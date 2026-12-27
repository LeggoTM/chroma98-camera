# Chroma98 — 90s Film & 2000s CCD Camera for OnePlus 12

A lightweight (~76 KB), zero-dependency Android Camera2 + OpenGL ES 3.0 camera app designed specifically for the **OnePlus 12** (`0.6×` ultrawide, `1×` main Sony LYT-808, `3×` periscope telephoto, and front camera).

All color grading runs **100% offline on your phone's GPU** (Snapdragon 8 Gen 3 / Adreno 750) using the exact same GLSL ES 3.00 shader for both the live 60fps viewfinder and full-resolution exported photos.

---

## Install on OnePlus 12

The ready-to-install signed APK is at:
```
build/Chroma98-OnePlus12.apk
```

### Option A: Via ADB (USB)
```bash
adb install -r build/Chroma98-OnePlus12.apk
```

### Option B: Direct Sideload
1. Copy `build/Chroma98-OnePlus12.apk` to your phone.
2. Open it from **My Files** and allow *Install unknown apps* if prompted.
3. Grant **Camera** permission on first launch. Photos save to `DCIM/Chroma98/`.

---

## Film & CCD Stocks Included (12)

### 90s / 2000s 35mm Film
- **GOLD 200** — Warm golden-amber consumer negative, creamy highlights, lifted warm shadows.
- **SUPERIA** — Classic Fuji-style emerald-green shadows, magenta midtones, punchy reds.
- **PORTRA** — Soft airy portrait stock, wide highlight shoulder, peach-warm skin tones.
- **VELVIA 50** — Vivid daylight slide film, deep blacks, rich greens/blues/magentas.
- **CINE 800T** — Tungsten night cinema stock with cool teal shadows & red-orange halation glow.
- **FNSVR '98** — Disposable plastic-lens look: lifted green shadows, coarse grain, vignette & CA.

### 2000s CCD Digicams
- **CYBER '03** — Sony Cyber-shot inspired cool cyan-silver CCD with crisp sharpening.
- **IXUS '05** — Canon IXUS rosy warmth, glowing clipped highlights, subtle chroma noise.
- **COOL '02** — Y2K Coolpix punchy contrast, cool greenish highlights, crunchy party flash vibe.
- **GR-CCD** — High-contrast street compact CCD, deep blacks, muted earthy greens.

### Monochrome
- **TRI-X 400** — Gritty pushed silver-gelatin B&W with cubic grain.
- **HP5 400** — Gentle matte documentary B&W with lifted charcoal shadows.

---

## Controls & OnePlus 12 Tips
- **Lens switching:** Tap `.6×`, `1×`, `3×`, or `6×` pills (or pinch-to-zoom) — uses Camera2 `CONTROL_ZOOM_RATIO` for smooth lens transitions.
- **Exposure:** Drag vertically on the viewfinder to dial EV `-2.0` to `+2.0` (tap the EV badge to reset).
- **Focus & Meter:** Tap anywhere on the viewfinder.
- **Hardware shutter:** Press Volume Up or Volume Down.
- **Color Lab:** Tap the sliders icon to tune **Intensity**, **Grain**, **Halation**, **Vignette**, **Black Fade**, and **Warmth** live.
- **Develop existing photos:** Tap the Gallery icon to run any photo from your phone through the full-res GPU film shader.
- **Before / After compare:** Tap the thumbnail in the bottom-left and press-and-hold to toggle Original vs Graded.
- **Extras:** Quartz glowing LED date stamp (`LIVE`, `'98`, `'04`, `OFF`), borders (`FULL`, `35MM`, `INSTANT`), aspect ratios (`4:3`, `3:2`, `1:1`, `16:9`), and optional clean original copy (`_ORIG.jpg`).

> **Note:** For authentic film texture, `CameraController` requests `NOISE_REDUCTION_MODE_MINIMAL` on capture when supported by the sensor to avoid overly smooth digital denoising.

---

## Rebuild From Source
Zero Gradle or internet downloads required — uses Android SDK `build-tools/35.0.0` + `platforms/android-35`:

```bash
./build.sh
```
