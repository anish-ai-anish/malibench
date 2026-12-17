package com.maliturbo.bench;

import android.opengl.GLSurfaceView;
import android.util.Log;

import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLDisplay;

/**
 * Custom EGLConfigChooser. The MSAA toggle changes EGL_SAMPLE_BUFFERS / EGL_SAMPLES here so
 * eglChooseConfig overrides can be verified live (including against hook libraries).
 */
public class BenchConfigChooser implements GLSurfaceView.EGLConfigChooser {
    private static final String TAG = "MaliBench";
    private static final int EGL_RENDERABLE_TYPE = 0x3040;
    private static final int EGL_OPENGL_ES2_BIT = 0x0004;
    private static final int EGL_SAMPLE_BUFFERS = 0x3032;
    private static final int EGL_SAMPLES = 0x3031;

    private final boolean msaa;
    public static volatile int lastChosenSamples = -1;
    public static volatile int lastChosenSampleBuffers = -1;

    public BenchConfigChooser(boolean msaa) {
        this.msaa = msaa;
    }

    @Override
    public EGLConfig chooseConfig(EGL10 egl, EGLDisplay display) {
        if (egl == null || display == null) {
            return null;
        }
        EGLConfig config = find(egl, display, msaa ? 1 : 0, msaa ? 4 : 0, 16);
        if (config == null && msaa) {
            Log.w(TAG, "MSAA 4x config unavailable; falling back to 0 samples");
            config = find(egl, display, 0, 0, 16);
        }
        if (config == null) {
            // Depth 16 is required for the rendered scene; retry without colour-size constraints.
            config = first(egl, display, new int[]{
                    EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                    EGL_SAMPLE_BUFFERS, 0,
                    EGL_SAMPLES, 0,
                    EGL10.EGL_DEPTH_SIZE, 16,
                    EGL10.EGL_NONE
            });
        }
        if (config == null) {
            config = first(egl, display, new int[]{
                    EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                    EGL10.EGL_NONE
            });
        }
        record(egl, display, config);
        return config;
    }

    private static EGLConfig find(EGL10 egl, EGLDisplay display, int sampleBuffers, int samples, int depth) {
        int[] attribs = new int[]{
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, depth,
                EGL10.EGL_STENCIL_SIZE, 0,
                EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                EGL_SAMPLE_BUFFERS, sampleBuffers,
                EGL_SAMPLES, samples,
                EGL10.EGL_NONE
        };
        return first(egl, display, attribs);
    }

    private static EGLConfig first(EGL10 egl, EGLDisplay display, int[] attribs) {
        try {
            int[] num = new int[1];
            if (!egl.eglChooseConfig(display, attribs, null, 0, num)) {
                return null;
            }
            if (num[0] <= 0) {
                return null;
            }
            EGLConfig[] configs = new EGLConfig[num[0]];
            if (!egl.eglChooseConfig(display, attribs, configs, configs.length, num)) {
                return null;
            }
            if (num[0] <= 0) {
                return null;
            }
            return configs[0];
        } catch (Throwable t) {
            Log.w(TAG, "eglChooseConfig failed", t);
            return null;
        }
    }

    private static void record(EGL10 egl, EGLDisplay display, EGLConfig config) {
        if (config == null) {
            return;
        }
        try {
            int[] v = new int[1];
            if (egl.eglGetConfigAttrib(display, config, EGL_SAMPLES, v)) {
                lastChosenSamples = v[0];
            } else {
                lastChosenSamples = 0;
            }
            if (egl.eglGetConfigAttrib(display, config, EGL_SAMPLE_BUFFERS, v)) {
                lastChosenSampleBuffers = v[0];
            } else {
                lastChosenSampleBuffers = 0;
            }
            Log.i(TAG, "EGLConfig chosen: samples=" + lastChosenSamples
                    + " sampleBuffers=" + lastChosenSampleBuffers + " requestedMsaa=" + msaa);
        } catch (Throwable t) {
            Log.w(TAG, "eglGetConfigAttrib failed", t);
        }
    }
}
