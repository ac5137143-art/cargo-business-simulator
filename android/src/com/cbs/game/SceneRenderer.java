package com.cbs.game;

import android.opengl.GLES30;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class SceneRenderer implements GLSurfaceView.Renderer {
    private static final String VS =
            "#version 300 es\n" +
            "layout(location=0) in vec3 aPos;\n" +
            "layout(location=1) in vec3 aNrm;\n" +
            "uniform mat4 uProjView;\n" +
            "uniform mat4 uModel;\n" +
            "out vec3 vNrm;\n" +
            "out vec3 vWorld;\n" +
            "void main(){\n" +
            "  vec4 wp = uModel * vec4(aPos,1.0);\n" +
            "  vWorld = wp.xyz;\n" +
            "  vNrm = mat3(uModel) * aNrm;\n" +
            "  gl_Position = uProjView * wp;\n" +
            "}\n";

    private static final String FS =
            "#version 300 es\n" +
            "precision mediump float;\n" +
            "in vec3 vNrm;\n" +
            "in vec3 vWorld;\n" +
            "uniform vec3 uColor;\n" +
            "uniform vec3 uCamPos;\n" +
            "uniform vec3 uLightDir;\n" +
            "uniform vec3 uFogColor;\n" +
            "uniform float uIsTerrain;\n" +
            "out vec4 outColor;\n" +
            "void main(){\n" +
            "  vec3 n = normalize(vNrm);\n" +
            "  float diff = max(dot(n, normalize(-uLightDir)), 0.0);\n" +
            "  float sky = clamp(n.y, 0.0, 1.0);\n" +
            "  vec3 base = uColor;\n" +
            "  if (uIsTerrain > 0.5) {\n" +
            "    vec3 grass = vec3(0.33, 0.5, 0.24);\n" +
            "    vec3 dirt = vec3(0.46, 0.4, 0.3);\n" +
            "    base = mix(dirt, grass, smoothstep(0.7, 0.95, n.y));\n" +
            "  }\n" +
            "  vec3 c = base * (0.35 + 0.62 * diff) + base * 0.12 * sky;\n" +
            "  float d = distance(vWorld, uCamPos);\n" +
            "  float f = clamp((d - 90.0) / 190.0, 0.0, 0.85);\n" +
            "  c = mix(c, uFogColor, f);\n" +
            "  outColor = vec4(c, 1.0);\n" +
            "}\n";

    private final GameSurface surface;
    private final float savedMoney;
    public volatile boolean ready = false;
    public volatile float camYaw = 0.0f;
    public volatile int camMode = 0;

    private int prog;
    private int uProjView, uModel, uColor, uCamPos, uLightDir, uFogColor, uIsTerrain;
    private Mesh cube, cyl, terrain;

    private final float[] proj = new float[16];
    private final float[] view = new float[16];
    private final float[] projView = new float[16];
    private final float[] model = new float[16];
    private final float[] pose = new float[7];
    private final float[] objBuf = new float[14 * 1024];
    private final float[] info = new float[6];
    private float[] heights;
    private int tnx, tnz;
    private float tcell, tox, toz;

    private long lastNanos = 0L;
    private float camX = 0f, camY = 8f, camZ = -14f;
    private int lastMode = -1;

    public SceneRenderer(GameSurface surface, float savedMoney) {
        this.surface = surface;
        this.savedMoney = savedMoney;
    }

    public void cycleCamera() {
        camMode = (camMode + 1) & 3;
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES30.glClearColor(0.55f, 0.7f, 0.88f, 1.0f);
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
        GLES30.glEnable(GLES30.GL_CULL_FACE);
        GLES30.glCullFace(GLES30.GL_BACK);

        prog = buildProgram(VS, FS);
        uProjView = GLES30.glGetUniformLocation(prog, "uProjView");
        uModel = GLES30.glGetUniformLocation(prog, "uModel");
        uColor = GLES30.glGetUniformLocation(prog, "uColor");
        uCamPos = GLES30.glGetUniformLocation(prog, "uCamPos");
        uLightDir = GLES30.glGetUniformLocation(prog, "uLightDir");
        uFogColor = GLES30.glGetUniformLocation(prog, "uFogColor");
        uIsTerrain = GLES30.glGetUniformLocation(prog, "uIsTerrain");

        cube = Mesh.cube();
        cyl = Mesh.cylinder(20);

        Native.create();
        Native.setMoney(savedMoney);
        Native.terrainInfo(info);
        tnx = (int) info[0];
        tnz = (int) info[1];
        tcell = info[2];
        tox = info[3];
        toz = info[4];
        heights = new float[tnx * tnz];
        Native.terrainHeights(heights);
        terrain = buildTerrain();

        ready = true;
        lastNanos = System.nanoTime();
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        GLES30.glViewport(0, 0, width, height);
        float aspect = height > 0 ? (float) width / (float) height : 1.0f;
        Matrix.perspectiveM(proj, 0, 55.0f, aspect, 0.2f, 420.0f);
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        long now = System.nanoTime();
        float dt = (now - lastNanos) / 1.0e9f;
        lastNanos = now;
        if (dt <= 0.0f || dt > 0.25f) dt = 0.016f;

        if (!surface.paused) {
            float throttle = surface.gas ? 1.0f : 0.0f;
            float brake = surface.brake ? 1.0f : 0.0f;
            // +steer = влево (левая кнопка), -steer = вправо
            float steer = (surface.left ? 1.0f : 0.0f) - (surface.right ? 1.0f : 0.0f);
            Native.step(dt, throttle, brake, steer, 0.0f);
        }
        Native.truckPose(pose);

        float px = pose[0], py = pose[1], pz = pose[2];
        float fx = pose[3], fz = pose[5];
        float cy = (float) Math.cos(camYaw);
        float sy = (float) Math.sin(camYaw);
        float dx = fx * cy - fz * sy;
        float dz = fx * sy + fz * cy;
        float len = (float) Math.hypot(dx, dz);
        if (len < 1e-4f) { dx = 0.0f; dz = 1.0f; len = 1.0f; }
        dx /= len;
        dz /= len;

        float eyeX, eyeY, eyeZ, tx, ty, tz;
        boolean snap = false;
        if (camMode == 2) {
            eyeX = px + fx * 1.1f; eyeY = py + 1.15f; eyeZ = pz + fz * 1.1f;
            tx = px + fx * 16.0f; ty = py + 1.15f; tz = pz + fz * 16.0f;
            snap = true;
        } else if (camMode == 3) {
            eyeX = px + 0.0f; eyeY = py + 26.0f; eyeZ = pz - 9.0f;
            tx = px; ty = py; tz = pz;
            snap = true;
        } else {
            float dist = camMode == 0 ? 10.5f : 7.0f;
            float hgt = camMode == 0 ? 4.6f : 3.1f;
            eyeX = px - dx * dist; eyeY = py + hgt; eyeZ = pz - dz * dist;
            tx = px + dx * 2.0f; ty = py + 1.2f; tz = pz + dz * 2.0f;
        }
        if (snap || lastMode != camMode) {
            camX = eyeX; camY = eyeY; camZ = eyeZ;
            lastMode = camMode;
        }
        float k = 1.0f - (float) Math.exp(-6.0f * dt);
        camX += (eyeX - camX) * k;
        camY += (eyeY - camY) * k;
        camZ += (eyeZ - camZ) * k;

        Matrix.setLookAtM(view, 0, camX, camY, camZ, tx, ty, tz, 0.0f, 1.0f, 0.0f);
        Matrix.multiplyMM(projView, 0, proj, 0, view, 0);

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT | GLES30.GL_DEPTH_BUFFER_BIT);
        GLES30.glUseProgram(prog);
        GLES30.glUniformMatrix4fv(uProjView, 1, false, projView, 0);
        GLES30.glUniform3f(uCamPos, camX, camY, camZ);
        GLES30.glUniform3f(uLightDir, -0.45f, -0.8f, -0.3f);
        GLES30.glUniform3f(uFogColor, 0.55f, 0.7f, 0.88f);

        Matrix.setIdentityM(model, 0);
        GLES30.glUniformMatrix4fv(uModel, 1, false, model, 0);
        GLES30.glUniform3f(uColor, 0.4f, 0.5f, 0.3f);
        GLES30.glUniform1f(uIsTerrain, 1.0f);
        terrain.draw();
        GLES30.glUniform1f(uIsTerrain, 0.0f);

        int n = Native.fillObjects(objBuf);
        for (int i = 0; i < n; i++) {
            int o = i * 14;
            float qx = objBuf[o + 3], qy = objBuf[o + 4], qz = objBuf[o + 5], qw = objBuf[o + 6];
            buildModel(objBuf[o], objBuf[o + 1], objBuf[o + 2], qx, qy, qz, qw,
                    objBuf[o + 7], objBuf[o + 8], objBuf[o + 9], model);
            GLES30.glUniformMatrix4fv(uModel, 1, false, model, 0);
            GLES30.glUniform3f(uColor, objBuf[o + 10], objBuf[o + 11], objBuf[o + 12]);
            if (objBuf[o + 13] > 0.5f) cyl.draw(); else cube.draw();
        }
    }

    private static void buildModel(float px, float py, float pz,
                                   float qx, float qy, float qz, float qw,
                                   float sx, float sy, float sz, float[] m) {
        float x2 = qx + qx, y2 = qy + qy, z2 = qz + qz;
        float xx = qx * x2, xy = qx * y2, xz = qx * z2;
        float yy = qy * y2, yz = qy * z2, zz = qz * z2;
        float wx = qw * x2, wy = qw * y2, wz = qw * z2;
        m[0] = (1.0f - (yy + zz)) * sx;
        m[1] = (xy + wz) * sx;
        m[2] = (xz - wy) * sx;
        m[3] = 0.0f;
        m[4] = (xy - wz) * sy;
        m[5] = (1.0f - (xx + zz)) * sy;
        m[6] = (yz + wx) * sy;
        m[7] = 0.0f;
        m[8] = (xz + wy) * sz;
        m[9] = (yz - wx) * sz;
        m[10] = (1.0f - (xx + yy)) * sz;
        m[11] = 0.0f;
        m[12] = px; m[13] = py; m[14] = pz; m[15] = 1.0f;
    }

    private Mesh buildTerrain() {
        int nx = tnx;
        int nz = tnz;
        float[] verts = new float[nx * nz * 6];
        int[] idx = new int[(nx - 1) * (nz - 1) * 6];
        for (int ix = 0; ix < nx; ix++) {
            for (int iz = 0; iz < nz; iz++) {
                int i = ix * nz + iz;
                float x = tox + ix * tcell;
                float z = toz + iz * tcell;
                float h = heights[i];
                int ix0 = Math.max(0, ix - 1);
                int ix1 = Math.min(nx - 1, ix + 1);
                int iz0 = Math.max(0, iz - 1);
                int iz1 = Math.min(nz - 1, iz + 1);
                float dhx = (heights[ix1 * nz + iz] - heights[ix0 * nz + iz]) / ((ix1 - ix0) * tcell);
                float dhz = (heights[ix * nz + iz1] - heights[ix * nz + iz0]) / ((iz1 - iz0) * tcell);
                float nxv = -dhx, nyv = 1.0f, nzv = -dhz;
                float nl = (float) Math.sqrt(nxv * nxv + nyv * nyv + nzv * nzv);
                int o = i * 6;
                verts[o] = x; verts[o + 1] = h; verts[o + 2] = z;
                verts[o + 3] = nxv / nl; verts[o + 4] = nyv / nl; verts[o + 5] = nzv / nl;
            }
        }
        int p = 0;
        for (int ix = 0; ix < nx - 1; ix++) {
            for (int iz = 0; iz < nz - 1; iz++) {
                int a = ix * nz + iz;
                int b = (ix + 1) * nz + iz;
                int c = ix * nz + iz + 1;
                int d = (ix + 1) * nz + iz + 1;
                idx[p++] = a; idx[p++] = c; idx[p++] = b;
                idx[p++] = b; idx[p++] = c; idx[p++] = d;
            }
        }
        return new Mesh(verts, idx);
    }

    private static int buildProgram(String vs, String fs) {
        int v = compile(GLES30.GL_VERTEX_SHADER, vs);
        int f = compile(GLES30.GL_FRAGMENT_SHADER, fs);
        int p = GLES30.glCreateProgram();
        GLES30.glAttachShader(p, v);
        GLES30.glAttachShader(p, f);
        GLES30.glLinkProgram(p);
        int[] ok = new int[1];
        GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) {
            String log = GLES30.glGetProgramInfoLog(p);
            GLES30.glDeleteProgram(p);
            throw new RuntimeException("Program link failed: " + log);
        }
        GLES30.glDeleteShader(v);
        GLES30.glDeleteShader(f);
        return p;
    }

    private static int compile(int type, String src) {
        int s = GLES30.glCreateShader(type);
        GLES30.glShaderSource(s, src);
        GLES30.glCompileShader(s);
        int[] ok = new int[1];
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) {
            String log = GLES30.glGetShaderInfoLog(s);
            GLES30.glDeleteShader(s);
            throw new RuntimeException("Shader compile failed: " + log);
        }
        return s;
    }
}
