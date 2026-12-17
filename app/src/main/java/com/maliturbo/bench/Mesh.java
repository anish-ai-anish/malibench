package com.maliturbo.bench;

import android.opengl.GLES20;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/** Indexed VBO + IBO. Vertex layout: position(3f), normal(3f), uv(2f). */
public class Mesh {
    public static final int FLOATS_PER_VERTEX = 8;
    public static final int STRIDE_BYTES = FLOATS_PER_VERTEX * 4;

    private int vbo;
    private int ibo;
    public final int indexCount;

    public Mesh(float[] vertices, short[] indices) {
        if (vertices == null || indices == null || vertices.length == 0 || indices.length == 0) {
            throw new IllegalArgumentException("Empty mesh");
        }
        if (vertices.length % FLOATS_PER_VERTEX != 0) {
            throw new IllegalArgumentException("Bad vertex length");
        }
        int[] names = new int[2];
        GLES20.glGenBuffers(2, names, 0);
        if (names[0] == 0 || names[1] == 0) {
            throw new RuntimeException("glGenBuffers failed");
        }
        vbo = names[0];
        ibo = names[1];

        FloatBuffer fb = ByteBuffer.allocateDirect(vertices.length * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(vertices);
        fb.position(0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, vertices.length * 4, fb, GLES20.GL_STATIC_DRAW);

        ShortBuffer sb = ByteBuffer.allocateDirect(indices.length * 2)
                .order(ByteOrder.nativeOrder()).asShortBuffer();
        sb.put(indices);
        sb.position(0);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, ibo);
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, indices.length * 2, sb, GLES20.GL_STATIC_DRAW);

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0);
        indexCount = indices.length;
    }

    /** Binds the VBO attributes and the IBO for a draw. */
    public void bindAttributes() {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo);
        GLES20.glEnableVertexAttribArray(ShaderProgram.ATTR_POSITION);
        GLES20.glVertexAttribPointer(ShaderProgram.ATTR_POSITION, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 0);
        GLES20.glEnableVertexAttribArray(ShaderProgram.ATTR_NORMAL);
        GLES20.glVertexAttribPointer(ShaderProgram.ATTR_NORMAL, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 3 * 4);
        GLES20.glEnableVertexAttribArray(ShaderProgram.ATTR_TEXCOORD);
        GLES20.glVertexAttribPointer(ShaderProgram.ATTR_TEXCOORD, 2, GLES20.GL_FLOAT, false, STRIDE_BYTES, 6 * 4);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, ibo);
    }

    public void drawRange(int firstIndex, int count) {
        if (count <= 0) {
            return;
        }
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, count, GLES20.GL_UNSIGNED_SHORT, firstIndex * 2);
    }

    public void drawAll() {
        drawRange(0, indexCount);
    }

    public void release() {
        if (vbo != 0 || ibo != 0) {
            GLES20.glDeleteBuffers(2, new int[]{vbo, ibo}, 0);
            vbo = 0;
            ibo = 0;
        }
    }
}
