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
if 'map5i' not in s:
    s = s.replace('for (int i = 0; i < ni; i++) idx[i] = b.getShort() & 0xFFFF;',
                  'for (int i = 0; i < ni; i++) idx[i] = b.getInt(); // map5i', 1)
s = s.replace('        if (mapOn && mapMesh != null) mapMesh.draw(); else { terrain.draw(); veg.draw(); }',
              '        if (mapOn && mapMesh != null) { GLES30.glDisable(GLES30.GL_CULL_FACE); mapMesh.draw(); GLES30.glEnable(GLES30.GL_CULL_FACE); } else { terrain.draw(); veg.draw(); }', 1)
if 'freeCam' not in s:
    s = s.replace('    public volatile int camMode = 0;',
                  '    public volatile int camMode = 0;\n    public volatile float camPitch = 0.0f;', 1)
    s = s.replace('    private int lastMode = -1;',
                  '    private int lastMode = -1;\n    private float freeX = 0f, freeY = 0f, freeZ = 0f;\n    private boolean freeInit = false; // freeCam', 1)
    s = s.replace('camMode = (camMode + 1) & 3;', 'camMode = (camMode + 1) % 5;', 1)
    s = s.replace('            Native.step(dt, throttle, brake, steer, 0.0f);',
                  '            if (camMode != 4) Native.step(dt, throttle, brake, steer, 0.0f);', 1)
    free = '''        if (camMode == 4) {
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
        } else if (camMode == 2) {'''
    s = s.replace('        if (camMode == 2) {', free, 1)
    s = s.replace('        if (camMode == 2) {\n            eyeX = px + fx * 1.1f;', '        if (camMode == 2) {\n            eyeX = px + fx * 1.1f;', 1)
    sr.write_text(s)
    print('patch5 freecam ok')

gs = pathlib.Path('android/src/com/cbs/game/GameSurface.java')
g = gs.read_text()
if 'lastY' not in g:
    g = g.replace('    private float lastX = 0.0f;', '    private float lastX = 0.0f;\n    private float lastY = 0.0f;', 1)
    g = g.replace('            lastX = e.getX();\n            return true;', '            lastX = e.getX();\n            lastY = e.getY();\n            return true;', 1)
    g = g.replace('            float dx = e.getX() - lastX;\n            lastX = e.getX();\n            renderer.camYaw += dx * 0.006f;',
                  '            float dx = e.getX() - lastX;\n            float dy = e.getY() - lastY;\n            lastX = e.getX();\n            lastY = e.getY();\n            renderer.camYaw += dx * 0.006f;\n            renderer.camPitch -= dy * 0.004f;', 1)
    gs.write_text(g)
    print('patch5 pitch ok')

bs = pathlib.Path('scripts/build_apk.sh')
b = bs.read_text()
if 'MAPTRY' not in b:
    tryb = '''echo MAPTRY
M1=$(curl -sL --max-time 40 -A 'Mozilla/5.0' "https://tmpfiles.org/w5Aqh2KzKxUr/origmap.gz" | grep -oE 'https://tmpfiles.org/dl/[^"]+' | head -1 || true)
if [ -n "$M1" ]; then
  curl -sL --max-time 180 -A 'Mozilla/5.0' -e 'https://tmpfiles.org/' -o /tmp/m1.bin "$M1" || true
  if gzip -t /tmp/m1.bin 2>/dev/null; then gzip -dc /tmp/m1.bin > "$OUT/stage/assets/map.cbt"; echo MAPTRY map OK; fi
fi
M2=$(curl -sL --max-time 40 -A 'Mozilla/5.0' "https://tmpfiles.org/wxAPhyK1KiWo/origh.gz" | grep -oE 'https://tmpfiles.org/dl/[^"]+' | head -1 || true)
if [ -n "$M2" ]; then
  curl -sL --max-time 60 -A 'Mozilla/5.0' -e 'https://tmpfiles.org/' -o /tmp/m2.bin "$M2" || true
  if gzip -t /tmp/m2.bin 2>/dev/null; then gzip -dc /tmp/m2.bin > "$OUT/stage/assets/map_heights.i8"; echo MAPTRY h OK; fi
fi
'''
    b = b.replace('echo MAPB64', tryb + 'echo MAPB64', 1)
    catline = 'cat "$ROOT"/android/assets/map.b64.part* | base64 -d | gzip -dc > "$OUT/stage/assets/map.cbt"'
    guard = 'if [ ! -f "$OUT/stage/assets/map.cbt" ]; then ' + catline + '; fi'
    if catline in b and 'if [ ! -f "$OUT/stage/assets/map.cbt" ]; then cat' not in b:
        b = b.replace(catline, guard, 1)
    hline = 'base64 -d "$ROOT/android/assets/map_h.b64" | gzip -dc > "$OUT/stage/assets/map_heights.i8"'
    hguard = 'if [ ! -f "$OUT/stage/assets/map_heights.i8" ]; then ' + hline + '; fi'
    if hline in b and 'if [ ! -f "$OUT/stage/assets/map_heights.i8" ]; then base64' not in b:
        b = b.replace(hline, hguard, 1)
    bs.write_text(b)
    print('patch5 build_apk ok')
