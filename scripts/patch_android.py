import pathlib, sys

p = pathlib.Path('android/src/com/cbs/game/SceneRenderer.java')
s = p.read_text()
if 'vegBuf' in s:
    print('already patched')
    sys.exit(0)

s = s.replace('    private float wheelSpin = 0f;\n',
              '    private float wheelSpin = 0f;\n    private final float[] vegBuf = new float[1 + 200 * 3];\n', 1)

a = s.index('    private void rebuildForest() {')
b = s.index('    private static byte[] readAll')
new_fn = '''    private void rebuildForest() {
        if (!treeOk || tv == null) { forest = null; return; }
        Native.vegInfo(vegBuf);
        int n = Math.min(200, (int) vegBuf[0]);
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

'''
s = s[:a] + new_fn + s[b:]

s = s.replace('int bushTarget = region == 1 ? 150 : 80;', 'int bushTarget = region == 1 ? 230 : 150;')
s = s.replace('int rockTarget = region == 2 ? 110 : 60;', 'int rockTarget = region == 2 ? 130 : 85;')

extras = '''        float[] gb = {0.20f, 0.42f, 0.14f}, gt2 = {0.30f, 0.52f, 0.18f};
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
'''
marker = '        return new MeshCol(Arrays.copyOf(b.f, b.fn), Arrays.copyOf(b.ix, b.in));'
s = s.replace(marker, extras + marker, 1)
p.write_text(s)
print('patched SceneRenderer')
