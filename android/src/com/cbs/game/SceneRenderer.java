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
            " vec3 c=uColor*(vec3(0.75,0.66,0.52)*diff+mix(vec3(0.30,0.26,0.22),vec3(0.44,0.52,0.66),n.y*0.5+0.5)); c=mix(vec3(dot(c,vec3(0.33))),c,1.2); float d=distance(vWorld,uCamPos);" +
            " c=mix(c,uFogColor,clamp((d-90.0)/520.0,0.0,0.85)); outColor=vec4(c,1.0); }\n";
    private static final String VS2 =
            "#version 300 es\n" +
            "layout(location=0) in vec3 aPos;\nlayout(location=1) in vec3 aNrm;\nlayout(location=2) in vec3 aCol;\n" +
            "uniform mat4 uProjView;\nuniform mat4 uModel;\n" +
            "out vec3 vNrm; out vec3 vWorld; out vec3 vCol;\n" +
            "void main(){ vec4 wp=uModel*vec4(aPos,1.0); vWorld=wp.xyz; vNrm=mat3(uModel)*aNrm; vCol=aCol; gl_Position=uProjView*wp; }\n";
    private static final String FS2 =
            "#version 300 es\nprecision highp float;\n" +
            "in vec3 vNrm; in vec3 vWorld; in vec3 vCol;\n" +
            "uniform vec3 uCamPos; uniform vec3 uLightDir; uniform vec3 uFogColor;\n" +
            "out vec4 outColor;\n" +
            "uniform float uGround; uniform mediump sampler2DArray uAlb; uniform mediump sampler2DArray uNrm; uniform sampler2D uMap; uniform vec3 uStart; uniform sampler2D uRoad; uniform vec2 uOrigin; float h2(vec2 p){ return fract(sin(dot(p,vec2(12.9898,78.233)))*43758.5453); } float ns(vec2 p){ vec2 i=floor(p), f=fract(p); f=f*f*(3.0-2.0*f); return mix(mix(h2(i),h2(i+vec2(1,0)),f.x), mix(h2(i+vec2(0,1)),h2(i+vec2(1,1)),f.x), f.y); } float fbm(vec2 p){ return ns(p)*0.55+ns(p*2.03+7.1)*0.3+ns(p*4.11+3.7)*0.15; } float roadD(vec2 p){ vec2 q=abs(p-vec2(0.0,15.0))-vec2(40.0,45.0); float d=abs(length(max(q,0.0))+min(max(q.x,q.y),0.0)-30.0); vec2 gr=abs(p-floor(p/800.0+0.5)*800.0); d=min(d,min(gr.x,gr.y)); if(abs(p.y)<480.0) d=min(d,abs(p.x)); if(abs(p.x)<480.0) d=min(d,abs(p.y)); return d; } float ln(float d, float hw){ float w=fwidth(d)+0.001; return 1.0-smoothstep(hw-w,hw+w,d); } vec3 ground(vec3 w, float up, vec3 base){ vec2 p=w.xz; float fade=1.0-smoothstep(0.03,0.35,length(fwidth(p))); float a=fbm(p*0.06), b=mix(0.5,fbm(p*1.7),fade); vec4 m=texture(uRoad,(p-uOrigin)/1000.0); float d=m.r*31.9; bool tx=uStart.z>0.5; vec3 gr=tx?mix(texture(uAlb,vec3(p/6.0,0.0)).rgb,texture(uAlb,vec3(p/47.0,0.0)).rgb,0.4):mix(vec3(0.16,0.30,0.08),vec3(0.36,0.47,0.14),a); vec3 lit=tx?texture(uAlb,vec3(p/7.0,1.0)).rgb:vec3(0.22,0.24,0.10); vec3 sand=tx?texture(uAlb,vec3(p/8.0,2.0)).rgb:vec3(0.76,0.62,0.36); vec3 rock=tx?texture(uAlb,vec3(vec2(p.x+p.y,w.y*2.0)/11.0,3.0)).rgb:vec3(0.45,0.42,0.38); vec3 snow=tx?texture(uAlb,vec3(p/9.0,4.0)).rgb:vec3(0.92,0.94,0.97); vec3 g=mix(lit,gr,max(1.0-smoothstep(0.39,0.45,m.a),smoothstep(0.45,0.65,a))); g=mix(g,g*vec3(1.8,0.95,0.4),smoothstep(0.57,0.63,m.a)); g=mix(g,sand,smoothstep(0.58,0.64,m.b)); g=mix(g,snow,1.0-smoothstep(0.34,0.40,m.b)); g=mix(g,sand*vec3(0.7,0.65,0.55),1.0-smoothstep(-0.8,0.1,w.y)); g=mix(g,rock,max(1.0-smoothstep(0.74,0.90,up),smoothstep(34.0,48.0,w.y+8.0*a))); g=mix(g,snow,smoothstep(62.0,74.0,w.y+10.0*a)); g*=0.82+0.36*b; g=mix(g,vec3(0.47,0.42,0.33)*(0.6+0.8*b),ln(d,5.4)); vec3 ro=vec3(0.15,0.15,0.17)*(0.8+0.4*b); ro=mix(ro,vec3(0.90),ln(abs(d-3.5),0.12)); ro=mix(ro,vec3(0.95,0.72,0.10),ln(d,0.15)*step(0.5,m.g)); return mix(g,ro,ln(d,4.2)); } void main(){ vec3 n=normalize(vNrm); float diff=max(dot(n,normalize(-uLightDir)),0.0); float sky=clamp(n.y,0.0,1.0);" +
            " vec3 al=uGround>0.5?ground(vWorld,n.y,vCol):(uGround<-0.5?mix(vCol,vec3(0.62,0.74,0.86),0.15+0.6*ns(vWorld.xz*0.06)*ns(vWorld.xz*0.5)):vCol); vec3 c=al*(vec3(0.75,0.66,0.52)*diff+mix(vec3(0.30,0.26,0.22),vec3(0.44,0.52,0.66),n.y*0.5+0.5)); c=mix(vec3(dot(c,vec3(0.33))),c,1.2); float d=distance(vWorld,uCamPos);" +
            " c=mix(c,uFogColor,clamp((d-90.0)/520.0,0.0,0.85)); outColor=vec4(c,1.0); }\n";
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
            "void main(){ vec4 t=texture(uTex,vUV); if(t.a<0.22) discard; vec3 n=normalize(vNrm); if(!gl_FrontFacing) n=-n;" +
            " float diff=max(dot(n,normalize(-uLightDir)),0.0); float sky=clamp(abs(n.y),0.0,1.0);" +
            " vec3 c=t.rgb*(0.45+0.6*diff)+t.rgb*0.12*sky; float d=distance(vWorld,uCamPos);" +
            " c=mix(c,uFogColor,clamp((d-90.0)/520.0,0.0,0.8)); outColor=vec4(c,1.0); }\n";
    private static final String VS_SKY =
            "#version 300 es\nout vec2 vUv;\n" +
            "void main(){ vec2 p=vec2(float((gl_VertexID<<1)&2),float(gl_VertexID&2)); vUv=p; gl_Position=vec4(p*2.0-1.0,0.0,1.0); }\n";
    private static final String FS_SKY =
            "#version 300 es\nprecision mediump float;\nin vec2 vUv;\nuniform float uHorizon;\nout vec4 outColor;\n" +
            "void main(){ vec3 top=vec3(0.32,0.55,0.88); vec3 hor=vec3(0.74,0.82,0.90);" +
            " float t=clamp((vUv.y-uHorizon)/max(0.05,1.0-uHorizon),0.0,1.0); vec3 c=mix(hor,top,pow(t,0.8));" +
            " float below=clamp((uHorizon-vUv.y)*3.0,0.0,1.0); c=mix(c,vec3(0.55,0.63,0.62),below); outColor=vec4(c,1.0); }\n";

    private static final float[] FOG = {0.74f, 0.82f, 0.90f};
    private static final float[][] HUBS = {
            {0.82f, -0.44f, 1.451f}, {-0.82f, -0.44f, 1.451f},
            {0.82f, -0.44f, -1.501f}, {-0.82f, -0.44f, -1.501f}
    };

    private final GameSurface surface;
    private final float savedMoney;
    public volatile boolean ready = false;
    public volatile float camYaw = 0.0f;
    public volatile int camMode = 0;
    public volatile boolean freeCam = false;
    public volatile float camPitch = 0.0f;

    private int prog, uProjView, uModel, uColor, uCamPos, uLightDir, uFogColor;
    private int prog2, u2ProjView, u2Model, u2CamPos, u2LightDir, u2FogColor;
    private int progSky, uSkyHorizon;
    private int progTex, uTProjView, uTModel, uTtex, uTCamPos, uTLightDir, uTFogColor, texTree;
    private Mesh cube, cyl;
    private MeshCol terrain, veg, truckBody, truckWheel, sofa, washer, pane;
    private MeshUV forest;
    private boolean truckOk = false, treeOk = false;
    private float[] tv;
    private int[] ti;
    private float[] mudBuf = new float[1 + 12 * 3];
    private int mudN = 0;
    private int region = 0;
    private volatile boolean reloadRequested = false;
    private float wheelSpin = 0f;
    private MeshCol mapMesh;
    private float[] mapHeights;
    private boolean mapOn = false;
    private final float[] vegBuf = new float[1 + 600 * 3];

    private final float[] proj = new float[16];
    private final float[] view = new float[16];
    private final float[] projView = new float[16];
    private final float[] model = new float[16];
    private final float[] wheelModel = new float[16];
    private final float[] wheelTmp = new float[16];
    private final float[] pose = new float[12];
    private final float[] forkPose = new float[5];
    private final float[] objBuf = new float[14 * 1024];
    private final float[] info = new float[6];
    private float[] heights;
    private int tnx, tnz;
    private float tcell, tox, toz;

    private long lastNanos = 0L;
    private float camX = 0f, camY = 8f, camZ = -14f;
    private int lastMode = -1;
    private float freeX = 0f, freeY = 0f, freeZ = 0f;
    private boolean freeInit = false; // freeCam
    private long rng = 88172645463325252L;

    public SceneRenderer(GameSurface surface, float savedMoney) {
        this.surface = surface;
        this.savedMoney = savedMoney;
    }

    public void cycleCamera() { camMode = (camMode + 1) % 5; }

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
        Native.setMoney(surface.getContext().getSharedPreferences("cbs", 0).getFloat("money" + (surface.slot == 0 ? "" : "" + surface.slot), 0f));
        loadMap(surface.getContext().getAssets());
        if (mapOn) Native.setMapHeights(mapHeights);
        rebuildWorld();

        try {
            AssetManager am = surface.getContext().getAssets();
            truckBody = loadCbt(am, "truck_body.cbt");
            truckWheel = loadCbt(am, "truck_wheel.cbt");
            truckOk = true;
            try { sofa = loadCbt(am, "cargo_furniture.cbt"); washer = loadCbt(am, "cargo_appliance.cbt"); pane = loadCbt(am, "cargo_glass.cbt"); } catch (Throwable t) {}
        } catch (Throwable t) { truckOk = false; }
        loadTreeAssets();
        detail = null;
        loadTerrain();
        rebuildForest();

        ready = true;
        lastNanos = System.nanoTime();
    }

    private float editTimer;
    private boolean editDirty;

    private static void freeMesh(int vao) {
        int[] b = new int[2];
        GLES30.glBindVertexArray(vao);
        GLES30.glGetVertexAttribiv(0, GLES30.GL_VERTEX_ATTRIB_ARRAY_BUFFER_BINDING, b, 0);
        GLES30.glGetIntegerv(GLES30.GL_ELEMENT_ARRAY_BUFFER_BINDING, b, 1);
        GLES30.glBindVertexArray(0);
        GLES30.glDeleteBuffers(2, b, 0);
        GLES30.glDeleteVertexArrays(1, new int[] {vao}, 0);
    }

    private void streamTo(float x, float z) {
        float[] o = {tox, toz};
        Native.stream(x, z, o);
        if (o[0] == tox && o[1] == toz) return;
        tox = o[0];
        toz = o[1];
        Native.terrainHeights(heights);
        rebuildGround();
        Native.vegInfo(vegBuf);
        refreshScenery();
        loadTerrain();
    }

    private MeshCol detail, town;
    private long detailAt;
    private Thread roadJob;
    private byte[] roadData;
    private float jobX, jobZ;
    private float detailX, detailZ;

    // grass tufts and stones around the camera, rebuilt every 12 m
    private void drawDetail(float cx, float cz) {
        if (detail == null || (System.currentTimeMillis() - detailAt > 2000 && (Math.abs(cx - detailX) > 12f || Math.abs(cz - detailZ) > 12f))) {
            detailAt = System.currentTimeMillis();
            detailX = cx;
            detailZ = cz;
            if (detail != null) freeMesh(detail.vao);
            Buf b = new Buf();
            float step = 1.7f, reach = surface.quality > 1 ? 48f : 32f;
            for (int i = (int) ((cx - reach) / step); i <= (int) ((cx + reach) / step); i++) {
                for (int j = (int) ((cz - reach) / step); j <= (int) ((cz + reach) / step); j++) {
                    int n = i * 73856093 ^ j * 19349663;
                    n = (n ^ (n >>> 13)) * 1274126177;
                    float r1 = (n >>> 8 & 1023) / 1023f, r2 = (n >>> 18 & 1023) / 1023f, r3 = (n & 255) / 255f;
                    float x = (i + r1) * step, z = (j + r2) * step;
                    if (roadD(x, z) < 5.5f) continue;
                    float y = heightAt(x, z) - 0.04f;
                    if (y < -0.9f) continue;
                    if (r3 < 0.025f) {
                        float s = 0.3f + r1 * r2;
                        for (int k = 0; k < 5; k++) {
                            float a = k * 1.2566f + r1 * 6f, a2 = a + 1.2566f, g = 0.34f + 0.05f * k;
                            tri(b, x + s * (float) Math.cos(a), y, z + s * (float) Math.sin(a),
                                    x + s * (float) Math.cos(a2), y, z + s * (float) Math.sin(a2), x + r2 * 0.2f, y + s * 0.8f, z, g, g, g * 0.95f, 1.2f);
                        }
                        continue;
                    }
                    float cr = x > 1500f ? 0.55f : x < -1500f ? 0.5f : z < -1500f ? 0.55f : 0.17f;
                    float cg = x > 1500f ? 0.45f : x < -1500f ? 0.3f : z < -1500f ? 0.6f : 0.33f;
                    float cbl = z < -1500f ? 0.55f : 0.08f;
                    float tall = 0.2f + 0.35f * r3;
                    for (int k = 0; k < 4; k++) {
                        float a = k * 1.6f + r1 * 6f, ox = 0.22f * (float) Math.cos(a), oz = 0.22f * (float) Math.sin(a);
                        tri(b, x + ox - 0.05f, y, z + oz, x + ox + 0.05f, y, z + oz + 0.03f, x + ox * 1.8f, y + tall, z + oz * 1.8f, cr, cg, cbl, 1.7f);
                    }
                }
            }
            detail = new MeshCol(Arrays.copyOf(b.f, b.fn), Arrays.copyOf(b.ix, b.in));
        }
        GLES30.glDisable(GLES30.GL_CULL_FACE);
        detail.draw();
        GLES30.glEnable(GLES30.GL_CULL_FACE);
    }

    private static void tri(Buf b, float ax, float ay, float az, float bx, float by, float bz,
                            float tx, float ty, float tz, float r, float g, float bl, float tip) {
        int base = b.fn / 9;
        b.vert(ax, ay, az, 0, 1, 0, r, g, bl);
        b.vert(bx, by, bz, 0, 1, 0, r, g, bl);
        b.vert(tx, ty, tz, 0, 1, 0, r * tip, g * tip, bl * tip);
        b.idx(base);
        b.idx(base + 1);
        b.idx(base + 2);
    }

    private int roadTex;
    private float roadOx = 1e9f, roadOz;
    private MeshCol water;

    // road and biome texture plus the water surface for the loaded ground
    private MeshCol bikeBody, bikeWheel;
    private final Scenery scenery = new Scenery();
    private float camHeading;
    private Bike bike = new Bike();

    private void drawBike() {
        Bike bike = surface.bikeSim;
        if (!bike.riding || bikeBody == null) return;
        GLES30.glDisable(GLES30.GL_CULL_FACE);
        Matrix.setIdentityM(model, 0);
        Matrix.translateM(model, 0, bike.x, bike.y, bike.z);
        Matrix.rotateM(model, 0, (float) Math.toDegrees(bike.heading), 0, 1, 0);
        Matrix.rotateM(model, 0, (float) Math.toDegrees(-bike.lean), 0, 0, 1);
        Matrix.rotateM(model, 0, (float) Math.toDegrees(-bike.pitch), 1, 0, 0);
        GLES30.glUniformMatrix4fv(u2Model, 1, false, model, 0);
        bikeBody.draw();
        for (float wz = -0.72f; wz < 1f; wz += 1.44f) {
            float[] w = model.clone();
            Matrix.translateM(w, 0, 0f, 0.325f, wz);
            Matrix.rotateM(w, 0, (float) Math.toDegrees(bike.spin), 1, 0, 0);
            GLES30.glUniformMatrix4fv(u2Model, 1, false, w, 0);
            bikeWheel.draw();
        }
        Matrix.setIdentityM(model, 0);
        GLES30.glUniformMatrix4fv(u2Model, 1, false, model, 0);
        GLES30.glEnable(GLES30.GL_CULL_FACE);
    }

    private void updateRoads() {
        if (!GLES30.glIsTexture(roadTex)) {
            int[] id = new int[1];
            GLES30.glGenTextures(1, id, 0);
            roadTex = id[0];
            roadOx = 1e9f;
            water = null;
            town = null;
            roadJob = null;
        }
        if (roadJob == null && (roadOx != tox || roadOz != toz)) {
            final float ox = tox, oz = toz;
            final byte[] data = new byte[512 * 512 * 4];
            jobX = ox;
            jobZ = oz;
            roadData = data;
            roadJob = new Thread(new Runnable() {
                @Override public void run() { Native.roadMap(ox, oz, data); }
            });
            roadJob.start();
            if (roadOx > 1e8f) {
                try { roadJob.join(); } catch (InterruptedException e) { return; }
            }
        }
        if (roadJob == null || roadJob.isAlive()) return;
        roadJob = null;
        roadOx = jobX;
        roadOz = jobZ;
        java.nio.ByteBuffer px = java.nio.ByteBuffer.allocateDirect(roadData.length);
        px.put(roadData);
        px.position(0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, roadTex);
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 512, 512, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, px);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
        if (water != null) freeMesh(water.vao);
        if (town != null) freeMesh(town.vao);
        town = null;
        Buf b = new Buf();
        float x0 = roadOx, z0 = roadOz, x1 = roadOx + 1000f, z1 = roadOz + 1000f;
        tri(b, x0, -1.1f, z0, x1, -1.1f, z0, x1, -1.1f, z1, 0.10f, 0.33f, 0.38f, 1f);
        tri(b, x0, -1.1f, z0, x1, -1.1f, z1, x0, -1.1f, z1, 0.10f, 0.33f, 0.38f, 1f);
        water = new MeshCol(Arrays.copyOf(b.f, b.fn), Arrays.copyOf(b.ix, b.in));
        Buf t = new Buf();
        for (float[] q : Extras.PLACES) {
            if (Math.abs(q[0] - x0 - 500f) > 500f || Math.abs(q[1] - z0 - 500f) > 500f) continue;
            for (int k = 0; k < 14; k++) {
                float x = q[0] + (k % 7 - 3) * 17f, z = q[1] + (k < 7 ? 26f : -26f);
                if (Native.netDist(x, z) < 12f) continue;
                float y = heightAt(x, z) - 0.6f, w = 4f + k % 3, h = 4f + (k * 7) % 6;
                float[][] c = {{x - w, z - 4f}, {x + w, z - 4f}, {x + w, z + 4f}, {x - w, z + 4f}};
                for (int s = 0; s < 4; s++) {
                    float[] a = c[s], n = c[(s + 1) % 4];
                    float g = 0.72f + 0.09f * s, tone = k % 2 == 0 ? 0.85f : 0.6f;
                    tri(t, a[0], y, a[1], n[0], y, n[1], n[0], y + h, n[1], g * 0.80f, g * (0.52f + tone * 0.22f), g * 0.46f, 1f);
                    tri(t, a[0], y, a[1], n[0], y + h, n[1], a[0], y + h, a[1], g * 0.80f, g * (0.52f + tone * 0.22f), g * 0.46f, 1f);
                    tri(t, a[0], y + h, a[1], n[0], y + h, n[1], x, y + h + 2.8f, z, g * 0.7f, g * 0.2f, g * 0.14f, 1f);
                }
            }
        }
        if (t.in > 0) town = new MeshCol(Arrays.copyOf(t.f, t.fn), Arrays.copyOf(t.ix, t.in));
    }

    private void drawTerrain() {
        updateRoads();
        int[] pr = new int[1];
        GLES30.glGetIntegerv(GLES30.GL_CURRENT_PROGRAM, pr, 0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE5);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, roadTex);
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pr[0], "uRoad"), 5);
        GLES30.glUniform2f(GLES30.glGetUniformLocation(pr[0], "uOrigin"), roadOx, roadOz);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        bindWorld();
        GLES30.glBindVertexArray(terrain.vao);
        float[] c = new float[4], p = new float[4];
        float size = 25 * tcell;
        for (int q = 0; q < 100; q++) {
            float x0 = tox + q / 10 * size, z0 = toz + q % 10 * size;
            int outside = 63;
            for (int k = 0; k < 8 && outside != 0; k++) {
                p[0] = x0 + (k & 1) * size;
                p[1] = (k & 2) == 0 ? -4f : 40f;
                p[2] = z0 + (k >> 2) * size;
                p[3] = 1f;
                Matrix.multiplyMV(c, 0, projView, 0, p, 0);
                outside &= (c[0] < -c[3] ? 1 : 0) | (c[0] > c[3] ? 2 : 0) | (c[1] < -c[3] ? 4 : 0)
                        | (c[1] > c[3] ? 8 : 0) | (c[2] < -c[3] ? 16 : 0) | (c[2] > c[3] ? 32 : 0);
            }
            if (outside == 0) GLES30.glDrawElements(GLES30.GL_TRIANGLES, 3750, GLES30.GL_UNSIGNED_INT, q * 3750 * 4);
        }
        GLES30.glBindVertexArray(0);
        int flat = GLES30.glGetUniformLocation(pr[0], "uGround");
        GLES30.glUniform1f(flat, -1f);
        GLES30.glDisable(GLES30.GL_CULL_FACE);
        water.draw();
        GLES30.glUniform1f(flat, 0f);
        if (town != null) town.draw();
        GLES30.glEnable(GLES30.GL_CULL_FACE);
        GLES30.glUniform1f(flat, 1f);
    }

    private void rebuildGround() {
        freeMesh(terrain.vao);
        terrain = buildTerrainCol();
    }

    private void refreshScenery() {
        freeMesh(veg.vao);
        veg = buildVegetation();
        if (forest != null) freeMesh(forest.vao);
        forest = null;
        rebuildForest();
    }

    private void editTerrain(float cx, float cz, int mode) {
        float target = heightAt(cx, cz);
        for (int i = 0; i < heights.length; i++) {
            float dx = tox + (i / tnz) * tcell - cx, dz = toz + (i % tnz) * tcell - cz;
            float k = 1f - (float) Math.sqrt(dx * dx + dz * dz) / 9f;
            if (k <= 0f) continue;
            float h = mode == 1 ? heights[i] + 0.3f * k : mode == 2 ? heights[i] - 0.3f * k
                    : heights[i] + (target - heights[i]) * Math.min(1f, 2f * k) * 0.35f;
            heights[i] = Math.max(-3f, Math.min(35f, h));
        }
        Native.setMapHeights(heights);
        rebuildGround();
        editDirty = true;
    }

    private java.io.File terrainFile() {
        return new java.io.File(surface.getContext().getFilesDir(), (tox == -500f && toz == -500f ? "gen_" : "gen3_" + (int) tox + "_" + (int) toz + "_") + surface.slot + "_" + region + ".bin");
    }

    private void saveTerrain() {
        try {
            java.io.File f = terrainFile(), tmp = new java.io.File(f.getPath() + ".tmp");
            java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(heights.length * 4);
            b.asFloatBuffer().put(heights);
            java.io.FileOutputStream o = new java.io.FileOutputStream(tmp);
            try { o.write(b.array()); o.getFD().sync(); } finally { o.close(); }
            if (!tmp.renameTo(f)) android.util.Log.w("cbs", "terrain not saved");
        } catch (java.io.IOException e) { android.util.Log.w("cbs", e); }
    }

    private void loadTerrain() {
        java.io.File f = terrainFile();
        if (f.length() != heights.length * 4L) return;
        try {
            byte[] d = new byte[heights.length * 4];
            java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(f));
            try { in.readFully(d); } finally { in.close(); }
            java.nio.ByteBuffer.wrap(d).asFloatBuffer().get(heights);
            Native.setMapHeights(heights);
            rebuildGround();
            freeMesh(veg.vao);
            veg = buildVegetation();
        } catch (java.io.IOException e) { android.util.Log.w("cbs", e); }
    }

    private final int[] worldTex = new int[3];
    private float worldX, worldY;
    private boolean worldOk;

    private void loadWorldMap() {
        worldOk = false;
        try {
            android.content.res.AssetManager assets = surface.getContext().getAssets();
            byte[] w = readAll(assets.open("world.bin"));
            Native.setWorld(w);
            java.nio.ByteBuffer head = java.nio.ByteBuffer.wrap(w).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            worldX = head.getFloat(0);
            worldY = head.getFloat(4);
            GLES30.glGenTextures(3, worldTex, 0);
            for (int t = 0; t < 2; t++) {
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D_ARRAY, worldTex[t]);
                GLES30.glTexStorage3D(GLES30.GL_TEXTURE_2D_ARRAY, 9, GLES30.GL_RGBA8, 256, 256, 5);
                for (int i = 0; i < 5; i++) {
                    Bitmap bm = BitmapFactory.decodeStream(assets.open((t == 0 ? "alb" : "nrm") + i + ".jpg")).copy(Bitmap.Config.ARGB_8888, false);
                    java.nio.ByteBuffer px = java.nio.ByteBuffer.allocateDirect(256 * 256 * 4);
                    bm.copyPixelsToBuffer(px);
                    px.position(0);
                    GLES30.glTexSubImage3D(GLES30.GL_TEXTURE_2D_ARRAY, 0, 0, 0, i, 256, 256, 1, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, px);
                }
                GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D_ARRAY);
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D_ARRAY, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR);
            }
            java.nio.ByteBuffer cells = java.nio.ByteBuffer.allocateDirect(768 * 768 * 4);
            cells.put(w, 12, 768 * 768 * 4);
            cells.position(0);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, worldTex[2]);
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 768, 768, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, cells);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST);
            worldOk = true;
        } catch (java.io.IOException e) {
            android.util.Log.i("cbs", "no world map");
        }
    }

    private void bindWorld() {
        int[] program = new int[1];
        GLES30.glGetIntegerv(GLES30.GL_CURRENT_PROGRAM, program, 0);
        String[] names = {"uAlb", "uNrm", "uMap"};
        for (int t = 0; t < 3; t++) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE2 + t);
            GLES30.glBindTexture(t < 2 ? GLES30.GL_TEXTURE_2D_ARRAY : GLES30.GL_TEXTURE_2D, worldTex[t]);
            GLES30.glUniform1i(GLES30.glGetUniformLocation(program[0], names[t]), 2 + t);
        }
        GLES30.glUniform3f(GLES30.glGetUniformLocation(program[0], "uStart"), worldX, worldY, worldOk ? 1f : 0f);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
    }

    private void rebuildWorld() {
        loadWorldMap();
        try { bikeBody = loadCbt(surface.getContext().getAssets(), "bike_body.cbt"); bikeWheel = loadCbt(surface.getContext().getAssets(), "bike_wheel.cbt"); } catch (Throwable t) { bikeBody = null; }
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
        float money = surface.slotMoney >= 0f ? surface.slotMoney : h[4];
        surface.slotMoney = -1f;
        region = surface.region;
        Native.create(region);
        Native.setMoney(money);
        if (mapOn) Native.setMapHeights(mapHeights);
        rebuildWorld();
        detail = null;
        loadTerrain();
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

    float heightAt(float x, float z) {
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
        for (int q = 0; q < 100; q++) for (int ix = q / 10 * 25; ix < q / 10 * 25 + 25; ix++) {
            for (int iz = q % 10 * 25; iz < q % 10 * 25 + 25; iz++) {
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

    private static float roadD(float x, float z) { return Native.netDist(x, z); }
    private static float oldRoadD(float x, float z) {
        float qx = Math.abs(x) - 40f, qz = Math.abs(z - 15f) - 45f;
        float d = Math.abs((float) Math.hypot(Math.max(qx, 0f), Math.max(qz, 0f)) + Math.min(Math.max(qx, qz), 0f) - 30f);
        if (Math.abs(z) < 480f) d = Math.min(d, Math.abs(x));
        if (Math.abs(x) < 480f) d = Math.min(d, Math.abs(z));
        d = Math.min(d, Math.min(Math.abs(x - Math.round(x / 800f) * 800f), Math.abs(z - Math.round(z / 800f) * 800f)));
        return d;
    }

    private static void addPart(Buf b, Geo g, float tx, float ty, float tz,
                                float sx, float sy, float sz, float rotY, float[] cBot, float[] cTop) {
        if (roadD(tx, tz) < 6f) return;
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
        int bushTarget = region == 1 ? 230 : 150;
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

        int rockTarget = region == 2 ? 130 : 85;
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

        float[] mb = {0.20f, 0.14f, 0.09f}, mt = {0.27f, 0.19f, 0.12f};
        for (int i = 0; i < mudN; i++) {
            float cx = mudBuf[1 + i * 3], cz = mudBuf[2 + i * 3], r = mudBuf[3 + i * 3];
            float y = heightAt(cx, cz);
            addPart(b, gCyl, cx, y + 0.04f, cz, r * 2f, 0.05f, r * 2f, 0f, mb, mt);
        }
        float[] gb = {0.20f, 0.42f, 0.14f}, gt2 = {0.30f, 0.52f, 0.18f};
        int grassTarget = 280, grass = 0;
        for (int k = 0; k < 2500 && grass < grassTarget; k++) {
            float x = rnd(-60f, 60f), z = rnd(-20f, 110f);
            float ax = Math.abs(x);
            if (ax < 5.4f && z > -6f && z < 96f) continue;
            if (ax < 16f && z > -14f && z < 18f) continue;
            if (x * x + (z - 90f) * (z - 90f) < 110f) continue;
            if (rnd01() < 0.25f) continue;
            float y = heightAt(x, z);
            float R = 0.25f + rnd01() * 0.35f;
            addPart(b, gSph, x, y + R * 0.35f, z, R * 2f, R * 1.5f, R * 2f, 0f, gb, gt2);
            grass++;
        }
        float[] sb = {0.36f, 0.31f, 0.22f}, st2 = {0.42f, 0.36f, 0.26f};
        for (int side = -1; side <= 1; side += 2) {
            addPart(b, gBox, side * 4.3f, 0.035f, 42f, 1.1f, 0.05f, 84f, 0f, sb, st2);
        }
        for (int k = 0; k < 60; k++) {
            float z = rnd(2f, 86f);
            float sd = rnd01() < 0.5f ? -1f : 1f;
            float x = sd * (3.4f + rnd01() * 1.6f);
            float R = 0.35f + rnd01() * 0.6f;
            addPart(b, gSph, x, 0.03f, z, R * 2f, 0.06f, R * 2f, 0f, sb, st2);
        }
        float[] pb = {0.11f, 0.11f, 0.12f}, pt2 = {0.15f, 0.15f, 0.16f};
        for (int k = 0; k < 22; k++) {
            float z = rnd(4f, 84f);
            float x = rnd(-3.0f, 3.0f);
            float R = 0.35f + rnd01() * 0.75f;
            addPart(b, gSph, x, 0.062f, z, R * 2.2f, 0.03f, R * 1.6f, rnd01() * 3.14f, pb, pt2);
        }
        return new MeshCol(Arrays.copyOf(b.f, b.fn), Arrays.copyOf(b.ix, b.in));
    }

    private void loadMap(AssetManager am) {
        try {
            byte[] hb = readAll(am.open("map_heights.i8"));
            if (hb.length != 121 * 121) { mapOn = false; return; }
            float[] hs = new float[121 * 121];
            for (int i = 0; i < hs.length; i++) hs[i] = hb[i] * 0.25f;
            mapHeights = hs;
            byte[] raw = readAll(am.open("map.cbt"));
            ByteBuffer b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
            byte[] magic = new byte[4]; b.get(magic);
            float ps = b.getFloat();
            int nv = b.getInt(), ni = b.getInt();
            float[] verts = new float[nv * 9];
            for (int i = 0; i < nv; i++) {
                float x = b.getShort() / ps, y = b.getShort() / ps, z = b.getShort() / ps;
                float cr = (b.get() & 0xFF) / 255f, cg = (b.get() & 0xFF) / 255f, cb = (b.get() & 0xFF) / 255f;
                int o = i * 9;
                verts[o] = x; verts[o + 1] = y; verts[o + 2] = z;
                verts[o + 6] = cr; verts[o + 7] = cg; verts[o + 8] = cb;
            }
            int[] idx = new int[ni];
            for (int i = 0; i < ni; i++) idx[i] = b.getInt(); // map5i
            float[] nrm = new float[nv * 3];
            for (int t = 0; t < ni; t += 3) {
                int ia = idx[t], ib = idx[t + 1], ic = idx[t + 2];
                float ax = verts[ia * 9], ay = verts[ia * 9 + 1], az = verts[ia * 9 + 2];
                float bx = verts[ib * 9] - ax, by = verts[ib * 9 + 1] - ay, bz = verts[ib * 9 + 2] - az;
                float cx = verts[ic * 9] - ax, cy = verts[ic * 9 + 1] - ay, cz = verts[ic * 9 + 2] - az;
                float nx = by * cz - bz * cy, ny = bz * cx - bx * cz, nz = bx * cy - by * cx;
                nrm[ia * 3] += nx; nrm[ia * 3 + 1] += ny; nrm[ia * 3 + 2] += nz;
                nrm[ib * 3] += nx; nrm[ib * 3 + 1] += ny; nrm[ib * 3 + 2] += nz;
                nrm[ic * 3] += nx; nrm[ic * 3 + 1] += ny; nrm[ic * 3 + 2] += nz;
            }
            for (int i = 0; i < nv; i++) {
                float nx = nrm[i * 3], ny = nrm[i * 3 + 1], nz = nrm[i * 3 + 2];
                float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (l < 1e-6f) l = 1f;
                verts[i * 9 + 3] = nx / l; verts[i * 9 + 4] = ny / l; verts[i * 9 + 5] = nz / l;
            }
            mapMesh = new MeshCol(verts, idx);
            mapOn = true;
        } catch (Throwable t) { mapOn = false; }
    }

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
        Native.vegInfo(vegBuf);
        int n = Math.min(250, (int) vegBuf[0]);
        Buf8 b = new Buf8();
        for (int k = 0; k < n; k++) {
            float x = vegBuf[1 + k * 3], z = vegBuf[2 + k * 3], s = vegBuf[3 + k * 3];
            float y = heightAt(x, z);
            float rot = k * 2.399963f;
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
        }
        forest = new MeshUV(Arrays.copyOf(b.f, b.fn), b.fn, Arrays.copyOf(b.ix, b.in), b.in);
    }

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
        Matrix.perspectiveM(proj, 0, 55.0f, aspect, 0.3f, 350f + surface.quality * 183f);
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        if (reloadRequested) doReload();
        long now = System.nanoTime();
        float dt = (now - lastNanos) / 1.0e9f;
        lastNanos = now;
        if (dt <= 0.0f || dt > 0.25f) dt = 0.016f;

        if (!surface.paused) {
            float throttle = surface.locked ? 0f : surface.gas ? 1.0f : (surface.reverse ? -1.0f : 0.0f);
            float brake = surface.brake ? 1.0f : 0.0f;
            float steer = surface.axis != 0f ? surface.axis : (surface.left ? 1.0f : 0.0f) - (surface.right ? 1.0f : 0.0f);
            bike = surface.bikeSim;
        if (bike.riding && camMode != 4 && !freeCam) {
            float sn = (float) Math.sin(bike.heading), cs = (float) Math.cos(bike.heading);
            bike.update(dt, throttle > 0.5f, brake > 0.5f, throttle < -0.5f, steer, heightAt(bike.x, bike.z), heightAt(bike.x + sn, bike.z + cs));
            throttle = 0f;
            steer = 0f;
            brake = 1f;
        }
        if (camMode != 4 && !freeCam) { float tk = surface.fork ? 0f : 1f; Native.step(dt, throttle * tk * (pose[1] < -0.2f ? 0.3f : 1f), surface.fork ? 1f : brake, steer * tk, 0.0f); Native.fork(dt, throttle * (1f - tk), steer * (1f - tk), (surface.up ? 1f : 0f) - (surface.down ? 1f : 0f), surface.grab ? 1 : 0, forkPose); }
        }
        Native.truckPose(pose);

        float px = pose[0], py = pose[1], pz = pose[2];
        float fx = pose[3], fz = pose[5];
        if (surface.fork) { px = forkPose[0]; py = forkPose[1]; pz = forkPose[2]; fx = forkPose[3]; fz = forkPose[4]; }
        if (bike.riding) { px = bike.x; py = bike.y + 0.8f; pz = bike.z; fx = (float) Math.sin(bike.heading); fz = (float) Math.cos(bike.heading); }
        float actX = bike.riding ? bike.x : pose[0], actZ = bike.riding ? bike.z : pose[2];
        streamTo(actX, actZ);
        if (surface.dig != 0) {
            editTimer += dt;
            if (editTimer > 0.3f) { editTimer = 0f; editTerrain(px + fx * 13f, pz + fz * 13f, surface.dig); }
        } else if (editDirty) { editDirty = false; refreshScenery(); saveTerrain(); }
        float cy = (float) Math.cos(camYaw), sy = (float) Math.sin(camYaw);
        float dx = fx * cy - fz * sy, dz = fx * sy + fz * cy;
        float len = (float) Math.hypot(dx, dz);
        if (len < 1e-4f) { dx = 0.0f; dz = 1.0f; len = 1.0f; }
        dx /= len; dz /= len;

        float eyeX, eyeY, eyeZ, tx, ty, tz;
        boolean snap = false;
        if (camMode == 4 || freeCam) {
            if (!freeInit) { freeX = camX; freeY = camY; freeZ = camZ; freeInit = true; }
            float yaw = camYaw;
            float pit = Math.max(-1.3f, Math.min(1.3f, camPitch));
            float cp2 = (float) Math.cos(pit), sp2 = (float) Math.sin(pit);
            float ffx = (float) Math.sin(yaw) * cp2, ffy = -sp2, ffz = (float) Math.cos(yaw) * cp2;
            float spd = (surface.gas ? 16f : 0f) - (surface.brake ? 16f : 0f);
            float strf = (surface.left ? 1f : 0f) - (surface.right ? 1f : 0f);
            float hx = (float) Math.sin(yaw), hz = (float) Math.cos(yaw);
            freeX += (ffx * spd - hz * strf * 12f) * dt;
            freeY += (ffy * spd) * dt;
            freeZ += (ffz * spd + hx * strf * 12f) * dt;
            eyeX = freeX; eyeY = freeY; eyeZ = freeZ;
            tx = freeX + ffx * 10f; ty = freeY + ffy * 10f; tz = freeZ + ffz * 10f;
            snap = true;
        } else if (camMode == 2) {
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

        if (surface.firstPerson) {
            // от первого лица: обзор крутится свайпом (camYaw — по горизонтали, fpPitch — по вертикали)
            float yaw0 = (float) Math.atan2(fx, fz) + surface.camYaw;
            float pit = surface.fpPitch;
            float cp = (float) Math.cos(pit), sp = (float) Math.sin(pit);
            float lookX = (float) Math.sin(yaw0) * cp, lookY = -sp, lookZ = (float) Math.cos(yaw0) * cp;
            if (bike.riding) {
                camX = px + fx * 0.25f;
                camY = bike.y + 1.28f;
                camZ = pz + fz * 0.25f;
            } else {
                float hx = pose[3], hz = pose[5];
                camX = pose[0] + hx * 0.45f + hz * 0.28f;
                camY = pose[1] + 1.45f;
                camZ = pose[2] + hz * 0.45f - hx * 0.28f;
            }
            tx = camX + lookX * 10f; ty = camY + lookY * 10f; tz = camZ + lookZ * 10f;
            if (System.currentTimeMillis() - surface.camTouch > 3500L) surface.camYaw *= Math.max(0f, 1f - 2f * dt);
        }
        if (!surface.firstPerson) {
            float want = (float) Math.atan2(fx, fz);
            camHeading += (float) Math.atan2(Math.sin(want - camHeading), Math.cos(want - camHeading)) * Math.min(1f, 5f * dt);
            if (System.currentTimeMillis() - surface.camTouch > 3500L) surface.camYaw *= Math.max(0f, 1f - 2f * dt);
            float yaw = camHeading + surface.camYaw, level = (float) Math.cos(surface.camPitch), far = surface.camDist;
            camX = px - (float) Math.sin(yaw) * level * far;
            camZ = pz - (float) Math.cos(yaw) * level * far;
            camY = Math.max(py + 0.6f + (float) Math.sin(surface.camPitch) * far, heightAt(camX, camZ) + 0.8f);
            tx = px; ty = py + 1.4f; tz = pz;
        }
        Matrix.setLookAtM(view, 0, camX, camY, camZ, tx, ty, tz, 0.0f, 1.0f, 0.0f);
        if (surface.firstPerson && bike.riding) {
            // крен камеры вместе с мотоциклом
            Matrix.rotateM(view, 0, (float) Math.toDegrees(-bike.lean) * 0.75f, 0f, 0f, 1f);
        }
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
        if (mapOn && mapMesh != null) { GLES30.glDisable(GLES30.GL_CULL_FACE); mapMesh.draw(); GLES30.glEnable(GLES30.GL_CULL_FACE); } else { int ug = GLES30.glGetUniformLocation(prog2, "uGround"); GLES30.glUniform1f(ug, 1f); drawTerrain(); GLES30.glUniform1f(ug, 0f); drawBike(); scenery.draw(this, projView, camX, camY, camZ, tox, toz, surface.quality); GLES30.glUseProgram(prog2); if (surface.quality > 0) { veg.draw(); drawDetail(camX, camZ); } }

        if (!mapOn && treeOk && forest != null) {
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
        for (int i = (mapOn ? 3 : 0); i < n; i++) {
            int o = i * 14;
            buildModel(objBuf[o], objBuf[o + 1], objBuf[o + 2], objBuf[o + 3], objBuf[o + 4], objBuf[o + 5], objBuf[o + 6],
                    objBuf[o + 7], objBuf[o + 8], objBuf[o + 9], model);
            GLES30.glUniformMatrix4fv(uModel, 1, false, model, 0);
            float cw = objBuf[o + 7], ch = objBuf[o + 8], cl = objBuf[o + 9];
            MeshCol cm = Math.abs(cw - 0.8f) < 0.01f && Math.abs(ch - 0.8f) < 0.01f && Math.abs(cl - 1.2f) < 0.01f ? sofa
                    : Math.abs(cw - 0.75f) < 0.01f && Math.abs(ch - 0.85f) < 0.01f && Math.abs(cl - 0.75f) < 0.01f ? washer : Math.abs(cw - 1.2f) < 0.01f && Math.abs(ch - 0.25f) < 0.01f ? pane : null;
            if (cm != null) {
                buildModel(objBuf[o], objBuf[o + 1], objBuf[o + 2], objBuf[o + 3], objBuf[o + 4], objBuf[o + 5], objBuf[o + 6], 1f, 1f, 1f, model);
                GLES30.glUseProgram(prog2);
                GLES30.glUniformMatrix4fv(u2Model, 1, false, model, 0);
                cm.draw();
                GLES30.glUseProgram(prog);
                continue;
            }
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
