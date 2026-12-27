package com.chroma98.camera.camera;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import com.chroma98.camera.gl.OffscreenRenderer;
import com.chroma98.camera.model.CameraState;
import com.chroma98.camera.model.CaptureSettings;
import com.chroma98.camera.model.FilmStock;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Develops full-resolution photos through the OpenGL ES film shader, stamps authentic
 * 90s/2000s quartz LED dates and optional borders, and writes JPEGs to DCIM/Chroma98.
 */
public final class MediaSaver {

    public static final class SavedResult {
        public final Uri gradedUri;
        public final Bitmap previewGraded;
        public final Bitmap previewOriginal;
        public final String filename;
        public final String stockName;

        public SavedResult(Uri gradedUri, Bitmap previewGraded, Bitmap previewOriginal, String filename, String stockName) {
            this.gradedUri = gradedUri;
            this.previewGraded = previewGraded;
            this.previewOriginal = previewOriginal;
            this.filename = filename;
            this.stockName = stockName;
        }
    }

    private MediaSaver() {}

    public static SavedResult processAndSaveJpeg(Context ctx, byte[] jpegBytes, CaptureSettings settings) throws IOException {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap decoded = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.length, opts);
        if (decoded == null) throw new IOException("Could not decode captured JPEG");

        ExifInterface srcExif = new ExifInterface(new ByteArrayInputStream(jpegBytes));
        int orient = srcExif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        Bitmap upright = applyExifAndMirror(decoded, orient, settings.mirrorHorizontal);
        if (upright != decoded) decoded.recycle();

        return developBitmap(ctx, upright, settings, srcExif);
    }

    public static SavedResult processAndSaveUri(Context ctx, Uri uri, CaptureSettings settings) throws IOException {
        ContentResolver cr = ctx.getContentResolver();
        int orient = ExifInterface.ORIENTATION_NORMAL;
        ExifInterface srcExif = null;
        try (InputStream exifStream = cr.openInputStream(uri)) {
            if (exifStream != null) {
                srcExif = new ExifInterface(exifStream);
                orient = srcExif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            }
        } catch (Exception ignored) {}

        // Measure image bounds first to avoid OOM on giant 50MP imports
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream is = cr.openInputStream(uri)) {
            BitmapFactory.decodeStream(is, null, bounds);
        }
        int sample = 1;
        int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
        while (maxDim / sample > 4096) sample *= 2;

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap decoded;
        try (InputStream is = cr.openInputStream(uri)) {
            decoded = BitmapFactory.decodeStream(is, null, opts);
        }
        if (decoded == null) throw new IOException("Failed to decode selected image");

        Bitmap upright = applyExifAndMirror(decoded, orient, false);
        if (upright != decoded) decoded.recycle();

        return developBitmap(ctx, upright, settings, srcExif);
    }

    private static SavedResult developBitmap(Context ctx, Bitmap upright, CaptureSettings settings, ExifInterface srcExif) throws IOException {
        // 1. Crop to selected aspect ratio
        boolean landscape = upright.getWidth() > upright.getHeight();
        float targetAspect = settings.aspectRatio.portraitWH;
        if (settings.aspectRatio != CameraState.AspectRatio.RATIO_1_1 && landscape) {
            targetAspect = 1f / targetAspect;
        }
        Bitmap cropped = centerCropAspect(upright, targetAspect);
        if (cropped != upright) upright.recycle();

        // Keep scaled comparison original for Before/After viewer
        Bitmap previewOrig = scaleDown(cropped, 1280);

        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        String baseName = "C98_" + settings.stock.id.toUpperCase(Locale.US) + "_" + stamp;

        // 2. Optionally save untouched original
        if (settings.saveOriginal) {
            saveToGallery(ctx, cropped, baseName + "_ORIG.jpg", srcExif, null);
        }

        // 3. Process full-res bitmap through OpenGL ES 3.0 shader
        Bitmap graded = OffscreenRenderer.process(cropped, settings);
        cropped.recycle();

        // 4. Optional quartz orange date stamp
        if (settings.dateStampMode != CameraState.DateStampMode.OFF) {
            drawQuartzDateStamp(graded, formatDateStamp(settings.dateStampMode));
        }

        // 5. Optional 35mm film border or instant polaroid frame
        Bitmap finalBmp = applyFrameBorder(graded, settings.borderMode, settings.stock);
        if (finalBmp != graded) graded.recycle();

        // 6. Save graded photo to DCIM/Chroma98
        String fileName = baseName + ".jpg";
        Uri outUri = saveToGallery(ctx, finalBmp, fileName, srcExif, settings.stock);

        Bitmap previewGraded = scaleDown(finalBmp, 1280);
        finalBmp.recycle();

        return new SavedResult(outUri, previewGraded, previewOrig, fileName, settings.stock.fullName);
    }

    public static String formatDateStamp(CameraState.DateStampMode mode) {
        Date now = new Date();
        String mmdd = new SimpleDateFormat("MM dd", Locale.US).format(now);
        switch (mode) {
            case RETRO_98:
                return "'98 " + mmdd;
            case RETRO_04:
                return "'04 " + mmdd;
            case TODAY:
            default:
                return new SimpleDateFormat("''yy MM dd", Locale.US).format(now);
        }
    }

    private static Bitmap applyExifAndMirror(Bitmap src, int orientation, boolean mirrorH) {
        Matrix m = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_ROTATE_90:  m.postRotate(90); break;
            case ExifInterface.ORIENTATION_ROTATE_180: m.postRotate(180); break;
            case ExifInterface.ORIENTATION_ROTATE_270: m.postRotate(270); break;
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: m.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL: m.postScale(1, -1); break;
            case ExifInterface.ORIENTATION_TRANSPOSE:
                m.postRotate(90);
                m.postScale(-1, 1);
                break;
            case ExifInterface.ORIENTATION_TRANSVERSE:
                m.postRotate(270);
                m.postScale(-1, 1);
                break;
            default:
                break;
        }
        if (mirrorH) {
            m.postScale(-1, 1);
        }
        if (m.isIdentity()) return src;
        return Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
    }

    private static Bitmap centerCropAspect(Bitmap src, float targetAspect) {
        int w = src.getWidth();
        int h = src.getHeight();
        float curAspect = (float) w / (float) h;
        if (Math.abs(curAspect - targetAspect) < 0.015f) return src;
        int cw = w;
        int ch = h;
        if (curAspect > targetAspect) {
            cw = Math.max(1, Math.round(h * targetAspect));
        } else {
            ch = Math.max(1, Math.round(w / targetAspect));
        }
        int x = (w - cw) / 2;
        int y = (h - ch) / 2;
        return Bitmap.createBitmap(src, x, y, cw, ch);
    }

    private static void drawQuartzDateStamp(Bitmap bmp, String text) {
        Canvas canvas = new Canvas(bmp);
        int w = bmp.getWidth();
        int h = bmp.getHeight();
        float minDim = Math.min(w, h);
        float textSize = Math.max(26f, minDim * 0.044f);
        float marginX = w * 0.055f;
        float marginY = h * 0.052f;

        Typeface mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);

        // Soft orange LED glow halo underneath
        Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        glow.setTypeface(mono);
        glow.setTextSize(textSize);
        glow.setLetterSpacing(0.14f);
        glow.setColor(0xFFFF4D00);
        glow.setAlpha(180);
        glow.setTextAlign(Paint.Align.RIGHT);
        glow.setMaskFilter(new BlurMaskFilter(textSize * 0.30f, BlurMaskFilter.Blur.NORMAL));
        canvas.drawText(text, w - marginX, h - marginY, glow);

        // Crisp hot amber-orange quartz core
        Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
        core.setTypeface(mono);
        core.setTextSize(textSize);
        core.setLetterSpacing(0.14f);
        core.setColor(0xFFFF9538);
        core.setAlpha(235);
        core.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(text, w - marginX, h - marginY, core);
    }

    private static Bitmap applyFrameBorder(Bitmap src, CameraState.BorderMode mode, FilmStock stock) {
        if (mode == CameraState.BorderMode.NONE) return src;
        int w = src.getWidth();
        int h = src.getHeight();
        float minDim = Math.min(w, h);

        if (mode == CameraState.BorderMode.FILM_35MM) {
            int padSide = Math.round(minDim * 0.045f);
            int padTop = Math.round(minDim * 0.045f);
            int padBot = Math.round(minDim * 0.090f);
            Bitmap out = Bitmap.createBitmap(w + padSide * 2, h + padTop + padBot, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            c.drawColor(Color.rgb(12, 12, 14));
            c.drawBitmap(src, padSide, padTop, null);

            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
            p.setTextSize(Math.max(18f, minDim * 0.024f));
            p.setColor(0xFFD99A3B);
            p.setLetterSpacing(0.12f);
            c.drawText("CHROMA98  •  " + stock.shortName, padSide + 6, h + padTop + padBot * 0.62f, p);
            p.setTextAlign(Paint.Align.RIGHT);
            p.setColor(0xFF9C7C46);
            c.drawText("ISO " + stock.isoTag + "  36A", w + padSide - 6, h + padTop + padBot * 0.62f, p);
            return out;
        }

        // INSTANT Polaroid-style warm paper border
        int pad = Math.round(minDim * 0.06f);
        int chin = Math.round(minDim * 0.22f);
        Bitmap out = Bitmap.createBitmap(w + pad * 2, h + pad + chin, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(Color.rgb(245, 242, 234));
        c.drawBitmap(src, pad, pad, null);

        // Subtle inner edge shadow
        Paint edge = new Paint();
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(2f, minDim * 0.002f));
        edge.setColor(0x28000000);
        c.drawRect(pad, pad, pad + w, pad + h, edge);

        // Handwritten-style clean label on chin
        Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        label.setTypeface(Typeface.create(Typeface.SERIF, Typeface.ITALIC));
        label.setTextSize(Math.max(22f, minDim * 0.042f));
        label.setColor(0xCC3B3732);
        label.setTextAlign(Paint.Align.CENTER);
        c.drawText(stock.fullName + "  •  " + stock.era, (w + pad * 2) / 2f, h + pad + chin * 0.56f, label);
        return out;
    }

    private static Bitmap scaleDown(Bitmap src, int maxEdge) {
        int w = src.getWidth();
        int h = src.getHeight();
        int max = Math.max(w, h);
        if (max <= maxEdge) return src.copy(Bitmap.Config.ARGB_8888, false);
        float s = (float) maxEdge / (float) max;
        return Bitmap.createScaledBitmap(src, Math.max(1, Math.round(w * s)), Math.max(1, Math.round(h * s)), true);
    }

    private static Uri saveToGallery(Context ctx, Bitmap bmp, String displayName, ExifInterface srcExif, FilmStock stock) throws IOException {
        ContentResolver cr = ctx.getContentResolver();
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Images.Media.DISPLAY_NAME, displayName);
            cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            cv.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_DCIM + "/Chroma98");
            cv.put(MediaStore.Images.Media.IS_PENDING, 1);
            Uri uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) throw new IOException("MediaStore insert returned null");

            File tmp = File.createTempFile("c98_", ".jpg", ctx.getCacheDir());
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                bmp.compress(Bitmap.CompressFormat.JPEG, 96, fos);
            }
            writeExif(tmp.getAbsolutePath(), srcExif, stock);

            try (OutputStream os = cr.openOutputStream(uri);
                 InputStream is = new java.io.FileInputStream(tmp)) {
                if (os == null) throw new IOException("Could not open MediaStore OutputStream");
                byte[] buf = new byte[16384];
                int n;
                while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
            } finally {
                tmp.delete();
            }

            cv.clear();
            cv.put(MediaStore.Images.Media.IS_PENDING, 0);
            cr.update(uri, cv, null, null);
            return uri;
        } else {
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "Chroma98");
            if (!dir.exists()) dir.mkdirs();
            File out = new File(dir, displayName);
            try (FileOutputStream fos = new FileOutputStream(out)) {
                bmp.compress(Bitmap.CompressFormat.JPEG, 96, fos);
            }
            writeExif(out.getAbsolutePath(), srcExif, stock);
            return Uri.fromFile(out);
        }
    }

    private static void writeExif(String path, ExifInterface src, FilmStock stock) {
        try {
            ExifInterface dst = new ExifInterface(path);
            dst.setAttribute(ExifInterface.TAG_ORIENTATION, String.valueOf(ExifInterface.ORIENTATION_NORMAL));
            dst.setAttribute(ExifInterface.TAG_SOFTWARE, "Chroma98 Film/CCD" + (stock != null ? " - " + stock.fullName : " (Original)"));
            if (src != null) {
                copyTag(src, dst, ExifInterface.TAG_MAKE);
                copyTag(src, dst, ExifInterface.TAG_MODEL);
                copyTag(src, dst, ExifInterface.TAG_F_NUMBER);
                copyTag(src, dst, ExifInterface.TAG_EXPOSURE_TIME);
                copyTag(src, dst, ExifInterface.TAG_ISO_SPEED_RATINGS);
                copyTag(src, dst, ExifInterface.TAG_FOCAL_LENGTH);
                copyTag(src, dst, ExifInterface.TAG_DATETIME_ORIGINAL);
            } else {
                dst.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL,
                        new SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(new Date()));
            }
            dst.saveAttributes();
        } catch (Exception ignored) {}
    }

    private static void copyTag(ExifInterface src, ExifInterface dst, String tag) {
        String v = src.getAttribute(tag);
        if (v != null && !v.isEmpty()) dst.setAttribute(tag, v);
    }
}
