# speed, delivery orders, 1x1 km world, no mud
from pathlib import Path

def sub(path, old, new):
    p = Path(path)
    s = p.read_text()
    assert old in s, old
    p.write_text(s.replace(old, new, 1))

V = 'core/src/vehicle.rs'
sub(V, '(0.02 * v.norm())', '(0.0004 * v.norm())')
sub(V, 'max_speed: 26.0', 'max_speed: 42.0')
sub(V, 'engine_force: 9500.0', 'engine_force: 10500.0')
sub(V, '(1.0 - (v_f.abs() / max_sp))', '(1.0 - (v_f.abs() / max_sp).powi(3))')

W = 'core/src/world.rs'
sub(W, 'pub const DELIVERY_Z: f32 = 90.0;', '''pub const DELIVERY_Z: f32 = 90.0;
use std::sync::atomic::{AtomicU32, AtomicUsize, Ordering::Relaxed};
pub const POINTS: [(f32, f32); 4] = [(DELIVERY_X, DELIVERY_Z), (400.0, 0.0), (0.0, -400.0), (-400.0, 0.0)];
pub static DEST: AtomicUsize = AtomicUsize::new(0);
pub static JOB_MS: AtomicU32 = AtomicU32::new(0);
pub fn dest() -> (f32, f32) { POINTS[DEST.load(Relaxed) % 4] }
pub fn time_limit() -> f32 { let (x, z) = dest(); 25.0 + x.hypot(z) / 5.0 }''')
sub(W, 'let dt = frame_dt.clamp(0.0, 0.1);', 'let dt = frame_dt.clamp(0.0, 0.1);\n        if !self.job_done && self.in_bed_count() >= REQUIRED_CARGO { JOB_MS.fetch_add((dt * 1000.0) as u32, Relaxed); }')
sub(W, 'if (tp.x - DELIVERY_X).abs() < 9.0 && (tp.z - DELIVERY_Z).abs() < 9.0', 'let (dx, dz) = dest();\n        if (tp.x - dx).abs() < 9.0 && (tp.z - dz).abs() < 9.0')
sub(W, 'let payout = 1800.0 * (1.0 - avg) + 600.0;', '''let base = 600.0 + dx.hypot(dz) * 14.0;
            let fast = JOB_MS.swap(0, Relaxed) as f32 / 1000.0 <= time_limit();
            let payout = base * (1.5 - avg) + if fast { base * 0.5 } else { 0.0 };''')
sub(W, 'fn new_job(&mut self) { self.job_done = false;', 'fn new_job(&mut self) { if self.job_done { DEST.fetch_add(1, Relaxed); } JOB_MS.store(0, Relaxed); self.job_done = false;')

# destination pad, beacon and HUD data
R = Path('core/src/render.rs')
s = R.read_text()
s = s.replace('vector![DELIVERY_X, ', 'vector![crate::world::dest().0, ').replace(', DELIVERY_Z]', ', crate::world::dest().1]')
R.write_text(s)
sub(R, 'zone_col, 0.0);', 'zone_col, 0.0);\n            push(vector![crate::world::dest().0 + 7.5, 6.0, crate::world::dest().1], ident, vector![0.6, 12.0, 0.6], [0.2, 0.95, 0.35], 0.0);')
sub(R, 'out[10] = self.message_timer;', '''out[10] = self.message_timer;
        if out.len() >= 16 {
            let (x, z) = crate::world::dest();
            let p = self.body_pos(self.truck.body);
            let f = self.body_rot(self.truck.body) * vector![0.0, 0.0, 1.0];
            let (tx, tz) = (x - p.x, z - p.z);
            let angle = (f.z * tx - f.x * tz).atan2(f.x * tx + f.z * tz);
            out[12] = (crate::world::DEST.load(std::sync::atomic::Ordering::Relaxed) % 4) as f32;
            out[13] = (crate::world::time_limit() - crate::world::JOB_MS.load(std::sync::atomic::Ordering::Relaxed) as f32 / 1000.0).max(0.0);
            out[14] = tx.hypot(tz);
            out[15] = (angle / std::f32::consts::FRAC_PI_4).round().rem_euclid(8.0);
        }''')

# 1 x 1 km world with roads to the edges
T = 'core/src/terrain.rs'
sub(T, 'TERRAIN_SIZE: f32 = 240.0', 'TERRAIN_SIZE: f32 = 1000.0')
sub(T, 'TERRAIN_RES: usize = 121', 'TERRAIN_RES: usize = 251')
sub('scripts/patch_android8.py', 'if z > -3.0 && z < 90.0 {', 'if z.abs() < 480.0 {')
sub('scripts/patch_android8.py', 'if x.abs() < 70.0 {', 'if x.abs() < 480.0 {')

w = Path(W)
s = w.read_text()
i = s.index('let walls = [')
j = s.index('\n', i)
s = s[:i] + s[i:j].replace('119.0', '499.0').replace('120.0', '500.0') + s[j:]
s = s.replace('-112.0 + 224.0 * rnd()', '-480.0 + 960.0 * rnd()')
s = s.replace('_ => 155 };', '_ => 155 };\n    let target = target * 2;', 1)
# most trees grow along the roads
s = s.replace('if in_zones(mud, x, z) { continue; }', 'if crate::terrain::road_dist(x, z) > 45.0 && rnd() < 0.85 { continue; }\n        if in_zones(mud, x, z) { continue; }', 1)
# no mud at all
i = s.index('let mud: Vec<[f32; 3]> = match region {')
j = s.index('let ev = gen_veg', i)
s = s[:i] + 'let mud: Vec<[f32; 3]> = Vec::new();\n        ' + s[j:]
w.write_text(s)

sub('core/src/jni.rs', '[0.0f32; 1 + 200 * 3]', '[0.0f32; 1 + 600 * 3]')
sub('core/src/jni.rs', '.min(200)', '.min(600)')
fk = Path('core/src/forklift.rs')
fk.write_text(fk.read_text().replace('-112.0, 112.0', '-480.0, 480.0'))
