package com.maliturbo.bench;

import android.opengl.GLES20;

import java.util.HashMap;

/** Compiled GLES 2.0 program with attribute locations 0=pos, 1=normal, 2=uv. */
public class ShaderProgram {
    public static final int ATTR_POSITION = 0;
    public static final int ATTR_NORMAL = 1;
    public static final int ATTR_TEXCOORD = 2;

    private final int programId;
    private final HashMap<String, Integer> locations = new HashMap<String, Integer>();

    public ShaderProgram(String vertexSource, String fragmentSource) {
        int vs = compile(GLES20.GL_VERTEX_SHADER, vertexSource);
        int fs = compile(GLES20.GL_FRAGMENT_SHADER, fragmentSource);
        int p = GLES20.glCreateProgram();
        if (p == 0) {
            GLES20.glDeleteShader(vs);
            GLES20.glDeleteShader(fs);
            throw new RuntimeException("glCreateProgram failed");
        }
        GLES20.glAttachShader(p, vs);
        GLES20.glAttachShader(p, fs);
        GLES20.glBindAttribLocation(p, ATTR_POSITION, "aPosition");
        GLES20.glBindAttribLocation(p, ATTR_NORMAL, "aNormal");
        GLES20.glBindAttribLocation(p, ATTR_TEXCOORD, "aTexCoord");
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) {
            String log = GLES20.glGetProgramInfoLog(p);
            GLES20.glDeleteProgram(p);
            GLES20.glDeleteShader(vs);
            GLES20.glDeleteShader(fs);
            throw new RuntimeException("Program link failed: " + log);
        }
        GLES20.glDeleteShader(vs);
        GLES20.glDeleteShader(fs);
        programId = p;
    }

    private static int compile(int type, String source) {
        int sh = GLES20.glCreateShader(type);
        if (sh == 0) {
            throw new RuntimeException("glCreateShader failed");
        }
        GLES20.glShaderSource(sh, source);
        GLES20.glCompileShader(sh);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(sh, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) {
            String log = GLES20.glGetShaderInfoLog(sh);
            GLES20.glDeleteShader(sh);
            throw new RuntimeException("Shader compile failed: " + log);
        }
        return sh;
    }

    public void use() {
        GLES20.glUseProgram(programId);
    }

    private int loc(String name) {
        Integer cached = locations.get(name);
        if (cached != null) {
            return cached.intValue();
        }
        int l = GLES20.glGetUniformLocation(programId, name);
        locations.put(name, Integer.valueOf(l));
        return l;
    }

    public void setMat4(String name, float[] m) {
        GLES20.glUniformMatrix4fv(loc(name), 1, false, m, 0);
    }

    public void set3(String name, float a, float b, float c) {
        GLES20.glUniform3f(loc(name), a, b, c);
    }

    public void set4(String name, float a, float b, float c, float d) {
        GLES20.glUniform4f(loc(name), a, b, c, d);
    }

    public void set1(String name, float v) {
        GLES20.glUniform1f(loc(name), v);
    }

    public void setInt(String name, int v) {
        GLES20.glUniform1i(loc(name), v);
    }

    public void release() {
        GLES20.glDeleteProgram(programId);
    }
}
