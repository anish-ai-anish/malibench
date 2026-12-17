package com.maliturbo.bench;

import java.util.ArrayList;
import java.util.Random;

/**
 * Deterministic procedural voxel world: terrain chunks, alpha-cutout foliage,
 * translucent water and glass, 56 block-rig entities, particles and nametags.
 */
public class Scene {
    public static final int PHASES = 4;
    public static final int WORLD_CHUNKS = 8;
    public static final int CHUNK = 16;
    public static final int WORLD = WORLD_CHUNKS * CHUNK;
    public static final int WATER_LEVEL = 7;
    public static final int PLAZA_CX = 64;
    public static final int PLAZA_CZ = 64;
    public static final int PLAZA_H = 10;
    public static final float WATER_Y = WATER_LEVEL + 0.06f;

    public static final int T_GRASS_TOP = TextureAtlas.GRASS_TOP;
    public static final int T_GRASS_SIDE = TextureAtlas.GRASS_SIDE;
    public static final int T_DIRT = TextureAtlas.DIRT;
    public static final int T_STONE = TextureAtlas.STONE;
    public static final int T_LOG = TextureAtlas.LOG_SIDE;
    public static final int T_LEAVES = TextureAtlas.LEAVES;
    public static final int T_GRASS = TextureAtlas.TALL_GRASS;
    public static final int T_FLOWER = TextureAtlas.FLOWER;
    public static final int T_TORCH = TextureAtlas.TORCH;
    public static final int T_WATER = TextureAtlas.WATER;
    public static final int T_GLASS = TextureAtlas.GLASS;
    public static final int T_BRICK = TextureAtlas.BRICK;

    public static class Entity {
        public float x, y, z, yaw, phase;
        public float sr, sg, sb;
        public float pr, pg, pb;
        public float skinR = 0.93f, skinG = 0.76f, skinB = 0.60f;
    }

    public static class Particle {
        public float x, y, z, size, phase, speed, r, g, b;
    }

    private final int[] heights = new int[WORLD * WORLD];
    public final Mesh[] chunks = new Mesh[WORLD_CHUNKS * WORLD_CHUNKS];
    public final int[][] chunkVis = new int[PHASES][];
    public Mesh waterMesh;
    public int[] waterOffsets = new int[0];
    public int[] waterCounts = new int[0];

    public Mesh foliage;
    public int[] leafOffsets = new int[0];
    public int[] leafCounts = new int[0];
    public int[] plantOffsets = new int[0];
    public int[] plantCounts = new int[0];

    public Mesh torchMesh;
    public int[] torchOffsets = new int[0];
    public int[] torchCounts = new int[0];

    public Mesh glassMesh;
    public int[] glassOffsets = new int[0];
    public int[] glassCounts = new int[0];

    public Mesh cubeMesh;
    public Mesh quadMesh;
    public Mesh skyMesh;

    public final Entity[] entities = new Entity[56];
    public final Particle[] particles = new Particle[150];
    public final float[][] nametags = new float[40][4];

    // Workload per phase (0=5c afternoon, 1=13c forest/water, 2=20c evening, 3=hive lobby)
    public final int[] leafDraw = {105, 190, 310, 170};
    public final int[] plantDraw = {20, 60, 90, 60};
    public final int[] torchDraw = {4, 8, 18, 30};
    public final int[] waterDraw = {0, 20, 40, 24};
    public final int[] glassDraw = {0, 10, 25, 40};
    public final int[] entityDraw = {0, 4, 2, 56};
    public final int[] particleDraw = {10, 30, 70, 150};
    public final int[] nametagDraw = {0, 10, 20, 40};
    public final int[] chunkDraw = {9, 25, 64, 49};

    public Scene() {
        generateHeights();
        buildChunks();
        buildWater();
        buildFoliageAndTrees();
        buildTorches();
        buildGlass();
        buildEntities();
        buildParticles();
        buildSharedMeshes();
        buildVisibility();
    }

    // ------------------------------------------------------------------ noise

    private static float hash2(int x, int z) {
        int h = x * 374761393 + z * 668265263 + 0x5f3759df;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= (h >>> 16);
        return (h & 0x7fffffff) / 2147483647f;
    }

    private static float hashf(int a, int b) {
        return hash2(a * 31 + 7, b * 17 + 3);
    }

    private static float smoothNoise(float x, float z) {
        int xi = (int) Math.floor(x);
        int zi = (int) Math.floor(z);
        float fx = x - xi;
        float fz = z - zi;
        fx = fx * fx * (3f - 2f * fx);
        fz = fz * fz * (3f - 2f * fz);
        float a = hash2(xi, zi);
        float b = hash2(xi + 1, zi);
        float c = hash2(xi, zi + 1);
        float d = hash2(xi + 1, zi + 1);
        float top = a + (b - a) * fx;
        float bottom = c + (d - c) * fx;
        return top + (bottom - top) * fz;
    }

    private static float fbm(float x, float z) {
        float v = 0f;
        float amp = 0.55f;
        float freq = 1f;
        for (int i = 0; i < 4; i++) {
            v += smoothNoise(x * freq, z * freq) * amp;
            freq *= 2.02f;
            amp *= 0.5f;
        }
        return v;
    }

    // ------------------------------------------------------------------ terrain

    private void generateHeights() {
        for (int z = 0; z < WORLD; z++) {
            for (int x = 0; x < WORLD; x++) {
                float n = fbm(x * 0.045f, z * 0.045f);
                float hf = 4.5f + n * 15f;
                // Carve a lake near (34,34) so the forest/water phase has water.
                float lx = x - 34f;
                float lz = z - 34f;
                float lake = (float) Math.exp(-(lx * lx + lz * lz) / (2f * 13f * 13f));
                hf -= lake * 8.5f;
                // Make the corner near (14,14) gentle rolling ground for phase 1.
                float cxx = x - 14f;
                float czz = z - 14f;
                float corner = (float) Math.exp(-(cxx * cxx + czz * czz) / (2f * 14f * 14f));
                hf = hf * (1f - 0.45f * corner) + 9.5f * (0.45f * corner);
                int h = (int) Math.floor(hf);
                if (h < 2) h = 2;
                if (h > 24) h = 24;
                // Flat brick plaza for the hive lobby.
                float px = x - PLAZA_CX;
                float pz = z - PLAZA_CZ;
                float dp = (float) Math.sqrt(px * px + pz * pz);
                if (dp < 20f) {
                    h = PLAZA_H;
                } else if (dp < 26f) {
                    float k = 1f - (dp - 20f) / 6f;
                    k = k * k * (3f - 2f * k);
                    h = Math.round(h + (PLAZA_H - h) * k);
                }
                heights[z * WORLD + x] = h;
            }
        }
    }

    private int heightAt(int x, int z) {
        if (x < 0) x = 0;
        if (z < 0) z = 0;
        if (x >= WORLD) x = WORLD - 1;
        if (z >= WORLD) z = WORLD - 1;
        return heights[z * WORLD + x];
    }

    private static boolean isPlaza(int x, int z) {
        float dx = x - PLAZA_CX;
        float dz = z - PLAZA_CZ;
        return dx * dx + dz * dz < 16f * 16f;
    }

    private static int sideTile(int y, int h, boolean plaza) {
        if (plaza) {
            return T_BRICK;
        }
        if (y == h - 1) {
            return h <= WATER_LEVEL ? T_DIRT : T_GRASS_SIDE;
        }
        if (y >= h - 4) {
            return T_DIRT;
        }
        return T_STONE;
    }

    private void buildChunks() {
        for (int cz = 0; cz < WORLD_CHUNKS; cz++) {
            for (int cx = 0; cx < WORLD_CHUNKS; cx++) {
                GeoBuilder gb = new GeoBuilder();
                for (int lz = 0; lz < CHUNK; lz++) {
                    for (int lx = 0; lx < CHUNK; lx++) {
                        int x = cx * CHUNK + lx;
                        int z = cz * CHUNK + lz;
                        int h = heights[z * WORLD + x];
                        boolean plaza = isPlaza(x, z);
                        int topTile;
                        if (plaza) {
                            topTile = T_BRICK;
                        } else if (h <= WATER_LEVEL) {
                            topTile = T_DIRT;
                        } else {
                            topTile = T_GRASS_TOP;
                        }
                        gb.topQuad(x, z, x + 1, z + 1, h, topTile);

                        int nh = heightAt(x + 1, z);
                        for (int y = nh; y < h; y++) {
                            gb.wall(x + 1, z, x + 1, z + 1, y, y + 1, 1f, 0f, 0f, sideTile(y, h, plaza));
                        }
                        nh = heightAt(x - 1, z);
                        for (int y = nh; y < h; y++) {
                            gb.wall(x, z + 1, x, z, y, y + 1, -1f, 0f, 0f, sideTile(y, h, plaza));
                        }
                        nh = heightAt(x, z + 1);
                        for (int y = nh; y < h; y++) {
                            gb.wall(x, z + 1, x + 1, z + 1, y, y + 1, 0f, 0f, 1f, sideTile(y, h, plaza));
                        }
                        nh = heightAt(x, z - 1);
                        for (int y = nh; y < h; y++) {
                            gb.wall(x + 1, z, x, z, y, y + 1, 0f, 0f, -1f, sideTile(y, h, plaza));
                        }
                    }
                }
                chunks[cz * WORLD_CHUNKS + cx] = gb.build();
            }
        }
    }

    private void buildWater() {
        // One merged water mesh; every lake cell is its own 6-index range (draw call).
        GeoBuilder gb = new GeoBuilder();
        ArrayList<Integer> off = new ArrayList<Integer>();
        ArrayList<Integer> cnt = new ArrayList<Integer>();
        for (int z = 0; z < WORLD; z++) {
            for (int x = 0; x < WORLD; x++) {
                int h = heights[z * WORLD + x];
                if (h < WATER_LEVEL) {
                    off.add(Integer.valueOf(gb.indexCount()));
                    gb.topQuad(x, z, x + 1, z + 1, WATER_Y, T_WATER);
                    cnt.add(Integer.valueOf(6));
                }
            }
        }
        waterMesh = gb.build();
        waterOffsets = toIntArray(off);
        waterCounts = toIntArray(cnt);
    }

    // ------------------------------------------------------------- foliage

    private static int[] toIntArray(ArrayList<Integer> list) {
        int[] a = new int[list.size()];
        for (int i = 0; i < a.length; i++) {
            a[i] = list.get(i).intValue();
        }
        return a;
    }

    private void buildFoliageAndTrees() {
        GeoBuilder gb = new GeoBuilder();
        ArrayList<Integer> leafOff = new ArrayList<Integer>();
        ArrayList<Integer> leafCnt = new ArrayList<Integer>();
        Random rnd = new Random(20261217L);

        int treeCount = 0;
        for (int t = 0; t < 40; t++) {
            int tx = 0;
            int tz = 0;
            int th = 0;
            boolean ok = false;
            for (int attempt = 0; attempt < 80; attempt++) {
                if (t < 8) {
                    tx = 5 + rnd.nextInt(32);
                    tz = 5 + rnd.nextInt(32);
                } else {
                    tx = 4 + rnd.nextInt(WORLD - 8);
                    tz = 4 + rnd.nextInt(WORLD - 8);
                }
                th = heightAt(tx, tz);
                float dx = tx - PLAZA_CX;
                float dz = tz - PLAZA_CZ;
                if (th > WATER_LEVEL + 1 && th < 21 && dx * dx + dz * dz > 27f * 27f) {
                    ok = true;
                    break;
                }
            }
            if (!ok) {
                continue;
            }
            treeCount++;
            // Trunk, 4 cubes, each its own draw (36 indices).
            for (int y = th; y < th + 4; y++) {
                leafOff.add(Integer.valueOf(gb.indexCount()));
                leafCnt.add(Integer.valueOf(36));
                gb.cube(tx, y, tz, T_LOG);
            }
            // Canopy: 5x5 (no corners), 3x3, then a small plus.
            for (int dz = -2; dz <= 2; dz++) {
                for (int dx = -2; dx <= 2; dx++) {
                    if (Math.abs(dx) == 2 && Math.abs(dz) == 2) {
                        continue;
                    }
                    if (dx != 0 && dz != 0 && rnd.nextFloat() < 0.12f) {
                        continue;
                    }
                    leafOff.add(Integer.valueOf(gb.indexCount()));
                    leafCnt.add(Integer.valueOf(36));
                    gb.cube(tx + dx, th + 3, tz + dz, T_LEAVES);
                }
            }
            for (int dz = -1; dz <= 1; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    leafOff.add(Integer.valueOf(gb.indexCount()));
                    leafCnt.add(Integer.valueOf(36));
                    gb.cube(tx + dx, th + 4, tz + dz, T_LEAVES);
                }
            }
            for (int k = 0; k < 5; k++) {
                int dx = (k == 0) ? 0 : (k == 1 ? 1 : (k == 2 ? -1 : 0));
                int dz = (k < 3) ? 0 : (k == 3 ? 1 : -1);
                leafOff.add(Integer.valueOf(gb.indexCount()));
                leafCnt.add(Integer.valueOf(36));
                gb.cube(tx + dx, th + 5, tz + dz, T_LEAVES);
            }
        }

        // 321 plants = 107 batches of 3 crossed plants (6 quads = 36 indices each).
        ArrayList<Integer> plantOff = new ArrayList<Integer>();
        ArrayList<Integer> plantCnt = new ArrayList<Integer>();
        int plants = 0;
        int batchStart = gb.indexCount();
        int guard = 0;
        while (plants < 321 && guard < 40000) {
            guard++;
            int x = rnd.nextInt(WORLD);
            int z = rnd.nextInt(WORLD);
            int h = heightAt(x, z);
            float dx = x - PLAZA_CX;
            float dz = z - PLAZA_CZ;
            if (h <= WATER_LEVEL || h > 21 || dx * dx + dz * dz < 19f * 19f) {
                continue;
            }
            int tile = (plants % 7 == 3) ? T_FLOWER : T_GRASS;
            float height = 0.7f + rnd.nextFloat() * 0.8f;
            gb.crossed(x + 0.5f, h, z + 0.5f, 0.34f, height, tile);
            plants++;
            if (plants % 3 == 0) {
                plantOff.add(Integer.valueOf(batchStart));
                plantCnt.add(Integer.valueOf(36));
                batchStart = gb.indexCount();
            }
        }

        foliage = gb.build();
        leafOffsets = toIntArray(leafOff);
        leafCounts = toIntArray(leafCnt);
        plantOffsets = toIntArray(plantOff);
        plantCounts = toIntArray(plantCnt);
    }

    private void buildTorches() {
        GeoBuilder gb = new GeoBuilder();
        ArrayList<Integer> off = new ArrayList<Integer>();
        ArrayList<Integer> cnt = new ArrayList<Integer>();
        int batchStart = 0;
        int inBatch = 0;
        final float golden = 2.3999632f;
        for (int i = 0; i < 90; i++) {
            double a = i * golden;
            float ring = 3.0f + (i % 4) * 3.2f;
            float tx = PLAZA_CX + (float) Math.cos(a) * ring;
            float tz = PLAZA_CZ + (float) Math.sin(a) * ring;
            gb.crossed(tx, PLAZA_H, tz, 0.12f, 1.9f, T_TORCH);
            inBatch++;
            if (inBatch == 3) {
                off.add(Integer.valueOf(batchStart));
                cnt.add(Integer.valueOf(36));
                batchStart = gb.indexCount();
                inBatch = 0;
            }
        }
        torchMesh = gb.build();
        torchOffsets = toIntArray(off);
        torchCounts = toIntArray(cnt);
    }

    private void buildGlass() {
        GeoBuilder gb = new GeoBuilder();
        ArrayList<Integer> off = new ArrayList<Integer>();
        ArrayList<Integer> cnt = new ArrayList<Integer>();
        for (int i = 0; i < 40; i++) {
            int ringIdx = i % 20;
            float ring = (i < 20) ? 13.0f : 16.2f;
            double a = ringIdx * (Math.PI * 2.0 / 20.0) + (i < 20 ? 0.0 : 0.12);
            float cx = PLAZA_CX + (float) Math.cos(a) * ring;
            float cz = PLAZA_CZ + (float) Math.sin(a) * ring;
            float tanX = (float) -Math.sin(a);
            float tanZ = (float) Math.cos(a);
            float half = 1.35f;
            float y0 = PLAZA_H + 0.15f;
            float y1 = PLAZA_H + 2.6f;
            int start = gb.indexCount();
            gb.wall(cx - tanX * half, cz - tanZ * half, cx + tanX * half, cz + tanZ * half,
                    y0, y1, (float) Math.cos(a), 0f, (float) Math.sin(a), T_GLASS);
            off.add(Integer.valueOf(start));
            cnt.add(Integer.valueOf(6));
        }
        glassMesh = gb.build();
        glassOffsets = toIntArray(off);
        glassCounts = toIntArray(cnt);
    }

    private void buildEntities() {
        float[][] shirts = {
                {0.86f, 0.27f, 0.28f}, {0.20f, 0.55f, 0.88f}, {0.92f, 0.74f, 0.22f},
                {0.35f, 0.75f, 0.42f}, {0.66f, 0.38f, 0.86f}, {0.92f, 0.48f, 0.18f},
                {0.25f, 0.78f, 0.78f}, {0.82f, 0.82f, 0.86f}
        };
        float[][] pants = {
                {0.20f, 0.24f, 0.38f}, {0.30f, 0.26f, 0.22f},
                {0.18f, 0.18f, 0.22f}, {0.24f, 0.34f, 0.30f}
        };
        for (int i = 0; i < entities.length; i++) {
            Entity e = new Entity();
            int col = i % 8;
            int row = i / 8; // 0..6
            float jx = (hashf(900 + i, 1) - 0.5f) * 0.9f;
            float jz = (hashf(900 + i, 2) - 0.5f) * 0.8f;
            e.x = PLAZA_CX + (col - 3.5f) * 2.35f + jx;
            e.z = PLAZA_CZ + (row - 3.0f) * 2.45f + jz;
            e.y = PLAZA_H;
            e.yaw = (float) Math.atan2(PLAZA_CX - e.x, (PLAZA_CZ + 8.0) - e.z) + 0.35f;
            e.phase = i * 0.73f;
            float[] sh = shirts[i % shirts.length];
            float[] pa = pants[(i / 3) % pants.length];
            float v = 0.82f + hashf(700 + i, 3) * 0.3f;
            e.sr = clamp01(sh[0] * v);
            e.sg = clamp01(sh[1] * v);
            e.sb = clamp01(sh[2] * v);
            e.pr = clamp01(pa[0] * v);
            e.pg = clamp01(pa[1] * v);
            e.pb = clamp01(pa[2] * v);
            float sk = (hashf(800 + i, 4) - 0.5f) * 0.16f;
            e.skinR = clamp01(0.93f + sk);
            e.skinG = clamp01(0.76f + sk);
            e.skinB = clamp01(0.60f + sk * 0.7f);
            entities[i] = e;
            int firstTagged = entities.length - nametags.length;
            if (i >= firstTagged) {
                int k = i - firstTagged;
                nametags[k][0] = e.x;
                nametags[k][1] = e.y + 2.15f;
                nametags[k][2] = e.z;
                nametags[k][3] = 0.42f;
            }
        }
    }

    private static float clamp01(float v) {
        if (v < 0f) return 0f;
        if (v > 1f) return 1f;
        return v;
    }

    private void buildParticles() {
        for (int i = 0; i < particles.length; i++) {
            Particle p = new Particle();
            p.x = PLAZA_CX + (hashf(2000 + i, 1) - 0.5f) * 30f;
            p.z = PLAZA_CZ + (hashf(2000 + i, 2) - 0.5f) * 32f;
            p.y = PLAZA_H + 0.6f + hashf(2000 + i, 3) * 10f;
            p.size = 0.20f + hashf(2000 + i, 4) * 0.55f;
            p.phase = hashf(2000 + i, 5) * 6.2831853f;
            p.speed = 0.4f + hashf(2000 + i, 6) * 1.3f;
            int kind = i % 3;
            if (kind == 0) {
                p.r = 1.0f;
                p.g = 0.72f;
                p.b = 0.32f;
            } else if (kind == 1) {
                p.r = 0.42f;
                p.g = 0.86f;
                p.b = 1.0f;
            } else {
                p.r = 0.95f;
                p.g = 0.95f;
                p.b = 0.88f;
            }
            particles[i] = p;
        }
    }

    private void buildSharedMeshes() {
        GeoBuilder cube = new GeoBuilder();
        cubeMesh = cube.buildUnitCube();
        GeoBuilder quad = new GeoBuilder();
        quadMesh = quad.buildUnitXYQuad();

        // Fullscreen quad for the sky shader (positions in clip space, z unused).
        float[] v = new float[]{
                -1f, -1f, 0f, 0f, 0f, 1f, 0f, 0f,
                1f, -1f, 0f, 0f, 0f, 1f, 1f, 0f,
                -1f, 1f, 0f, 0f, 0f, 1f, 0f, 1f,
                1f, 1f, 0f, 0f, 0f, 1f, 1f, 1f
        };
        short[] idx = new short[]{0, 1, 2, 2, 1, 3};
        skyMesh = new Mesh(v, idx);
    }

    private void buildVisibility() {
        chunkVis[0] = chunkRange(0, 2, 0, 2);
        chunkVis[1] = chunkRange(0, 4, 0, 4);
        chunkVis[2] = chunkRange(0, 7, 0, 7);
        chunkVis[3] = chunkRange(1, 7, 1, 7);
    }

    private static int[] chunkRange(int x0, int x1, int z0, int z1) {
        int n = (x1 - x0 + 1) * (z1 - z0 + 1);
        int[] out = new int[n];
        int k = 0;
        for (int z = z0; z <= z1; z++) {
            for (int x = x0; x <= x1; x++) {
                out[k++] = z * WORLD_CHUNKS + x;
            }
        }
        return out;
    }

    public int clampCount(int wanted, int available) {
        if (wanted < 0) return 0;
        if (wanted > available) return available;
        return wanted;
    }
}
