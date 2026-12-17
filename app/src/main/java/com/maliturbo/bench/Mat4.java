package com.maliturbo.bench;

/** Tiny column-major 4x4 matrix helper for OpenGL ES 2.0. */
public final class Mat4 {
    private Mat4() {
    }

    public static float[] identity() {
        float[] m = new float[16];
        setIdentity(m);
        return m;
    }

    public static void setIdentity(float[] m) {
        for (int i = 0; i < 16; i++) {
            m[i] = 0f;
        }
        m[0] = 1f;
        m[5] = 1f;
        m[10] = 1f;
        m[15] = 1f;
    }

    /** out = a * b. out must not alias a or b. */
    public static void multiplyInto(float[] out, float[] a, float[] b) {
        for (int col = 0; col < 4; col++) {
            int bc = col * 4;
            for (int row = 0; row < 4; row++) {
                out[bc + row] =
                        a[row] * b[bc] +
                        a[4 + row] * b[bc + 1] +
                        a[8 + row] * b[bc + 2] +
                        a[12 + row] * b[bc + 3];
            }
        }
    }

    public static void setTranslation(float[] m, float x, float y, float z) {
        setIdentity(m);
        m[12] = x;
        m[13] = y;
        m[14] = z;
    }

    public static void setScale(float[] m, float x, float y, float z) {
        for (int i = 0; i < 16; i++) {
            m[i] = 0f;
        }
        m[0] = x;
        m[5] = y;
        m[10] = z;
        m[15] = 1f;
    }

    public static void setRotationX(float[] m, float rad) {
        setIdentity(m);
        float c = (float) Math.cos(rad);
        float s = (float) Math.sin(rad);
        m[5] = c;
        m[6] = s;
        m[9] = -s;
        m[10] = c;
    }

    public static void setRotationY(float[] m, float rad) {
        setIdentity(m);
        float c = (float) Math.cos(rad);
        float s = (float) Math.sin(rad);
        m[0] = c;
        m[2] = -s;
        m[8] = s;
        m[10] = c;
    }

    /** Returns a * b (column-major). */
    public static float[] multiply(float[] a, float[] b) {
        float[] r = new float[16];
        multiplyInto(r, a, b);
        return r;
    }

    public static float[] translation(float x, float y, float z) {
        float[] m = identity();
        m[12] = x;
        m[13] = y;
        m[14] = z;
        return m;
    }

    public static float[] scale(float x, float y, float z) {
        float[] m = identity();
        m[0] = x;
        m[5] = y;
        m[10] = z;
        return m;
    }

    public static float[] rotationX(float rad) {
        float[] m = identity();
        float c = (float) Math.cos(rad);
        float s = (float) Math.sin(rad);
        m[5] = c;
        m[6] = s;
        m[9] = -s;
        m[10] = c;
        return m;
    }

    public static float[] rotationY(float rad) {
        float[] m = identity();
        float c = (float) Math.cos(rad);
        float s = (float) Math.sin(rad);
        m[0] = c;
        m[2] = -s;
        m[8] = s;
        m[10] = c;
        return m;
    }

    public static float[] perspective(float fovyDeg, float aspect, float near, float far) {
        float[] m = new float[16];
        float f = 1f / (float) Math.tan(Math.toRadians(fovyDeg) * 0.5);
        float nf = 1f / (near - far);
        if (aspect <= 0.0001f) {
            aspect = 1f;
        }
        m[0] = f / aspect;
        m[5] = f;
        m[10] = (far + near) * nf;
        m[11] = -1f;
        m[14] = 2f * far * near * nf;
        return m;
    }

    public static float[] lookAt(float[] eye, float[] center, float[] up) {
        float fx = center[0] - eye[0];
        float fy = center[1] - eye[1];
        float fz = center[2] - eye[2];
        float fl = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
        if (fl < 0.00001f) {
            fl = 1f;
        }
        fx /= fl;
        fy /= fl;
        fz /= fl;

        // s = normalize(cross(f, up))
        float sx = fy * up[2] - fz * up[1];
        float sy = fz * up[0] - fx * up[2];
        float sz = fx * up[1] - fy * up[0];
        float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (sl < 0.00001f) {
            sl = 1f;
        }
        sx /= sl;
        sy /= sl;
        sz /= sl;

        // u = cross(s, f)
        float ux = sy * fz - sz * fy;
        float uy = sz * fx - sx * fz;
        float uz = sx * fy - sy * fx;

        float[] m = new float[16];
        m[0] = sx;
        m[1] = ux;
        m[2] = -fx;
        m[3] = 0f;
        m[4] = sy;
        m[5] = uy;
        m[6] = -fy;
        m[7] = 0f;
        m[8] = sz;
        m[9] = uz;
        m[10] = -fz;
        m[11] = 0f;
        m[12] = -(sx * eye[0] + sy * eye[1] + sz * eye[2]);
        m[13] = -(ux * eye[0] + uy * eye[1] + uz * eye[2]);
        m[14] = (fx * eye[0] + fy * eye[1] + fz * eye[2]);
        m[15] = 1f;
        return m;
    }
}
