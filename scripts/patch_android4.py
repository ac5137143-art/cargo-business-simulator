import pathlib

bs = pathlib.Path('scripts/build_apk.sh')
b = bs.read_text()
anchor = 'ls -l "$OUT/stage/assets/"'
if anchor in b and 'MAPB64' not in b:
    head = b[:b.index(anchor)]
    for mk in ['if [ ! -f "$OUT/stage/assets/map.cbt" ]; then', 'echo "MAPDL start"']:
        i = head.find(mk)
        if i >= 0:
            head = head[:i]
            break
    block = '''echo MAPB64
cat "$ROOT"/android/assets/map.b64.part* | base64 -d | gzip -dc > "$OUT/stage/assets/map.cbt"
base64 -d "$ROOT/android/assets/map_h.b64" | gzip -dc > "$OUT/stage/assets/map_heights.i8"
if [ ! -f "$OUT/stage/assets/map.cbt" ] || [ ! -f "$OUT/stage/assets/map_heights.i8" ]; then echo "MAPB64 FAILED"; exit 1; fi
'''
    b = head + block + b[b.index(anchor):]
    bs.write_text(b)
    print('patch4v2 build_apk ok')

sr = pathlib.Path('android/src/com/cbs/game/SceneRenderer.java')
s = sr.read_text()
if 'map_heights.i8' not in s:
    a = s.find('    private void loadMap(AssetManager am) {')
    b2 = s.find('    private void loadTreeAssets() {')
    new = '''    private void loadMap(AssetManager am) {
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
            for (int i = 0; i < ni; i++) idx[i] = b.getShort() & 0xFFFF;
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

'''
    if a >= 0 and b2 > a:
        s = s[:a] + new + s[b2:]
        sr.write_text(s)
        print('patch4v2 loadMap ok')
