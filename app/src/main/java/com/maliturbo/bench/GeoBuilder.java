package com.maliturbo.bench;

import java.util.ArrayList;

/** Accumulates indexed triangles for one Mesh. */
public class GeoBuilder {
    private static final float INSET = 0.25f / TextureAtlas.SIZE;

    private final ArrayList<Float> verts = new ArrayList<Float>(2048);
    private final ArrayList<Short> inds = new ArrayList<Short>(2048);
    private int vertexCount = 0;

    public int indexCount() {
        return inds.size();
    }

    public int vertexCount() {
        return vertexCount;
    }

    private static float u0(int tile) {
        int col = tile & 15;
        return col / 16f + INSET;
    }

    private static float u1(int tile) {
        int col = tile & 15;
        return (col + 1) / 16f - INSET;
    }

    private static float vBottom(int tile) {
        int row = (tile >> 4) & 15;
        return 1f - (row + 1) / 16f + INSET;
    }

    private static float vTop(int tile) {
        int row = (tile >> 4) & 15;
        return 1f - row / 16f - INSET;
    }

    public void vertex(float x, float y, float z, float nx, float ny, float nz, float u, float v) {
        verts.add(Float.valueOf(x));
        verts.add(Float.valueOf(y));
        verts.add(Float.valueOf(z));
        verts.add(Float.valueOf(nx));
        verts.add(Float.valueOf(ny));
        verts.add(Float.valueOf(nz));
        verts.add(Float.valueOf(u));
        verts.add(Float.valueOf(v));
    }

    private void quadIndexed() {
        inds.add(Short.valueOf((short) vertexCount));
        inds.add(Short.valueOf((short) (vertexCount + 1)));
        inds.add(Short.valueOf((short) (vertexCount + 2)));
        inds.add(Short.valueOf((short) vertexCount));
        inds.add(Short.valueOf((short) (vertexCount + 2)));
        inds.add(Short.valueOf((short) (vertexCount + 3)));
        vertexCount += 4;
    }

    /** Adds four corners as a quad with full 0..1 UVs. */
    private void quadFullUV(float ax, float ay, float az,
                            float bx, float by, float bz,
                            float cx, float cy, float cz,
                            float dx, float dy, float dz,
                            float nx, float ny, float nz) {
        vertex(ax, ay, az, nx, ny, nz, 0f, 0f);
        vertex(bx, by, bz, nx, ny, nz, 0f, 1f);
        vertex(cx, cy, cz, nx, ny, nz, 1f, 1f);
        vertex(dx, dy, dz, nx, ny, nz, 1f, 0f);
        quadIndexed();
    }

    /**
     * Vertical wall from (x1,z1) to (x2,z2), y0..y1.
     * Bottom-left, top-left, top-right, bottom-right.
     */
    public void wall(float x1, float z1, float x2, float z2, float y0, float y1,
                     float nx, float ny, float nz, int tile) {
        float ua = u0(tile);
        float ub = u1(tile);
        float va = vBottom(tile);
        float vb = vTop(tile);
        vertex(x1, y0, z1, nx, ny, nz, ua, va);
        vertex(x1, y1, z1, nx, ny, nz, ua, vb);
        vertex(x2, y1, z2, nx, ny, nz, ub, vb);
        vertex(x2, y0, z2, nx, ny, nz, ub, va);
        quadIndexed();
    }

    /** Horizontal quad x0..x1, z0..z1 at height y, facing +Y. */
    public void topQuad(float x0, float z0, float x1, float z1, float y, int tile) {
        float ua = u0(tile);
        float ub = u1(tile);
        float va = vBottom(tile);
        float vb = vTop(tile);
        vertex(x0, y, z0, 0f, 1f, 0f, ua, va);
        vertex(x0, y, z1, 0f, 1f, 0f, ua, vb);
        vertex(x1, y, z1, 0f, 1f, 0f, ub, vb);
        vertex(x1, y, z0, 0f, 1f, 0f, ub, va);
        quadIndexed();
    }

    /** Unit cube at integer grid position (x,y,z) .. (x+1,y+1,z+1). */
    public void cube(float x, float y, float z, int tile) {
        float x1 = x + 1f;
        float y1 = y + 1f;
        float z1 = z + 1f;
        topQuad(x, z, x1, z1, y1, tile);

        float ua = u0(tile);
        float ub = u1(tile);
        float va = vBottom(tile);
        float vb = vTop(tile);
        // bottom
        vertex(x, y, z, 0f, -1f, 0f, ua, va);
        vertex(x1, y, z, 0f, -1f, 0f, ub, va);
        vertex(x1, y, z1, 0f, -1f, 0f, ub, vb);
        vertex(x, y, z1, 0f, -1f, 0f, ua, vb);
        quadIndexed();
        // sides
        wall(x1, z, x1, z1, y, y1, 1f, 0f, 0f, tile);
        wall(x, z1, x, z, y, y1, -1f, 0f, 0f, tile);
        wall(x, z1, x1, z1, y, y1, 0f, 0f, 1f, tile);
        wall(x1, z, x, z, y, y1, 0f, 0f, -1f, tile);
    }

    /** Two crossed quads (X shape) used for grass, flowers and torches. */
    public void crossed(float cx, float y, float cz, float halfWidth, float height, int tile) {
        wall(cx - halfWidth, cz - halfWidth, cx + halfWidth, cz + halfWidth, y, y + height, 0f, 1f, 0f, tile);
        wall(cx - halfWidth, cz + halfWidth, cx + halfWidth, cz - halfWidth, y, y + height, 0f, 1f, 0f, tile);
    }

    /** Quad in the XY plane, centred on origin, full 0..1 UVs (billboards). */
    public Mesh buildUnitXYQuad() {
        quadFullUV(-0.5f, -0.5f, 0f,
                -0.5f, 0.5f, 0f,
                0.5f, 0.5f, 0f,
                0.5f, -0.5f, 0f,
                0f, 0f, 1f);
        return build();
    }

    /** Cube centred on origin spanning -0.5..0.5, full 0..1 UVs. */
    public Mesh buildUnitCube() {
        // top
        quadFullUV(-0.5f, 0.5f, -0.5f,
                -0.5f, 0.5f, 0.5f,
                0.5f, 0.5f, 0.5f,
                0.5f, 0.5f, -0.5f,
                0f, 1f, 0f);
        // bottom
        quadFullUV(-0.5f, -0.5f, -0.5f,
                0.5f, -0.5f, -0.5f,
                0.5f, -0.5f, 0.5f,
                -0.5f, -0.5f, 0.5f,
                0f, -1f, 0f);
        // +X
        quadFullUV(0.5f, -0.5f, -0.5f,
                0.5f, 0.5f, -0.5f,
                0.5f, 0.5f, 0.5f,
                0.5f, -0.5f, 0.5f,
                1f, 0f, 0f);
        // -X
        quadFullUV(-0.5f, -0.5f, 0.5f,
                -0.5f, 0.5f, 0.5f,
                -0.5f, 0.5f, -0.5f,
                -0.5f, -0.5f, -0.5f,
                -1f, 0f, 0f);
        // +Z
        quadFullUV(-0.5f, -0.5f, 0.5f,
                -0.5f, 0.5f, 0.5f,
                0.5f, 0.5f, 0.5f,
                0.5f, -0.5f, 0.5f,
                0f, 0f, 1f);
        // -Z
        quadFullUV(0.5f, -0.5f, -0.5f,
                0.5f, 0.5f, -0.5f,
                -0.5f, 0.5f, -0.5f,
                -0.5f, -0.5f, -0.5f,
                0f, 0f, -1f);
        return build();
    }

    public Mesh build() {
        int n = verts.size();
        float[] v = new float[n];
        for (int i = 0; i < n; i++) {
            v[i] = verts.get(i).floatValue();
        }
        short[] idx = new short[inds.size()];
        for (int i = 0; i < idx.length; i++) {
            idx[i] = inds.get(i).shortValue();
        }
        return new Mesh(v, idx);
    }
}
