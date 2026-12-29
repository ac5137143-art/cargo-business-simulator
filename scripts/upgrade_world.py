import sys, zipfile
from pathlib import Path
from upgrade_java import sub

# world map textures; everything stays procedural until world_pack.zip is in the repo root
pack = Path(__file__).resolve().parent.parent / 'world_pack.zip'
if pack.exists():
    zipfile.ZipFile(pack).extractall(sys.argv[1])

R = 'SceneRenderer.java'
sub('Native.java', 'public static native void truckPose(float[] out);', 'public static native void truckPose(float[] out);\n    public static native void setWorld(byte[] data);')
sub(R, 'private void rebuildWorld() {', '''private final int[] worldTex = new int[3];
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
        loadWorldMap();''')
sub(R, 'private void drawTerrain() {', 'private void drawTerrain() {\n        bindWorld();')

# splat mapping with the map's PBR ground textures and normal maps
sub(R, 'uniform float uGround;', 'uniform float uGround; uniform mediump sampler2DArray uAlb; uniform mediump sampler2DArray uNrm; uniform sampler2D uMap; uniform vec3 uStart;')
road = 'g=mix(g,vec3(0.47,0.42,0.33)*(0.6+0.5*b+0.35*c),ln(d,5.4));'
block = ('if(uStart.z>0.5){ vec2 uv=(uStart.xy+p*0.00767+0.5+(vec2(ns(p*0.03),ns(p*0.03+7.0))-0.5)*1.1)/768.0; vec4 m=texture(uMap,uv); int bi=int(m.g*255.0+0.5); '
         'float layer=(bi>=1&&bi<=3)?2.0:(bi>=4&&bi<=6)?1.0:bi==8?4.0:bi==9?3.0:0.0; '
         'vec3 tex=mix(texture(uAlb,vec3(p/6.0,layer)).rgb,texture(uAlb,vec3(p/47.0,layer)).rgb,0.4); '
         'if(bi==3) tex*=vec3(1.0,1.05,0.7); if(bi==5) tex=mix(tex,texture(uAlb,vec3(p/7.0,0.0)).rgb,smoothstep(0.35,0.65,a)); '
         'tex=mix(tex,texture(uAlb,vec3(vec2(p.x+p.y,w.y*2.0)/11.0,3.0)).rgb,1.0-smoothstep(0.76,0.90,up)); '
         'vec3 nm=texture(uNrm,vec3(p/6.0,layer)).rgb*2.0-1.0; tex*=clamp(dot(normalize(vec3(nm.x,nm.z,nm.y)),vec3(0.45,0.82,0.35))*1.25,0.6,1.3); '
         'if(bi==0||m.b>0.47) tex=mix(vec3(0.05,0.20,0.34),vec3(0.13,0.38,0.52),b); '
         'g=tex*(0.9+0.25*a); } ')
sub(R, road, block + road)

# old saved ground edits belong to the old landscape
p = __import__('upgrade_java').J / R
p.write_text(p.read_text().replace('"terrain2_"', '"map_"').replace('"terrain3_"', '"map3_"'))
