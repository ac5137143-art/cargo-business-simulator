import struct, sys
from pathlib import Path
from upgrade_java import sub, J, R, M

sub('GameSurface.java', 'public volatile boolean locked;', 'public volatile boolean locked, firstPerson;\n    public volatile float axis;')
sub(R, 'float steer = (surface.left', 'float steer = surface.axis != 0f ? surface.axis : (surface.left')
sub(R, 'Matrix.setLookAtM(view, 0, camX', 'if (surface.firstPerson) { float hx = pose[3], hz = pose[5]; camX = pose[0] + hx * 0.5f + hz * 0.3f; camY = pose[1] + 1.25f; camZ = pose[2] + hz * 0.5f - hx * 0.3f; tx = camX + hx * 10f; ty = camY - 1.6f; tz = camZ + hz * 10f; }\n        Matrix.setLookAtM(view, 0, camX')
sub(R, 'Math.min(200, (int) vegBuf[0])', 'Math.min(600, (int) vegBuf[0])')
sub(R, 'if (surface.quality > 0) veg.draw();', 'if (surface.quality > 0) { veg.draw(); drawDetail(camX, camZ); }')
p = J / R
p.write_text(p.read_text().replace('loadTerrain();\n        rebuildForest();', 'detail = null;\n        loadTerrain();\n        rebuildForest();'))
sub(R, 'private void drawTerrain() {', '''private MeshCol detail;
    private float detailX, detailZ;

    // grass tufts and stones around the camera, rebuilt every 12 m
    private void drawDetail(float cx, float cz) {
        if (detail == null || Math.abs(cx - detailX) > 12f || Math.abs(cz - detailZ) > 12f) {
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
            detail = new MeshCol(Arrays.copyOf(b.f, b.fn), b.fn, Arrays.copyOf(b.ix, b.in), b.in);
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

    private void drawTerrain() {''')
# patchwork of farm fields
sub(R, 'if(base.r>base.g*1.1)', 'vec2 fc=floor(p/170.0); float fh=h2(fc+3.1); if(fh>0.78) g=mix(g,vec3(0.78,0.64,0.20)*(0.75+0.5*b),0.75); else if(fh>0.62) g=mix(g,vec3(0.36,0.25,0.15)*(0.7+0.6*c),0.7); if(base.r>base.g*1.1)')

sub(M, 'new String[] {"Деревня", "Восток", "Юг", "Запад"}[(int) hud[12]]', 'Extras.NAMES[(int) hud[12]]')
sub(M, 'digPanel.setVisibility(View.GONE);', 'digPanel.setVisibility(View.GONE);\n        Extras.attach(this, root, col, surface);')

# fuller crowns: widen the leaf cards of the packed trees
if (Path(__file__).resolve().parent.parent / 'forest_assets.zip').exists():
    for f in Path(sys.argv[1]).glob('tree*.cbt'):
        d = bytearray(f.read_bytes())
        for i in range(struct.unpack_from('<I', d, 4)[0]):
            o = 12 + i * 14
            if struct.unpack_from('<H', d, o + 10)[0] > 4000:
                for k in (0, 4):
                    v = struct.unpack_from('<h', d, o + k)[0]
                    struct.pack_into('<h', d, o + k, max(-32767, min(32767, int(v * 1.6))))
        f.write_bytes(d)
