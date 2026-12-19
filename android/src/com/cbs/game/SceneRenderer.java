package com.cbs.game;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.opengl.GLES30;
import android.opengl.GLSurfaceView;
import android.opengl.GLUtils;
import android.opengl.Matrix;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class SceneRenderer implements GLSurfaceView.Renderer {
    private static final String VS =
            "#version 300 es\n" +
            "layout(location=0) in vec3 aPos;\nlayout(location=1) in vec3 aNrm;\n" +
            "uniform mat4 uProjView;\nuniform mat4 uModel;\n" +
            "out vec3 vNrm;\nout vec3 vWorld;\n" +
            "void main(){ vec4 wp=uModel*vec4(aPos,1.0); vWorld=wp.xyz; vNrm=mat3(uModel)*aNrm; gl_Position=uProjView*wp; }\n";
    private static final String FS =
            "#version 300 es\nprecision mediump float;\n" +
            "in vec3 vNrm;\nin vec3 vWorld;\n" +
            "uniform vec3 uColor; uniform vec3 uCamPos; uniform vec3 uLightDir; uniform vec3 uFogColor;\n" +
            "out vec4 outColor;\n" +
            "void main(){ vec3 n=normalize(vNrm); float diff=max(dot(n,normalize(-uLightDir)),0.0); float sky=clamp(n.y,0.0,1.0);" +
            " vec3 c=uColor*(0.35+0.62*diff)+uColor*0.12*sky; float d=distance(vWorld,uCamPos);" +
            " c=mix(c,uFogColor,clamp((d-90.0)/190.0,0.0,0.85)); outColor=vec4(c,1.0); }\n";
    private static final String VS2 =
            "#version 300 es\n" +
            "layout(location=0) in vec3 aPos;\nlayout(location=1) in vec3 aNrm;\nlayout(location=2) in vec3 aCol;\n" +
            "uniform mat4 uProjView;\nuniform mat4 uModel;\n" +
            "out vec3 vNrm; out vec3 vWorld; out vec3 vCol;\n" +
            "void main(){ vec4 wp=uModel*vec4(aPos,1.0); vWorld=wp.xyz; vNrm=mat3(uModel)*aNrm; vCol=aCol; gl_Position=uProjView*wp; }\n";
    private static final String FS2 =
            "#version 300 es\nprecision mediump float;\n" +
            "in vec3 vNrm; in vec3 vWorld; in vec3 vCol;\n" +
            "uniform vec3 uCamPos; uniform vec3 uLightDir; uniform vec3 uFogColor;\n" +
            "out vec4 outColor;\n" +
            "void main(){ vec3 n=normalize(vNrm); float diff=max(dot(n,normalize(-uLightDir)),0.0); float sky=clamp(n.y,0.0,1.0);" +
            " vec3 c=vCol*(0.35+0.62*diff)+vCol*0.12*sky; float d=distance(vWorld,uCamPos);" +
            " c=mix(c,uFogColor,clamp((d-90.0)/190.0,0.0,0.85)); outColor=vec4(c,1.0); }\n";
    private static final String VS_T =
            "#version 300 es\n" +
            "layout(location=0) in vec3 aPos;\nlayout(location=1) in vec3 aNrm;\nlayout(location=2) in vec2 aUV;\n" +
            "uniform mat4 uProjView;\nuniform mat4 uModel;\n" +
            "out vec3 vNrm; out vec3 vWorld; out vec2 vUV;\n" +
            "void main(){ vec4 wp=uModel*vec4(aPos,1.0); vWorld=wp.xyz; vNrm=mat3(uModel)*aNrm; vUV=aUV; gl_Position=uProjView*wp; }\n";
    private static final String FS_T =
            "#version 300 es\nprecision mediump float;\n" +
            "in vec3 vNrm; in vec3 vWorld; in vec2 vUV;\n" +
            "uniform sampler2D uTex; uniform vec3 uCamPos; uniform vec3 uLightDir; uniform vec3 uFogColor;\n" +
            "out vec4 outColor;\n" +
            "void main(){ vec4 t=texture(uTex,vUV); if(t.a<0.5) discard; vec3 n=normalize(vNrm); if(!gl_FrontFacing) n=-n;" +
            " float diff=max(dot(n,normalize(-uLightDir)),0.0); float sky=clamp(abs(n.y),0.0,1.0);" +
            " vec3 c=t.rgb*(0.45+0.6*diff)+t.rgb*0.12*sky; float d=distance(vWorld,uCamPos);" +
            " c=mix(c,uFogColor,clamp((d-110.0)/200.0,0.0,0.8)); outColor=vec4(c,1.0); }\n";
    private static final String VS_SKY =
            "#version 300 es\nout vec2 vUv;\n" +
            "void main(){ vec2 p=vec2(float((gl_VertexID<<1)&2),float(gl_VertexID&2)); vUv=p*0.5; gl_Position=vec4(p-1.0,0.0,1.0); }\n";
    private static final String FS_SKY =
            "#version 300 es\nprecision mediump float;\nin vec2 vUv;\nuniform float uHorizon;\nout vec4 outColor;\n" +
            "void main(){ vec3 top=vec3(0.32,0.55,0.88); vec3 hor=vec3(0.74,0.82,0.90);" +
            " float t=clamp((vUv.y-uHorizon)/max(0.05,1.0-uHorizon),0.0,1.0); vec3 c=mix(hor,top,pow(t,0.8));" +
            " float below=clamp((uHorizon-vUv.y)*3.0,0.0,1.0); c=mix(c,vec3(0.55,0.63,0.62),below); outColor=vec4(c,1.0); }\n";

    private static final float[] FOG = {0.74f, 0.82f, 0.90f};
    private static final float[][] HUBS = {
            {0.6192f, -0.44f, 1.451f}, {-0.6192f, -0.44f, 1.451f},
            {0.6192f, -0.44f, -1.501f}, {-0.6192f, -0.44f, -1.501f}
    };

    private final GameSurface surface;
    private final float savedMoney;
    public volatile boolean ready = false;
    public volatile float camYaw = 0.0f;
    public volatile int camMode = 0;

    private int prog, uProjView, uModel, uColor, uCamPos, uLightDir, uFogColor;
    private int prog2, u2ProjView, u2Model, u2CamPos, u2LightDir, u2FogColor;
    private int progSky, uSkyHorizon;
    private int progTex, uTProjView, uTModel, uTtex, uTCamPos, uTLightDir, uTFogColor, texTree;
    private Mesh cube, cyl;
    private MeshCol terrain, veg, truckBody, truckWheel;
    private MeshUV forest;
    private boolean truckOk = false, treeOk = false;
    private float[] tv;
    private int[] ti;
    private float[] mudBuf = new float[1 + 12 * 3];
    private int mudN = 0;
    private int region = 0;
    private volatile boolean reloadRequested = false;
    private float wheelSpin = 0f;

    private final float[] proj = new float[16];
    private final float[] view = new float[16];
    private final float[] projView = new float[16];
    private final float[] model = new float[16];
    private final float[] wheelModel = new float[16];
    private final float[] wheelTmp = new float[16];
    private final float[] pose = new float[12];
    private final float[] objBuf = new float[14 * 1024];
    private final float[] info = new float[6];
    private float[] heights;
    private int tnx, tnz;
    private float tcell, tox, toz;

    private long lastNanos = 0L;
    private float camX = 0f, camY = 8f, camZ = -14f;
    private int lastMode = -1;
    private long rng = 88172645463325252L;

    public SceneRenderer(GameSurface surface, float savedMoney) {
        this.surface = surface;
        this.savedMoney = savedMoney;
    }

    public void cycleCamera() { camMode = (camMode + 1) & 3; }

    public void requestReload() { reloadRequested = true; }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES30.glClearColor(FOG[0], FOG[1], FOG[2], 1.0f);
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

        prog2 = buildProgram(VS2, FS2);
        u2ProjView = GLES30.glGetUniformLocation(prog2, "uProjView");
        u2Model = GLES30.glGetUniformLocation(prog2, "uModel");
        u2CamPos = GLES30.glGetUniformLocation(prog2, "uCamPos");
        u2LightDir = GLES30.glGetUniformLocation(prog2, "uLightDir");
        u2FogColor = GLES30.glGetUniformLocation(prog2, "uFogColor");

        progTex = buildProgram(VS_T, FS_T);
        uTProjView = GLES30.glGetUniformLocation(progTex, "uProjView");
        uTModel = GLES30.glGetUniformLocation(progTex, "uModel");
        uTtex = GLES30.glGetUniformLocation(progTex, "uTex");
        uTCamPos = GLES30.glGetUniformLocation(progTex, "uCamPos");
        uTLightDir = GLES30.glGetUniformLocation(progTex, "uLightDir");
        uTFogColor = GLES30.glGetUniformLocation(progTex, "uFogColor");

        progSky = buildProgram(VS_SKY, FS_SKY);
        uSkyHorizon = GLES30.glGetUniformLocation(progSky, "uHorizon");

        cube = Mesh.cube();
        cyl = Mesh.cylinder(20);

        region = surface.region;
        Native.create(region);
        Native.setMoney(savedMoney);
        rebuildWorld();

        try {
            AssetManager am = surface.getContext().getAssets();
            truckBody = loadCbt(am, "truck_body.cbt");
            truckWheel = loadCbt(am, "truck_wheel.cbt");
            truckOk = true;
        } catch (Throwable t) { truckOk = false; }
        loadTreeAssets();
        rebuildForest();

        ready = true;
        lastNanos = System.nanoTime();
    }

    private void rebuildWorld() {
        Native.terrainInfo(info);
        tnx = (int) info[0];
        tnz = (int) info[1];
        tcell = info[2];
        tox = info[3];
        toz = info[4];
        heights = new float[tnx * tnz];
        Native.terrainHeights(heights);
        Native.mudInfo(mudBuf);
        mudN = Math.min(12, (int) mudBuf[0]);
        terrain = buildTerrainCol();
        veg = buildVegetation();
    }

    private void doReload() {
        reloadRequested = false;
        float[] h = new float[16];
        Native.hud(h);
        float money = h[4];
        region = surface.region;
        Native.create(region);
        Native.setMoney(money);
        rebuildWorld();
        rebuildForest();
    }

    private boolean inMud(float x, float z) {
        for (int i = 0; i < mudN; i++) {
            float dx = x - mudBuf[1 + i * 3];
            float dz = z - mudBuf[2 + i * 3];
            float r = mudBuf[3 + i * 3];
            if (dx * dx + dz * dz < r * r) return true;
        }
        return false;
    }

    private static float smooth(float e0, float e1, float x) {
        float t = (x - e0) / (e1 - e0);
        if (t < 0f) t = 0f;
        if (t > 1f) t = 1f;
        return t * t * (3f - 2f * t);
    }

    private float heightAt(float x, float z) {
        float fx = (x - tox) / tcell;
        float fz = (z - toz) / tcell;
        if (fx < 0f) fx = 0f;
        if (fz < 0f) fz = 0f;
        if (fx > tnx - 1) fx = tnx - 1;
        if (fz > tnz - 1) fz = tnz - 1;
        int ix = (int) fx, iz = (int) fz;
        int ix1 = Math.min(tnx - 1, ix + 1), iz1 = Math.min(tnz - 1, iz + 1);
        float tx = fx - ix, tz = fz - iz;
        float a = heights[ix * tnz + iz] * (1f - tx) + heights[ix1 * tnz + iz] * tx;
        float b = heights[ix * tnz + iz1] * (1f - tx) + heights[ix1 * tnz + iz1] * tx;
        return a * (1f - tz) + b * tz;
    }

    private MeshCol buildTerrainCol() {
        int nx = tnx, nz = tnz;
        float[] v = new float[nx * nz * 9];
        int[] idx = new int[(nx - 1) * (nz - 1) * 6];
        int o = 0;
        for (int ix = 0; ix < nx; ix++) {
            for (int iz = 0; iz < nz; iz++) {
                int i = ix * nz + iz;
                float x = tox + ix * tcell, z = toz + iz * tcell, h = heights[i];
                int ix0 = Math.max(0, ix - 1), ix1 = Math.min(nx - 1, ix + 1);
                int iz0 = Math.max(0, iz - 1), iz1 = Math.min(nz - 1, iz + 1);
                float dhx = (heights[ix1 * nz + iz] - heights[ix0 * nz + iz]) / ((ix1 - ix0) * tcell);
                float dhz = (heights[ix * nz + iz1] - heights[ix * nz + iz0]) / ((iz1 - iz0) * tcell);
                float nxv = -dhx, nyv = 1f, nzv = -dhz;
                float nl = (float) Math.sqrt(nxv * nxv + 1f + nzv * nzv);
                nxv /= nl; nyv /= nl; nzv /= nl;
                float n1 = (float) (Math.sin(x * 0.13 + 1.7) * Math.cos(z * 0.11 - 0.6) * 0.5 + 0.5);
                float n2 = (float) (Math.sin(x * 0.41) * Math.cos(z * 0.37) * 0.5 + 0.5);
                float r = 0.23f + 0.10f * n1 + 0.05f * n2;
                float g = 0.41f + 0.13f * n1 + 0.05f * n2;
                float b = 0.15f + 0.06f * n1;
                if (region == 1) { r *= 0.82f; g *= 0.94f; b *= 0.78f; }
                if (region == 2) { r = r * 1.05f + 0.03f; g = g * 1.0f; b *= 0.92f; }
                float slope = 1f - nyv;
                float dirtK = smooth(0.16f, 0.45f, slope);
                r += (0.44f - r) * dirtK; g += (0.37f - g) * dirtK; b += (0.27f - b) * dirtK;
                float ax = Math.abs(x);
                float corr = (1f - smooth(6f, 14f, ax)) * smooth(-14f, 0f, z) * (1f - smooth(84f, 96f, z));
                float yardK = (1f - smooth(13f, 18f, ax)) * (1f - smooth(11f, 16f, Math.abs(z)));
                float gravK = Math.max(corr, yardK) * 0.8f;
                r += (0.42f - r) * gravK; g += (0.40f - g) * gravK; b += (0.34f - b) * gravK;
                float hiK = smooth(3f, 9f, h) * 0.22f;
                r += (0.50f - r) * hiK; g += (0.48f - g) * hiK; b += (0.42f - b) * hiK;
                v[o++] = x; v[o++] = h; v[o++] = z;
                v[o++] = nxv; v[o++] = nyv; v[o++] = nzv;
                v[o++] = r; v[o++] = g; v[o++] = b;
            }
        }
        int p = 0;
        for (int ix = 0; ix < nx - 1; ix++) {
            for (int iz = 0; iz < nz - 1; iz++) {
                int a = ix * nz + iz, b = (ix + 1) * nz + iz, c = ix * nz + iz + 1, d = (ix + 1) * nz + iz + 1;
                idx[p++] = a; idx[p++] = c; idx[p++] = b;
                idx[p++] = b; idx[p++] = c; idx[p++] = d;
            }
        }
        return new MeshCol(v, idx);
    }

    private float rnd01() {
        rng ^= (rng << 13);
        rng ^= (rng >>> 7);
        rng ^= (rng << 17);
        return ((rng >>> 40) & 0xFFFFFF) / 16777216f;
    }

    private float rnd(float a, float b) { return a + (b - a) * rnd01(); }

    private static final class Geo { final float[] v; final int[] i; Geo(float[] v, int[] i) { this.v = v; this.i = i; } }

    private static final class Buf {
        float[] f = new float[9 * 4096];
        int fn = 0;
        int[] ix = new int[3 * 8192];
        int in = 0;
        void vert(float x, float y, float z, float nx, float ny, float nz, float r, float g, float b) {
            if (fn + 9 > f.length) f = Arrays.copyOf(f, f.length * 2);
            f[fn++] = x; f[fn++] = y; f[fn++] = z;
            f[fn++] = nx; f[fn++] = ny; f[fn++] = nz;
            f[fn++] = r; f[fn++] = g; f[fn++] = b;
        }
        void idx(int v) {
            if (in + 1 > ix.length) ix = Arrays.copyOf(ix, ix.length * 2);
            ix[in++] = v;
        }
    }

    private static void face(float[] v, int o, float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz,
                             float nx, float ny, float nz) {
        v[o] = ax; v[o + 1] = ay; v[o + 2] = az; v[o + 3] = nx; v[o + 4] = ny; v[o + 5] = nz; o += 6;
        v[o] = bx; v[o + 1] = by; v[o + 2] = bz; v[o + 3] = nx; v[o + 4] = ny; v[o + 5] = nz; o += 6;
        v[o] = cx; v[o + 1] = cy; v[o + 2] = cz; v[o + 3] = nx; v[o + 4] = ny; v[o + 5] = nz; o += 6;
        v[o] = dx; v[o + 1] = dy; v[o + 2] = dz; v[o + 3] = nx; v[o + 4] = ny; v[o + 5] = nz;
    }

    private static Geo boxGeo() {
        float[] v = new float[24 * 6];
        face(v, 0, 0.5f, -0.5f, -0.5f, 0.5f, 0.5f, -0.5f, 0.5f, 0.5f, 0.5f, 0.5f, -0.5f, 0.5f, 1, 0, 0);
        face(v, 24, -0.5f, -0.5f, 0.5f, -0.5f, 0.5f, 0.5f, -0.5f, 0.5f, -0.5f, -0.5f, -0.5f, -0.5f, -1, 0, 0);
        face(v, 48, -0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, -0.5f, -0.5f, 0.5f, -0.5f, 0, 1, 0);
        face(v, 72, -0.5f, -0.5f, -0.5f, 0.5f, -0.5f, -0.5f, 0.5f, -0.5f, 0.5f, -0.5f, -0.5f, 0.5f, 0, -1, 0);
        face(v, 96, -0.5f, -0.5f, 0.5f, 0.5f, -0.5f, 0.5f, 0.5f, 0.5f, 0.5f, -0.5f, 0.5f, 0.5f, 0, 0, 1);
        face(v, 120, 0.5f, -0.5f, -0.5f, -0.5f, -0.5f, -0.5f, -0.5f, 0.5f, -0.5f, 0.5f, 0.5f, -0.5f, 0, 0, -1);
        int[] idx = new int[36];
        int o = 0;
        for (int f = 0; f < 6; f++) { int b = f * 4; idx[o++] = b; idx[o++] = b + 1; idx[o++] = b + 2; idx[o++] = b; idx[o++] = b + 2; idx[o++] = b + 3; }
        return new Geo(v, idx);
    }

    private static Geo cylGeo(int n) {
        int sideVerts = n * 2, capVerts = 2 + n * 2;
        float[] v = new float[(sideVerts + capVerts) * 6];
        int o = 0;
        for (int s = 0; s < n; s++) {
            double a = Math.PI * 2.0 * s / n;
            float x = (float) Math.cos(a) * 0.5f, z = (float) Math.sin(a) * 0.5f;
            v[o++] = x; v[o++] = 0.5f; v[o++] = z; v[o++] = x * 2f; v[o++] = 0f; v[o++] = z * 2f;
            v[o++] = x; v[o++] = -0.5f; v[o++] = z; v[o++] = x * 2f; v[o++] = 0f; v[o++] = z * 2f;
        }
        v[o++] = 0f; v[o++] = 0.5f; v[o++] = 0f; v[o++] = 0f; v[o++] = 1f; v[o++] = 0f;
        v[o++] = 0f; v[o++] = -0.5f; v[o++] = 0f; v[o++] = 0f; v[o++] = -1f; v[o++] = 0f;
        for (int s = 0; s < n; s++) {
            double a = Math.PI * 2.0 * s / n;
            float x = (float) Math.cos(a) * 0.5f, z = (float) Math.sin(a) * 0.5f;
            v[o++] = x; v[o++] = 0.5f; v[o++] = z; v[o++] = 0f; v[o++] = 1f; v[o++] = 0f;
            v[o++] = x; v[o++] = -0.5f; v[o++] = z; v[o++] = 0f; v[o++] = -1f; v[o++] = 0f;
        }
        int[] idx = new int[n * 12];
        int io = 0;
        for (int s = 0; s < n; s++) {
            int nx = (s + 1) % n;
            int bot0 = s * 2 + 1, top0 = s * 2, bot1 = nx * 2 + 1, top1 = nx * 2;
            idx[io++] = bot0; idx[io++] = top0; idx[io++] = top1;
            idx[io++] = bot0; idx[io++] = top1; idx[io++] = bot1;
        }
        int tc = sideVerts, bc = sideVerts + 1, tr = sideVerts + 2, br = sideVerts + 2 + n;
        for (int s = 0; s < n; s++) {
            int nx = (s + 1) % n;
            idx[io++] = tc; idx[io++] = tr + nx; idx[io++] = tr + s;
            idx[io++] = bc; idx[io++] = br + s; idx[io++] = br + nx;
        }
        return new Geo(v, idx);
    }

    private static Geo sphereGeo(int stacks, int slices) {
        int quads = stacks * slices;
        float[] v = new float[quads * 4 * 6];
        int[] idx = new int[quads * 6];
        int o = 0, io = 0;
        for (int i = 0; i < stacks; i++) {
            double t0 = Math.PI * i / stacks, t1 = Math.PI * (i + 1) / stacks;
            for (int j = 0; j < slices; j++) {
                double p0 = Math.PI * 2.0 * j / slices, p1 = Math.PI * 2.0 * (j + 1) / slices;
                int base = o / 6;
                putSphereVert(v, o, t0, p0); o += 6;
                putSphereVert(v, o, t0, p1); o += 6;
                putSphereVert(v, o, t1, p0); o += 6;
                putSphereVert(v, o, t1, p1); o += 6;
                idx[io++] = base; idx[io++] = base + 1; idx[io++] = base + 2;
                idx[io++] = base + 1; idx[io++] = base + 3; idx[io++] = base + 2;
            }
        }
        return new Geo(v, idx);
    }

    private static void putSphereVert(float[] v, int o, double theta, double phi) {
        float x = (float) (Math.sin(theta) * Math.cos(phi)) * 0.5f;
        float y = (float) Math.cos(theta) * 0.5f;
        float z = (float) (Math.sin(theta) * Math.sin(phi)) * 0.5f;
        v[o] = x; v[o + 1] = y; v[o + 2] = z; v[o + 3] = x * 2f; v[o + 4] = y * 2f; v[o + 5] = z * 2f;
    }

    private static void addPart(Buf b, Geo g, float tx, float ty, float tz,
                                float sx, float sy, float sz, float rotY, float[] cBot, float[] cTop) {
        int base = b.fn / 9;
        float cs = (float) Math.cos(rotY), sn = (float) Math.sin(rotY);
        float[] v = g.v;
        for (int i = 0; i < v.length; i += 6) {
            float lx = v[i], ly = v[i + 1], lz = v[i + 2];
            float px = lx * sx, py = ly * sy, pz = lz * sz;
            float nx = v[i + 3] / sx, ny = v[i + 4] / sy, nz = v[i + 5] / sz;
            float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (nl < 1e-6f) nl = 1f;
            nx /= nl; ny /= nl; nz /= nl;
            float rx = px * cs + pz * sn, rz = -px * sn + pz * cs;
            float rnx = nx * cs + nz * sn, rnz = -nx * sn + nz * cs;
            float t = ly + 0.5f;
            if (t < 0f) t = 0f;
            if (t > 1f) t = 1f;
            b.vert(tx + rx, ty + py, tz + rz, rnx, ny, rnz,
                    cBot[0] + (cTop[0] - cBot[0]) * t, cBot[1] + (cTop[1] - cBot[1]) * t, cBot[2] + (cTop[2] - cBot[2]) * t);
        }
        for (int k = 0; k < g.i.length; k++) b.idx(base + g.i[k]);
    }

    private MeshCol buildVegetation() {
        Buf b = new Buf();
        Geo gBox = boxGeo();
        Geo gCyl = cylGeo(10);
        Geo gSph = sphereGeo(5, 6);

        float[] bb = {0.12f, 0.30f, 0.11f};
        float[] bt = {0.20f, 0.42f, 0.15f};
        int bushTarget = region == 1 ? 150 : 80;
        int bushes = 0;
        for (int k = 0; k < 900 && bushes < bushTarget; k++) {
            float x = rnd(-112f, 112f), z = rnd(-112f, 112f);
            float ax = Math.abs(x);
            if (ax < 15f && z > -16f && z < 20f) continue;
            if (ax < 9f && z > -12f && z < 96f) continue;
            if (x * x + (z - 90f) * (z - 90f) < 121f) continue;
            if (rnd01() < 0.5f) continue;
            float y = heightAt(x, z);
            float R = 0.45f + rnd01() * 0.65f;
            addPart(b, gSph, x, y + R * 0.45f, z, R * 2f, R * 1.3f, R * 2f, 0f, bb, bt);
            bushes++;
        }

        int rockTarget = region == 2 ? 110 : 60;
        int rocks = 0;
        for (int k = 0; k < 500 && rocks < rockTarget; k++) {
            float x = rnd(-112f, 112f), z = rnd(-112f, 112f);
            float ax = Math.abs(x);
            if (ax < 12f && z > -14f && z < 20f) continue;
            if (ax < 5.5f && z > -12f && z < 96f) continue;
            if (x * x + (z - 90f) * (z - 90f) < 81f) continue;
            if (rnd01() < 0.45f) continue;
            float y = heightAt(x, z);
            float R = 0.5f + rnd01() * 1.1f;
            float gr = 0.38f + rnd01() * 0.14f;
            float[] cb = {gr * 0.9f, gr * 0.88f, gr * 0.82f};
            float[] ct = {gr, gr * 0.97f, gr * 0.9f};
            addPart(b, gSph, x, y + R * 0.35f, z, R * 2.2f, R * 1.1f, R * 1.8f, rnd01() * 6.28f, cb, ct);
            rocks++;
        }

        float[] pw = {0.86f, 0.86f, 0.84f}, pwt = {0.9f, 0.9f, 0.88f};
        float[] pr = {0.75f, 0.12f, 0.10f}, prt = {0.8f, 0.14f, 0.1f};
        for (float z = 2f; z < 86f; z += 12f) {
            for (int side = -1; side <= 1; side += 2) {
                float x = side * 4.6f;
                float y = heightAt(x, z);
                addPart(b, gBox, x, y + 0.42f, z, 0.14f, 0.84f, 0.14f, 0f, pw, pwt);
                addPart(b, gBox, x, y + 0.74f, z, 0.16f, 0.16f, 0.16f, 0f, pr, prt);
            }
        }

        float[] mb = {0.20f, 0.14f, 0.09f}, mt = {0.27f, 0.19f, 0.12f};
        for (int i = 0; i < mudN; i++) {
            float cx = mudBuf[1 + i * 3], cz = mudBuf[2 + i * 3], r = mudBuf[3 + i * 3];
            float y = heightAt(cx, cz);
            addPart(b, gCyl, cx, y + 0.04f, cz, r * 2f, 0.05f, r * 2f, 0f, mb, mt);
        }
        return new MeshCol(Arrays.copyOf(b.f, b.fn), Arrays.copyOf(b.ix, b.in));
    }

    // ---------------- tree assets ----------------

    private void loadTreeAssets() {
        try {
            AssetManager am = surface.getContext().getAssets();
            byte[] raw = readAll(am.open("tree.cbt"));
            ByteBuffer bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
            byte[] magic = new byte[4];
            bb.get(magic);
            int nv = bb.getInt(), ni = bb.getInt();
            tv = new float[nv * 8];
            for (int i = 0; i < nv; i++) {
                float x = bb.getShort() / 20000f, y = bb.getShort() / 20000f, z = bb.getShort() / 20000f;
                float nx = bb.get() / 127f, ny = bb.get() / 127f, nz = bb.get() / 127f;
                bb.get();
                float u = (bb.getShort() & 0xFFFF) / 65535f;
                float v = (bb.getShort() & 0xFFFF) / 65535f;
                int o = i * 8;
                tv[o] = x; tv[o + 1] = y; tv[o + 2] = z;
                tv[o + 3] = nx; tv[o + 4] = ny; tv[o + 5] = nz;
                tv[o + 6] = u; tv[o + 7] = v;
            }
            ti = new int[ni];
            for (int i = 0; i < ni; i++) ti[i] = bb.getShort() & 0xFFFF;
            Bitmap bm = BitmapFactory.decodeStream(am.open("tree_atlas.png"));
            int[] t = new int[1];
            GLES30.glGenTextures(1, t, 0);
            texTree = t[0];
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texTree);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bm, 0);
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D);
            bm.recycle();
            treeOk = true;
        } catch (Throwable t) { treeOk = false; }
    }

    private static final class Buf8 {
        float[] f = new float[8 * 8192];
        int fn = 0;
        int[] ix = new int[3 * 8192];
        int in = 0;
        void vert(float x, float y, float z, float nx, float ny, float nz, float u, float v) {
            if (fn + 8 > f.length) f = Arrays.copyOf(f, f.length * 2);
            f[fn++] = x; f[fn++] = y; f[fn++] = z;
            f[fn++] = nx; f[fn++] = ny; f[fn++] = nz;
            f[fn++] = u; f[fn++] = v;
        }
        void idx(int v) {
            if (in + 1 > ix.length) ix = Arrays.copyOf(ix, ix.length * 2);
            ix[in++] = v;
        }
    }

    private void rebuildForest() {
        if (!treeOk || tv == null) { forest = null; return; }
        Buf8 b = new Buf8();
        int target = region == 1 ? 55 : 75;
        int placed = 0;
        for (int k = 0; k < target * 8 && placed < target; k++) {
            float x = rnd(-112f, 112f), z = rnd(-112f, 112f);
            float ax = Math.abs(x);
            if (ax < 18f && z > -20f && z < 22f) continue;
            if (ax < 10.5f && z > -14f && z < 98f) continue;
            if (x * x + (z - 90f) * (z - 90f) < 169f) continue;
            if (inMud(x, z)) continue;
            float y = heightAt(x, z);
            float s = 6.5f + rnd01() * 4.5f;
            if (region == 2) s *= 0.9f;
            float rot = rnd01() * 6.28318f;
            float cs = (float) Math.cos(rot), sn = (float) Math.sin(rot);
            int base = b.fn / 8;
            for (int i = 0; i < tv.length; i += 8) {
                float px = tv[i] * s, py = tv[i + 1] * s, pz = tv[i + 2] * s;
                float nx = tv[i + 3], ny = tv[i + 4], nz = tv[i + 5];
                float rx = px * cs + pz * sn, rz = -px * sn + pz * cs;
                float rnx = nx * cs + nz * sn, rnz = -nx * sn + nz * cs;
                b.vert(x + rx, y + py - 0.15f, z + rz, rnx, ny, rnz, tv[i + 6], tv[i + 7]);
            }
            for (int v : ti) b.idx(base + v);
            placed++;
        }
        forest = new MeshUV(Arrays.copyOf(b.f, b.fn), Arrays.copyOf(b.ix, b.in));
    }

    // ---------------- assets ----------------

    private static byte[] readAll(InputStream is) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int r;
        while ((r = is.read(b)) > 0) bo.write(b, 0, r);
        is.close();
        return bo.toByteArray();
    }

    private static MeshCol loadCbt(AssetManager am, String name) throws IOException {
        byte[] raw = readAll(am.open(name));
        ByteBuffer bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        byte[] magic = new byte[4];
        bb.get(magic);
        int nv = bb.getInt(), nt = bb.getInt();
        FloatBuffer vb = ByteBuffer.allocateDirect(nv * 9 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        for (int i = 0; i < nv; i++) {
            float x = bb.getShort() / 2000f, y = bb.getShort() / 2000f, z = bb.getShort() / 2000f;
            float nx = bb.get() / 127f, ny = bb.get() / 127f, nz = bb.get() / 127f;
            bb.get();
            float cr = (bb.get() & 0xFF) / 255f, cg = (bb.get() & 0xFF) / 255f, cb = (bb.get() & 0xFF) / 255f;
            bb.get();
            vb.put(x).put(y).put(z).put(nx).put(ny).put(nz).put(cr).put(cg).put(cb);
        }
        vb.position(0);
        IntBuffer ib = ByteBuffer.allocateDirect(nt * 3 * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
        for (int i = 0; i < nt * 3; i++) ib.put(bb.getShort() & 0xFFFF);
        ib.position(0);
        return new MeshCol(vb, ib, nt * 3);
    }

    private static final class MeshCol {
        final int vao, count;
        MeshCol(float[] verts, int[] indices) {
            FloatBuffer fb = ByteBuffer.allocateDirect(verts.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
            fb.put(verts).position(0);
            IntBuffer ib = ByteBuffer.allocateDirect(indices.length * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
            ib.put(indices).position(0);
            this.vao = makeVao(fb, ib);
            this.count = indices.length;
        }
        MeshCol(FloatBuffer vb, IntBuffer ib, int count) { this.vao = makeVao(vb, ib); this.count = count; }
        private static int makeVao(FloatBuffer vb, IntBuffer ib) {
            int[] t = new int[1];
            GLES30.glGenVertexArrays(1, t, 0);
            int vao = t[0];
            GLES30.glBindVertexArray(vao);
            GLES30.glGenBuffers(1, t, 0);
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, t[0]);
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vb.capacity() * 4, vb, GLES30.GL_STATIC_DRAW);
            GLES30.glGenBuffers(1, t, 0);
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, t[0]);
            GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, ib.capacity() * 4, ib, GLES30.GL_STATIC_DRAW);
            GLES30.glEnableVertexAttribArray(0);
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 36, 0);
            GLES30.glEnableVertexAttribArray(1);
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 36, 12);
            GLES30.glEnableVertexAttribArray(2);
            GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, 36, 24);
            GLES30.glBindVertexArray(0);
            return vao;
        }
        void draw() {
            GLES30.glBindVertexArray(vao);
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, count, GLES30.GL_UNSIGNED_INT, 0);
        }
    }

    private static final class MeshUV {
        final int vao, count;
        MeshUV(float[] verts, int nf, int[] indices, int ni) {
            FloatBuffer fb = ByteBuffer.allocateDirect(nf * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
            fb.put(verts, 0, nf).position(0);
            IntBuffer ib = ByteBuffer.allocateDirect(ni * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
            ib.put(indices, 0, ni).position(0);
            int[] t = new int[1];
            GLES30.glGenVertexArrays(1, t, 0);
            vao = t[0];
            GLES30.glBindVertexArray(vao);
            GLES30.glGenBuffers(1, t, 0);
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, t[0]);
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, nf * 4, fb, GLES30.GL_STATIC_DRAW);
            GLES30.glGenBuffers(1, t, 0);
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, t[0]);
            GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, ni * 4, ib, GLES30.GL_STATIC_DRAW);
            GLES30.glEnableVertexAttribArray(0);
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 32, 0);
            GLES30.glEnableVertexAttribArray(1);
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 32, 12);
            GLES30.glEnableVertexAttribArray(2);
            GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, 32, 24);
            GLES30.glBindVertexArray(0);
            count = ni;
        }
        void draw() {
            GLES30.glBindVertexArray(vao);
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, count, GLES30.GL_UNSIGNED_INT, 0);
        }
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        GLES30.glViewport(0, 0, width, height);
        float aspect = height > 0 ? (float) width / (float) height : 1.0f;
        Matrix.perspectiveM(proj, 0, 55.0f, aspect, 0.2f, 420.0f);
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        if (reloadRequested) doReload();
        long now = System.nanoTime();
        float dt = (now - lastNanos) / 1.0e9f;
        lastNanos = now;
        if (dt <= 0.0f || dt > 0.25f) dt = 0.016f;

        if (!surface.paused) {
            float throttle = surface.gas ? 1.0f : (surface.reverse ? -1.0f : 0.0f);
            float brake = surface.brake ? 1.0f : 0.0f;
            float steer = (surface.left ? 1.0f : 0.0f) - (surface.right ? 1.0f : 0.0f);
            Native.step(dt, throttle, brake, steer, 0.0f);
        }
        Native.truckPose(pose);

        float px = pose[0], py = pose[1], pz = pose[2];
        float fx = pose[3], fz = pose[5];
        float cy = (float) Math.cos(camYaw), sy = (float) Math.sin(camYaw);
        float dx = fx * cy - fz * sy, dz = fx * sy + fz * cy;
        float len = (float) Math.hypot(dx, dz);
        if (len < 1e-4f) { dx = 0.0f; dz = 1.0f; len = 1.0f; }
        dx /= len; dz /= len;

        float eyeX, eyeY, eyeZ, tx, ty, tz;
        boolean snap = false;
        if (camMode == 2) {
            eyeX = px + fx * 1.1f; eyeY = py + 1.15f; eyeZ = pz + fz * 1.1f;
            tx = px + fx * 16.0f; ty = py + 1.15f; tz = pz + fz * 16.0f;
            snap = true;
        } else if (camMode == 3) {
            eyeX = px; eyeY = py + 26.0f; eyeZ = pz - 9.0f;
            tx = px; ty = py; tz = pz;
            snap = true;
        } else {
            float dist = camMode == 0 ? 10.5f : 7.0f;
            float hgt = camMode == 0 ? 4.6f : 3.1f;
            eyeX = px - dx * dist; eyeY = py + hgt; eyeZ = pz - dz * dist;
            tx = px + dx * 2.0f; ty = py + 1.2f; tz = pz + dz * 2.0f;
        }
        if (snap || lastMode != camMode) { camX = eyeX; camY = eyeY; camZ = eyeZ; lastMode = camMode; }
        float k = 1.0f - (float) Math.exp(-6.0f * dt);
        camX += (eyeX - camX) * k;
        camY += (eyeY - camY) * k;
        camZ += (eyeZ - camZ) * k;

        Matrix.setLookAtM(view, 0, camX, camY, camZ, tx, ty, tz, 0.0f, 1.0f, 0.0f);
        Matrix.multiplyMM(projView, 0, proj, 0, view, 0);
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT | GLES30.GL_DEPTH_BUFFER_BIT);

        {
            float vx = tx - camX, vy = ty - camY, vz = tz - camZ;
            float vl = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
            if (vl < 1e-5f) vl = 1f;
            float pitch = (float) Math.asin(Math.max(-1f, Math.min(1f, vy / vl)));
            float uvH = (float) (Math.tan(pitch) / 0.5206) * 0.5f + 0.5f;
            GLES30.glDisable(GLES30.GL_DEPTH_TEST);
            GLES30.glDepthMask(false);
            GLES30.glUseProgram(progSky);
            GLES30.glUniform1f(uSkyHorizon, uvH);
            GLES30.glBindVertexArray(0);
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3);
            GLES30.glDepthMask(true);
            GLES30.glEnable(GLES30.GL_DEPTH_TEST);
        }

        Matrix.setIdentityM(model, 0);
        GLES30.glUseProgram(prog2);
        GLES30.glUniformMatrix4fv(u2ProjView, 1, false, projView, 0);
        GLES30.glUniform3f(u2CamPos, camX, camY, camZ);
        GLES30.glUniform3f(u2LightDir, -0.45f, -0.8f, -0.3f);
        GLES30.glUniform3f(u2FogColor, FOG[0], FOG[1], FOG[2]);
        GLES30.glUniformMatrix4fv(u2Model, 1, false, model, 0);
        terrain.draw();
        veg.draw();

        if (treeOk && forest != null) {
            GLES30.glUseProgram(progTex);
            GLES30.glUniformMatrix4fv(uTProjView, 1, false, projView, 0);
            GLES30.glUniformMatrix4fv(uTModel, 1, false, model, 0);
            GLES30.glUniform3f(uTCamPos, camX, camY, camZ);
            GLES30.glUniform3f(uTLightDir, -0.45f, -0.8f, -0.3f);
            GLES30.glUniform3f(uTFogColor, FOG[0], FOG[1], FOG[2]);
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texTree);
            GLES30.glUniform1i(uTtex, 0);
            GLES30.glDisable(GLES30.GL_CULL_FACE);
            forest.draw();
            GLES30.glEnable(GLES30.GL_CULL_FACE);
            GLES30.glUseProgram(prog2);
        }

        if (truckOk) {
            wheelSpin += pose[6] / 0.36f * dt;
            GLES30.glDisable(GLES30.GL_CULL_FACE);
            buildModel(pose[0], pose[1], pose[2], pose[7], pose[8], pose[9], pose[10], 1f, 1f, 1f, model);
            GLES30.glUniformMatrix4fv(u2Model, 1, false, model, 0);
            truckBody.draw();
            float steerDeg = (float) Math.toDegrees(pose[11]);
            float spinDeg = (float) Math.toDegrees(-wheelSpin);
            for (int wi = 0; wi < 4; wi++) {
                Matrix.setIdentityM(wheelTmp, 0);
                Matrix.translateM(wheelTmp, 0, HUBS[wi][0], HUBS[wi][1], HUBS[wi][2]);
                if (wi < 2) Matrix.rotateM(wheelTmp, 0, steerDeg, 0f, 1f, 0f);
                Matrix.rotateM(wheelTmp, 0, spinDeg, 1f, 0f, 0f);
                Matrix.multiplyMM(wheelModel, 0, model, 0, wheelTmp, 0);
                GLES30.glUniformMatrix4fv(u2Model, 1, false, wheelModel, 0);
                truckWheel.draw();
            }
            GLES30.glEnable(GLES30.GL_CULL_FACE);
        }

        GLES30.glUseProgram(prog);
        GLES30.glUniformMatrix4fv(uProjView, 1, false, projView, 0);
        GLES30.glUniform3f(uCamPos, camX, camY, camZ);
        GLES30.glUniform3f(uLightDir, -0.45f, -0.8f, -0.3f);
        GLES30.glUniform3f(uFogColor, FOG[0], FOG[1], FOG[2]);
        int n = Native.fillObjects(objBuf);
        for (int i = 0; i < n; i++) {
            int o = i * 14;
            buildModel(objBuf[o], objBuf[o + 1], objBuf[o + 2], objBuf[o + 3], objBuf[o + 4], objBuf[o + 5], objBuf[o + 6],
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
        m[0] = (1.0f - (yy + zz)) * sx; m[1] = (xy + wz) * sx; m[2] = (xz - wy) * sx; m[3] = 0.0f;
        m[4] = (xy - wz) * sy; m[5] = (1.0f - (xx + zz)) * sy; m[6] = (yz + wx) * sy; m[7] = 0.0f;
        m[8] = (xz + wy) * sz; m[9] = (yz - wx) * sz; m[10] = (1.0f - (xx + yy)) * sz; m[11] = 0.0f;
        m[12] = px; m[13] = py; m[14] = pz; m[15] = 1.0f;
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
