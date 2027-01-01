package com.cbs.game;

import android.opengl.GLES30;
import android.opengl.Matrix;
import android.view.MotionEvent;
import android.view.View;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/** Dense instanced forest, cloudy sky with distant snowy peaks, swipe camera. */
final class Scenery {
    private int sky, tree, vao, instances, count;
    private float ox = 1e9f, oz;
    private final float[] inverse = new float[16];

    private static final String HAZE = "vec3(0.66,0.76,0.87)";
    private static final String TREE_VS = "layout(location=0) in vec3 p; layout(location=1) in vec3 n; layout(location=2) in vec4 i;"
            + "uniform mat4 vp; uniform vec3 eye; out vec3 c; out float f;"
            + "void main(){ vec3 w=p*i.w+i.xyz; float h=fract(i.x*0.137+i.z*0.291);"
            + "float light=0.35+0.85*max(dot(normalize(n),normalize(vec3(0.5,0.55,0.3))),0.0);"
            + "c=mix(vec3(0.05,0.15,0.08),vec3(0.14,0.26,0.08),h)*light*(0.65+0.55*p.y);"
            + "f=clamp((distance(w,eye)-100.0)/600.0,0.0,0.85); gl_Position=vp*vec4(w,1.0); }";
    private static final String TREE_FS = "in vec3 c; in float f; out vec4 o; void main(){ o=vec4(mix(c," + HAZE + ",f),1.0); }";
    private static final String SKY_VS = "out vec2 q; void main(){ vec2 v=vec2((gl_VertexID<<1)&2, gl_VertexID&2); q=v*2.0-1.0; gl_Position=vec4(q,1.0,1.0); }";
    private static final String SKY_FS = "in vec2 q; out vec4 o; uniform mat4 inv; uniform vec3 eye;"
            + "float h(vec2 p){return fract(sin(dot(p,vec2(12.9898,78.233)))*43758.5453);}"
            + "float ns(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.0-2.0*f);return mix(mix(h(i),h(i+vec2(1,0)),f.x),mix(h(i+vec2(0,1)),h(i+vec2(1,1)),f.x),f.y);}"
            + "float fb(vec2 p){float s=0.0,a=0.5;for(int i=0;i<5;i++){s+=a*ns(p);p*=2.03;a*=0.5;}return s;}"
            + "void main(){ vec4 w=inv*vec4(q,1.0,1.0); vec3 d=normalize(w.xyz/w.w-eye); vec3 sun=normalize(vec3(0.5,0.45,0.3));"
            + "vec3 c=mix(" + HAZE + ",vec3(0.23,0.44,0.74),clamp(d.y*2.2,0.0,1.0)); float s=max(dot(d,sun),0.0);"
            + "c+=vec3(1.0,0.85,0.6)*(pow(s,300.0)+0.2*pow(s,8.0));"
            + "float cl=smoothstep(0.46,0.76,fb(d.xz/(abs(d.y)+0.12)*1.7));"
            + "c=mix(c,vec3(0.97,0.97,0.99)-0.12*fb(d.xz*9.0),cl*clamp(d.y*6.0,0.0,1.0));"
            + "vec2 a=normalize(d.xz+vec2(0.0001));"
            + "for(int l=0;l<2;l++){ float k=float(l);"
            + "float peak=pow(1.0-abs(2.0*fb(a*(3.0+k*2.0)+k*17.0)-1.0),3.0)*(0.30-0.15*k)+0.015+(fb(a*23.0+k)-0.5)*0.035;"
            + "if(d.y<peak){ float snow=smoothstep(0.09,0.14,d.y+(fb(a*40.0+d.y*30.0)-0.5)*0.09)*(1.0-k*0.7);"
            + "c=mix(mix(vec3(0.34,0.44,0.60),vec3(0.17,0.27,0.28),k),vec3(0.90,0.92,0.97),snow);"
            + "c=mix(c," + HAZE + ",clamp(1.0-d.y*9.0,0.0,0.85)); } }"
            + "o=vec4(c,1.0); }";

    private static int program(String vs, String fs) {
        int p = GLES30.glCreateProgram();
        for (int i = 0; i < 2; i++) {
            int s = GLES30.glCreateShader(i == 0 ? GLES30.GL_VERTEX_SHADER : GLES30.GL_FRAGMENT_SHADER);
            GLES30.glShaderSource(s, "#version 300 es\nprecision highp float;\n" + (i == 0 ? vs : fs));
            GLES30.glCompileShader(s);
            GLES30.glAttachShader(p, s);
        }
        GLES30.glLinkProgram(p);
        return p;
    }

    private static FloatBuffer buffer(float[] data, int n) {
        FloatBuffer b = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        b.put(data, 0, n).position(0);
        return b;
    }

    private void create() {
        sky = program(SKY_VS, SKY_FS);
        tree = program(TREE_VS, TREE_FS);
        float[] m = new float[3 * 7 * 3 * 6];
        int n = 0;
        for (int t = 0; t < 3; t++) {
            float y = 0.12f + t * 0.24f, r = 0.28f - t * 0.06f;
            for (int k = 0; k < 7; k++) {
                double a = k * Math.PI * 2 / 7, b = (k + 1) * Math.PI * 2 / 7, mid = (a + b) / 2;
                float[][] v = {{(float) Math.cos(a) * r, y, (float) Math.sin(a) * r}, {(float) Math.cos(b) * r, y, (float) Math.sin(b) * r}, {0f, y + 0.42f, 0f}};
                for (float[] p : v) {
                    m[n++] = p[0]; m[n++] = p[1]; m[n++] = p[2];
                    m[n++] = (float) Math.cos(mid); m[n++] = 0.55f; m[n++] = (float) Math.sin(mid);
                }
            }
        }
        int[] id = new int[3];
        GLES30.glGenBuffers(2, id, 0);
        GLES30.glGenVertexArrays(1, id, 2);
        vao = id[2];
        instances = id[1];
        GLES30.glBindVertexArray(vao);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, id[0]);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, n * 4, buffer(m, n), GLES30.GL_STATIC_DRAW);
        for (int a = 0; a < 2; a++) {
            GLES30.glEnableVertexAttribArray(a);
            GLES30.glVertexAttribPointer(a, 3, GLES30.GL_FLOAT, false, 24, a * 12);
        }
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instances);
        GLES30.glEnableVertexAttribArray(2);
        GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, 16, 0);
        GLES30.glVertexAttribDivisor(2, 1);
        GLES30.glBindVertexArray(0);
        ox = 1e9f;
    }

    private static float hash(int x, int z) {
        int n = x * 73856093 ^ z * 19349663;
        n = (n ^ (n >>> 13)) * 1274126177;
        return (n >>> 8) / 16777216f;
    }

    private static float noise(float x, float z) {
        int i = (int) Math.floor(x), j = (int) Math.floor(z);
        float u = x - i, v = z - j;
        u = u * u * (3 - 2 * u);
        v = v * v * (3 - 2 * v);
        return (hash(i, j) * (1 - u) + hash(i + 1, j) * u) * (1 - v) + (hash(i, j + 1) * (1 - u) + hash(i + 1, j + 1) * u) * v;
    }

    private void plant(SceneRenderer r, float quality) {
        float step = quality > 1 ? 8f : quality > 0 ? 10f : 14f;
        float[] data = new float[20000 * 4];
        int n = 0;
        for (int i = (int) Math.floor(ox / step); i < (ox + 1000f) / step && n < 20000; i++) {
            for (int j = (int) Math.floor(oz / step); j < (oz + 1000f) / step && n < 20000; j++) {
                float x = (i + hash(i, j)) * step, z = (j + hash(j, i + 7)) * step;
                if (noise(x / 130f, z / 130f) * 0.75f + noise(x / 37f, z / 37f) * 0.25f < 0.5f || x * x + z * z < 8100f) continue;
                float y = r.heightAt(x, z);
                if (y < -0.2f || y > 58f || Native.netDist(x, z) < 13f) continue;
                data[n * 4] = x;
                data[n * 4 + 1] = y - 0.5f;
                data[n * 4 + 2] = z;
                data[n * 4 + 3] = 5f + 7f * hash(i + 3, j + 11);
                n++;
            }
        }
        count = n;
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instances);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, n * 16, buffer(data, n * 4), GLES30.GL_STATIC_DRAW);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0);
    }

    void draw(SceneRenderer r, float[] projView, float x, float y, float z, float tox, float toz, int quality) {
        if (!GLES30.glIsProgram(sky)) create();
        if (ox != tox || oz != toz) {
            ox = tox;
            oz = toz;
            plant(r, quality);
        }
        GLES30.glDisable(GLES30.GL_CULL_FACE);
        GLES30.glUseProgram(tree);
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(tree, "vp"), 1, false, projView, 0);
        GLES30.glUniform3f(GLES30.glGetUniformLocation(tree, "eye"), x, y, z);
        GLES30.glBindVertexArray(vao);
        GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLES, 0, 63, count);
        GLES30.glBindVertexArray(0);

        Matrix.invertM(inverse, 0, projView, 0);
        GLES30.glDepthFunc(GLES30.GL_LEQUAL);
        GLES30.glUseProgram(sky);
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(sky, "inv"), 1, false, inverse, 0);
        GLES30.glUniform3f(GLES30.glGetUniformLocation(sky, "eye"), x, y, z);
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3);
        GLES30.glDepthFunc(GLES30.GL_LESS);
        GLES30.glEnable(GLES30.GL_CULL_FACE);
    }

    /** Swipe to orbit, pinch to zoom, double tap to look ahead again. */
    static final class Look extends View {
        private final GameSurface surface;
        private float lastX, lastY, pinch;
        private long lastTap;

        Look(android.content.Context c, GameSurface s) { super(c); surface = s; }

        @Override public boolean onTouchEvent(MotionEvent e) {
            long now = System.currentTimeMillis();
            surface.camTouch = now;
            if (e.getPointerCount() >= 2) {
                float d = (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
                if (pinch > 0f && d > 0f) surface.camDist = Math.max(4f, Math.min(35f, surface.camDist * pinch / d));
                pinch = d;
                return true;
            }
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                if (now - lastTap < 300) { surface.camYaw = 0f; surface.camPitch = 0.28f; surface.fpPitch = 0.10f; }
                lastTap = now;
            } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && pinch == 0f) {
                surface.camYaw -= (e.getX() - lastX) / getWidth() * 5f;
                if (surface.firstPerson) {
                    surface.fpPitch = Math.max(-1.15f, Math.min(1.15f, surface.fpPitch + (e.getY() - lastY) / getHeight() * 2.5f));
                } else {
                    surface.camPitch = Math.max(0.04f, Math.min(1.25f, surface.camPitch + (e.getY() - lastY) / getHeight() * 2.5f));
                }
            }
            if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) pinch = 0f;
            lastX = e.getX();
            lastY = e.getY();
            return true;
        }
    }
}
