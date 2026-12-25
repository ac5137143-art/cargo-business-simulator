# speed fix and delivery orders (replaces the dead map-download patch)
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
pub const POINTS: [(f32, f32); 4] = [(DELIVERY_X, DELIVERY_Z), (70.0, 15.0), (0.0, -60.0), (-70.0, 15.0)];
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
