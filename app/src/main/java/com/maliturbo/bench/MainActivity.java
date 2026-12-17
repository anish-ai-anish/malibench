package com.maliturbo.bench;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.opengl.GLSurfaceView;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {
    private static final String TAG = "MaliBench";
    private static final String PREFS = "malibench";
    private static final String KEY_LAST = "last_result";

    private static final String SO_PATH = "/sdcard/Download/libmali_turbo.so";
    private static final String CFG_PATH = "/sdcard/Download/mali_turbo.cfg";
    private static final int REQ_PERMS = 100;
    private static final int REQ_PICK_SO = 101;

    private static final String CFG_TEMPLATE =
            "# MaliTurbo v9 live config (reload in app or auto-reload by lib)\n" +
            "master_client:1\n" +
            "distance_lod:1\n" +
            "max_draws_lod:200\n" +
            "lod_start_chunks:6\n" +
            "horizon_lod:1\n" +
            "skip_far_blend:0\n" +
            "foliage_cull:0\n" +
            "fast_mipmaps:0\n" +
            "force_0x_msaa:0\n" +
            "big_core_pin:0\n" +
            "ram_guard:0\n" +
            "fast_shader_hints:0\n" +
            "fullbright:0\n" +
            "no_fog:0\n" +
            "no_hurt_cam:0\n" +
            "zoom_fov:70\n" +
            "wireframe_debug:0\n" +
            "hud_telemetry:0\n" +
            "free_ram_readout:0\n" +
            "hud_expanded:0\n" +
            "hud_tab:0\n";

    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT;

    private static final int C_BG = 0xFF05080B;
    private static final int C_PANEL = 0xEE0A1018;
    private static final int C_PANEL2 = 0xFF121B26;
    private static final int C_TEXT = 0xFFE6F1FF;
    private static final int C_DIM = 0xFF9FB3C8;
    private static final int C_ACCENT = 0xFF4CC9F0;
    private static final int C_GREEN = 0xFF4ADE80;
    private static final int C_YELLOW = 0xFFFACC15;
    private static final int C_RED = 0xFFF87171;
    private static final int C_DARK = 0xFF04120A;

    private final Handler ui = new Handler(Looper.getMainLooper());

    private FrameLayout root;
    private FrameLayout glContainer;
    private BenchGLView glView;
    private BenchRenderer renderer;

    private ScrollView startScroll;
    private LinearLayout startContent;
    private TextView statusGl;
    private TextView statusSo;
    private TextView statusCfg;
    private TextView statusToggles;
    private TextView msaaButton;
    private TextView scaleButton;
    private TextView loopButton;
    private TextView runButton;
    private EditText soInput;

    private LinearLayout hud;
    private TextView hudText;
    private FrameBarView frameBar;
    private TextView hudStop;

    private FrameLayout scoreOverlay;
    private ScrollView scoreScroll;
    private LinearLayout scoreContent;

    // Runtime toggles / state
    private boolean msaaOn = false;
    private int resolutionScale = 100;
    private boolean endless = false;
    private boolean running = false;
    private int cyclesThisRun = 0;

    private String gpuName = "";
    private int actualMsaa = 0;
    private int eglSamples = -1;

    private boolean soLoaded = false;
    private String soLoadedFrom = "";
    private String cfgRaw = "";
    private String cfgSummary = "";

    private BenchResult lastResult;
    private BenchResult previousResult;

    private final Runnable hudTick = new Runnable() {
        @Override
        public void run() {
            if (!running || renderer == null) {
                return;
            }
            BenchRenderer.Snapshot s = renderer.snapshot();
            if (s == null) {
                return;
            }
            hudText.setText(String.format(Locale.US,
                    "PHASE %d/4 %s   %.1fs / 15.0s\nFPS %.1f   FRAME %.1f ms\nDRAWS %d   TRIS %s\nFREE RAM %d MB   %s   %s",
                    s.phase, phaseName(s.phase), s.time, s.fps, s.frameMs, s.draws,
                    formatCount(s.tris), freeRamMb(), msaaOn ? "MSAA 4x" : "MSAA 0x",
                    s.endless ? ("ENDLESS c" + s.cycle) : "15s"));
            frameBar.setFps(s.fps);
            ui.postDelayed(this, 200);
        }
    };

    private final BenchRenderer.Listener glListener = new BenchRenderer.Listener() {
        @Override
        public void onGlReady(final String gpu, final int samples, final int sampleBuffers,
                              final int width, final int height, final int eglCfgSamples) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    gpuName = gpu == null ? "" : gpu;
                    actualMsaa = samples;
                    eglSamples = eglCfgSamples;
                    Log.i(TAG, "onGlReady samples=" + samples + " cfg=" + eglCfgSamples);
                    updateStatusTexts();
                }
            });
        }

        @Override
        public void onGlError(final String message) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    running = false;
                    stopHudTicker();
                    if (hud != null) hud.setVisibility(View.GONE);
                    if (scoreOverlay != null) scoreOverlay.setVisibility(View.GONE);
                    if (startScroll != null) startScroll.setVisibility(View.VISIBLE);
                    updateStatusTexts();
                    toast(message == null ? "GL error" : message);
                }
            });
        }

        @Override
        public void onRunFinished(final BenchResult result) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    handleRunFinished(result);
                }
            });
        }

        @Override
        public void onCycleFinished(final BenchResult result) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    handleCycleFinished(result);
                }
            });
        }
    };

    // ------------------------------------------------------------- lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            root = new FrameLayout(this);
            root.setBackgroundColor(C_BG);

            glContainer = new FrameLayout(this);
            root.addView(glContainer, new FrameLayout.LayoutParams(MP, MP));

            buildHud();

            boolean hasPerm = hasStoragePermission();
            readCfg();
            if (hasPerm) {
                loadSoInternal(SO_PATH, true);
            }

            buildStartPanel();
            buildScoreOverlay();
            setContentView(root);

            if (!hasPerm) {
                requestStoragePermission();
            }
            updateStatusTexts();
            buildGL();
        } catch (Throwable t) {
            Log.e(TAG, "onCreate failed", t);
            toast("Startup error: " + shortMsg(t));
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        try {
            if (glView != null) {
                glView.onPause();
            }
            if (running) {
                running = false;
                stopHudTicker();
                if (renderer != null) renderer.cancelRun();
                if (hud != null) hud.setVisibility(View.GONE);
                if (scoreOverlay != null) scoreOverlay.setVisibility(View.GONE);
                if (startScroll != null) startScroll.setVisibility(View.VISIBLE);
                toast("Benchmark cancelled (activity paused)");
            }
        } catch (Throwable t) {
            Log.w(TAG, "onPause", t);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        try {
            if (glView != null) {
                glView.onResume();
            }
        } catch (Throwable t) {
            Log.w(TAG, "onResume", t);
        }
    }

    @Override
    protected void onDestroy() {
        stopHudTicker();
        try {
            if (glView != null) glView.onPause();
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    // ------------------------------------------------------------- permissions

    private boolean hasStoragePermission() {
        if (Build.VERSION.SDK_INT < 23) {
            return true;
        }
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestStoragePermission() {
        try {
            requestPermissions(new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
            }, REQ_PERMS);
        } catch (Throwable t) {
            Log.w(TAG, "requestPermissions", t);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_PERMS) {
            return;
        }
        boolean granted = grantResults != null && grantResults.length > 0;
        if (grantResults != null) {
            for (int r : grantResults) {
                if (r != PackageManager.PERMISSION_GRANTED) {
                    granted = false;
                }
            }
        }
        readCfg();
        if (granted) {
            loadSoInternal(SO_PATH, true);
            toast("Storage access ready — /sdcard/Download .so and cfg enabled");
        } else {
            toast("Storage denied: benchmark still runs; .so/cfg access limited");
        }
        updateStatusTexts();
    }

    // ------------------------------------------------------------------- HUD

    private void buildHud() {
        hud = new LinearLayout(this);
        hud.setOrientation(LinearLayout.HORIZONTAL);
        hud.setGravity(Gravity.CENTER_VERTICAL);
        hud.setBackground(roundBg(0xD9050A10, 10f, 0x664CC9F0));
        hud.setPadding(dp(10), dp(7), dp(10), dp(7));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        hudText = makeText("starting…", C_TEXT, 11f, true);
        hudText.setLineSpacing(0f, 1.08f);
        col.addView(hudText);
        frameBar = new FrameBarView(this);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(dp(252), dp(5));
        flp.topMargin = dp(5);
        col.addView(frameBar, flp);
        hud.addView(col);

        hudStop = chip("STOP", 0xFFE5484D, 0xFFFFFFFF, 11f, true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopEndless();
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(WC, WC);
        slp.leftMargin = dp(10);
        hud.addView(hudStop, slp);
        hudStop.setVisibility(View.GONE);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(WC, WC);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.leftMargin = dp(10);
        lp.topMargin = dp(10);
        hud.setVisibility(View.GONE);
        root.addView(hud, lp);
    }

    // ----------------------------------------------------------- start panel

    private void buildStartPanel() {
        startScroll = new ScrollView(this);
        startScroll.setVerticalScrollBarEnabled(false);
        startScroll.setFillViewport(false);
        startScroll.setClipToPadding(false);

        startContent = new LinearLayout(this);
        startContent.setOrientation(LinearLayout.VERTICAL);
        startContent.setBackground(roundBg(C_PANEL, 16f, 0x55334E68));
        startContent.setPadding(dp(16), dp(10), dp(16), dp(12));

        TextView title = makeText("MALIBENCH", 0xFFFFFFFF, 24f, false);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLetterSpacing(0.12f);
        startContent.addView(title);

        TextView sub = makeText("OpenGL ES 2.0 · Minecraft-style voxel replay benchmark · 15.0s deterministic timeline", C_ACCENT, 10.5f, false);
        startContent.addView(sub);

        statusGl = makeText("Renderer: initializing…", C_DIM, 10.5f, true);
        addTop(startContent, statusGl, 7);
        statusSo = makeText("", C_TEXT, 10.5f, true);
        addTop(startContent, statusSo, 2);
        statusCfg = makeText("", C_DIM, 10f, true);
        addTop(startContent, statusCfg, 2);

        LinearLayout soRow = row();
        soInput = new EditText(this);
        soInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        soInput.setSingleLine(true);
        soInput.setText(SO_PATH);
        soInput.setHint("/sdcard/Download/libmali_turbo.so");
        soInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        soInput.setTextColor(C_TEXT);
        soInput.setHintTextColor(0xFF607488);
        soInput.setBackground(roundBg(C_PANEL2, 8f, 0x55334E68));
        soInput.setPadding(dp(8), dp(6), dp(8), dp(6));
        soRow.addView(soInput, new LinearLayout.LayoutParams(0, WC, 1f));
        soRow.addView(space(dp(6)));
        soRow.addView(chip("Load .so", 0xFF1D4ED8, 0xFFFFFFFF, 11f, true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                loadSoFromInput();
            }
        }));
        soRow.addView(space(dp(6)));
        soRow.addView(chip("Pick", 0xFF1F2B3A, C_TEXT, 11f, false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickSoFile();
            }
        }));
        addTop(startContent, soRow, 8);

        LinearLayout cfgRow = row();
        cfgRow.addView(chip("Edit mali_turbo.cfg", 0xFF1F2B3A, C_TEXT, 11f, false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openCfgEditor();
            }
        }));
        cfgRow.addView(space(dp(6)));
        cfgRow.addView(chip("Reload cfg", 0xFF1F2B3A, C_TEXT, 11f, false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                reloadCfgAndToast();
            }
        }));
        addTop(startContent, cfgRow, 6);

        LinearLayout togRow = row();
        msaaButton = chip("MSAA 0x", 0xFF1F2B3A, C_TEXT, 12f, true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                msaaToggleFromUi();
            }
        });
        scaleButton = chip("Scale 100%", 0xFF1F2B3A, C_TEXT, 12f, true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                scaleToggleFromUi();
            }
        });
        loopButton = chip("Loop 15s", 0xFF1F2B3A, C_TEXT, 12f, true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                loopToggleFromUi();
            }
        });
        togRow.addView(msaaButton, new LinearLayout.LayoutParams(0, WC, 1f));
        togRow.addView(space(dp(6)));
        togRow.addView(scaleButton, new LinearLayout.LayoutParams(0, WC, 1f));
        togRow.addView(space(dp(6)));
        togRow.addView(loopButton, new LinearLayout.LayoutParams(0, WC, 1f));
        addTop(startContent, togRow, 8);

        statusToggles = makeText("", 0xFF8FA3B8, 9.5f, true);
        addTop(startContent, statusToggles, 5);

        runButton = chip("▶  RUN 15s BENCHMARK", C_GREEN, C_DARK, 15f, true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startRunFromUi();
            }
        });
        runButton.setPadding(dp(10), dp(12), dp(10), dp(12));
        addTop(startContent, runButton, 9);

        TextView note = makeText(
                "Phases: 5c Afternoon (0–3s) → 13c Forest & Water (3–7s) → 20c Evening Horizon (7–11s) → Hive Lobby with 56 rigs + particles (11–15s).\n"
                        + "A/B: every finished 15s run is saved as the reference for the next run. ".replace(". ", ".\n")
                        + "Baseline = no .so loaded · Turbo = libmali_turbo.so loaded.",
                0xFF8095AA, 9.5f, false);
        addTop(startContent, note, 6);

        startScroll.addView(startContent, new ScrollView.LayoutParams(MP, WC));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(MP, MP);
        lp.setMargins(dp(14), dp(8), dp(14), dp(8));
        root.addView(startScroll, lp);
    }

    // ---------------------------------------------------------- score overlay

    private void buildScoreOverlay() {
        scoreOverlay = new FrameLayout(this);
        scoreOverlay.setBackgroundColor(0xB802050A);
        scoreOverlay.setClickable(true);

        scoreScroll = new ScrollView(this);
        scoreScroll.setFillViewport(false);
        scoreScroll.setVerticalScrollBarEnabled(false);
        scoreScroll.setClipToPadding(false);
        scoreScroll.setPadding(dp(16), dp(8), dp(16), dp(8));

        scoreContent = new LinearLayout(this);
        scoreContent.setOrientation(LinearLayout.VERTICAL);
        scoreContent.setBackground(roundBg(0xF20A1018, 16f, 0x664CC9F0));
        scoreContent.setPadding(dp(16), dp(10), dp(16), dp(12));
        scoreScroll.addView(scoreContent, new ScrollView.LayoutParams(MP, WC));
        scoreOverlay.addView(scoreScroll, new FrameLayout.LayoutParams(MP, MP));
        scoreOverlay.setVisibility(View.GONE);
        root.addView(scoreOverlay, new FrameLayout.LayoutParams(MP, MP));
    }

    private void showScoreCard(BenchResult r, BenchResult prev) {
        if (r == null || scoreContent == null) {
            return;
        }
        scoreContent.removeAllViews();

        LinearLayout head = row();
        TextView title = makeText("MALIBENCH RESULT", 0xFFFFFFFF, 17f, false);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLetterSpacing(0.1f);
        head.addView(title, new LinearLayout.LayoutParams(0, WC, 1f));
        head.addView(chip("Settings", 0xFF1B2836, 0xFFCFE8FF, 10f, false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSettings();
            }
        }));
        scoreContent.addView(head);

        addTop(scoreContent, makeText(String.format(Locale.US,
                        "%s  ·  %s  ·  Scale %s  ·  %s", r.mode, r.msaa, r.scale, r.loop),
                C_ACCENT, 10.5f, false), 3);

        LinearLayout metrics = row();
        metrics.addView(metric(String.format(Locale.US, "%.1f", r.avgFps), "AVG FPS", C_ACCENT, 20f),
                new LinearLayout.LayoutParams(0, WC, 1f));
        metrics.addView(metric(String.format(Locale.US, "%.1f", r.low1Fps), "1% LOW FPS", C_YELLOW, 18f),
                new LinearLayout.LayoutParams(0, WC, 1f));
        metrics.addView(metric(String.format(Locale.US, "%.1f", r.worstMs), "WORST FRAME ms", C_RED, 18f),
                new LinearLayout.LayoutParams(0, WC, 1f));
        metrics.addView(metric(String.format(Locale.US, "%d", r.peakDraws), "PEAK DRAWS", C_TEXT, 18f),
                new LinearLayout.LayoutParams(0, WC, 1f));
        metrics.addView(metric(String.format(Locale.US, "%.0f", r.score), "TOTAL SCORE", C_GREEN, 18f),
                new LinearLayout.LayoutParams(0, WC, 1f));
        addTop(scoreContent, metrics, 6);

        addTop(scoreContent, makeText(String.format(Locale.US,
                        "Phases FPS  ·  5c %.1f  ·  13c %.1f  ·  20c Evening %.1f  ·  Hive Lobby %.1f",
                        r.phaseFps[0], r.phaseFps[1], r.phaseFps[2], r.phaseFps[3]),
                0xFFD6E6F7, 11f, false), 6);

        String deltaText;
        int deltaColor;
        if (prev == null) {
            deltaText = "A/B: first run saved as the reference. Load libmali_turbo.so and tap Run Again to compare Baseline vs Turbo.";
            deltaColor = C_DIM;
        } else {
            double ds = prev.score > 0.01 ? (r.score - prev.score) / prev.score * 100.0 : 0.0;
            double df = prev.avgFps > 0.01 ? (r.avgFps - prev.avgFps) / prev.avgFps * 100.0 : 0.0;
            double dl = prev.low1Fps > 0.01 ? (r.low1Fps - prev.low1Fps) / prev.low1Fps * 100.0 : 0.0;
            deltaText = String.format(Locale.US,
                    "A/B vs previous run (%s):  Score %+.1f%%  ·  Avg FPS %+.1f%%  ·  1%% Low %+.1f%%\nPrevious: %.0f score, %.1f avg FPS, %d peak draws.",
                    prev.mode, ds, df, dl, prev.score, prev.avgFps, prev.peakDraws);
            deltaColor = ds >= -0.05 ? C_GREEN : C_RED;
        }
        TextView delta = makeText(deltaText, deltaColor, 11f, false);
        delta.setTypeface(Typeface.DEFAULT_BOLD);
        addTop(scoreContent, delta, 7);

        addTop(scoreContent, makeText(String.format(Locale.US,
                        "Free RAM %d MB  ·  Avg triangles %.0f  ·  Peak triangles %d\nScore = AvgFPS×100 + 1%%Low×50 + PeakDraws×2  ·  Render %dx%d",
                        r.freeRamMb, r.avgTriangles, r.peakTriangles, r.renderW, r.renderH),
                0xFF8FA3B8, 9.5f, true), 4);
        addTop(scoreContent, makeText("GPU: " + r.gpu, 0xFF8FA3B8, 9.5f, true), 2);
        if (r.cfg != null && r.cfg.length() > 0) {
            addTop(scoreContent, makeText("mali_turbo.cfg: " + r.cfg, 0xFF9FD8FF, 9.5f, true), 2);
        } else {
            addTop(scoreContent, makeText("mali_turbo.cfg: not found", 0xFF8FA3B8, 9.5f, true), 2);
        }

        LinearLayout btnRow1 = row();
        btnRow1.addView(chip("▶ Run Again", C_GREEN, C_DARK, 13f, true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startRunFromUi();
            }
        }), new LinearLayout.LayoutParams(0, WC, 1f));
        btnRow1.addView(space(dp(8)));
        btnRow1.addView(chip(r.mode != null && r.mode.startsWith("Turbo") ? "Toggle .so (loaded)" : "Toggle .so (load)",
                0xFF1D4ED8, 0xFFFFFFFF, 13f, true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        toggleSoFromUi();
                    }
                }), new LinearLayout.LayoutParams(0, WC, 1f));
        addTop(scoreContent, btnRow1, 9);

        LinearLayout btnRow2 = row();
        btnRow2.addView(chip(msaaOn ? "MSAA 4x → 0x" : "MSAA 0x → 4x", 0xFF1F2B3A, C_TEXT, 12f, true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        msaaToggleFromUi();
                    }
                }), new LinearLayout.LayoutParams(0, WC, 1f));
        btnRow2.addView(space(dp(8)));
        btnRow2.addView(chip("Copy Report", 0xFF1F2B3A, C_TEXT, 12f, true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                copyReport();
            }
        }), new LinearLayout.LayoutParams(0, WC, 1f));
        addTop(scoreContent, btnRow2, 6);

        scoreOverlay.setVisibility(View.VISIBLE);
        scoreScroll.scrollTo(0, 0);
    }

    private LinearLayout metric(String value, String label, int valueColor, float valueSp) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(3), dp(2), dp(3), dp(2));
        TextView v = makeText(value, valueColor, valueSp, false);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setGravity(Gravity.CENTER);
        TextView l = makeText(label, 0xFF8FA3B8, 8.5f, true);
        l.setGravity(Gravity.CENTER);
        col.addView(v);
        col.addView(l);
        return col;
    }

    private void showSettings() {
        if (scoreOverlay != null) scoreOverlay.setVisibility(View.GONE);
        if (startScroll != null) startScroll.setVisibility(View.VISIBLE);
        if (renderer != null) renderer.resumeIdle();
        updateStatusTexts();
    }

    // ------------------------------------------------------------- run control

    private void startRunFromUi() {
        if (renderer == null || !renderer.isReady()) {
            toast("Renderer is still initializing — try again in a second");
            return;
        }
        try {
            cyclesThisRun = 0;
            running = true;
            if (startScroll != null) startScroll.setVisibility(View.GONE);
            if (scoreOverlay != null) scoreOverlay.setVisibility(View.GONE);
            hud.setVisibility(View.VISIBLE);
            hudStop.setVisibility(endless ? View.VISIBLE : View.GONE);
            frameBar.setFps(60f);
            hudText.setText("PHASE 1/4 5c Afternoon\nwarming up…");
            renderer.setEndless(endless);
            renderer.startRun(endless);
            stopHudTicker();
            ui.postDelayed(hudTick, 150);
        } catch (Throwable t) {
            running = false;
            toast("Could not start run: " + shortMsg(t));
        }
    }

    private void handleRunFinished(BenchResult result) {
        running = false;
        stopHudTicker();
        if (hud != null) hud.setVisibility(View.GONE);
        result.cfg = cfgSummary;
        result.mode = soLoaded ? "Turbo (libmali_turbo.so)" : "Baseline";
        BenchResult prev = loadLastResult();
        previousResult = prev;
        lastResult = result;
        saveLastResult(result);
        showScoreCard(result, prev);
    }

    private void handleCycleFinished(BenchResult result) {
        if (!running) {
            return;
        }
        cyclesThisRun++;
        result.cfg = cfgSummary;
        result.mode = soLoaded ? "Turbo (libmali_turbo.so)" : "Baseline";
        BenchResult prev = loadLastResult();
        previousResult = prev;
        lastResult = result;
        saveLastResult(result);
        toast(String.format(Locale.US, "Endless cycle %d: %.1f avg FPS · %.1f 1%% low · score %.0f",
                result.cycle, result.avgFps, result.low1Fps, result.score));
    }

    private void stopEndless() {
        if (!running) {
            return;
        }
        running = false;
        stopHudTicker();
        if (hud != null) hud.setVisibility(View.GONE);
        if (renderer != null) renderer.cancelRun();
        if (cyclesThisRun > 0 && lastResult != null) {
            showScoreCard(lastResult, previousResult);
        } else {
            if (startScroll != null) startScroll.setVisibility(View.VISIBLE);
            toast("Endless run stopped");
        }
        updateStatusTexts();
    }

    private void stopHudTicker() {
        ui.removeCallbacks(hudTick);
    }

    // ---------------------------------------------------------- .so handling

    private void loadSoFromInput() {
        String path = SO_PATH;
        if (soInput != null) {
            String t = soInput.getText().toString().trim();
            if (t.length() > 0) {
                path = t;
            }
        }
        boolean wasLoaded = soLoaded;
        boolean ok = loadSoInternal(path, false);
        updateStatusTexts();
        if (ok && !wasLoaded) {
            rebuildGlAndShowStart("Loaded libmali_turbo.so — EGL context recreated, tap RUN");
        }
    }

    private boolean loadSoInternal(String path, boolean silent) {
        if (soLoaded) {
            if (!silent) {
                toast("Already loaded: " + soLoadedFrom + " — restart app for Baseline");
            }
            return true;
        }
        File f = new File(path);
        if (!f.exists() || !f.isFile()) {
            if (!silent) {
                toast("File not found: " + path);
            }
            return false;
        }
        try {
            System.load(f.getAbsolutePath());
            soLoaded = true;
            soLoadedFrom = f.getAbsolutePath();
            if (!silent) {
                toast("Loaded " + f.getName());
            }
            updateStatusTexts();
            return true;
        } catch (Throwable t1) {
            Log.w(TAG, "System.load(" + path + ") failed: " + shortMsg(t1));
            try {
                File dst = new File(getFilesDir(), "libmali_turbo.so");
                copyFile(f, dst);
                System.load(dst.getAbsolutePath());
                soLoaded = true;
                soLoadedFrom = f.getAbsolutePath() + " (copied to app storage)";
                if (!silent) {
                    toast("Loaded " + f.getName() + " via app-private copy");
                }
                updateStatusTexts();
                return true;
            } catch (Throwable t2) {
                Log.e(TAG, "load fallback failed", t2);
                if (!silent) {
                    toast("Load failed: " + shortMsg(t2));
                }
                return false;
            }
        }
    }

    private void toggleSoFromUi() {
        if (!soLoaded) {
            String path = SO_PATH;
            if (soInput != null && soInput.getText().toString().trim().length() > 0) {
                path = soInput.getText().toString().trim();
            }
            if (loadSoInternal(path, false)) {
                rebuildGlAndShowStart("Loaded libmali_turbo.so — tap RUN to benchmark Turbo");
            }
            return;
        }
        try {
            AlertDialog d = new AlertDialog.Builder(this)
                    .setTitle("Return to Baseline?")
                    .setMessage("libmali_turbo.so is already loaded in this process. Android cannot unload native libraries, so close MaliBench and open it again for a clean Baseline run.")
                    .setPositiveButton("Close app", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            try {
                                finishAffinity();
                            } catch (Throwable ignored) {
                            }
                            android.os.Process.killProcess(android.os.Process.myPid());
                        }
                    })
                    .setNegativeButton("Keep Turbo", null)
                    .create();
            d.show();
        } catch (Throwable t) {
            toast("Turbo loaded — restart app manually for Baseline");
        }
    }

    private void pickSoFile() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_PICK_SO);
        } catch (Throwable t) {
            toast("No document picker available: " + shortMsg(t));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK_SO || resultCode != RESULT_OK || data == null) {
            return;
        }
        Uri uri = data.getData();
        if (uri == null) {
            toast("No file selected");
            return;
        }
        try {
            File dst = new File(getFilesDir(), "libpicked.so");
            InputStream in = getContentResolver().openInputStream(uri);
            if (in == null) {
                throw new Exception("openInputStream returned null");
            }
            OutputStream out = new FileOutputStream(dst);
            try {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
                out.flush();
            } finally {
                try {
                    in.close();
                } catch (Exception ignored) {
                }
                try {
                    out.close();
                } catch (Exception ignored) {
                }
            }
            String name = uri.getLastPathSegment();
            toast("Picked " + (name == null ? "file" : name) + " → app-private copy");
            loadSoInternal(dst.getAbsolutePath(), false);
            updateStatusTexts();
        } catch (Throwable t) {
            toast("Pick failed: " + shortMsg(t));
        }
    }

    private static void copyFile(File src, File dst) throws Exception {
        InputStream in = new FileInputStream(src);
        OutputStream out = new FileOutputStream(dst);
        try {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.flush();
        } finally {
            try {
                in.close();
            } catch (Exception ignored) {
            }
            try {
                out.close();
            } catch (Exception ignored) {
            }
        }
    }

    // ---------------------------------------------------------- cfg handling

    private void readCfg() {
        try {
            File f = new File(CFG_PATH);
            if (!f.exists() || !f.isFile()) {
                cfgSummary = "";
                cfgRaw = "";
            } else {
                cfgRaw = readTextFile(f, 65536);
                cfgSummary = summarizeCfg(cfgRaw);
            }
        } catch (Throwable t) {
            cfgSummary = "error: " + shortMsg(t);
            cfgRaw = "";
        }
        updateStatusTexts();
    }

    private static String readTextFile(File f, int maxBytes) throws Exception {
        FileInputStream in = new FileInputStream(f);
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int total = 0;
            while (total < maxBytes) {
                int want = Math.min(buf.length, maxBytes - total);
                int n = in.read(buf, 0, want);
                if (n <= 0) {
                    break;
                }
                bos.write(buf, 0, n);
                total += n;
            }
            return new String(bos.toByteArray(), "UTF-8");
        } finally {
            try {
                in.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static void writeTextFile(File f, String text) throws Exception {
        File parent = f.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        FileOutputStream out = new FileOutputStream(f);
        try {
            out.write(text.getBytes("UTF-8"));
            out.flush();
        } finally {
            try {
                out.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static LinkedHashMap<String, String> parseCfg(String raw) {
        LinkedHashMap<String, String> map = new LinkedHashMap<String, String>();
        if (raw == null) {
            return map;
        }
        String[] lines = raw.split("\\r?\\n");
        for (String line : lines) {
            String s = line.trim();
            if (s.length() == 0 || s.startsWith("#")) {
                continue;
            }
            int colon = s.indexOf(':');
            int eq = s.indexOf('=');
            int idx;
            if (colon < 0) {
                idx = eq;
            } else if (eq < 0) {
                idx = colon;
            } else {
                idx = Math.min(colon, eq);
            }
            if (idx <= 0) {
                continue;
            }
            String k = s.substring(0, idx).trim();
            String v = s.substring(idx + 1).trim();
            if (k.length() > 0) {
                map.put(k, v);
            }
        }
        return map;
    }

    private static String summarizeCfg(String raw) {
        LinkedHashMap<String, String> map = parseCfg(raw);
        if (map.isEmpty()) {
            return "(no key:value entries)";
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (sb.length() > 0) {
                sb.append("  ·  ");
            }
            sb.append(e.getKey()).append(':').append(e.getValue());
        }
        return sb.toString();
    }

    private void reloadCfgAndToast() {
        readCfg();
        updateStatusTexts();
        toast(cfgSummary.isEmpty() ? "mali_turbo.cfg not found at " + CFG_PATH : "mali_turbo.cfg reloaded");
    }

    private void openCfgEditor() {
        try {
            String initial = cfgRaw;
            if (initial == null || initial.trim().length() == 0) {
                File f = new File(CFG_PATH);
                if (f.exists()) {
                    try {
                        initial = readTextFile(f, 65536);
                    } catch (Throwable t) {
                        initial = "";
                    }
                }
                if (initial == null || initial.trim().length() == 0) {
                    initial = CFG_TEMPLATE;
                }
            }

            final EditText edit = new EditText(this);
            edit.setText(initial);
            edit.setTypeface(Typeface.MONOSPACE);
            edit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            edit.setTextColor(C_TEXT);
            edit.setBackgroundColor(0xFF0D141D);
            edit.setGravity(Gravity.TOP | Gravity.START);
            edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            edit.setHorizontallyScrolling(false);
            edit.setPadding(dp(8), dp(8), dp(8), dp(8));

            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(14), dp(8), dp(14), dp(4));
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(MP, dp(170));
            box.addView(edit, elp);

            final AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle("mali_turbo.cfg  ·  " + CFG_PATH)
                    .setView(box)
                    .setNegativeButton("Close", null)
                    .create();

            LinearLayout btns = row();
            btns.addView(chip("Reload file", 0xFF1F2B3A, C_TEXT, 11f, false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    try {
                        File f = new File(CFG_PATH);
                        if (f.exists()) {
                            edit.setText(readTextFile(f, 65536));
                            toast("Reloaded file into editor");
                        } else {
                            edit.setText(CFG_TEMPLATE);
                            toast("File missing — template restored in editor");
                        }
                    } catch (Throwable t) {
                        toast("Reload failed: " + shortMsg(t));
                    }
                }
            }));
            btns.addView(space(dp(6)));
            btns.addView(chip("Save to /sdcard/Download", C_GREEN, C_DARK, 11f, true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    try {
                        writeTextFile(new File(CFG_PATH), edit.getText().toString());
                        readCfg();
                        updateStatusTexts();
                        toast("Saved mali_turbo.cfg (" + parseCfg(edit.getText().toString()).size() + " keys)");
                    } catch (Throwable t) {
                        toast("Save failed: " + shortMsg(t));
                    }
                }
            }));
            btns.addView(space(dp(6)));
            btns.addView(chip("Apply in app", 0xFF1D4ED8, 0xFFFFFFFF, 11f, true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    try {
                        writeTextFile(new File(CFG_PATH), edit.getText().toString());
                    } catch (Throwable t) {
                        toast("Save failed: " + shortMsg(t));
                        return;
                    }
                    readCfg();
                    updateStatusTexts();
                    dialog.dismiss();
                    toast("mali_turbo.cfg saved and active values refreshed");
                }
            }));

            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(MP, WC);
            blp.topMargin = dp(6);
            box.addView(btns, blp);

            dialog.show();
        } catch (Throwable t) {
            toast("Config editor failed: " + shortMsg(t));
        }
    }

    // ------------------------------------------------------- hardware toggles

    private void msaaToggleFromUi() {
        if (running) {
            toast("Stop the run first");
            return;
        }
        msaaOn = !msaaOn;
        rebuildGlAndShowStart("MSAA " + (msaaOn ? "4x" : "0x")
                + " requested — EGL context recreated via ConfigChooser");
    }

    private void scaleToggleFromUi() {
        if (running) {
            toast("Stop the run first");
            return;
        }
        resolutionScale = resolutionScale == 100 ? 75 : 100;
        rebuildGlAndShowStart("Resolution scale " + resolutionScale + "%");
    }

    private void loopToggleFromUi() {
        endless = !endless;
        if (renderer != null) {
            renderer.setEndless(endless);
        }
        updateStatusTexts();
        toast(endless ? "Endless loop: each 15s cycle reports and restarts (STOP in HUD)"
                : "15s Replay: final score card freezes after 15.0s");
    }

    private void rebuildGlAndShowStart(String message) {
        running = false;
        stopHudTicker();
        if (hud != null) hud.setVisibility(View.GONE);
        if (scoreOverlay != null) scoreOverlay.setVisibility(View.GONE);
        if (startScroll != null) {
            startScroll.setVisibility(View.VISIBLE);
            startScroll.scrollTo(0, 0);
        }
        gpuName = "";
        actualMsaa = 0;
        eglSamples = -1;
        updateStatusTexts();
        buildGL();
        if (message != null) {
            toast(message);
        }
    }

    // ------------------------------------------------------------------- GL

    private void buildGL() {
        try {
            if (glView != null) {
                try {
                    glView.onPause();
                } catch (Throwable ignored) {
                }
                glContainer.removeView(glView);
                glView = null;
            }
            renderer = new BenchRenderer(this, glListener, msaaOn, resolutionScale);
            renderer.setEndless(endless);
            glView = new BenchGLView(this);
            glView.setEGLConfigChooser(new BenchConfigChooser(msaaOn));
            glView.setRenderer(renderer);
            glView.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
            glContainer.addView(glView, new FrameLayout.LayoutParams(MP, MP));
            if (resolutionScale != 100) {
                glView.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                    @Override
                    public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                               int oldLeft, int oldTop, int oldRight, int oldBottom) {
                        applyScale();
                    }
                });
                glView.post(new Runnable() {
                    @Override
                    public void run() {
                        applyScale();
                    }
                });
            }
            updateStatusTexts();
        } catch (Throwable t) {
            Log.e(TAG, "buildGL failed", t);
            toast("GL view failed: " + shortMsg(t));
        }
    }

    private void applyScale() {
        try {
            if (glView == null || resolutionScale == 100) {
                return;
            }
            int w = glView.getWidth() > 0 ? glView.getWidth() : glContainer.getWidth();
            int h = glView.getHeight() > 0 ? glView.getHeight() : glContainer.getHeight();
            if (w > 0 && h > 0) {
                int fw = Math.max(2, w * resolutionScale / 100);
                int fh = Math.max(2, h * resolutionScale / 100);
                android.view.SurfaceHolder holder = glView.getHolder();
                if (holder.getSurfaceFrame() == null
                        || holder.getSurfaceFrame().right() != fw
                        || holder.getSurfaceFrame().bottom() != fh) {
                    holder.setFixedSize(fw, fh);
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "applyScale", t);
        }
    }

    // --------------------------------------------------------------- reports

    private void copyReport() {
        if (lastResult == null) {
            toast("No finished run to report yet");
            return;
        }
        try {
            StringBuilder sb = new StringBuilder(lastResult.report());
            if (previousResult != null) {
                double ds = previousResult.score > 0.01
                        ? (lastResult.score - previousResult.score) / previousResult.score * 100.0 : 0.0;
                double df = previousResult.avgFps > 0.01
                        ? (lastResult.avgFps - previousResult.avgFps) / previousResult.avgFps * 100.0 : 0.0;
                sb.append(String.format(Locale.US,
                        "A/B vs previous (%s): score %+.1f%%, avg FPS %+.1f%% (prev score %.0f, avg %.1f FPS)\n",
                        previousResult.mode, ds, df, previousResult.score, previousResult.avgFps));
            } else {
                sb.append("A/B: no previous run stored\n");
            }
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("MaliBench report", sb.toString()));
                toast("Report copied to clipboard");
            } else {
                toast("Clipboard unavailable");
            }
        } catch (Throwable t) {
            toast("Copy failed: " + shortMsg(t));
        }
    }

    private BenchResult loadLastResult() {
        try {
            SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
            String raw = sp.getString(KEY_LAST, null);
            return BenchResult.fromJson(raw);
        } catch (Throwable t) {
            return null;
        }
    }

    private void saveLastResult(BenchResult r) {
        try {
            SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
            sp.edit().putString(KEY_LAST, r.toJson()).apply();
        } catch (Throwable t) {
            Log.w(TAG, "saveLastResult", t);
        }
    }

    // ---------------------------------------------------------- status text

    private void updateStatusTexts() {
        if (statusGl != null) {
            statusGl.setText(String.format(Locale.US,
                    "Renderer: %s  ·  MSAA request %s → GL %dx (EGL cfg %s)  ·  Scale %d%%",
                    gpuName.length() == 0 ? "initializing…" : shortGpu(gpuName),
                    msaaOn ? "4x" : "0x",
                    actualMsaa,
                    eglSamples < 0 ? "?" : (eglSamples + "x"),
                    resolutionScale));
        }
        if (statusSo != null) {
            statusSo.setText(soLoaded
                    ? "Loaded: libmali_turbo.so  (" + soLoadedFrom + ")"
                    : "Baseline  (libmali_turbo.so not loaded)");
            statusSo.setTextColor(soLoaded ? C_GREEN : C_DIM);
        }
        if (statusCfg != null) {
            statusCfg.setText(cfgSummary.isEmpty()
                    ? "mali_turbo.cfg: not found at " + CFG_PATH + " (tap Edit mali_turbo.cfg to create)"
                    : "mali_turbo.cfg: " + cfgSummary);
            statusCfg.setTextColor(cfgSummary.isEmpty() ? 0xFF8095AA : 0xFF9FD8FF);
        }
        if (statusToggles != null) {
            statusToggles.setText(String.format(Locale.US,
                    "MSAA: %s  ·  Resolution Scale: %d%%  ·  Loop: %s  ·  GPU: %s",
                    msaaOn ? "4x requested" : "0x", resolutionScale,
                    endless ? "Endless (STOP in HUD)" : "15s Replay",
                    gpuName.length() == 0 ? "—" : shortGpu(gpuName)));
        }
        if (msaaButton != null) {
            msaaButton.setText(msaaOn ? "MSAA 4x" : "MSAA 0x");
        }
        if (scaleButton != null) {
            scaleButton.setText("Scale " + resolutionScale + "%");
        }
        if (loopButton != null) {
            loopButton.setText(endless ? "Loop Endless" : "Loop 15s");
        }
        if (runButton != null) {
            runButton.setText(endless ? "▶  RUN ENDLESS (STOP IN HUD)" : "▶  RUN 15s BENCHMARK");
        }
        if (soInput != null && soInput.getText().length() == 0) {
            soInput.setText(SO_PATH);
        }
    }

    // ---------------------------------------------------------------- helpers

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable roundBg(int color, float radiusDp, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) {
            g.setStroke(Math.max(1, dp(1f)), strokeColor);
        }
        return g;
    }

    private TextView makeText(String text, int color, float sp, boolean mono) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (mono) {
            tv.setTypeface(Typeface.MONOSPACE);
        }
        setLineSpacingCompat(tv);
        return tv;
    }

    private void setLineSpacingCompat(TextView tv) {
        try {
            tv.setLineSpacing(0f, 1.06f);
        } catch (Throwable ignored) {
        }
    }

    private TextView chip(String text, int bg, int fg, float sp, boolean bold, View.OnClickListener l) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setAllCaps(false);
        tv.setTextColor(fg);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) {
            tv.setTypeface(Typeface.DEFAULT_BOLD);
        }
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(roundBg(bg, 8f, 0));
        tv.setPadding(dp(10), dp(7), dp(10), dp(7));
        tv.setClickable(true);
        tv.setFocusable(true);
        tv.setOnClickListener(l);
        return tv;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private View space(int px) {
        View v = new View(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px, 1);
        v.setLayoutParams(lp);
        return v;
    }

    private void addTop(LinearLayout parent, View child, int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MP, WC);
        p.topMargin = dp(topDp);
        parent.addView(child, p);
    }

    private long freeRamMb() {
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) {
                return 0L;
            }
            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            return mi.availMem / (1024L * 1024L);
        } catch (Throwable t) {
            return 0L;
        }
    }

    private static String phaseName(int p) {
        switch (p) {
            case 1:
                return "5c Afternoon";
            case 2:
                return "13c Forest/Water";
            case 3:
                return "20c Evening";
            case 4:
                return "Hive Lobby";
            default:
                return "?";
        }
    }

    private static String formatCount(int v) {
        if (v >= 1000000) {
            return String.format(Locale.US, "%.2fM", v / 1000000.0);
        }
        if (v >= 10000) {
            return String.format(Locale.US, "%.1fk", v / 1000.0);
        }
        return Integer.toString(v);
    }

    private static String shortGpu(String gpu) {
        if (gpu == null) {
            return "";
        }
        String s = gpu;
        int i = s.indexOf(" | ");
        if (i > 0) {
            s = s.substring(0, i);
        }
        if (s.length() > 64) {
            s = s.substring(0, 64);
        }
        return s;
    }

    private static String shortMsg(Throwable t) {
        if (t == null) {
            return "unknown";
        }
        String m = t.getMessage();
        if (m == null || m.length() == 0) {
            m = t.getClass().getSimpleName();
        }
        if (m.length() > 120) {
            m = m.substring(0, 120);
        }
        return m;
    }

    private void toast(String msg) {
        try {
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
        }
    }
}
