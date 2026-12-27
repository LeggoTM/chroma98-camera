package com.chroma98.camera;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.opengl.GLSurfaceView;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.OrientationEventListener;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.chroma98.camera.camera.CameraController;
import com.chroma98.camera.camera.MediaSaver;
import com.chroma98.camera.gl.ViewfinderRenderer;
import com.chroma98.camera.model.CameraState;
import com.chroma98.camera.model.CaptureSettings;
import com.chroma98.camera.model.FilmStock;
import com.chroma98.camera.ui.CompareDialog;
import com.chroma98.camera.ui.FilmStripView;
import com.chroma98.camera.ui.FocusReticleView;
import com.chroma98.camera.ui.FramingOverlayView;
import com.chroma98.camera.ui.SettingsSheetView;
import com.chroma98.camera.ui.ShutterButtonView;
import com.chroma98.camera.ui.TuningSheetView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Chroma98 — 90s/2000s Film & CCD Digicam camera app built for OnePlus 12.
 * Pure Android SDK Camera2 + OpenGL ES 3.0 live viewfinder & full-res GPU export.
 */
public class MainActivity extends Activity implements CameraController.Callback {
    private static final int REQ_CAMERA = 1001;
    private static final int REQ_GALLERY = 1002;
    private static final String PREFS = "chroma98_prefs";

    private final CameraState state = new CameraState();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService exportExec = Executors.newSingleThreadExecutor();

    private CameraController cameraController;
    private ViewfinderRenderer renderer;
    private GLSurfaceView glView;
    private FramingOverlayView overlayView;
    private FocusReticleView focusReticle;
    private FilmStripView filmStrip;
    private ShutterButtonView shutterButton;
    private TuningSheetView tuningSheet;
    private ImageView thumbView;
    private ImageButton flashBtn;
    private TextView aspectPill;
    private TextView datePill;
    private TextView borderPill;
    private TextView stockBanner;
    private TextView evBadge;
    private LinearLayout zoomBar;
    private FrameLayout rootContainer;
    private View permissionOverlay;

    private final List<TextView> zoomPills = new ArrayList<>();
    private final float[] zoomSteps = {0.6f, 1.0f, 3.0f, 6.0f};

    private OrientationEventListener orientationListener;
    private int deviceOrientationDeg = 0;
    private String activeCameraInfo = "Initializing...";
    private MediaSaver.SavedResult lastResult;
    private boolean surfaceReady = false;
    private boolean cameraStarted = false;
    private float minZoom = 0.6f;
    private float maxZoom = 6f;
    private long shotSeedCounter = 1L;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setBackgroundColor(0xFF0A0A0C);

        loadPrefs();
        cameraController = new CameraController(this, this);
        buildUi();
        setupOrientationListener();
        ensureCameraPermission();
    }

    private void loadPrefs() {
        SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
        state.currentStock = FilmStock.byId(p.getString("stock", FilmStock.ALL[0].id));
        state.saveOriginal = p.getBoolean("saveOriginal", false);
        state.showGrid = p.getBoolean("showGrid", true);
        state.mirrorFront = p.getBoolean("mirrorFront", true);
        try {
            state.aspectRatio = CameraState.AspectRatio.valueOf(p.getString("aspect", "RATIO_4_3"));
            state.dateStampMode = CameraState.DateStampMode.valueOf(p.getString("dateStamp", "TODAY"));
            state.borderMode = CameraState.BorderMode.valueOf(p.getString("border", "NONE"));
        } catch (Exception ignored) {}
    }

    private void savePrefs() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString("stock", state.currentStock.id)
                .putBoolean("saveOriginal", state.saveOriginal)
                .putBoolean("showGrid", state.showGrid)
                .putBoolean("mirrorFront", state.mirrorFront)
                .putString("aspect", state.aspectRatio.name())
                .putString("dateStamp", state.dateStampMode.name())
                .putString("border", state.borderMode.name())
                .apply();
    }

    private void buildUi() {
        rootContainer = new FrameLayout(this);
        rootContainer.setBackgroundColor(0xFF0A0A0C);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundColor(0xFF0A0A0C);

        // Apply punch-hole / status / nav bar safe padding
        column.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = 0;
            int bot = 0;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets sys = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                top = sys.top;
                bot = sys.bottom;
            } else {
                top = insets.getSystemWindowInsetTop();
                bot = insets.getSystemWindowInsetBottom();
            }
            v.setPadding(0, Math.max(dp(8), top), 0, Math.max(dp(8), bot));
            return insets;
        });

        // ── Top Hardware Control Bar ──────────────────────────────────────────
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(12), dp(6), dp(12), dp(6));

        flashBtn = iconButton(R.drawable.ic_flash_off, v -> {
            state.flashMode = state.flashMode.next();
            cameraController.setFlashMode(state.flashMode);
            updateFlashIcon();
            toast("Flash: " + state.flashMode.label);
        });
        topBar.addView(flashBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout midPills = new LinearLayout(this);
        midPills.setOrientation(LinearLayout.HORIZONTAL);
        midPills.setGravity(Gravity.CENTER);

        aspectPill = topPill(state.aspectRatio.label, v -> {
            state.aspectRatio = state.aspectRatio.next();
            aspectPill.setText(state.aspectRatio.label);
            overlayView.invalidate();
            savePrefs();
        });
        datePill = topPill("DATE " + state.dateStampMode.label, v -> {
            state.dateStampMode = state.dateStampMode.next();
            datePill.setText("DATE " + state.dateStampMode.label);
            datePill.setTextColor(state.dateStampMode == CameraState.DateStampMode.OFF ? 0xFF9B9A94 : 0xFFFF8F3D);
            overlayView.invalidate();
            savePrefs();
        });
        datePill.setTextColor(state.dateStampMode == CameraState.DateStampMode.OFF ? 0xFF9B9A94 : 0xFFFF8F3D);

        borderPill = topPill(state.borderMode.label, v -> {
            state.borderMode = state.borderMode.next();
            borderPill.setText(state.borderMode.label);
            savePrefs();
        });

        midPills.addView(aspectPill);
        midPills.addView(datePill);
        midPills.addView(borderPill);
        topBar.addView(midPills, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        ImageButton settingsBtn = iconButton(R.drawable.ic_settings, v -> {
            String info = activeCameraInfo + "\nPreview: " + renderer.getLiveStatus();
            SettingsSheetView.show(this, state, info, () -> {
                overlayView.invalidate();
                savePrefs();
            });
        });
        topBar.addView(settingsBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));
        column.addView(topBar);

        // ── Live OpenGL ES 3.0 Viewfinder Stage ───────────────────────────────
        FrameLayout stage = new FrameLayout(this);
        stage.setBackgroundColor(0xFF000000);

        glView = new GLSurfaceView(this);
        glView.setEGLContextClientVersion(3);
        glView.setPreserveEGLContextOnPause(true);
        renderer = new ViewfinderRenderer(glView, state, st -> {
            surfaceReady = true;
            cameraController.setSurfaceTexture(st);
            if (hasCameraPermission() && !cameraStarted) {
                cameraStarted = true;
                cameraController.open(cameraController.isFrontCamera());
            }
        });
        glView.setRenderer(renderer);
        glView.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY);
        stage.addView(glView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        overlayView = new FramingOverlayView(this, state);
        stage.addView(overlayView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        focusReticle = new FocusReticleView(this);
        stage.addView(focusReticle, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Top-left active film stock HUD badge
        stockBanner = new TextView(this);
        stockBanner.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        stockBanner.setTextSize(10f);
        stockBanner.setLetterSpacing(0.08f);
        stockBanner.setTextColor(0xFFF2F1EC);
        stockBanner.setPadding(dp(9), dp(4), dp(9), dp(4));
        GradientDrawable sbBg = new GradientDrawable();
        sbBg.setColor(0xA8121216);
        sbBg.setCornerRadius(dp(6));
        sbBg.setStroke(dp(1), 0x44F2F1EC);
        stockBanner.setBackground(sbBg);
        FrameLayout.LayoutParams sbp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        sbp.leftMargin = dp(12);
        sbp.topMargin = dp(10);
        stage.addView(stockBanner, sbp);

        // Top-right EV readout pill (tap to reset EV)
        evBadge = new TextView(this);
        evBadge.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        evBadge.setTextSize(10f);
        evBadge.setTextColor(0xFFF5A623);
        evBadge.setPadding(dp(8), dp(4), dp(8), dp(4));
        GradientDrawable evBg = new GradientDrawable();
        evBg.setColor(0xA8121216);
        evBg.setCornerRadius(dp(6));
        evBadge.setBackground(evBg);
        evBadge.setText("EV 0.0");
        evBadge.setOnClickListener(v -> {
            state.evOffset = 0f;
            cameraController.setEvOffset(0f);
            updateEvBadge();
        });
        FrameLayout.LayoutParams evp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        evp.rightMargin = dp(12);
        evp.topMargin = dp(10);
        stage.addView(evBadge, evp);

        // Bottom-center OnePlus 12 lens switcher pills (0.6× / 1× / 3× / 6×)
        zoomBar = new LinearLayout(this);
        zoomBar.setOrientation(LinearLayout.HORIZONTAL);
        zoomBar.setGravity(Gravity.CENTER);
        zoomBar.setPadding(dp(5), dp(4), dp(5), dp(4));
        GradientDrawable zBg = new GradientDrawable();
        zBg.setColor(0xB8111115);
        zBg.setCornerRadius(dp(18));
        zBg.setStroke(dp(1), 0x33FFFFFF);
        zoomBar.setBackground(zBg);
        buildZoomPills();
        FrameLayout.LayoutParams zp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        zp.bottomMargin = dp(12);
        stage.addView(zoomBar, zp);

        // Collapsible tuning tray anchored at bottom of stage
        tuningSheet = new TuningSheetView(this, state, () -> glView.requestRender());
        tuningSheet.setVisibility(View.GONE);
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        stage.addView(tuningSheet, tp);

        attachStageGestures(stage);

        column.addView(stage, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // ── Bottom Film Deck ──────────────────────────────────────────────────
        LinearLayout deck = new LinearLayout(this);
        deck.setOrientation(LinearLayout.VERTICAL);
        deck.setBackgroundColor(0xFF0A0A0C);
        deck.setPadding(0, dp(4), 0, dp(8));

        filmStrip = new FilmStripView(this, stock -> {
            state.currentStock = stock;
            updateStockUi();
            savePrefs();
            glView.requestRender();
        });
        filmStrip.selectStock(state.currentStock.id);
        deck.addView(filmStrip);

        // Shutter action row
        LinearLayout shutterRow = new LinearLayout(this);
        shutterRow.setOrientation(LinearLayout.HORIZONTAL);
        shutterRow.setGravity(Gravity.CENTER_VERTICAL);
        shutterRow.setPadding(dp(18), dp(8), dp(18), dp(6));

        // Last photo thumbnail (opens Before/After CompareDialog)
        thumbView = new ImageView(this);
        thumbView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable thumbBg = new GradientDrawable();
        thumbBg.setColor(0xFF1A1A20);
        thumbBg.setCornerRadius(dp(9));
        thumbBg.setStroke(dp(1), 0xFF3A3A44);
        thumbView.setBackground(thumbBg);
        thumbView.setClipToOutline(true);
        thumbView.setOnClickListener(v -> {
            if (lastResult != null) {
                CompareDialog.show(this, lastResult);
            } else {
                toast("Take a photo or import from Gallery");
            }
        });
        shutterRow.addView(thumbView, new LinearLayout.LayoutParams(dp(44), dp(44)));

        // Gallery Import / Re-grade button
        ImageButton galleryBtn = iconButton(R.drawable.ic_gallery, v -> openGalleryPicker());
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(dp(44), dp(44));
        gp.leftMargin = dp(10);
        shutterRow.addView(galleryBtn, gp);

        // Center spacer + Mechanical Shutter Button
        FrameLayout centerWrap = new FrameLayout(this);
        shutterButton = new ShutterButtonView(this);
        shutterButton.setOnShutterClick(this::capturePhoto);
        FrameLayout.LayoutParams shLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        centerWrap.addView(shutterButton, shLp);
        shutterRow.addView(centerWrap, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        // Live Color Lab Sliders toggle
        ImageButton tuningBtn = iconButton(R.drawable.ic_sliders, v -> toggleTuningSheet());
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(44), dp(44));
        slp.rightMargin = dp(10);
        shutterRow.addView(tuningBtn, slp);

        // Flip Front / Rear camera
        ImageButton flipBtn = iconButton(R.drawable.ic_flip, v -> {
            cameraController.toggleLens();
            updateZoomPills(1.0f);
        });
        shutterRow.addView(flipBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));

        deck.addView(shutterRow);
        column.addView(deck);

        rootContainer.addView(column, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        updateStockUi();
        updateFlashIcon();
        setContentView(rootContainer);
    }

    private void attachStageGestures(View stage) {
        ScaleGestureDetector scaleDetector = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector d) {
                        float next = cameraController.getCurrentZoom() * d.getScaleFactor();
                        cameraController.setZoom(next);
                        updateZoomPills(cameraController.getCurrentZoom());
                        return true;
                    }
                });

        GestureDetector gestureDetector = new GestureDetector(this,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onSingleTapUp(MotionEvent e) {
                        if (tuningSheet.getVisibility() == View.VISIBLE) {
                            tuningSheet.setVisibility(View.GONE);
                            return true;
                        }
                        float nx = e.getX() / Math.max(1f, stage.getWidth());
                        float ny = e.getY() / Math.max(1f, stage.getHeight());
                        focusReticle.showAt(e.getX(), e.getY());
                        cameraController.triggerFocus(nx, ny);
                        return true;
                    }

                    @Override
                    public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                        if (Math.abs(dy) > Math.abs(dx) * 1.3f && !scaleDetector.isInProgress()) {
                            float deltaEv = (dy / Math.max(1f, stage.getHeight())) * 3.0f;
                            state.evOffset = Math.max(-2f, Math.min(2f, state.evOffset + deltaEv));
                            cameraController.setEvOffset(state.evOffset);
                            updateEvBadge();
                            return true;
                        }
                        return false;
                    }
                });

        stage.setOnTouchListener((v, event) -> {
            scaleDetector.onTouchEvent(event);
            gestureDetector.onTouchEvent(event);
            return true;
        });
    }

    private void buildZoomPills() {
        zoomBar.removeAllViews();
        zoomPills.clear();
        Typeface mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
        for (float z : zoomSteps) {
            TextView tv = new TextView(this);
            String label = z == 0.6f ? ".6×" : (Math.round(z) + "×");
            tv.setText(label);
            tv.setTypeface(mono);
            tv.setTextSize(10.5f);
            tv.setPadding(dp(10), dp(4), dp(10), dp(4));
            tv.setOnClickListener(v -> {
                if (z < minZoom - 0.05f || z > maxZoom + 0.05f) return;
                cameraController.setZoom(z);
                updateZoomPills(z);
            });
            zoomPills.add(tv);
            zoomBar.addView(tv);
        }
        updateZoomPills(1.0f);
    }

    private void updateZoomPills(float activeZoom) {
        for (int i = 0; i < zoomSteps.length && i < zoomPills.size(); i++) {
            float z = zoomSteps[i];
            TextView tv = zoomPills.get(i);
            boolean supported = z >= minZoom - 0.08f && z <= maxZoom + 0.08f;
            tv.setVisibility(supported ? View.VISIBLE : View.GONE);
            boolean selected = Math.abs(activeZoom - z) < (z < 1f ? 0.2f : 0.45f);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(12));
            bg.setColor(selected ? 0xFFF5A623 : Color.TRANSPARENT);
            tv.setBackground(bg);
            tv.setTextColor(selected ? 0xFF0A0A0C : 0xFFE8E6DF);
        }
    }

    private void updateStockUi() {
        FilmStock s = state.currentStock;
        stockBanner.setText(s.family.label + "  •  " + s.shortName + "  (" + s.era + ")");
        stockBanner.setTextColor(s.badgeColor);
        shutterButton.setAccentColor(s.badgeColor);
    }

    private void updateEvBadge() {
        evBadge.setText(String.format(Locale.US, "EV %+.1f", state.evOffset));
    }

    private void updateFlashIcon() {
        switch (state.flashMode) {
            case OFF:   flashBtn.setImageResource(R.drawable.ic_flash_off); break;
            case AUTO:  flashBtn.setImageResource(R.drawable.ic_flash_auto); break;
            case ON:    flashBtn.setImageResource(R.drawable.ic_flash_on); break;
            case TORCH: flashBtn.setImageResource(R.drawable.ic_flash_torch); break;
        }
    }

    private void toggleTuningSheet() {
        if (tuningSheet.getVisibility() == View.VISIBLE) {
            tuningSheet.setVisibility(View.GONE);
        } else {
            tuningSheet.syncFromState();
            tuningSheet.setVisibility(View.VISIBLE);
        }
    }

    private void capturePhoto() {
        if (!hasCameraPermission()) {
            ensureCameraPermission();
            return;
        }
        if (cameraController.isCapturing()) return;
        shutterButton.setBusy(true);
        overlayView.triggerShutterBlink();
        cameraController.takePhoto(deviceOrientationDeg);
    }

    private void openGalleryPicker() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        startActivityForResult(Intent.createChooser(i, "Select photo to develop"), REQ_GALLERY);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_GALLERY && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            toast("Developing with " + state.currentStock.shortName + "...");
            CaptureSettings snap = state.snapshot(false, 0, shotSeedCounter++);
            exportExec.execute(() -> {
                try {
                    MediaSaver.SavedResult res = MediaSaver.processAndSaveUri(this, uri, snap);
                    mainHandler.post(() -> {
                        onSaveSuccess(res);
                        CompareDialog.show(this, res);
                    });
                } catch (Exception e) {
                    mainHandler.post(() -> toast("Import failed: " + e.getMessage()));
                }
            });
        }
    }

    private void onSaveSuccess(MediaSaver.SavedResult res) {
        lastResult = res;
        thumbView.setImageBitmap(res.previewGraded);
        shutterButton.setBusy(false);
        toast("Saved " + res.filename);
    }

    @Override
    public void onCameraOpened(String infoSummary, float minZ, float maxZ, boolean hasFlash, boolean isFront) {
        mainHandler.post(() -> {
            this.activeCameraInfo = infoSummary;
            this.minZoom = minZ;
            this.maxZoom = maxZ;
            renderer.setCameraBufferSize(
                    cameraController.getPreviewSize().getWidth(),
                    cameraController.getPreviewSize().getHeight());
            zoomBar.setVisibility(isFront ? View.GONE : View.VISIBLE);
            flashBtn.setAlpha(hasFlash && !isFront ? 1f : 0.35f);
            updateZoomPills(cameraController.getCurrentZoom());
            glView.requestRender();
        });
    }

    @Override
    public void onPhotoCaptured(byte[] jpegBytes, int sensorOrientation, boolean isFront) {
        CaptureSettings snap = state.snapshot(isFront, deviceOrientationDeg, shotSeedCounter++);
        exportExec.execute(() -> {
            try {
                MediaSaver.SavedResult res = MediaSaver.processAndSaveJpeg(this, jpegBytes, snap);
                mainHandler.post(() -> onSaveSuccess(res));
            } catch (Exception e) {
                mainHandler.post(() -> {
                    shutterButton.setBusy(false);
                    toast("Save error: " + e.getMessage());
                });
            }
        });
    }

    @Override
    public void onError(String message) {
        mainHandler.post(() -> {
            shutterButton.setBusy(false);
            toast(message);
        });
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            capturePhoto();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void setupOrientationListener() {
        orientationListener = new OrientationEventListener(this) {
            @Override
            public void onOrientationChanged(int orientation) {
                if (orientation == ORIENTATION_UNKNOWN) return;
                if (orientation >= 315 || orientation < 45) deviceOrientationDeg = 0;
                else if (orientation >= 45 && orientation < 135) deviceOrientationDeg = 90;
                else if (orientation >= 135 && orientation < 225) deviceOrientationDeg = 180;
                else deviceOrientationDeg = 270;
            }
        };
    }

    private boolean hasCameraPermission() {
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void ensureCameraPermission() {
        if (hasCameraPermission()) {
            removePermissionOverlay();
            if (surfaceReady && !cameraStarted) {
                cameraStarted = true;
                cameraController.open(false);
            }
            return;
        }
        showPermissionOverlay();
    }

    private void showPermissionOverlay() {
        if (permissionOverlay != null) return;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(0xF50A0A0C);
        box.setPadding(dp(32), dp(32), dp(32), dp(32));

        TextView t = new TextView(this);
        t.setText(R.string.camera_permission_title);
        t.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        t.setTextSize(16f);
        t.setTextColor(0xFFF5A623);
        t.setGravity(Gravity.CENTER);
        box.addView(t);

        TextView b = new TextView(this);
        b.setText(R.string.camera_permission_body);
        b.setTextSize(13f);
        b.setTextColor(0xFFB5B4AE);
        b.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bp.topMargin = dp(12);
        bp.bottomMargin = dp(24);
        box.addView(b, bp);

        TextView btn = new TextView(this);
        btn.setText(R.string.grant_permission);
        btn.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        btn.setTextSize(12f);
        btn.setTextColor(0xFF0A0A0C);
        btn.setPadding(dp(22), dp(12), dp(22), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFF5A623);
        bg.setCornerRadius(dp(10));
        btn.setBackground(bg);
        btn.setOnClickListener(v -> requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA));
        box.addView(btn);

        permissionOverlay = box;
        rootContainer.addView(permissionOverlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    private void removePermissionOverlay() {
        if (permissionOverlay != null) {
            rootContainer.removeView(permissionOverlay);
            permissionOverlay = null;
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == REQ_CAMERA && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            removePermissionOverlay();
            SurfaceTexture st = renderer != null ? renderer.getSurfaceTexture() : null;
            if (st != null) {
                surfaceReady = true;
                cameraController.setSurfaceTexture(st);
                cameraStarted = true;
                cameraController.open(false);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (orientationListener != null) orientationListener.enable();
        if (glView != null) glView.onResume();
        SurfaceTexture st = renderer != null ? renderer.getSurfaceTexture() : null;
        if (st != null && hasCameraPermission() && !cameraStarted) {
            surfaceReady = true;
            cameraController.setSurfaceTexture(st);
            cameraStarted = true;
            cameraController.open(cameraController.isFrontCamera());
        }
    }

    @Override
    protected void onPause() {
        if (orientationListener != null) orientationListener.disable();
        cameraStarted = false;
        cameraController.closeCameraOnly();
        if (glView != null) glView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        cameraController.release();
        if (renderer != null) renderer.release();
        exportExec.shutdown();
        super.onDestroy();
    }

    private ImageButton iconButton(int resId, View.OnClickListener l) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(resId);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        b.setOnClickListener(l);
        return b;
    }

    private TextView topPill(String text, View.OnClickListener l) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        tv.setTextSize(9.5f);
        tv.setLetterSpacing(0.05f);
        tv.setTextColor(0xFFE8E6DF);
        tv.setPadding(dp(9), dp(5), dp(9), dp(5));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF17171C);
        bg.setCornerRadius(dp(7));
        bg.setStroke(dp(1), 0xFF2B2B34);
        tv.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(3);
        lp.rightMargin = dp(3);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(l);
        return tv;
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
