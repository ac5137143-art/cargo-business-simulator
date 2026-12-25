mod stream {
    use super::WORLD;
    use jni::objects::{JClass, JFloatArray};
    use jni::sys::jfloat;
    use jni::JNIEnv;
    use std::sync::Mutex;

    // trees of the starting area, remembered per region
    static BASE: Mutex<(u8, Vec<[f32; 3]>)> = Mutex::new((255, Vec::new()));

    #[no_mangle]
    pub extern "system" fn Java_com_cbs_game_Native_stream(env: JNIEnv, _c: JClass, x: jfloat, z: jfloat, out: JFloatArray) {
        let (Ok(mut g), Ok(mut base)) = (WORLD.lock(), BASE.lock()) else { return };
        let Some(w) = g.as_mut() else { return };
        if base.0 != w.region { *base = (w.region, w.ev.clone()); }
        let half = crate::terrain::TERRAIN_SIZE * 0.5;
        // about 100 x 100 km: beyond this f32 physics gets too coarse
        let snap = |v: f32| (v.clamp(-49_000.0, 49_000.0) / 200.0).round() * 200.0;
        let (cx, cz) = (snap(x), snap(z));
        let (ox, oz) = (cx - half, cz - half);
        let _ = env.set_float_array_region(&out, 0, &[ox, oz]);
        if ox == w.terrain.ox && oz == w.terrain.oz { return; }
        w.terrain.ox = ox;
        w.terrain.oz = oz;
        let (nx, nz, cell, region) = (w.terrain.nx, w.terrain.nz, w.terrain.cell, w.region);
        let h: Vec<f32> = (0..nx * nz).map(|i| crate::terrain::raw_height(ox + (i / nz) as f32 * cell, oz + (i % nz) as f32 * cell, region)).collect();
        w.set_map_heights(h);
        for (_, c) in w.colliders.iter_mut() {
            if c.shape().as_cuboid().map_or(false, |s| s.half_extents.x.max(s.half_extents.z) > 400.0) { c.set_enabled(false); }
        }
        let inside = |px: f32, pz: f32| (px - cx).abs() < half - 10.0 && (pz - cz).abs() < half - 10.0;
        // cargo left behind sleeps until the ground under it is loaded again
        for (_, b) in w.bodies.iter_mut() {
            if b.is_dynamic() { let p = *b.translation(); b.set_enabled(inside(p.x, p.z)); }
        }
        let mut ev: Vec<[f32; 3]> = base.1.iter().filter(|t| inside(t[0], t[1])).cloned().collect();
        let step = 40.0;
        for a in ((ox / step) as i32)..=(((ox + 2.0 * half) / step) as i32) {
            for b in ((oz / step) as i32)..=(((oz + 2.0 * half) / step) as i32) {
                let r = |k: u32| {
                    let mut n = (a as u32).wrapping_mul(73856093) ^ (b as u32).wrapping_mul(19349663) ^ k.wrapping_mul(83492791);
                    n ^= n >> 13;
                    n = n.wrapping_mul(1274126177);
                    (n >> 8) as f32 / 16777216.0
                };
                let (tx, tz) = ((a as f32 + r(1)) * step, (b as f32 + r(2)) * step);
                let density = if tx > 1500.0 { 0.04 } else if tz < -1500.0 { 0.35 } else { 0.65 };
                if ev.len() < 600 && (tx.abs() > 480.0 || tz.abs() > 480.0) && inside(tx, tz) && r(3) < density && crate::terrain::road_dist(tx, tz) > 9.0 {
                    ev.push([tx, tz, 6.5 + 4.5 * r(4)]);
                }
            }
        }
        w.ev = ev;
    }
}
