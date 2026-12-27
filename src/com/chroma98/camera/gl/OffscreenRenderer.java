package com.chroma98.camera.gl;

import android.graphics.Bitmap;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES30;
import android.opengl.GLUtils;
import android.opengl.Matrix;

import com.chroma98.camera.model.CaptureSettings;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Offscreen EGL pbuffer OpenGL ES 3.0 processor that grades full-resolution
 * captured photos and imported gallery images using the exact same shader as the live viewfinder.
 */
public final class OffscreenRenderer {

    private static final float[] QUAD_POS = {
            -1f, -1f,
             1f, -1f,
            -1f,  1f,
             1f,  1f
    };

    // Row 0 of uploaded Bitmap is at v=0, so mapping v=0 to y=-1 lets glReadPixels read upright top-down.
    private static final float[] QUAD_UV = {
            0f, 0f,
            1f, 0f,
            0f, 1f,
            1f, 1f
    };

    private OffscreenRenderer() {}

    public static Bitmap process(Bitmap source, CaptureSettings settings) {
        int width = source.getWidth();
        int height = source.getHeight();

        EGLDisplay display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        if (display == EGL14.EGL_NO_DISPLAY) {
            throw new RuntimeException("EGL_NO_DISPLAY");
        }
        int[] version = new int[2];
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
            throw new RuntimeException("eglInitialize failed");
        }

        int[] configAttrs = {
                EGL14.EGL_RENDERABLE_TYPE, 0x0040, // EGL_OPENGL_ES3_BIT
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE
        };
        EGLConfig[] configs = new EGLConfig[1];
        int[] numConfigs = new int[1];
        if (!EGL14.eglChooseConfig(display, configAttrs, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] == 0) {
            // Fallback to ES2 bit flag if driver advertises it that way
            configAttrs[1] = EGL14.EGL_OPENGL_ES2_BIT;
            if (!EGL14.eglChooseConfig(display, configAttrs, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] == 0) {
                EGL14.eglTerminate(display);
                throw new RuntimeException("No matching EGLConfig");
            }
        }

        int[] ctxAttrs = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE};
        EGLContext context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttrs, 0);
        if (context == EGL14.EGL_NO_CONTEXT) {
            EGL14.eglTerminate(display);
            throw new RuntimeException("eglCreateContext failed");
        }

        int[] pbufAttrs = {
                EGL14.EGL_WIDTH, width,
                EGL14.EGL_HEIGHT, height,
                EGL14.EGL_NONE
        };
        EGLSurface surface = EGL14.eglCreatePbufferSurface(display, configs[0], pbufAttrs, 0);
        if (surface == EGL14.EGL_NO_SURFACE) {
            EGL14.eglDestroyContext(display, context);
            EGL14.eglTerminate(display);
            throw new RuntimeException("eglCreatePbufferSurface failed for " + width + "x" + height);
        }

        if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
            EGL14.eglDestroySurface(display, surface);
            EGL14.eglDestroyContext(display, context);
            EGL14.eglTerminate(display);
            throw new RuntimeException("eglMakeCurrent failed");
        }

        int program = 0;
        int[] texId = new int[1];
        try {
            int[] maxTex = new int[1];
            GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, maxTex, 0);
            Bitmap upload = source;
            if (maxTex[0] > 0 && (width > maxTex[0] || height > maxTex[0])) {
                float s = (float) maxTex[0] / (float) Math.max(width, height);
                int nw = Math.max(1, Math.round(width * s));
                int nh = Math.max(1, Math.round(height * s));
                upload = Bitmap.createScaledBitmap(source, nw, nh, true);
                width = nw;
                height = nh;
            }

            program = GlUtil.createProgram(FilmShaders.vertexShader(), FilmShaders.fragmentShader(false));
            FilmShaders.Uniforms uniforms = new FilmShaders.Uniforms(program);

            GLES30.glGenTextures(1, texId, 0);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId[0]);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, upload, 0);
            if (upload != source) {
                upload.recycle();
            }

            GLES30.glViewport(0, 0, width, height);
            GLES30.glClearColor(0f, 0f, 0f, 1f);
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT);
            GLES30.glUseProgram(program);

            float[] identity = new float[16];
            Matrix.setIdentityM(identity, 0);
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId[0]);
            GLES30.glUniform1i(uniforms.uTex, 0);
            GLES30.glUniformMatrix4fv(uniforms.uTexMatrix, 1, false, identity, 0);

            float timeSeed = (settings.seed % 997L) * 0.173f;
            uniforms.applyStock(
                    settings.stock,
                    width,
                    height,
                    timeSeed,
                    settings.intensity,
                    settings.grainScale,
                    settings.halationScale,
                    settings.vignetteScale,
                    settings.fadeOffset,
                    settings.warmthOffset
            );

            FloatBuffer posBuf = GlUtil.floatBuffer(QUAD_POS);
            FloatBuffer uvBuf = GlUtil.floatBuffer(QUAD_UV);
            GLES30.glEnableVertexAttribArray(uniforms.aPosition);
            GLES30.glVertexAttribPointer(uniforms.aPosition, 2, GLES30.GL_FLOAT, false, 0, posBuf);
            GLES30.glEnableVertexAttribArray(uniforms.aTexCoord);
            GLES30.glVertexAttribPointer(uniforms.aTexCoord, 2, GLES30.GL_FLOAT, false, 0, uvBuf);

            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4);
            GLES30.glFinish();

            ByteBuffer pixels = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder());
            GLES30.glReadPixels(0, 0, width, height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels);
            pixels.position(0);

            Bitmap out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            out.copyPixelsFromBuffer(pixels);
            return out;
        } finally {
            if (texId[0] != 0) GLES30.glDeleteTextures(1, texId, 0);
            if (program != 0) GLES30.glDeleteProgram(program);
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            EGL14.eglDestroySurface(display, surface);
            EGL14.eglDestroyContext(display, context);
            EGL14.eglTerminate(display);
        }
    }
}
