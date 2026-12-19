package com.cbs.game;

import android.opengl.GLES30;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

public final class Mesh {
    public final int vao;
    public final int count;

    public Mesh(float[] verts, int[] indices) {
        count = indices.length;
        int[] tmp = new int[1];
        GLES30.glGenVertexArrays(1, tmp, 0);
        vao = tmp[0];
        GLES30.glBindVertexArray(vao);

        FloatBuffer fb = ByteBuffer.allocateDirect(verts.length * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(verts).position(0);
        GLES30.glGenBuffers(1, tmp, 0);
        int vbo = tmp[0];
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.length * 4, fb, GLES30.GL_STATIC_DRAW);

        IntBuffer ib = ByteBuffer.allocateDirect(indices.length * 4)
                .order(ByteOrder.nativeOrder()).asIntBuffer();
        ib.put(indices).position(0);
        GLES30.glGenBuffers(1, tmp, 0);
        int ibo = tmp[0];
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo);
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.length * 4, ib, GLES30.GL_STATIC_DRAW);

        GLES30.glEnableVertexAttribArray(0);
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 24, 0);
        GLES30.glEnableVertexAttribArray(1);
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 24, 12);
        GLES30.glBindVertexArray(0);
    }

    public void draw() {
        GLES30.glBindVertexArray(vao);
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, count, GLES30.GL_UNSIGNED_INT, 0);
    }

    private static void face(float[] v, int o, float[] a, float[] b, float[] c, float[] d, float[] n) {
        int i = o;
        float[][] pts = {a, b, c, d};
        for (float[] p : pts) {
            v[i++] = p[0];
            v[i++] = p[1];
            v[i++] = p[2];
            v[i++] = n[0];
            v[i++] = n[1];
            v[i++] = n[2];
        }
    }

    public static Mesh cube() {
        float[] v = new float[24 * 6];
        face(v, 0, new float[]{0.5f, -0.5f, -0.5f}, new float[]{0.5f, 0.5f, -0.5f},
                new float[]{0.5f, 0.5f, 0.5f}, new float[]{0.5f, -0.5f, 0.5f}, new float[]{1, 0, 0});
        face(v, 24, new float[]{-0.5f, -0.5f, 0.5f}, new float[]{-0.5f, 0.5f, 0.5f},
                new float[]{-0.5f, 0.5f, -0.5f}, new float[]{-0.5f, -0.5f, -0.5f}, new float[]{-1, 0, 0});
        face(v, 48, new float[]{-0.5f, 0.5f, 0.5f}, new float[]{0.5f, 0.5f, 0.5f},
                new float[]{0.5f, 0.5f, -0.5f}, new float[]{-0.5f, 0.5f, -0.5f}, new float[]{0, 1, 0});
        face(v, 72, new float[]{-0.5f, -0.5f, -0.5f}, new float[]{0.5f, -0.5f, -0.5f},
                new float[]{0.5f, -0.5f, 0.5f}, new float[]{-0.5f, -0.5f, 0.5f}, new float[]{0, -1, 0});
        face(v, 96, new float[]{-0.5f, -0.5f, 0.5f}, new float[]{0.5f, -0.5f, 0.5f},
                new float[]{0.5f, 0.5f, 0.5f}, new float[]{-0.5f, 0.5f, 0.5f}, new float[]{0, 0, 1});
        face(v, 120, new float[]{0.5f, -0.5f, -0.5f}, new float[]{-0.5f, -0.5f, -0.5f},
                new float[]{-0.5f, 0.5f, -0.5f}, new float[]{0.5f, 0.5f, -0.5f}, new float[]{0, 0, -1});

        int[] idx = new int[36];
        int o = 0;
        for (int f = 0; f < 6; f++) {
            int b = f * 4;
            idx[o++] = b;
            idx[o++] = b + 1;
            idx[o++] = b + 2;
            idx[o++] = b;
            idx[o++] = b + 2;
            idx[o++] = b + 3;
        }
        return new Mesh(v, idx);
    }

    public static Mesh cylinder(int sides) {
        int sideVerts = sides * 2;
        int capVerts = 2 + sides * 2;
        float[] v = new float[(sideVerts + capVerts) * 6];
        int o = 0;
        for (int s = 0; s < sides; s++) {
            double a = Math.PI * 2.0 * s / sides;
            float x = (float) Math.cos(a) * 0.5f;
            float z = (float) Math.sin(a) * 0.5f;
            // top
            v[o++] = x;
            v[o++] = 0.5f;
            v[o++] = z;
            v[o++] = x * 2.0f;
            v[o++] = 0.0f;
            v[o++] = z * 2.0f;
            // bottom
            v[o++] = x;
            v[o++] = -0.5f;
            v[o++] = z;
            v[o++] = x * 2.0f;
            v[o++] = 0.0f;
            v[o++] = z * 2.0f;
        }
        int capBase = sideVerts;
        // top center
        v[o++] = 0.0f;
        v[o++] = 0.5f;
        v[o++] = 0.0f;
        v[o++] = 0.0f;
        v[o++] = 1.0f;
        v[o++] = 0.0f;
        // bottom center
        v[o++] = 0.0f;
        v[o++] = -0.5f;
        v[o++] = 0.0f;
        v[o++] = 0.0f;
        v[o++] = -1.0f;
        v[o++] = 0.0f;

        int[] idx = new int[sides * 6 + sides * 6];
        int io = 0;
        for (int s = 0; s < sides; s++) {
            int n = (s + 1) % sides;
            int bot0 = s * 2 + 1;
            int top0 = s * 2;
            int bot1 = n * 2 + 1;
            int top1 = n * 2;
            idx[io++] = bot0;
            idx[io++] = top0;
            idx[io++] = top1;
            idx[io++] = bot0;
            idx[io++] = top1;
            idx[io++] = bot1;
        }
        int topCenter = capBase;
        int botCenter = capBase + 1;
        for (int s = 0; s < sides; s++) {
            int n = (s + 1) % sides;
            int top0 = s * 2;
            int top1 = n * 2;
            int bot0 = s * 2 + 1;
            int bot1 = n * 2 + 1;
            idx[io++] = topCenter;
            idx[io++] = top1;
            idx[io++] = top0;
            idx[io++] = botCenter;
            idx[io++] = bot0;
            idx[io++] = bot1;
        }
        return new Mesh(v, idx);
    }
}
