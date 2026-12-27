package com.chroma98.camera.gl;

import android.graphics.SurfaceTexture;
import android.opengl.GLES11Ext;
import android.opengl.GLES30;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;

import com.chroma98.camera.model.CameraState;

import java.nio.FloatBuffer;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * Live 60fps OpenGL ES 3.0 renderer attached to Camera2's SurfaceTexture.
 * Renders center-cropped camera preview through the active film/CCD shader.
 */
public final class ViewfinderRenderer implements GLSurfaceView.Renderer {

    public interface SurfaceReadyListener {
        void onSurfaceTextureReady(SurfaceTexture texture);
    }

    private static final float[] QUAD_POS = {
            -1f, -1f,
             1f, -1f,
            -1f,  1f,
             1f,  1f
    };

    private static final float[] QUAD_UV = {
            0f, 0f,
            1f, 0f,
            0f, 1f,
            1f, 1f
    };

    private final GLSurfaceView glView;
    private final CameraState state;
    private final SurfaceReadyListener listener;

    private final FloatBuffer posBuffer = GlUtil.floatBuffer(QUAD_POS);
    private final FloatBuffer uvBuffer = GlUtil.floatBuffer(QUAD_UV);
    private final float[] stMatrix = new float[16];
    private final float[] cropMatrix = new float[16];
    private final float[] finalTexMatrix = new float[16];

    private final AtomicBoolean frameAvailable = new AtomicBoolean(false);

    private int program;
    private FilmShaders.Uniforms uniforms;
    private int oesTexId;
    private SurfaceTexture surfaceTexture;

    private int viewW = 1;
    private int viewH = 1;
    private int bufferW = 1440;
    private int bufferH = 1080;
    private long frameCount = 0;

    public ViewfinderRenderer(GLSurfaceView glView, CameraState state, SurfaceReadyListener listener) {
        this.glView = glView;
        this.state = state;
        this.listener = listener;
        Matrix.setIdentityM(stMatrix, 0);
        Matrix.setIdentityM(cropMatrix, 0);
        Matrix.setIdentityM(finalTexMatrix, 0);
    }

    public void setCameraBufferSize(int width, int height) {
        this.bufferW = Math.max(1, width);
        this.bufferH = Math.max(1, height);
    }

    public SurfaceTexture getSurfaceTexture() {
        return surfaceTexture;
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES30.glClearColor(0.039f, 0.039f, 0.047f, 1f);
        program = GlUtil.createProgram(FilmShaders.vertexShader(), FilmShaders.fragmentShader(true));
        uniforms = new FilmShaders.Uniforms(program);
        oesTexId = GlUtil.createExternalTexture();
        surfaceTexture = new SurfaceTexture(oesTexId);
        surfaceTexture.setDefaultBufferSize(bufferW, bufferH);
        surfaceTexture.setOnFrameAvailableListener(st -> {
            frameAvailable.set(true);
            glView.requestRender();
        });
        if (listener != null) {
            glView.post(() -> listener.onSurfaceTextureReady(surfaceTexture));
        }
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        viewW = Math.max(1, width);
        viewH = Math.max(1, height);
        GLES30.glViewport(0, 0, viewW, viewH);
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT);
        if (surfaceTexture == null) return;

        if (frameAvailable.compareAndSet(true, false)) {
            surfaceTexture.updateTexImage();
            surfaceTexture.getTransformMatrix(stMatrix);
        }

        // Compute center-crop scaling so the camera preview never distorts
        // On portrait-locked viewfinder, camera sensor buffer (e.g. 4:3 landscape) is rotated 90° by stMatrix.
        float previewAspect = (float) Math.min(bufferW, bufferH) / (float) Math.max(bufferW, bufferH);
        float viewAspect = (float) viewW / (float) viewH;
        float scaleX = 1f;
        float scaleY = 1f;
        if (viewAspect > previewAspect) {
            scaleY = previewAspect / viewAspect;
        } else {
            scaleX = viewAspect / previewAspect;
        }

        Matrix.setIdentityM(cropMatrix, 0);
        Matrix.translateM(cropMatrix, 0, 0.5f, 0.5f, 0f);
        Matrix.scaleM(cropMatrix, 0, scaleX, scaleY, 1f);
        Matrix.translateM(cropMatrix, 0, -0.5f, -0.5f, 0f);
        Matrix.multiplyMM(finalTexMatrix, 0, stMatrix, 0, cropMatrix, 0);

        GLES30.glUseProgram(program);

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId);
        GLES30.glUniform1i(uniforms.uTex, 0);
        GLES30.glUniformMatrix4fv(uniforms.uTexMatrix, 1, false, finalTexMatrix, 0);

        // Animate grain gently like real 24fps film gate flicker (subtly stepped)
        float filmTime = (frameCount++ / 2) * 0.137f % 97.0f;
        uniforms.applyStock(
                state.currentStock,
                viewW,
                viewH,
                filmTime,
                state.intensity,
                state.grainScale,
                state.halationScale,
                state.vignetteScale,
                state.fadeOffset,
                state.warmthOffset
        );

        GLES30.glEnableVertexAttribArray(uniforms.aPosition);
        GLES30.glVertexAttribPointer(uniforms.aPosition, 2, GLES30.GL_FLOAT, false, 0, posBuffer);

        GLES30.glEnableVertexAttribArray(uniforms.aTexCoord);
        GLES30.glVertexAttribPointer(uniforms.aTexCoord, 2, GLES30.GL_FLOAT, false, 0, uvBuffer);

        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4);

        GLES30.glDisableVertexAttribArray(uniforms.aPosition);
        GLES30.glDisableVertexAttribArray(uniforms.aTexCoord);
    }

    public void release() {
        if (surfaceTexture != null) {
            surfaceTexture.setOnFrameAvailableListener(null);
            surfaceTexture.release();
            surfaceTexture = null;
        }
    }
}
