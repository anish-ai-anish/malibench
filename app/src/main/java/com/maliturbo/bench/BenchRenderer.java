package com.maliturbo.bench;

import android.app.ActivityManager;
import android.content.Context;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.util.Log;

import java.util.Arrays;
import java.util.Locale;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * Deterministic 15.0s scripted playback of the procedural voxel scene.
 * Phase 1 (0-3s) low pressure, phase 2 (3-7s) forest & water,
 * phase 3 (7-11s) evening panorama, phase 4 (11-15s) crowded torch-lit lobby.
 */
public class BenchRenderer implements GLSurfaceView.Renderer {
    private static final String TAG = "MaliBench";
    public static final double DURATION = 15.0;

    public interface Listener {
        void onGlReady(String gpu, int samples, int sampleBuffers, int width, int height, int eglSamples);

        void onGlError(String message);

        void onRunFinished(BenchResult result);

        void onCycleFinished(BenchResult result);
    }

    public static class Snapshot {
        public float fps;
        public float frameMs;
        public float time;
        public int phase;
        public int draws;
        public int tris;
        public int cycle;
        public boolean running;
        public boolean endless;
    }

    // ------------------------------------------------------------------ GLSL

    private static final String MAIN_VS =
            "attribute vec3 aPosition;\n" +
            "attribute vec3 aNormal;\n" +
            "attribute vec2 aTexCoord;\n" +
            "uniform mat4 uMVP;\n" +
            "uniform mat4 uModel;\n" +
            "uniform vec4 uUvRect;\n" +
            "uniform vec3 uCameraPos;\n" +
            "uniform float uWave;\n" +
            "uniform float uTime;\n" +
            "varying vec2 vTexCoord;\n" +
            "varying vec3 vNormal;\n" +
            "varying vec3 vWorldPos;\n" +
            "varying float vDist;\n" +
            "void main() {\n" +
            "  vec4 p = vec4(aPosition, 1.0);\n" +
            "  if (uWave > 0.5) {\n" +
            "    p.y += sin(p.x * 0.7 + uTime * 2.0) * 0.06 + cos(p.z * 0.9 + uTime * 1.7) * 0.04;\n" +
            "  }\n" +
            "  vec4 world = uModel * p;\n" +
            "  vWorldPos = world.xyz;\n" +
            "  vNormal = normalize((uModel * vec4(aNormal, 0.0)).xyz);\n" +
            "  vTexCoord = uUvRect.xy + aTexCoord * uUvRect.zw;\n" +
            "  vDist = distance(world.xyz, uCameraPos);\n" +
            "  gl_Position = uMVP * p;\n" +
            "}\n";

    private static final String MAIN_FS =
            "precision mediump float;\n" +
            "uniform sampler2D uTexture;\n" +
            "uniform float uUseTexture;\n" +
            "uniform vec4 uColor;\n" +
            "uniform float uAlphaCutout;\n" +
            "uniform float uEmissive;\n" +
            "uniform vec3 uSunDir;\n" +
            "uniform vec3 uSunColor;\n" +
            "uniform vec3 uAmbient;\n" +
            "uniform vec3 uFogColor;\n" +
            "uniform float uFogStart;\n" +
            "uniform float uFogEnd;\n" +
            "uniform vec3 uTorchPos;\n" +
            "uniform vec3 uTorchColor;\n" +
            "uniform float uTorchIntensity;\n" +
            "varying vec2 vTexCoord;\n" +
            "varying vec3 vNormal;\n" +
            "varying vec3 vWorldPos;\n" +
            "varying float vDist;\n" +
            "void main() {\n" +
            "  vec4 tex = texture2D(uTexture, vTexCoord);\n" +
            "  vec4 base = mix(uColor, tex * uColor, uUseTexture);\n" +
            "  if (uAlphaCutout > 0.5 && base.a < 0.45) discard;\n" +
            "  vec3 n = normalize(vNormal);\n" +
            "  float sun = max(dot(n, uSunDir), 0.0);\n" +
            "  vec3 lit = base.rgb * (uAmbient + uSunColor * sun);\n" +
            "  vec3 toTorch = uTorchPos - vWorldPos;\n" +
            "  float td = length(toTorch);\n" +
            "  float att = uTorchIntensity / (1.0 + 0.12 * td + 0.025 * td * td);\n" +
            "  float torchN = max(dot(n, toTorch / max(td, 0.001)), 0.0);\n" +
            "  lit += base.rgb * uTorchColor * att * (0.35 + 0.65 * torchN);\n" +
            "  lit += base.rgb * uEmissive;\n" +
            "  float fog = clamp((vDist - uFogStart) / max(uFogEnd - uFogStart, 1.0), 0.0, 1.0);\n" +
            "  gl_FragColor = vec4(mix(lit, uFogColor, fog), base.a);\n" +
            "}\n";

    private static final String SKY_VS =
            "attribute vec3 aPosition;\n" +
            "varying float vY;\n" +
            "void main() {\n" +
            "  vY = aPosition.y * 0.5 + 0.5;\n" +
            "  gl_Position = vec4(aPosition.xy, 0.999, 1.0);\n" +
            "}\n";

    private static final String SKY_FS =
            "precision mediump float;\n" +
            "varying float vY;\n" +
            "uniform vec3 uTop;\n" +
            "uniform vec3 uHorizon;\n" +
            "uniform vec3 uGlow;\n" +
            "uniform float uNight;\n" +
            "void main() {\n" +
            "  vec3 col = mix(uHorizon, uTop, smoothstep(0.0, 0.7, vY));\n" +
            "  float b = (vY - 0.14) * 6.5;\n" +
            "  float band = exp(-b * b);\n" +
            "  col += uGlow * band;\n" +
            "  float stars = step(0.9987, fract(sin(dot(floor(gl_FragCoord.xy), vec2(12.9898, 78.233))) * 43758.5453));\n" +
            "  col += vec3(stars * uNight);\n" +
            "  gl_FragColor = vec4(col, 1.0);\n" +
            "}\n";

    // ------------------------------------------------------------- palettes

    private static final float[][] K_TOP = {
            {0.33f, 0.62f, 0.95f},
            {0.22f, 0.45f, 0.85f},
            {0.12f, 0.15f, 0.36f},
            {0.025f, 0.035f, 0.12f}
    };
    private static final float[][] K_HORIZON = {
            {0.72f, 0.86f, 1.00f},
            {0.95f, 0.76f, 0.52f},
            {1.00f, 0.46f, 0.22f},
            {0.16f, 0.11f, 0.22f}
    };
    private static final float[][] K_FOG = {
            {0.70f, 0.84f, 0.98f},
            {0.88f, 0.78f, 0.62f},
            {0.72f, 0.38f, 0.25f},
            {0.10f, 0.09f, 0.16f}
    };
    private static final float[][] K_AMBIENT = {
            {0.46f, 0.48f, 0.52f},
            {0.42f, 0.40f, 0.42f},
            {0.32f, 0.28f, 0.34f},
            {0.19f, 0.17f, 0.27f}
    };
    private static final float[][] K_SUN = {
            {1.00f, 0.95f, 0.86f},
            {1.00f, 0.78f, 0.50f},
            {1.00f, 0.48f, 0.22f},
            {0.28f, 0.34f, 0.62f}
    };
    private static final float[][] K_SUNDIR = {
            {-0.40f, 0.80f, 0.30f},
            {-0.60f, 0.55f, 0.25f},
            {-0.90f, 0.18f, 0.10f},
            {0.30f, 0.55f, -0.40f}
    };
    private static final float[] K_FOG_START = {40f, 35f, 26f, 18f};
    private static final float[] K_FOG_END = {150f, 125f, 95f, 72f};
    private static final float[] WORLD_UP = {0f, 1f, 0f};

    private final float[] palTop = new float[3];
    private final float[] palHorizon = new float[3];
    private final float[] palFog = new float[3];
    private final float[] palAmbient = new float[3];
    private final float[] palSun = new float[3];
    private final float[] palSunDir = new float[3];
    private final float[] skyGlow = new float[3];
    private float palFogStart = 40f;
    private float palFogEnd = 150f;
    private float palNight = 0f;
    private float palTorch = 0f;

    // ---------------------------------------------------------------- fields

    private final Context context;
    private final Listener listener;
    private final boolean msaaRequested;
    private final int scalePercent;

    private Scene scene;
    private ShaderProgram main;
    private ShaderProgram sky;
    private TextureAtlas atlas;
    private volatile boolean ready = false;

    private volatile boolean running = false;
    private volatile boolean finished = false;
    private volatile boolean endless = false;
    private volatile long startNs = 0L;
    private volatile long lastNs = 0L;
    private volatile long idleStartNs = 0L;
    private volatile int cycle = 1;

    private volatile float hudFps = 0f;
    private volatile float hudFrameMs = 0f;
    private volatile float hudTime = 0f;
    private volatile int hudPhase = 1;
    private volatile int hudDraws = 0;
    private volatile int hudTris = 0;

    private volatile int viewW = 1;
    private volatile int viewH = 1;

    private final float[] frameTimes = new float[16384];
    private int frameCount = 0;
    private final double[] phaseFrames = new double[4];
    private final double[] phaseTime = new double[4];
    private double worstMs = 0.0;
    private int peakDraws = 0;
    private int peakTris = 0;
    private long triSum = 0L;
    private int curDraws = 0;
    private int curTris = 0;

    private String gpu = "";
    private int glSamples = 0;
    private int glSampleBuffers = 0;

    private final float[] identity = Mat4.identity();
    private float[] vp = Mat4.identity();
    private final float[] camPos = new float[3];
    private final float[] camFwd = new float[3];
    private final float[] camRight = new float[3];
    private final float[] camUp = new float[3];

    private final float[] wA = new float[16];
    private final float[] wB = new float[16];
    private final float[] wC = new float[16];
    private final float[] wD = new float[16];
    private final float[] wMvp = new float[16];
    private final float[] wBody = new float[16];

    private static final float[] PARTICLE_RECT = makeTileRect(TextureAtlas.PARTICLE);
    private static final float[] NAMETAG_RECT = makeTileRect(TextureAtlas.NAMETAG);

    public BenchRenderer(Context context, Listener listener, boolean msaaRequested, int scalePercent) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        this.msaaRequested = msaaRequested;
        this.scalePercent = scalePercent;
    }

    private static float[] makeTileRect(int tile) {
        int col = tile & 15;
        int row = (tile >> 4) & 15;
        float eps = 0.25f / TextureAtlas.SIZE;
        float u0 = col / 16f + eps;
        float u1 = (col + 1) / 16f - eps;
        float v0 = 1f - (row + 1) / 16f + eps;
        float v1 = 1f - row / 16f - eps;
        return new float[]{u0, v0, u1 - u0, v1 - v0};
    }

    // --------------------------------------------------------- run control

    public void startRun(boolean useEndless) {
        long now = System.nanoTime();
        endless = useEndless;
        resetStats();
        cycle = 1;
        startNs = now;
        lastNs = 0L;
        finished = false;
        running = true;
    }

    public void cancelRun() {
        running = false;
        finished = false;
        lastNs = 0L;
        idleStartNs = System.nanoTime();
    }

    public void setEndless(boolean value) {
        endless = value;
    }

    /** Unfreezes the GL thread and returns to the slow idle orbit. */
    public void resumeIdle() {
        running = false;
        finished = false;
        lastNs = 0L;
        idleStartNs = System.nanoTime();
    }

    public boolean isReady() {
        return ready;
    }

    public boolean isRunning() {
        return running;
    }

    public int getCycle() {
        return cycle;
    }

    public Snapshot snapshot() {
        Snapshot s = new Snapshot();
        s.fps = hudFps;
        s.frameMs = hudFrameMs;
        s.time = hudTime;
        s.phase = hudPhase;
        s.draws = hudDraws;
        s.tris = hudTris;
        s.cycle = cycle;
        s.running = running;
        s.endless = endless;
        return s;
    }

    private void resetStats() {
        frameCount = 0;
        Arrays.fill(phaseFrames, 0.0);
        Arrays.fill(phaseTime, 0.0);
        worstMs = 0.0;
        peakDraws = 0;
        peakTris = 0;
        triSum = 0L;
        curDraws = 0;
        curTris = 0;
        hudFps = 0f;
        hudFrameMs = 0f;
        hudTime = 0f;
        hudPhase = 1;
        hudDraws = 0;
        hudTris = 0;
    }

    // ------------------------------------------------------------ GL callbacks

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        try {
            ready = false;
            GLES20.glClearColor(0.02f, 0.03f, 0.05f, 1f);
            GLES20.glClearDepthf(1f);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
            GLES20.glDepthFunc(GLES20.GL_LEQUAL);
            GLES20.glDepthMask(true);
            GLES20.glDisable(GLES20.GL_CULL_FACE);
            GLES20.glDisable(GLES20.GL_BLEND);

            atlas = new TextureAtlas();
            main = new ShaderProgram(MAIN_VS, MAIN_FS);
            sky = new ShaderProgram(SKY_VS, SKY_FS);
            scene = new Scene();

            int[] out = new int[1];
            glSamples = 0;
            GLES20.glGetIntegerv(GLES20.GL_SAMPLES, out, 0);
            glSamples = out[0];
            glSampleBuffers = 0;
            GLES20.glGetIntegerv(GLES20.GL_SAMPLE_BUFFERS, out, 0);
            glSampleBuffers = out[0];

            String renderer = GLES20.glGetString(GLES20.GL_RENDERER);
            String vendor = GLES20.glGetString(GLES20.GL_VENDOR);
            String version = GLES20.glGetString(GLES20.GL_VERSION);
            gpu = (renderer == null ? "Unknown GPU" : renderer)
                    + " | " + (vendor == null ? "" : vendor)
                    + " | " + (version == null ? "" : version);

            idleStartNs = System.nanoTime();
            ready = true;
            Log.i(TAG, "GL ready: " + gpu + " samples=" + glSamples + " sampleBuffers=" + glSampleBuffers);
            listener.onGlReady(gpu, glSamples, glSampleBuffers, viewW, viewH,
                    BenchConfigChooser.lastChosenSamples);
        } catch (Throwable t) {
            ready = false;
            Log.e(TAG, "onSurfaceCreated failed", t);
            listener.onGlError("GL init failed: " + String.valueOf(t.getMessage()));
        }
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        viewW = Math.max(1, width);
        viewH = Math.max(1, height);
        GLES20.glViewport(0, 0, viewW, viewH);
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        if (!ready) {
            GLES20.glClearColor(0f, 0f, 0f, 1f);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
            return;
        }
        try {
            long now = System.nanoTime();
            if (finished && !running) {
                // Keep redrawing the exact final frame (t = 15.0s) so the scene stays frozen
                // behind the score card even if EGL discards back-buffer contents on swap.
                drawScene((float) DURATION, 3, true);
                return;
            }
            boolean timed = running;
            double t;
            boolean justFinished = false;
            if (timed) {
                t = (now - startNs) / 1e9;
                if (t >= DURATION) {
                    if (endless) {
                        BenchResult r = buildResult(DURATION);
                        listener.onCycleFinished(r);
                        cycle++;
                        resetStats();
                        startNs = now;
                        lastNs = now;
                        t = 0.0;
                    } else {
                        t = DURATION;
                        finished = true;
                        justFinished = true;
                    }
                }
            } else {
                double idle = (now - idleStartNs) / 1e9;
                if (idle < 0) {
                    idle = 0;
                }
                t = idle;
            }

            double dtMs = 0.0;
            if (timed) {
                if (lastNs == 0L) {
                    lastNs = now;
                    dtMs = 16.0;
                } else {
                    dtMs = (now - lastNs) / 1e6;
                    lastNs = now;
                }
                if (dtMs < 0.01 || dtMs > 2000.0) {
                    dtMs = 16.0;
                }
            }

            float ft = (float) Math.max(0.0, Math.min(DURATION, t));
            int phase = timed ? phaseForTime(ft) : 0;
            drawScene(timed ? ft : (float) t, phase, timed);

            if (timed) {
                if (!running) {
                    return; // cancelled from the UI thread mid-frame
                }
                recordFrame(dtMs, phase);
                updateHud(ft, dtMs, phase);
                if (justFinished) {
                    running = false;
                    BenchResult r = buildResult(DURATION);
                    listener.onRunFinished(r);
                }
            }
        } catch (Throwable t) {
            handleGlError(t);
        }
    }

    private void handleGlError(Throwable t) {
        Log.e(TAG, "GL frame failed", t);
        running = false;
        finished = false;
        ready = false;
        listener.onGlError("GL error: " + String.valueOf(t.getMessage()));
    }

    private static int phaseForTime(float t) {
        if (t < 3f) return 0;
        if (t < 7f) return 1;
        if (t < 11f) return 2;
        return 3;
    }

    // ------------------------------------------------------------------ stats

    private void recordFrame(double dtMs, int phase) {
        if (frameCount < frameTimes.length) {
            frameTimes[frameCount++] = (float) dtMs;
        } else {
            frameCount++;
        }
        phaseFrames[phase] += 1.0;
        phaseTime[phase] += Math.max(dtMs, 0.001) / 1000.0;
        if (dtMs > worstMs) {
            worstMs = dtMs;
        }
        if (curDraws > peakDraws) {
            peakDraws = curDraws;
        }
        if (curTris > peakTris) {
            peakTris = curTris;
        }
        triSum += curTris;
    }

    private void updateHud(float t, double dtMs, int phase) {
        double inst = 1000.0 / Math.max(dtMs, 0.001);
        if (hudFps <= 0.01f || frameCount <= 1) {
            hudFps = (float) inst;
        } else {
            hudFps = hudFps * 0.85f + (float) inst * 0.15f;
        }
        hudFrameMs = (float) dtMs;
        hudTime = t;
        hudPhase = phase + 1;
        hudDraws = curDraws;
        hudTris = curTris;
    }

    private BenchResult buildResult(double elapsed) {
        BenchResult r = new BenchResult();
        int n = Math.min(frameCount, frameTimes.length);
        double avg = elapsed > 0.1 ? frameCount / elapsed : 0.0;
        float[] sorted = Arrays.copyOf(frameTimes, n);
        Arrays.sort(sorted);
        double p99 = 16.7;
        if (n > 0) {
            int idx99 = (int) Math.floor(n * 0.99);
            if (idx99 >= n) idx99 = n - 1;
            p99 = sorted[idx99];
            if (p99 < 0.05) p99 = 0.05;
            r.worstMs = sorted[n - 1];
        }
        r.avgFps = avg;
        r.low1Fps = n > 0 ? 1000.0 / p99 : 0.0;
        r.peakDraws = peakDraws;
        r.peakTriangles = peakTris;
        r.avgTriangles = n > 0 ? triSum / (double) n : 0.0;
        r.score = Math.round(avg * 100.0 + r.low1Fps * 50.0 + peakDraws * 2.0);
        for (int i = 0; i < 4; i++) {
            r.phaseFps[i] = phaseTime[i] > 0.001 ? phaseFrames[i] / phaseTime[i] : 0.0;
        }
        r.freeRamMb = readFreeRamMb();
        r.gpu = gpu;
        r.msaa = (msaaRequested ? "MSAA 4x" : "MSAA 0x") + " [GL " + glSamples + "x]";
        r.scale = scalePercent + "%";
        r.loop = endless ? "Endless" : "15s Replay";
        r.cycle = cycle;
        r.renderW = viewW;
        r.renderH = viewH;
        return r;
    }

    private long readFreeRamMb() {
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) {
                return 0L;
            }
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            return mi.availMem / (1024L * 1024L);
        } catch (Throwable t) {
            return 0L;
        }
    }

    // ---------------------------------------------------------------- palette

    private static float clamp(float v, float lo, float hi) {
        if (v < lo) return lo;
        if (v > hi) return hi;
        return v;
    }

    private static float smooth(float u) {
        float x = clamp(u, 0f, 1f);
        return x * x * (3f - 2f * x);
    }

    private static float lerp(float a, float b, float u) {
        return a + (b - a) * u;
    }

    private static void lerp3(float[] out, float[][] keys, int seg, float u) {
        for (int i = 0; i < 3; i++) {
            out[i] = keys[seg][i] + (keys[seg + 1][i] - keys[seg][i]) * u;
        }
    }

    private void computePalette(float t) {
        float tt = clamp(t, 0f, 15f);
        int seg;
        float u;
        if (tt <= 7f) {
            seg = 0;
            u = tt / 7f;
        } else if (tt <= 11f) {
            seg = 1;
            u = (tt - 7f) / 4f;
        } else {
            seg = 2;
            u = (tt - 11f) / 4f;
        }
        u = smooth(u);
        lerp3(palTop, K_TOP, seg, u);
        lerp3(palHorizon, K_HORIZON, seg, u);
        lerp3(palFog, K_FOG, seg, u);
        lerp3(palAmbient, K_AMBIENT, seg, u);
        lerp3(palSun, K_SUN, seg, u);
        lerp3(palSunDir, K_SUNDIR, seg, u);
        float dl = (float) Math.sqrt(palSunDir[0] * palSunDir[0] + palSunDir[1] * palSunDir[1]
                + palSunDir[2] * palSunDir[2]);
        if (dl > 0.0001f) {
            palSunDir[0] /= dl;
            palSunDir[1] /= dl;
            palSunDir[2] /= dl;
        }
        palFogStart = lerp(K_FOG_START[seg], K_FOG_START[seg + 1], u);
        palFogEnd = lerp(K_FOG_END[seg], K_FOG_END[seg + 1], u);
        palNight = smooth(clamp((tt - 9f) / 4f, 0f, 1f));
        float torchU = smooth(clamp((tt - 9.5f) / 2.5f, 0f, 1f));
        float flicker = 0.9f + 0.1f * (float) Math.sin(tt * 13f) * (float) Math.sin(tt * 7.3f);
        palTorch = torchU * flicker;
        for (int i = 0; i < 3; i++) {
            skyGlow[i] = palSun[i] * 0.32f + palHorizon[i] * 0.16f;
        }
    }

    // ----------------------------------------------------------------- camera

    private void updateCamera(float t, boolean timed) {
        float ex;
        float ey;
        float ez;
        float tx;
        float ty;
        float tz;
        if (!timed) {
            double a = (double) t * 0.08;
            ex = 16f + (float) Math.cos(a) * 14f;
            ey = 15.2f + (float) Math.sin(a * 0.6) * 0.9f;
            ez = 16f + (float) Math.sin(a) * 14f;
            tx = 16f;
            ty = 9.5f;
            tz = 16f;
        } else if (t < 3f) {
            float u = smooth(t / 3f);
            ex = lerp(7f, 24f, u);
            ey = lerp(15f, 12.5f, u);
            ez = lerp(7f, 10f, u);
            tx = lerp(12f, 20f, u);
            ty = lerp(9.5f, 9.2f, u);
            tz = lerp(12f, 18f, u);
        } else if (t < 7f) {
            float u = smooth((t - 3f) / 4f);
            ex = lerp(24f, 58f, u);
            ey = lerp(18f, 32f, u);
            ez = lerp(24f, 18f, u);
            tx = lerp(34f, 46f, u);
            ty = lerp(8f, 6f, u);
            tz = lerp(34f, 38f, u);
        } else if (t < 11f) {
            float u = smooth((t - 7f) / 4f);
            float a = lerp(-0.9f, 1.6f, u);
            ex = 64f + (float) Math.cos(a) * 62f;
            ey = 42f;
            ez = 64f + (float) Math.sin(a) * 62f;
            tx = 64f;
            ty = 8f;
            tz = 64f;
        } else {
            float u = smooth((t - 11f) / 4f);
            ex = 64f + (float) Math.sin(u * 3.14159f) * 5f;
            ey = lerp(33f, 12.3f, u);
            ez = lerp(105f, 84f, u);
            tx = 64f;
            ty = lerp(9.5f, 11.3f, u);
            tz = 64f;
        }

        camPos[0] = ex;
        camPos[1] = ey;
        camPos[2] = ez;

        float fx = tx - ex;
        float fy = ty - ey;
        float fz = tz - ez;
        float fl = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
        if (fl < 0.0001f) fl = 1f;
        fx /= fl;
        fy /= fl;
        fz /= fl;
        camFwd[0] = fx;
        camFwd[1] = fy;
        camFwd[2] = fz;

        float rx = -fz;
        float ry = 0f;
        float rz = fx;
        float rl = (float) Math.sqrt(rx * rx + rz * rz);
        if (rl < 0.0001f) rl = 1f;
        rx /= rl;
        rz /= rl;
        camRight[0] = rx;
        camRight[1] = ry;
        camRight[2] = rz;

        float ux = ry * fz - rz * fy;
        float uy = rz * fx - rx * fz;
        float uz = rx * fy - ry * fx;
        float ul = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
        if (ul < 0.0001f) ul = 1f;
        camUp[0] = ux / ul;
        camUp[1] = uy / ul;
        camUp[2] = uz / ul;

        float aspect = (float) viewW / (float) Math.max(1, viewH);
        float[] proj = Mat4.perspective(68f, aspect, 0.25f, 340f);
        float[] view = Mat4.lookAt(new float[]{ex, ey, ez}, new float[]{tx, ty, tz}, WORLD_UP);
        vp = Mat4.multiply(proj, view);
    }

    // ------------------------------------------------------------------ draw

    private void drawScene(float t, int phase, boolean timed) {
        curDraws = 0;
        curTris = 0;
        float palT = timed ? t : 1.5f;
        computePalette(palT);
        updateCamera(t, timed);

        GLES20.glClearColor(palFog[0], palFog[1], palFog[2], 1f);
        GLES20.glDepthMask(true);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glDisable(GLES20.GL_CULL_FACE);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthFunc(GLES20.GL_LEQUAL);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);

        // Sky gradient / evening transition (1 draw).
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthMask(false);
        sky.use();
        sky.set3("uTop", palTop[0], palTop[1], palTop[2]);
        sky.set3("uHorizon", palHorizon[0], palHorizon[1], palHorizon[2]);
        sky.set3("uGlow", skyGlow[0], skyGlow[1], skyGlow[2]);
        sky.set1("uNight", palNight);
        scene.skyMesh.bindAttributes();
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, scene.skyMesh.indexCount, GLES20.GL_UNSIGNED_SHORT, 0);
        curDraws++;
        curTris += 2;
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthMask(true);

        main.use();
        main.setInt("uTexture", 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, atlas.textureId);
        main.setMat4("uMVP", vp);
        main.setMat4("uModel", identity);
        main.set4("uUvRect", 0f, 0f, 1f, 1f);
        main.set3("uCameraPos", camPos[0], camPos[1], camPos[2]);
        main.set3("uSunDir", palSunDir[0], palSunDir[1], palSunDir[2]);
        main.set3("uSunColor", palSun[0], palSun[1], palSun[2]);
        main.set3("uAmbient", palAmbient[0], palAmbient[1], palAmbient[2]);
        main.set3("uFogColor", palFog[0], palFog[1], palFog[2]);
        main.set1("uFogStart", palFogStart);
        main.set1("uFogEnd", palFogEnd);
        main.set3("uTorchPos", Scene.PLAZA_CX, Scene.PLAZA_H + 3.2f, Scene.PLAZA_CZ);
        main.set3("uTorchColor", 1.0f, 0.55f, 0.22f);
        main.set1("uTorchIntensity", palTorch);
        main.set1("uTime", t);
        main.set1("uWave", 0f);
        main.set1("uEmissive", 0f);
        main.set1("uUseTexture", 1f);
        main.set4("uColor", 1f, 1f, 1f, 1f);
        main.set1("uAlphaCutout", 0f);

        // Opaque terrain chunks: 1 draw call per chunk.
        int[] vis = scene.chunkVis[phase];
        int cCount = Math.min(scene.chunkDraw[phase], vis.length);
        for (int i = 0; i < cCount; i++) {
            Mesh m = scene.chunks[vis[i]];
            if (m == null) {
                continue;
            }
            m.bindAttributes();
            m.drawAll();
            curDraws++;
            curTris += m.indexCount / 3;
        }

        // Alpha-cutout foliage: 36-index (<=36) batches.
        int nLeaf = Math.min(scene.leafDraw[phase], scene.leafOffsets.length);
        int nPlant = Math.min(scene.plantDraw[phase], scene.plantOffsets.length);
        if (nLeaf + nPlant > 0 && scene.foliage != null) {
            main.set1("uAlphaCutout", 1f);
            main.set1("uUseTexture", 1f);
            main.set1("uEmissive", 0f);
            main.set4("uColor", 1f, 1f, 1f, 1f);
            scene.foliage.bindAttributes();
            for (int i = 0; i < nLeaf; i++) {
                int cnt = scene.leafCounts[i];
                scene.foliage.drawRange(scene.leafOffsets[i], cnt);
                curDraws++;
                curTris += cnt / 3;
            }
            for (int i = 0; i < nPlant; i++) {
                int cnt = scene.plantCounts[i];
                scene.foliage.drawRange(scene.plantOffsets[i], cnt);
                curDraws++;
                curTris += cnt / 3;
            }
        }
        main.set1("uAlphaCutout", 0f);

        // Emissive torches (36-index batches).
        int nTorch = Math.min(scene.torchDraw[phase], scene.torchOffsets.length);
        if (nTorch > 0 && scene.torchMesh != null) {
            main.set1("uAlphaCutout", 1f);
            main.set1("uEmissive", 0.75f);
            main.set1("uUseTexture", 1f);
            main.set4("uColor", 1f, 1f, 1f, 1f);
            scene.torchMesh.bindAttributes();
            for (int i = 0; i < nTorch; i++) {
                int cnt = scene.torchCounts[i];
                scene.torchMesh.drawRange(scene.torchOffsets[i], cnt);
                curDraws++;
                curTris += cnt / 3;
            }
            main.set1("uEmissive", 0f);
            main.set1("uAlphaCutout", 0f);
        }

        // Animated block-rig entities, 6 parts each = 6 draw calls.
        int nEnt = Math.min(scene.entityDraw[phase], scene.entities.length);
        if (nEnt > 0) {
            main.set1("uUseTexture", 0f);
            main.set1("uEmissive", 0f);
            main.setMat4("uMVP", vp);
            main.setMat4("uModel", identity);
            scene.cubeMesh.bindAttributes();
            for (int i = 0; i < nEnt; i++) {
                drawEntity(scene.entities[i], t);
            }
            main.set1("uUseTexture", 1f);
            main.setMat4("uMVP", vp);
            main.setMat4("uModel", identity);
        }

        // Translucent water, glass, particles and nametags.
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glDepthMask(false);

        int nWater = Math.min(scene.waterDraw[phase], scene.waterOffsets.length);
        if (nWater > 0 && scene.waterMesh != null) {
            main.set1("uWave", 1f);
            main.set1("uUseTexture", 1f);
            main.set4("uColor", 0.55f, 0.78f, 1.0f, 0.58f);
            scene.waterMesh.bindAttributes();
            for (int i = 0; i < nWater; i++) {
                int cnt = scene.waterCounts[i];
                scene.waterMesh.drawRange(scene.waterOffsets[i], cnt);
                curDraws++;
                curTris += cnt / 3;
            }
            main.set1("uWave", 0f);
        }

        int nGlass = Math.min(scene.glassDraw[phase], scene.glassOffsets.length);
        if (nGlass > 0 && scene.glassMesh != null) {
            main.set4("uColor", 0.72f, 0.90f, 1.0f, 0.42f);
            main.set1("uUseTexture", 1f);
            scene.glassMesh.bindAttributes();
            for (int i = 0; i < nGlass; i++) {
                int cnt = scene.glassCounts[i];
                scene.glassMesh.drawRange(scene.glassOffsets[i], cnt);
                curDraws++;
                curTris += cnt / 3;
            }
        }

        int nPart = Math.min(scene.particleDraw[phase], scene.particles.length);
        if (nPart > 0) {
            main.set4("uUvRect", PARTICLE_RECT[0], PARTICLE_RECT[1], PARTICLE_RECT[2], PARTICLE_RECT[3]);
            main.set1("uUseTexture", 1f);
            main.set1("uAlphaCutout", 0f);
            main.set1("uEmissive", 0.28f);
            scene.quadMesh.bindAttributes();
            for (int i = 0; i < nPart; i++) {
                Scene.Particle p = scene.particles[i];
                float px = p.x + (float) Math.sin(t * p.speed + p.phase) * 1.6f;
                float py = p.y + (float) Math.sin(t * 0.8f + p.phase * 2f) * 0.9f;
                float pz = p.z + (float) Math.cos(t * p.speed * 0.8f + p.phase) * 1.6f;
                float alpha = 0.42f + 0.38f * (0.5f + 0.5f * (float) Math.sin(t * 2.2f + p.phase * 3f));
                buildBillboard(wD, px, py, pz, p.size, p.size);
                Mat4.multiplyInto(wMvp, vp, wD);
                main.setMat4("uMVP", wMvp);
                main.setMat4("uModel", wD);
                main.set4("uColor", p.r, p.g, p.b, alpha);
                scene.quadMesh.drawAll();
                curDraws++;
                curTris += 2;
            }
        }

        int nTag = Math.min(scene.nametagDraw[phase], scene.nametags.length);
        if (nTag > 0) {
            main.set4("uUvRect", NAMETAG_RECT[0], NAMETAG_RECT[1], NAMETAG_RECT[2], NAMETAG_RECT[3]);
            main.set4("uColor", 1f, 1f, 1f, 0.86f);
            main.set1("uEmissive", 0.38f);
            scene.quadMesh.bindAttributes();
            for (int i = 0; i < nTag; i++) {
                float[] nt = scene.nametags[i];
                float ny = nt[1] + (float) Math.sin(t * 1.7f + i * 0.6f) * 0.06f;
                buildBillboard(wD, nt[0], ny, nt[2], nt[3] * 2.8f, nt[3]);
                Mat4.multiplyInto(wMvp, vp, wD);
                main.setMat4("uMVP", wMvp);
                main.setMat4("uModel", wD);
                scene.quadMesh.drawAll();
                curDraws++;
                curTris += 2;
            }
        }

        // Restore state for the next frame group.
        main.set4("uUvRect", 0f, 0f, 1f, 1f);
        main.set1("uEmissive", 0f);
        main.set1("uAlphaCutout", 0f);
        main.set1("uUseTexture", 1f);
        main.set1("uWave", 0f);
        main.setMat4("uMVP", vp);
        main.setMat4("uModel", identity);
        GLES20.glDepthMask(true);
        GLES20.glDisable(GLES20.GL_BLEND);
    }

    /** Draws one 6-part block rig. Part transforms reuse scratch matrices (no allocations). */
    private void drawEntity(Scene.Entity e, float t) {
        float swing = (float) Math.sin(t * 4.2f + e.phase);
        float bob = Math.abs(swing) * 0.055f;
        float yaw = e.yaw + (float) Math.sin(t * 0.6f + e.phase) * 0.16f;
        Mat4.setTranslation(wA, e.x, e.y + bob, e.z);
        Mat4.setRotationY(wB, yaw);
        Mat4.multiplyInto(wBody, wA, wB);

        part(0f, 0.96f, 0f, 0.52f, 0.68f, 0.30f, 0f, false, e.sr, e.sg, e.sb);
        part(0f, 1.52f, 0f, 0.46f, 0.46f, 0.46f, 0f, false, e.skinR, e.skinG, e.skinB);
        part(0.35f, 1.24f, 0f, 0.17f, 0.62f, 0.18f, swing * 0.75f, true, e.skinR, e.skinG, e.skinB);
        part(-0.35f, 1.24f, 0f, 0.17f, 0.62f, 0.18f, -swing * 0.75f, true, e.skinR, e.skinG, e.skinB);
        part(0.14f, 0.66f, 0f, 0.21f, 0.62f, 0.22f, -swing * 0.66f, true, e.pr, e.pg, e.pb);
        part(-0.14f, 0.66f, 0f, 0.21f, 0.62f, 0.22f, swing * 0.66f, true, e.pr, e.pg, e.pb);
    }

    private void part(float px, float py, float pz, float w, float h, float d,
                      float angle, boolean limb, float r, float g, float b) {
        Mat4.setTranslation(wA, px, py, pz);
        Mat4.multiplyInto(wB, wBody, wA);          // body * T(pivot)
        Mat4.setRotationX(wA, angle);
        Mat4.multiplyInto(wC, wB, wA);             // * Rx(angle)
        if (limb) {
            Mat4.setTranslation(wA, 0f, -h * 0.5f, 0f);
            Mat4.multiplyInto(wB, wC, wA);         // * T(0,-h/2,0)
        } else {
            System.arraycopy(wC, 0, wB, 0, 16);
        }
        Mat4.setScale(wA, w, h, d);
        Mat4.multiplyInto(wD, wB, wA);             // final model matrix
        Mat4.multiplyInto(wMvp, vp, wD);
        main.setMat4("uMVP", wMvp);
        main.setMat4("uModel", wD);
        main.set4("uColor", r, g, b, 1f);
        scene.cubeMesh.drawAll();
        curDraws++;
        curTris += 12;
    }

    private void buildBillboard(float[] out, float x, float y, float z, float w, float h) {
        for (int i = 0; i < 16; i++) {
            out[i] = 0f;
        }
        out[0] = camRight[0] * w;
        out[1] = camRight[1] * w;
        out[2] = camRight[2] * w;
        out[4] = camUp[0] * h;
        out[5] = camUp[1] * h;
        out[6] = camUp[2] * h;
        out[8] = -camFwd[0];
        out[9] = -camFwd[1];
        out[10] = -camFwd[2];
        out[12] = x;
        out[13] = y;
        out[14] = z;
        out[15] = 1f;
    }

    /** Utility kept for logs and the HUD; formats a compact one-line summary. */
    public String hudLine() {
        return String.format(Locale.US, "p%d %.1fs %.1ffps %d draws", hudPhase, hudTime, hudFps, hudDraws);
    }
}
