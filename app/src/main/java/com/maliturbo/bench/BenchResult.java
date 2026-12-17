package com.maliturbo.bench;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Immutable-ish bag of numbers for one 15 second replay run. */
public class BenchResult {
    public double avgFps;
    public double low1Fps;
    public double worstMs;
    public double score;
    public int peakDraws;
    public int peakTriangles;
    public double avgTriangles;
    public long freeRamMb;
    public double[] phaseFps = new double[]{0, 0, 0, 0};

    public String mode = "Baseline";
    public String gpu = "";
    public String msaa = "MSAA 0x";
    public String scale = "100%";
    public String loop = "15s Replay";
    public String cfg = "";
    public int cycle = 1;
    public int renderW = 0;
    public int renderH = 0;
    public long timestamp = System.currentTimeMillis();

    public String toJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("avgFps", avgFps);
            o.put("low1Fps", low1Fps);
            o.put("worstMs", worstMs);
            o.put("score", score);
            o.put("peakDraws", peakDraws);
            o.put("peakTriangles", peakTriangles);
            o.put("avgTriangles", avgTriangles);
            o.put("freeRamMb", freeRamMb);
            JSONArray ph = new JSONArray();
            for (int i = 0; i < 4; i++) {
                ph.put(phaseFps[i]);
            }
            o.put("phaseFps", ph);
            o.put("mode", mode);
            o.put("gpu", gpu);
            o.put("msaa", msaa);
            o.put("scale", scale);
            o.put("loop", loop);
            o.put("cfg", cfg);
            o.put("cycle", cycle);
            o.put("renderW", renderW);
            o.put("renderH", renderH);
            o.put("timestamp", timestamp);
            return o.toString();
        } catch (Throwable t) {
            return "{}";
        }
    }

    public static BenchResult fromJson(String raw) {
        if (raw == null || raw.length() == 0) {
            return null;
        }
        try {
            JSONObject o = new JSONObject(raw);
            BenchResult r = new BenchResult();
            r.avgFps = o.optDouble("avgFps", 0);
            r.low1Fps = o.optDouble("low1Fps", 0);
            r.worstMs = o.optDouble("worstMs", 0);
            r.score = o.optDouble("score", 0);
            r.peakDraws = o.optInt("peakDraws", 0);
            r.peakTriangles = o.optInt("peakTriangles", 0);
            r.avgTriangles = o.optDouble("avgTriangles", 0);
            r.freeRamMb = o.optLong("freeRamMb", 0);
            JSONArray ph = o.optJSONArray("phaseFps");
            if (ph != null) {
                for (int i = 0; i < 4 && i < ph.length(); i++) {
                    r.phaseFps[i] = ph.optDouble(i, 0);
                }
            }
            r.mode = o.optString("mode", "Baseline");
            r.gpu = o.optString("gpu", "");
            r.msaa = o.optString("msaa", "MSAA 0x");
            r.scale = o.optString("scale", "100%");
            r.loop = o.optString("loop", "15s Replay");
            r.cfg = o.optString("cfg", "");
            r.cycle = o.optInt("cycle", 1);
            r.renderW = o.optInt("renderW", 0);
            r.renderH = o.optInt("renderH", 0);
            r.timestamp = o.optLong("timestamp", System.currentTimeMillis());
            return r;
        } catch (Throwable t) {
            return null;
        }
    }

    public String report() {
        StringBuilder sb = new StringBuilder();
        sb.append("MaliBench v1.0 - OpenGL ES 2.0 Minecraft Replay Benchmark\n");
        sb.append("GPU: ").append(gpu == null ? "" : gpu).append('\n');
        sb.append("Mode: ").append(mode).append(" | ").append(msaa).append(" | Scale ").append(scale)
                .append(" | ").append(loop).append(" | cycle ").append(cycle).append('\n');
        sb.append(String.format(Locale.US,
                "Avg FPS: %.2f | 1%% Low: %.2f FPS | Worst Frame: %.2f ms\n",
                avgFps, low1Fps, worstMs));
        sb.append(String.format(Locale.US,
                "Peak Draw Calls: %d | Avg Triangles: %.0f | Score: %.0f\n",
                peakDraws, avgTriangles, score));
        sb.append(String.format(Locale.US,
                "Phases FPS: 5c=%.1f | 13c=%.1f | 20c Evening=%.1f | Lobby=%.1f\n",
                phaseFps[0], phaseFps[1], phaseFps[2], phaseFps[3]));
        sb.append(String.format(Locale.US,
                "Free RAM: %d MB | Render: %dx%d | Run: %s\n",
                freeRamMb, renderW, renderH,
                new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date(timestamp))));
        sb.append("Score formula: AvgFPS*100 + 1%Low*50 + PeakDrawCalls*2\n");
        if (cfg != null && cfg.length() > 0) {
            sb.append("mali_turbo.cfg: ").append(cfg).append('\n');
        }
        return sb.toString();
    }
}
