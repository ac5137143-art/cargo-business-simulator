import pathlib

wp = pathlib.Path('core/src/world.rs')
w = wp.read_text()
if 'compute_aabb' not in w:
    a = w.find('    pub fn set_map_heights(&mut self, h: Vec<f32>) {')
    b = w.find('    pub fn step(&mut self, frame_dt: f32, input: Input) {')
    new = '''    pub fn set_map_heights(&mut self, h: Vec<f32>) {
        if h.len() != self.terrain.heights.len() { return; }
        self.terrain.heights = h;
        let mut old: Option<ColliderHandle> = None;
        let mut best = 0.0f32;
        for (h2, c) in self.colliders.iter() {
            let he = c.compute_aabb().half_extents();
            let m = he.x.max(he.z);
            if m > 50.0 && m > best { best = m; old = Some(h2); }
        }
        if let Some(hc) = old {
            let parent = self.colliders.get(hc).and_then(|c| c.parent());
            if let Some(p) = parent {
                if let Some(rb) = self.bodies.get_mut(p) { rb.set_translation(vector![0.0, -500.0, 0.0], true); }
            }
        }
        let (v, i) = self.terrain.vertices_and_indices();
        if let Ok(shape) = SharedShape::trimesh(v, i) {
            let nb = self.bodies.insert(RigidBodyBuilder::fixed());
            let cb = ColliderBuilder::new(shape).friction(0.95).build();
            self.colliders.insert_with_parent(cb, nb, &mut self.bodies);
        }
        let y = self.terrain.height_at(0.0, 0.0) + 1.0;
        self.truck.reset(&mut self.bodies, vector![0.0, y, 0.0]);
    }

'''
    if a >= 0 and b > a:
        w = w[:a] + new + w[b:]
        wp.write_text(w)
        print('patch5 world ok')

sr = pathlib.Path('android/src/com/cbs/game/SceneRenderer.java')
s = sr.read_text()
if 'mapFlip' not in s:
    old = '            int[] idx = new int[ni];\n            for (int i = 0; i < ni; i++) idx[i] = b.getShort() & 0xFFFF;'
    newi = old + '\n            for (int t = 0; t + 2 < ni; t += 3) { int tmp = idx[t + 1]; idx[t + 1] = idx[t + 2]; idx[t + 2] = tmp; } // mapFlip'
    if old in s:
        s = s.replace(old, newi, 1)
    s = s.replace('        if (mapOn && mapMesh != null) mapMesh.draw(); else { terrain.draw(); veg.draw(); }',
                  '        if (mapOn && mapMesh != null) { GLES30.glDisable(GLES30.GL_CULL_FACE); mapMesh.draw(); GLES30.glEnable(GLES30.GL_CULL_FACE); } else { terrain.draw(); veg.draw(); }', 1)
    sr.write_text(s)
    print('patch5 renderer ok')

bs = pathlib.Path('scripts/build_apk.sh')
b = bs.read_text()
if 'MAPTRY' not in b:
    tryb = '''echo MAPTRY
M25=$(curl -sL --max-time 30 -A 'Mozilla/5.0' "https://tmpfiles.org/wfAThneQoKl2/map25.gz" | grep -oE 'https://tmpfiles.org/dl/[^"]+' | head -1 || true)
if [ -n "$M25" ]; then
  curl -sL --max-time 60 -A 'Mozilla/5.0' -e 'https://tmpfiles.org/' -o /tmp/m25.bin "$M25" || true
  if gzip -t /tmp/m25.bin 2>/dev/null; then gzip -dc /tmp/m25.bin > "$OUT/stage/assets/map.cbt"; echo MAPTRY OK; fi
fi
'''
    b = b.replace('echo MAPB64', tryb + 'echo MAPB64', 1)
    catline = 'cat "$ROOT"/android/assets/map.b64.part* | base64 -d | gzip -dc > "$OUT/stage/assets/map.cbt"'
    guard = 'if [ ! -f "$OUT/stage/assets/map.cbt" ]; then ' + catline + '; fi'
    if catline in b and 'if [ ! -f "$OUT/stage/assets/map.cbt" ]; then cat' not in b:
        b = b.replace(catline, guard, 1)
    bs.write_text(b)
    print('patch5 build_apk ok')
