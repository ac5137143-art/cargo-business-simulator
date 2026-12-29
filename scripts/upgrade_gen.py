from upgrade_java import sub, J, R

sub('Native.java', 'public static native void setWorld(byte[] data);', 'public static native void setWorld(byte[] data);\n    public static native float netDist(float x, float z);\n    public static native void netLines(float[] out);\n    public static native void roadMap(float ox, float oz, byte[] out);')

glsl = '''vec3 ground(vec3 w, float up, vec3 base){ vec2 p=w.xz;
 float fade=1.0-smoothstep(0.03,0.35,length(fwidth(p)));
 float a=fbm(p*0.06), b=mix(0.5,fbm(p*1.7),fade);
 vec4 m=texture(uRoad,(p-uOrigin)/1000.0); float d=m.r*31.9;
 bool tx=uStart.z>0.5;
 vec3 gr=tx?mix(texture(uAlb,vec3(p/6.0,0.0)).rgb,texture(uAlb,vec3(p/47.0,0.0)).rgb,0.4):mix(vec3(0.16,0.30,0.08),vec3(0.36,0.47,0.14),a);
 vec3 lit=tx?texture(uAlb,vec3(p/7.0,1.0)).rgb:vec3(0.22,0.24,0.10);
 vec3 sand=tx?texture(uAlb,vec3(p/8.0,2.0)).rgb:vec3(0.76,0.62,0.36);
 vec3 rock=tx?texture(uAlb,vec3(vec2(p.x+p.y,w.y*2.0)/11.0,3.0)).rgb:vec3(0.45,0.42,0.38);
 vec3 snow=tx?texture(uAlb,vec3(p/9.0,4.0)).rgb:vec3(0.92,0.94,0.97);
 vec3 g=mix(lit,gr,max(1.0-smoothstep(0.39,0.45,m.a),smoothstep(0.45,0.65,a)));
 g=mix(g,g*vec3(1.8,0.95,0.4),smoothstep(0.57,0.63,m.a));
 g=mix(g,sand,smoothstep(0.58,0.64,m.b));
 g=mix(g,snow,1.0-smoothstep(0.34,0.40,m.b));
 g=mix(g,sand*vec3(0.7,0.65,0.55),1.0-smoothstep(-0.8,0.1,w.y));
 g=mix(g,rock,max(1.0-smoothstep(0.74,0.90,up),smoothstep(34.0,48.0,w.y+8.0*a)));
 g=mix(g,snow,smoothstep(62.0,74.0,w.y+10.0*a));
 g*=0.82+0.36*b;
 g=mix(g,vec3(0.47,0.42,0.33)*(0.6+0.8*b),ln(d,5.4));
 vec3 ro=vec3(0.15,0.15,0.17)*(0.8+0.4*b);
 ro=mix(ro,vec3(0.90),ln(abs(d-3.5),0.12));
 ro=mix(ro,vec3(0.95,0.72,0.10),ln(d,0.15)*step(0.5,m.g));
 return mix(g,ro,ln(d,4.2)); }'''

p = J / R
s = p.read_text()
i = s.index('vec3 ground(vec3 w, float up, vec3 base){')
end = 'return mix(g,ro,ln(d,4.2)); }'
j = s.index(end, i) + len(end)
s = s[:i] + ' '.join(glsl.split()) + s[j:]
p.write_text(s.replace('"map_"', '"gen_"').replace('"map3_"', '"gen3_"'))
sub(R, 'uniform vec3 uStart;', 'uniform vec3 uStart; uniform sampler2D uRoad; uniform vec2 uOrigin;')

sub(R, 'private static float roadD(float x, float z) {', 'private static float roadD(float x, float z) { return Native.netDist(x, z); }\n    private static float oldRoadD(float x, float z) {')
sub(R, 'float y = heightAt(x, z) - 0.04f;', 'float y = heightAt(x, z) - 0.04f;\n                    if (y < -0.9f) continue;')
# water slows the truck down
sub(R, 'Native.step(dt, throttle * tk,', 'Native.step(dt, throttle * tk * (pose[1] < -0.2f ? 0.3f : 1f),')

sub(R, 'private void drawTerrain() {', '''private int roadTex;
    private float roadOx = 1e9f, roadOz;
    private MeshCol water;

    // road and biome texture plus the water surface for the loaded ground
    private void updateRoads() {
        if (!GLES30.glIsTexture(roadTex)) {
            int[] id = new int[1];
            GLES30.glGenTextures(1, id, 0);
            roadTex = id[0];
            roadOx = 1e9f;
            water = null;
        }
        if (roadOx == tox && roadOz == toz) return;
        roadOx = tox;
        roadOz = toz;
        byte[] data = new byte[512 * 512 * 4];
        Native.roadMap(tox, toz, data);
        java.nio.ByteBuffer px = java.nio.ByteBuffer.allocateDirect(data.length);
        px.put(data);
        px.position(0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, roadTex);
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 512, 512, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, px);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
        if (water != null) freeMesh(water.vao);
        Buf b = new Buf();
        tri(b, tox, -1.1f, toz, tox + 1000f, -1.1f, toz, tox + 1000f, -1.1f, toz + 1000f, 0.07f, 0.27f, 0.42f, 1f);
        tri(b, tox, -1.1f, toz, tox + 1000f, -1.1f, toz + 1000f, tox, -1.1f, toz + 1000f, 0.07f, 0.27f, 0.42f, 1f);
        water = new MeshCol(Arrays.copyOf(b.f, b.fn), Arrays.copyOf(b.ix, b.in));
    }

    private void drawTerrain() {
        updateRoads();
        int[] pr = new int[1];
        GLES30.glGetIntegerv(GLES30.GL_CURRENT_PROGRAM, pr, 0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE5);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, roadTex);
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pr[0], "uRoad"), 5);
        GLES30.glUniform2f(GLES30.glGetUniformLocation(pr[0], "uOrigin"), tox, toz);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);''')
sub(R, 'GLES30.glBindVertexArray(0);\n    }\n\n    private void rebuildGround() {', 'GLES30.glBindVertexArray(0);\n        int flat = GLES30.glGetUniformLocation(pr[0], "uGround");\n        GLES30.glUniform1f(flat, 0f);\n        GLES30.glDisable(GLES30.GL_CULL_FACE);\n        water.draw();\n        GLES30.glEnable(GLES30.GL_CULL_FACE);\n        GLES30.glUniform1f(flat, 1f);\n    }\n\n    private void rebuildGround() {')

# minimap shows the real roads
e = J / 'Extras.java'
s = e.read_text()
i = s.index('float gx = Math.round(px / 800f)')
end = 'road(c, -70, 90, -70, -60);'
j = s.index(end) + len(end)
e.write_text(s[:i] + 'float[] lines = new float[17 * 40 * 2]; Native.netLines(lines); for (int e = 0; e < 17; e++) for (int n = 0; n < 39; n++) { int o = (e * 40 + n) * 2; road(c, lines[o], lines[o + 1], lines[o + 2], lines[o + 3]); }' + s[j:])
