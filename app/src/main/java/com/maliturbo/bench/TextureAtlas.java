package com.maliturbo.bench;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.opengl.GLES20;
import android.opengl.GLUtils;

/** Procedural 16x16-tile atlas (256x256) with nearest/mipmap filtering. */
public class TextureAtlas {
    public static final int TILE = 16;
    public static final int TILES = 16;
    public static final int SIZE = TILE * TILES;

    public static final int GRASS_TOP = 0;
    public static final int GRASS_SIDE = 1;
    public static final int DIRT = 2;
    public static final int STONE = 3;
    public static final int LOG_SIDE = 4;
    public static final int LOG_TOP = 5;
    public static final int LEAVES = 6;
    public static final int TALL_GRASS = 7;
    public static final int FLOWER = 8;
    public static final int TORCH = 9;
    public static final int WATER = 10;
    public static final int GLASS = 11;
    public static final int PLANKS = 12;
    public static final int PARTICLE = 13;
    public static final int NAMETAG = 14;
    public static final int BRICK = 15;

    public final int textureId;

    public TextureAtlas() {
        Bitmap bmp = buildBitmap();
        int[] tex = new int[1];
        GLES20.glGenTextures(1, tex, 0);
        if (tex[0] == 0) {
            bmp.recycle();
            throw new RuntimeException("glGenTextures failed for atlas");
        }
        textureId = tex[0];
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST_MIPMAP_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0);
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
        bmp.recycle();
    }

    private static float rnd(int tile, int x, int y) {
        int h = tile * 374761393 + x * 668265263 + y * 1274126177;
        h = (h ^ (h >>> 13)) * 15731871;
        h ^= (h >>> 16);
        return (h & 0x7fffffff) / 2147483647f;
    }

    private static int clamp255(float v) {
        int i = (int) v;
        if (i < 0) return 0;
        if (i > 255) return 255;
        return i;
    }

    private static int argb(int a, int r, int g, int b) {
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static Bitmap buildBitmap() {
        int[] px = new int[SIZE * SIZE];
        // Start fully transparent. Every tile fills what it needs.

        // 0 GRASS_TOP
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                float n = rnd(0, x, y);
                put(px, 0, x, y, argb(255, clamp255(78 + n * 38), clamp255(142 + n * 46), clamp255(54 + n * 22)));
            }
        }
        // 1 GRASS_SIDE (green top strip, dirt below)
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                float n = rnd(1, x, y);
                if (y < 4 + (int) (rnd(11, x, 0) * 2)) {
                    put(px, 1, x, y, argb(255, clamp255(76 + n * 36), clamp255(138 + n * 44), clamp255(52 + n * 22)));
                } else {
                    put(px, 1, x, y, argb(255, clamp255(122 + n * 34), clamp255(86 + n * 26), clamp255(56 + n * 18)));
                }
            }
        }
        // 2 DIRT
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                float n = rnd(2, x, y);
                int r = clamp255(118 + n * 42);
                int g = clamp255(82 + n * 30);
                int b = clamp255(54 + n * 20);
                if (n > 0.9f) {
                    r += 18;
                    g += 12;
                }
                put(px, 2, x, y, argb(255, r, g, b));
            }
        }
        // 3 STONE
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                float n = rnd(3, x, y);
                int c = clamp255(108 + n * 44);
                if (((x + y * 3) % 11) == 0) c -= 22;
                put(px, 3, x, y, argb(255, c, c, clamp255(c + 6)));
            }
        }
        // 4 LOG_SIDE
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                float n = rnd(4, x, y);
                int stripe = (x % 4 == 0) ? -22 : 0;
                put(px, 4, x, y, argb(255, clamp255(104 + n * 26 + stripe), clamp255(72 + n * 18 + stripe), clamp255(42 + n * 12)));
            }
        }
        // 5 LOG_TOP (rings)
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                float dx = x - 7.5f;
                float dy = y - 7.5f;
                float d = (float) Math.sqrt(dx * dx + dy * dy);
                float n = rnd(5, x, y);
                int ring = (((int) d) % 3 == 0) ? -24 : 0;
                put(px, 5, x, y, argb(255, clamp255(152 + ring + n * 18), clamp255(112 + ring + n * 14), clamp255(66 + ring + n * 10)));
            }
        }
        // 6 LEAVES (alpha cutout holes)
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                float n = rnd(6, x, y);
                if (n < 0.26f) {
                    put(px, 6, x, y, argb(0, 0, 0, 0));
                } else {
                    float n2 = rnd(66, x, y);
                    int g = clamp255(96 + n2 * 62);
                    int r = clamp255(34 + n2 * 26);
                    int b = clamp255(38 + n2 * 22);
                    put(px, 6, x, y, argb(255, r, g, b));
                }
            }
        }
        // 7 TALL_GRASS (transparent with blades)
        for (int blade = 0; blade < 6; blade++) {
            int bx = 1 + blade * 3 + (int) (rnd(7, blade, 1) * 2);
            int h = 7 + (int) (rnd(7, blade, 2) * 8);
            for (int y = 16 - h; y < 16; y++) {
                int x = bx + ((y % 5 == 0) ? (blade % 2) : 0);
                float n = rnd(70 + blade, x, y);
                put(px, 7, x, y, argb(255, clamp255(58 + n * 20), clamp255(134 + n * 48), clamp255(48 + n * 18)));
            }
        }
        // 8 FLOWER (stem + petals)
        for (int y = 7; y < 16; y++) {
            put(px, 8, 7, y, argb(255, 54, 138, 52));
            if (y > 9) put(px, 8, 8, y, argb(255, 62, 152, 58));
        }
        for (int y = 3; y <= 7; y++) {
            for (int x = 5; x <= 10; x++) {
                int dx = Math.abs(x - 7) + Math.abs(y - 5);
                if (dx <= 3) {
                    int col = (dx <= 1) ? argb(255, 255, 224, 96) : argb(255, 236, 88, 96);
                    put(px, 8, x, y, col);
                }
            }
        }
        // 9 TORCH (stick + bright head)
        for (int y = 6; y < 16; y++) {
            put(px, 9, 7, y, argb(255, 116, 78, 42));
            put(px, 9, 8, y, argb(255, 92, 60, 30));
        }
        for (int y = 1; y <= 6; y++) {
            for (int x = 6; x <= 9; x++) {
                float n = rnd(9, x, y);
                if (n < 0.2f && (x == 6 || x == 9 || y == 1)) continue;
                int r = 255;
                int g = clamp255(170 + n * 85);
                int b = clamp255(40 + n * 90);
                put(px, 9, x, y, argb(255, r, g, b));
            }
        }
        // 10 WATER
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                float n = rnd(10, x, y);
                float wave = (float) Math.sin((x + y * 0.6) * 0.8f) * 10f;
                put(px, 10, x, y, argb(255, clamp255(42 + wave + n * 12), clamp255(112 + wave + n * 20), clamp255(186 + n * 34)));
            }
        }
        // 11 GLASS (frame + translucent interior)
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                float n = rnd(11, x, y);
                boolean frame = (x == 0 || x == 15 || y == 0 || y == 15);
                int a;
                int r;
                int g;
                int b;
                if (frame) {
                    a = 235;
                    r = 214;
                    g = 238;
                    b = 250;
                } else {
                    a = 150;
                    r = clamp255(150 + n * 22);
                    g = clamp255(206 + n * 24);
                    b = clamp255(232 + n * 18);
                    if (x == y || x == y + 1) {
                        a = 220;
                        r = 240;
                        g = 250;
                        b = 255;
                    }
                }
                put(px, 11, x, y, argb(a, r, g, b));
            }
        }
        // 12 PLANKS
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                float n = rnd(12, x, y);
                int stripe = (y % 4 == 3) ? -24 : 0;
                put(px, 12, x, y, argb(255, clamp255(156 + n * 26 + stripe), clamp255(116 + n * 20 + stripe), clamp255(70 + n * 14 + stripe)));
            }
        }
        // 13 PARTICLE (soft white circle)
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                float dx = x - 7.5f;
                float dy = y - 7.5f;
                float d = (float) Math.sqrt(dx * dx + dy * dy);
                int a = clamp255((1f - d / 7.6f) * 255f);
                put(px, 13, x, y, argb(a, 255, 255, 255));
            }
        }
        // 14 NAMETAG (rows that read like tiny text)
        for (int row = 0; row < 4; row++) {
            int y0 = 2 + row * 3;
            int x = 1;
            int run = 0;
            while (x < 15) {
                float n = rnd(140 + row, x, 0);
                int len = 1 + (int) (n * 3);
                if (rnd(141 + row, x, 1) > 0.25f) {
                    for (int k = 0; k < len && x + k < 15; k++) {
                        put(px, 14, x + k, y0, argb(235, 245, 248, 255));
                        put(px, 14, x + k, y0 + 1, argb(235, 245, 248, 255));
                    }
                }
                x += len + 1;
                run++;
                if (run > 8) break;
            }
        }
        // 15 BRICK
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                float n = rnd(15, x, y);
                boolean mortar = (y % 4 == 0) || ((y / 4) % 2 == 0 ? (x % 8 == 0) : (x % 8 == 4));
                if (mortar) {
                    put(px, 15, x, y, argb(255, clamp255(148 + n * 24), clamp255(142 + n * 22), clamp255(132 + n * 20)));
                } else {
                    put(px, 15, x, y, argb(255, clamp255(142 + n * 30), clamp255(78 + n * 20), clamp255(60 + n * 16)));
                }
            }
        }

        Bitmap raw = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        raw.setPixels(px, 0, SIZE, 0, 0, SIZE, SIZE);
        // Flip vertically so bitmap-top maps to texture v=1 (matches GeoBuilder UVs).
        Bitmap flipped = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(flipped);
        Matrix m = new Matrix();
        m.setScale(1f, -1f);
        m.postTranslate(0f, SIZE);
        canvas.drawBitmap(raw, m, new Paint());
        raw.recycle();
        return flipped;
    }

    private static void put(int[] px, int tile, int x, int y, int color) {
        if (x < 0 || x >= 16 || y < 0 || y >= 16) {
            return;
        }
        int col = tile & 15;
        int row = (tile >> 4) & 15;
        px[(row * 16 + y) * SIZE + (col * 16 + x)] = color;
    }
}
