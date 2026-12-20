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
