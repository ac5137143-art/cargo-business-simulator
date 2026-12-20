import pathlib

# ---- 1) build_apk.sh: download map assets from tmpfiles (token link) ----
bs = pathlib.Path('scripts/build_apk.sh')
b = bs.read_text()
if 'map.cbt' not in b:
    anchor = 'ls -l "$OUT/stage/assets/"'
    ins = '''if [ ! -f "$OUT/stage/assets/map.cbt" ]; then
  U1=$(curl -sL -A 'Mozilla/5.0' "https://tmpfiles.org/wBAQsrNEbGs9/map.cbt.gz" | grep -oE 'https://tmpfiles.org/dl/[^"]+' | head -1)
  curl -sL -A 'Mozilla/5.0' "$U1" | gzip -d > "$OUT/stage/assets/map.cbt" || rm -f "$OUT/stage/assets/map.cbt"
  U2=$(curl -sL -A 'Mozilla/5.0' "https://tmpfiles.org/wuANsKNpbj4G/map_heights.gz" | grep -oE 'https://tmpfiles.org/dl/[^"]+' | head -1)
  curl -sL -A 'Mozilla/5.0' "$U2" | gzip -d > "$OUT/stage/assets/map_heights.f32" || rm -f "$OUT/stage/assets/map_heights.f32"
fi
'''
    b = b.replace(anchor, ins + anchor, 1)
    bs.write_text(b)
    print('build_apk patched')

# ---- 2) SceneRenderer.java ----
sr = pathlib.Path('android/src/com/cbs/game/SceneRenderer.java')
s = sr.read_text()
if 'mapOn' not in s:
    s = s.replace('    private float wheelSpin = 0f;',
                  '    private float wheelSpin = 0f;\n    private MeshCol mapMesh;\n    private float[] mapHeights;\n    private boolean mapOn = false;', 1)
    load = '''    private void loadMap(AssetManager am) {
        try {
            byte[] hb = readAll(am.open("map_heights.f32"));
            if (hb.length != 121 * 121 * 4) { mapOn = false; return; }
            ByteBuffer hbb = ByteBuffer.wrap(hb).order(ByteOrder.LITTLE_ENDIAN);
            float[] hs = new float[121 * 121];
            hbb.asFloatBuffer().get(hs);
            mapHeights = hs;
            byte[] raw = readAll(am.open("map.cbt"));
            ByteBuffer b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
            byte[] magic = new byte[4]; b.get(magic);
            float ps = b.getFloat();
            int nv = b.getInt(), ni = b.getInt();
            float[] verts = new float[nv * 9];
            for (int i = 0; i < nv; i++) {
                float x = b.getShort() / ps, y = b.getShort() / ps, z = b.getShort() / ps;
                float nx = b.get() / 127f, ny = b.get() / 127f, nz = b.get() / 127f; b.get();
                float cr = (b.get() & 0xFF) / 255f, cg = (b.get() & 0xFF) / 255f, cb = (b.get() & 0xFF) / 255f; b.get();
                int o = i * 9;
                verts[o] = x; verts[o + 1] = y; verts[o + 2] = z;
                verts[o + 3] = nx; verts[o + 4] = ny; verts[o + 5] = nz;
                verts[o + 6] = cr; verts[o + 7] = cg; verts[o + 8] = cb;
            }
            int[] idx = new int[ni];
            for (int i = 0; i < ni; i++) idx[i] = b.getShort() & 0xFFFF;
            mapMesh = new MeshCol(verts, idx);
            mapOn = true;
        } catch (Throwable t) { mapOn = false; }
    }

'''
    s = s.replace('    private void loadTreeAssets() {', load + '    private void loadTreeAssets() {', 1)
    s = s.replace('        Native.setMoney(savedMoney);\n        rebuildWorld();',
                  '        Native.setMoney(savedMoney);\n        loadMap(surface.getContext().getAssets());\n        if (mapOn) Native.setMapHeights(mapHeights);\n        rebuildWorld();', 1)
    s = s.replace('        Native.setMoney(money);\n        rebuildWorld();',
                  '        Native.setMoney(money);\n        if (mapOn) Native.setMapHeights(mapHeights);\n        rebuildWorld();', 1)
    s = s.replace('        terrain.draw();\n        veg.draw();',
                  '        if (mapOn && mapMesh != null) mapMesh.draw(); else { terrain.draw(); veg.draw(); }', 1)
    s = s.replace('        if (treeOk && forest != null) {', '        if (!mapOn && treeOk && forest != null) {', 1)
    s = s.replace('        int n = Native.fillObjects(objBuf);\n        for (int i = 0; i < n; i++) {',
                  '        int n = Native.fillObjects(objBuf);\n        for (int i = (mapOn ? 3 : 0); i < n; i++) {', 1)
    sr.write_text(s)
    print('SceneRenderer patched')

# ---- 3) world.rs ----
wp = pathlib.Path('core/src/world.rs')
w = wp.read_text()
if 'set_map_heights' not in w:
    m = '''    pub fn set_map_heights(&mut self, h: Vec<f32>) {
        if h.len() != self.terrain.heights.len() { return; }
        self.terrain.heights = h;
        let (v, i) = self.terrain.vertices_and_indices();
        if let Ok(shape) = SharedShape::trimesh(v, i) {
            for (_, c) in self.colliders.iter_mut() {
                if matches!(c.shape(), SharedShape::TriMesh(_)) {
                    c.set_shape(shape);
                    break;
                }
            }
        }
        let y = self.terrain.height_at(0.0, 0.0) + 1.0;
        self.truck.reset(&mut self.bodies, vector![0.0, y, 0.0]);
    }

'''
    w = w.replace('    pub fn step(&mut self, frame_dt: f32, input: Input) {', m + '    pub fn step(&mut self, frame_dt: f32, input: Input) {', 1)
    wp.write_text(w)
    print('world patched')

# ---- 4) jni.rs ----
jp = pathlib.Path('core/src/jni.rs')
j = jp.read_text()
if 'Native_setMapHeights' not in j:
    j += '''
#[no_mangle]
pub extern "system" fn Java_com_cbs_game_Native_setMapHeights(mut env: JNIEnv, _class: JClass, arr: JFloatArray) {
    let mut buf = vec![0.0f32; crate::terrain::TERRAIN_RES * crate::terrain::TERRAIN_RES];
    if env.get_float_array_region(&arr, 0, &mut buf).is_ok() {
        if let Ok(mut g) = WORLD.lock() {
            if let Some(w) = g.as_mut() { w.set_map_heights(buf); }
        }
    }
}
'''
    jp.write_text(j)
    print('jni patched')
