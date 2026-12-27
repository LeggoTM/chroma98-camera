package com.chroma98.camera.camera;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.params.MeteringRectangle;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.util.Range;
import android.util.Rational;
import android.util.Size;
import android.view.Surface;

import com.chroma98.camera.model.CameraState;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Camera2 engine tuned for OnePlus 12 (Snapdragon 8 Gen 3 / LYT-808 + IMX581 + OV64B).
 * Uses CONTROL_ZOOM_RATIO on Android 11+ for smooth 0.6x / 1x / 3x lens transitions.
 */
public final class CameraController {
    private static final String TAG = "Chroma98.Camera";

    public interface Callback {
        void onCameraOpened(String infoSummary, float minZoom, float maxZoom, boolean hasFlash, boolean isFront);
        void onPhotoCaptured(byte[] jpegBytes, int sensorOrientation, boolean isFront);
        void onError(String message);
    }

    private final Context context;
    private final CameraManager manager;
    private final Callback callback;

    private HandlerThread bgThread;
    private Handler bgHandler;

    private CameraDevice cameraDevice;
    private CameraCaptureSession captureSession;
    private ImageReader imageReader;
    private volatile SurfaceTexture targetSurfaceTexture;
    private Surface previewSurface;

    private String rearCameraId;
    private String frontCameraId;
    private String activeCameraId;
    private CameraCharacteristics activeChars;

    private boolean isFront = false;
    private float minZoom = 1f;
    private float maxZoom = 6f;
    private float currentZoom = 1f;
    private float evOffset = 0f;
    private CameraState.FlashMode flashMode = CameraState.FlashMode.OFF;
    private int sensorOrientation = 90;
    private boolean hasFlash = false;
    private Size previewSize = new Size(1440, 1080);
    private Size captureSize = new Size(4096, 3072);
    private MeteringRectangle[] afRegions;
    private MeteringRectangle[] aeRegions;
    private volatile boolean isCapturing = false;

    public CameraController(Context context, Callback callback) {
        this.context = context.getApplicationContext();
        this.manager = (CameraManager) this.context.getSystemService(Context.CAMERA_SERVICE);
        this.callback = callback;
        discoverCameras();
    }

    private void discoverCameras() {
        try {
            String[] ids = manager.getCameraIdList();
            float bestRearScore = -1f;
            for (String id : ids) {
                CameraCharacteristics c = manager.getCameraCharacteristics(id);
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                if (facing == null) continue;
                if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                    float score = 0f;
                    // Prefer the multi-camera logical rear unit (covers 0.6x / 1x / 3x seamlessly on OnePlus 12)
                    int[] caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
                    if (caps != null) {
                        for (int cap : caps) {
                            if (cap == CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA) {
                                score += 100f;
                            }
                            if (cap == CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW) {
                                score += 10f;
                            }
                        }
                    }
                    Boolean flash = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                    if (Boolean.TRUE.equals(flash)) score += 20f;
                    if (Build.VERSION.SDK_INT >= 30) {
                        Range<Float> z = c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
                        if (z != null && z.getLower() < 0.9f) score += 50f;
                    }
                    if (score > bestRearScore) {
                        bestRearScore = score;
                        rearCameraId = id;
                    }
                } else if (facing == CameraCharacteristics.LENS_FACING_FRONT && frontCameraId == null) {
                    frontCameraId = id;
                }
            }
            if (rearCameraId == null && ids.length > 0) rearCameraId = ids[0];
        } catch (CameraAccessException e) {
            Log.e(TAG, "discoverCameras failed", e);
        }
    }

    public boolean isFrontCamera() { return isFront; }
    public float getMinZoom() { return minZoom; }
    public float getMaxZoom() { return maxZoom; }
    public float getCurrentZoom() { return currentZoom; }
    public Size getPreviewSize() { return previewSize; }
    public boolean hasFlash() { return hasFlash; }
    public boolean isCapturing() { return isCapturing; }

    public void startBackground() {
        if (bgThread != null) return;
        bgThread = new HandlerThread("Chroma98Camera");
        bgThread.start();
        bgHandler = new Handler(bgThread.getLooper());
    }

    public void stopBackground() {
        if (bgThread != null) {
            bgThread.quitSafely();
            try {
                bgThread.join(1000);
            } catch (InterruptedException ignored) {}
            bgThread = null;
            bgHandler = null;
        }
    }

    public void setSurfaceTexture(SurfaceTexture st) {
        SurfaceTexture prev = this.targetSurfaceTexture;
        this.targetSurfaceTexture = st;
        if (st != null && st != prev && cameraDevice != null && bgHandler != null) {
            Log.i(TAG, "SurfaceTexture changed while camera open; recreating capture session");
            bgHandler.post(this::createSession);
        }
    }

    @SuppressLint("MissingPermission")
    public void open(boolean front) {
        startBackground();
        closeCameraOnly();
        this.isFront = front && frontCameraId != null;
        this.activeCameraId = this.isFront ? frontCameraId : rearCameraId;
        if (activeCameraId == null) {
            callback.onError("No camera available on this device.");
            return;
        }
        try {
            activeChars = manager.getCameraCharacteristics(activeCameraId);
            Integer orient = activeChars.get(CameraCharacteristics.SENSOR_ORIENTATION);
            sensorOrientation = orient != null ? orient : (isFront ? 270 : 90);
            Boolean flash = activeChars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
            hasFlash = Boolean.TRUE.equals(flash);

            if (Build.VERSION.SDK_INT >= 30) {
                Range<Float> zr = activeChars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
                if (zr != null) {
                    minZoom = zr.getLower();
                    maxZoom = Math.min(12f, zr.getUpper());
                } else {
                    minZoom = 1f;
                    Float dz = activeChars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
                    maxZoom = dz != null ? Math.min(10f, dz) : 4f;
                }
            } else {
                minZoom = 1f;
                Float dz = activeChars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
                maxZoom = dz != null ? Math.min(10f, dz) : 4f;
            }
            currentZoom = Math.max(minZoom, Math.min(maxZoom, 1f));
            afRegions = null;
            aeRegions = null;

            chooseSizes(activeChars);

            if (imageReader != null) {
                imageReader.close();
            }
            imageReader = ImageReader.newInstance(captureSize.getWidth(), captureSize.getHeight(), ImageFormat.JPEG, 2);
            imageReader.setOnImageAvailableListener(reader -> {
                Image img = reader.acquireLatestImage();
                if (img == null) return;
                try {
                    ByteBuffer buf = img.getPlanes()[0].getBuffer();
                    byte[] bytes = new byte[buf.remaining()];
                    buf.get(bytes);
                    callback.onPhotoCaptured(bytes, sensorOrientation, isFront);
                } finally {
                    img.close();
                    isCapturing = false;
                }
            }, bgHandler);

            manager.openCamera(activeCameraId, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice camera) {
                    cameraDevice = camera;
                    createSession();
                    String summary = buildCameraSummary();
                    callback.onCameraOpened(summary, minZoom, maxZoom, hasFlash, isFront);
                }

                @Override
                public void onDisconnected(CameraDevice camera) {
                    camera.close();
                    cameraDevice = null;
                }

                @Override
                public void onError(CameraDevice camera, int error) {
                    camera.close();
                    cameraDevice = null;
                    callback.onError("Camera error code " + error);
                }
            }, bgHandler);
        } catch (Exception e) {
            Log.e(TAG, "open failed", e);
            callback.onError("Failed to open camera: " + e.getMessage());
        }
    }

    private String buildCameraSummary() {
        if (activeChars == null) return "Camera2";
        float[] focals = activeChars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
        float[] apertures = activeChars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES);
        String focal = (focals != null && focals.length > 0) ? String.format("%.1fmm", focals[0]) : "";
        String ap = (apertures != null && apertures.length > 0) ? String.format("f/%.1f", apertures[0]) : "";
        String mp = String.format("%.1fMP", (captureSize.getWidth() * captureSize.getHeight()) / 1_000_000f);
        return (isFront ? "Front " : "Rear ") + focal + " " + ap + " • " + mp;
    }

    private void chooseSizes(CameraCharacteristics c) {
        StreamConfigurationMap map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        if (map == null) return;

        // Capture: prefer largest 4:3 JPEG <= 16MP (OnePlus 12 outputs 4096x3072 = 12.6MP binned, ideal for film)
        Size[] jpegs = map.getOutputSizes(ImageFormat.JPEG);
        if (jpegs != null && jpegs.length > 0) {
            List<Size> list = new ArrayList<>(Arrays.asList(jpegs));
            Collections.sort(list, Comparator.comparingLong(s -> -((long) s.getWidth() * s.getHeight())));
            Size picked = list.get(0);
            for (Size s : list) {
                long px = (long) s.getWidth() * s.getHeight();
                float ratio = (float) s.getWidth() / s.getHeight();
                if (px <= 16_500_000L && px >= 7_000_000L && Math.abs(ratio - (4f / 3f)) < 0.08f) {
                    picked = s;
                    break;
                }
            }
            if ((long) picked.getWidth() * picked.getHeight() > 16_500_000L) {
                for (Size s : list) {
                    long px = (long) s.getWidth() * s.getHeight();
                    if (px <= 16_500_000L) {
                        picked = s;
                        break;
                    }
                }
            }
            captureSize = picked;
        }

        // Preview: prefer crisp 4:3 near 1440x1080 or 1920x1440 for sharp OLED viewfinder
        Size[] previews = map.getOutputSizes(SurfaceTexture.class);
        if (previews != null && previews.length > 0) {
            Size best = previews[0];
            int bestDiff = Integer.MAX_VALUE;
            for (Size s : previews) {
                float ratio = (float) s.getWidth() / s.getHeight();
                if (Math.abs(ratio - (4f / 3f)) > 0.08f) continue;
                if (s.getWidth() > 2048 || s.getHeight() > 1600) continue;
                int diff = Math.abs(s.getWidth() - 1440);
                if (diff < bestDiff) {
                    bestDiff = diff;
                    best = s;
                }
            }
            previewSize = best;
        }
    }

    private void createSession() {
        SurfaceTexture st = this.targetSurfaceTexture;
        if (cameraDevice == null || st == null || imageReader == null) return;
        try {
            if (captureSession != null) {
                try { captureSession.close(); } catch (Exception ignored) {}
                captureSession = null;
            }
            st.setDefaultBufferSize(previewSize.getWidth(), previewSize.getHeight());
            if (previewSurface != null) {
                try { previewSurface.release(); } catch (Exception ignored) {}
            }
            previewSurface = new Surface(st);

            List<Surface> outputs = Arrays.asList(previewSurface, imageReader.getSurface());
            cameraDevice.createCaptureSession(outputs, new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(CameraCaptureSession session) {
                    if (cameraDevice == null || st != targetSurfaceTexture) {
                        try { session.close(); } catch (Exception ignored) {}
                        return;
                    }
                    captureSession = session;
                    updateRepeatingPreview();
                }

                @Override
                public void onConfigureFailed(CameraCaptureSession session) {
                    callback.onError("Camera preview session configuration failed.");
                }
            }, bgHandler);
        } catch (Exception e) {
            Log.e(TAG, "createSession failed", e);
            callback.onError("Preview start failed: " + e.getMessage());
        }
    }

    public void toggleLens() {
        open(!isFront);
    }

    public void setZoom(float zoomRatio) {
        currentZoom = Math.max(minZoom, Math.min(maxZoom, zoomRatio));
        updateRepeatingPreview();
    }

    public void setEvOffset(float ev) {
        evOffset = Math.max(-2f, Math.min(2f, ev));
        updateRepeatingPreview();
    }

    public void setFlashMode(CameraState.FlashMode mode) {
        flashMode = mode;
        updateRepeatingPreview();
    }

    public void triggerFocus(float normX, float normY) {
        if (activeChars == null || cameraDevice == null || captureSession == null) return;
        Rect activeArray = activeChars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        if (activeArray == null) return;

        // Map portrait normalized tap (0..1, 0..1) into sensor coordinate space
        float sx = normY;
        float sy = isFront ? normX : (1f - normX);
        if (sensorOrientation == 270) {
            sx = 1f - normY;
            sy = normX;
        }
        int cx = activeArray.left + (int) (sx * activeArray.width());
        int cy = activeArray.top + (int) (sy * activeArray.height());
        int halfW = activeArray.width() / 12;
        int halfH = activeArray.height() / 12;
        Rect rect = new Rect(
                Math.max(activeArray.left, cx - halfW),
                Math.max(activeArray.top, cy - halfH),
                Math.min(activeArray.right, cx + halfW),
                Math.min(activeArray.bottom, cy + halfH)
        );
        MeteringRectangle mr = new MeteringRectangle(rect, MeteringRectangle.METERING_WEIGHT_MAX);
        afRegions = new MeteringRectangle[]{mr};
        aeRegions = new MeteringRectangle[]{mr};

        try {
            CaptureRequest.Builder b = cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            b.addTarget(previewSurface);
            applyCommonParams(b, false);
            b.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START);
            b.set(CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER, CameraMetadata.CONTROL_AE_PRECAPTURE_TRIGGER_START);
            captureSession.capture(b.build(), null, bgHandler);
            updateRepeatingPreview();
        } catch (Exception e) {
            Log.w(TAG, "triggerFocus failed", e);
        }
    }

    private void applyCommonParams(CaptureRequest.Builder b, boolean forCapture) {
        b.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO);
        b.set(CaptureRequest.CONTROL_AF_MODE,
                forCapture ? CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE : CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);

        if (afRegions != null) {
            Integer maxAf = activeChars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF);
            if (maxAf != null && maxAf > 0) b.set(CaptureRequest.CONTROL_AF_REGIONS, afRegions);
        }
        if (aeRegions != null) {
            Integer maxAe = activeChars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE);
            if (maxAe != null && maxAe > 0) b.set(CaptureRequest.CONTROL_AE_REGIONS, aeRegions);
        }

        // EV compensation
        Range<Integer> evRange = activeChars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE);
        Rational evStep = activeChars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP);
        if (evRange != null && evStep != null && evStep.floatValue() > 0f) {
            int idx = Math.round(evOffset / evStep.floatValue());
            idx = Math.max(evRange.getLower(), Math.min(evRange.getUpper(), idx));
            b.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, idx);
        }

        // Flash control
        if (hasFlash && !isFront) {
            switch (flashMode) {
                case OFF:
                    b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
                    b.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF);
                    break;
                case AUTO:
                    b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH);
                    b.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF);
                    break;
                case ON:
                    b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH);
                    b.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_SINGLE);
                    break;
                case TORCH:
                    b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
                    b.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH);
                    break;
            }
        }

        // Optical zoom ratio (Android 11+ switches physical lenses on OnePlus 12!)
        if (Build.VERSION.SDK_INT >= 30) {
            b.set(CaptureRequest.CONTROL_ZOOM_RATIO, currentZoom);
        } else {
            Rect active = activeChars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
            if (active != null && currentZoom > 1f) {
                int cw = (int) (active.width() / currentZoom);
                int ch = (int) (active.height() / currentZoom);
                int left = active.left + (active.width() - cw) / 2;
                int top = active.top + (active.height() - ch) / 2;
                b.set(CaptureRequest.SCALER_CROP_REGION, new Rect(left, top, left + cw, top + ch));
            }
        }

        // Film-friendly noise reduction: avoid heavy smartphone watercolor smoothing
        if (forCapture) {
            b.set(CaptureRequest.JPEG_QUALITY, (byte) 96);
            int[] nrModes = activeChars.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES);
            if (nrModes != null) {
                for (int m : nrModes) {
                    if (m == CaptureRequest.NOISE_REDUCTION_MODE_MINIMAL) {
                        b.set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_MINIMAL);
                        break;
                    }
                }
            }
            int[] edgeModes = activeChars.get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES);
            if (edgeModes != null) {
                for (int m : edgeModes) {
                    if (m == CaptureRequest.EDGE_MODE_FAST) {
                        b.set(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_FAST);
                        break;
                    }
                }
            }
        }
    }

    private void updateRepeatingPreview() {
        if (cameraDevice == null || captureSession == null || previewSurface == null) return;
        if (!previewSurface.isValid()) {
            createSession();
            return;
        }
        try {
            CaptureRequest.Builder b = cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            b.addTarget(previewSurface);
            applyCommonParams(b, false);
            captureSession.setRepeatingRequest(b.build(), null, bgHandler);
        } catch (Exception e) {
            Log.w(TAG, "updateRepeatingPreview failed", e);
        }
    }

    public void takePhoto(int deviceOrientationDeg) {
        if (isCapturing || cameraDevice == null || captureSession == null || imageReader == null) return;
        isCapturing = true;
        try {
            CaptureRequest.Builder b = cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            b.addTarget(imageReader.getSurface());
            applyCommonParams(b, true);

            // Compute JPEG orientation tag matching device orientation
            int jpegOrientation;
            if (isFront) {
                jpegOrientation = (sensorOrientation + deviceOrientationDeg + 360) % 360;
            } else {
                jpegOrientation = (sensorOrientation - deviceOrientationDeg + 360) % 360;
            }
            b.set(CaptureRequest.JPEG_ORIENTATION, jpegOrientation);

            captureSession.capture(b.build(), new CameraCaptureSession.CaptureCallback() {
                @Override
                public void onCaptureCompleted(CameraCaptureSession session, CaptureRequest request, TotalCaptureResult result) {
                    // Photo bytes arrive in ImageReader callback
                }
            }, bgHandler);
        } catch (Exception e) {
            isCapturing = false;
            Log.e(TAG, "takePhoto failed", e);
            callback.onError("Capture failed: " + e.getMessage());
        }
    }

    public void closeCameraOnly() {
        if (captureSession != null) {
            captureSession.close();
            captureSession = null;
        }
        if (cameraDevice != null) {
            cameraDevice.close();
            cameraDevice = null;
        }
        if (previewSurface != null) {
            previewSurface.release();
            previewSurface = null;
        }
        if (imageReader != null) {
            imageReader.close();
            imageReader = null;
        }
        isCapturing = false;
    }

    public void release() {
        closeCameraOnly();
        stopBackground();
    }
}
