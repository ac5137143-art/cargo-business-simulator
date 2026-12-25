from pathlib import Path

def sub(path, old, new):
    p = Path(path)
    s = p.read_text()
    assert old in s, old
    p.write_text(s.replace(old, new, 1))

# forklift
jni = Path('core/src/jni.rs')
jni.write_text(jni.read_text() + '\ninclude!("forklift.rs");\n')
sub(jni, 'Some(w) => w.fill_objects(&mut buf)', 'Some(w) => { let n = w.fill_objects(&mut buf); fork::draw(&mut buf, n) }')

# landscape: straight flat roads, smooth hills, mountains outside the ring road
T = Path('core/src/terrain.rs')
s = T.read_text()
s = s[:s.index('fn raw_height')] + '''pub fn road_dist(x: f32, z: f32) -> f32 {
    let mut d = ring_sd(x, z).abs();
    if z > -3.0 && z < 90.0 { d = d.min(x.abs()); }
    if x.abs() < 70.0 { d = d.min(z.abs()); }
    d
}

fn ring_sd(x: f32, z: f32) -> f32 {
    let (qx, qz) = (x.abs() - 40.0, (z - 15.0).abs() - 45.0);
    qx.max(0.0).hypot(qz.max(0.0)) + qx.max(qz).min(0.0) - 30.0
}

fn raw_height(x: f32, z: f32, region: u8) -> f32 {
    let (hill, peak) = match region { 1 => (1.5, 10.0), 2 => (4.5, 34.0), _ => (3.0, 26.0) };
    let rolling = (fbm(x * 0.018 + 11.3, z * 0.018 + 4.7) - 0.45) * 2.0 * hill;
    let mountains = smoothstep(7.0, 45.0, ring_sd(x, z)) * peak * (0.3 + 0.9 * fbm(x * 0.024 + 5.0, z * 0.024 + 1.0));
    let flat = smoothstep(7.0, 22.0, road_dist(x, z))
        * smoothstep(18.0, 32.0, x.hypot(z))
        * smoothstep(9.0, 20.0, x.hypot(z - 90.0));
    (rolling + mountains).max(-2.0) * flat
}

''' + s[s.index('pub struct Terrain'):]
T.write_text(s)

# old box road
r = Path('core/src/render.rs')
r.write_text(''.join(l for l in r.read_text().splitlines(True) if 'vector![7.5, 0.05, 78.0]' not in l))

# ground editing keeps vehicles in place; no trees on roads
W = Path('core/src/world.rs')
s = W.read_text()
i = s.index('let mut old', s.index('fn set_map_heights'))
j = s.index('\n', s.index('self.truck.reset(', i)) + 1
s = s[:i] + '''let (v, i) = self.terrain.vertices_and_indices();
        if let Ok(shape) = SharedShape::trimesh(v, i) {
            let found = self.colliders.iter().find(|(_, c)| c.shape().as_trimesh().is_some() && c.compute_aabb().half_extents().x > 100.0).map(|(h, _)| h);
            if let Some(c) = found.and_then(|h| self.colliders.get_mut(h)) { c.set_shape(shape); }
        }
        for (_, b) in self.bodies.iter_mut() { b.wake_up(true); }
''' + s[j:]
W.write_text(s)
sub(W, 'if in_zones(mud, x, z) { continue; }', 'if in_zones(mud, x, z) || crate::terrain::road_dist(x, z) < 8.0 { continue; }')

# truck handling
V = 'core/src/vehicle.rs'
for old, new in (
        ('suspend_rest: 0.6,', 'suspend_rest: 0.57,'),
        ('suspend_k: 24000.0,', 'suspend_k: 38000.0,'),
        ('suspend_c: 2800.0,', 'suspend_c: 5200.0,'),
        ('steer_rate: 2.1,', 'steer_rate: 1.6,'),
        ('.can_sleep(false)', '.can_sleep(false).angular_damping(0.8)'),
        ('speed.abs() * 0.03', 'speed * speed * 0.006'),
        ('-v_l * 3800.0).clamp(-grip_lat * spring, grip_lat * spring)', '-v_l * 6000.0).clamp(-grip_lat * spring * 1.15, grip_lat * spring * 1.15)'),
        ('drive * 0.5 }', 'drive * 0.34 }'),
        ('long_f -= v_f.signum() * roll;', 'long_f -= v_f.clamp(-1.0, 1.0) * roll;\n                        if thr == 0.0 && v_f.abs() < 1.5 { long_f -= v_f * 2500.0; }'),
        # tyre forces act higher up, so the truck leans and tips less
        ('Point3::new(contact_point.x, contact_point.y, contact_point.z),\n                            wheel_fwd', 'Point3::from(contact_point + up * 0.55),\n                            wheel_fwd'),
        # no hidden mud on asphalt
        ('m[2] * m[2] {', 'm[2] * m[2] && crate::terrain::road_dist(contact_point.x, contact_point.z) > 4.2 {')):
    sub(V, old, new)
