mod stream {
    use super::WORLD;
    use crate::world::World;
    use jni::objects::{JClass, JFloatArray};
    use jni::sys::jfloat;
    use jni::JNIEnv;
    use rapier3d::prelude::*;
    use std::sync::atomic::{AtomicBool, Ordering::SeqCst};
    use std::sync::Mutex;

    static BASE: Mutex<(u8, Vec<[f32; 3]>)> = Mutex::new((255, Vec::new()));
    static READY: Mutex<Option<(f32, f32, Vec<f32>, SharedShape)>> = Mutex::new(None);
    static BUSY: AtomicBool = AtomicBool::new(false);

    // called every frame: handling assist, delivery, and ground streaming on a background thread
    #[no_mangle]
    pub extern "system" fn Java_com_cbs_game_Native_stream(env: JNIEnv, _c: JClass, x: jfloat, z: jfloat, out: JFloatArray) {
        let (Ok(mut g), Ok(mut base)) = (WORLD.lock(), BASE.lock()) else { return };
        let Some(w) = g.as_mut() else { return };
        if base.0 != w.region { *base = (w.region, w.ev.clone()); }
        steady(w);
        deliver(w);
        let half = crate::terrain::TERRAIN_SIZE * 0.5;
        let next = READY.lock().ok().and_then(|mut r| r.take());
        if let Some((ox, oz, h, shape)) = next { apply(w, &base.1, ox, oz, h, shape); }
        if ((x - w.terrain.ox - half).abs() > 180.0 || (z - w.terrain.oz - half).abs() > 180.0) && !BUSY.swap(true, SeqCst) {
            let snap = |v: f32| (v.clamp(-49_000.0, 49_000.0) / 200.0).round() * 200.0;
            let (ox, oz) = (snap(x) - half, snap(z) - half);
            let (nx, nz, cell, region) = (w.terrain.nx, w.terrain.nz, w.terrain.cell, w.region);
            std::thread::spawn(move || {
                let heights: Vec<f32> = (0..nx * nz).map(|i| crate::terrain::raw_height(ox + (i / nz) as f32 * cell, oz + (i % nz) as f32 * cell, region)).collect();
                let t = crate::terrain::Terrain { nx, nz, cell, ox, oz, heights };
                let (v, i) = t.vertices_and_indices();
                if let (Ok(shape), Ok(mut r)) = (SharedShape::trimesh(v, i), READY.lock()) { *r = Some((ox, oz, t.heights, shape)); }
                BUSY.store(false, SeqCst);
            });
        }
        let _ = env.set_float_array_region(&out, 0, &[w.terrain.ox, w.terrain.oz]);
    }

    // no launching off bumps, no flipping, a little downforce
    fn steady(w: &mut World) {
        let ground = &w.terrain;
        let Some(b) = w.bodies.get_mut(w.truck.body) else { return };
        let p = b.translation().clone();
        if p.y - ground.height_at(p.x, p.z) > 2.2 { return; }
        let (v, a, m) = (b.linvel().clone(), b.angvel().clone(), b.mass());
        b.apply_impulse(vector![0.0, -v.x.hypot(v.z) * m * 0.2 / 60.0, 0.0], true);
        if v.y > 1.0 { b.set_linvel(vector![v.x, 1.0, v.z], true); }
        b.set_angvel(vector![a.x * 0.88, a.y, a.z * 0.88], true);
    }

    // any box still on the truck counts; pay follows distance, boxes and damage
    fn deliver(w: &mut World) {
        if w.job_done { return; }
        let t = w.bodies[w.truck.body].translation().clone();
        let (dx, dz) = crate::world::dest();
        if (t.x - dx).hypot(t.z - dz) > 18.0 { return; }
        let loaded: Vec<usize> = (0..w.cargo.len()).filter(|&i| (w.bodies[w.cargo[i].body].translation() - t).norm() < 3.5).collect();
        if loaded.is_empty() { return; }
        let damage = loaded.iter().map(|&i| w.cargo[i].damage).sum::<f32>() / loaded.len() as f32;
        let fast = crate::world::JOB_MS.swap(0, SeqCst) as f32 / 1000.0 <= crate::world::time_limit();
        let pay = (150.0 + dx.hypot(dz) * 0.4) * (loaded.len() as f32 / 3.0).min(1.0) * (1.2 - damage) * if fast { 1.3 } else { 1.0 };
        w.money += pay;
        w.last_payout = pay;
        w.job_done = true;
        w.straps.clear();
        for i in loaded {
            if let Some(b) = w.bodies.get_mut(w.cargo[i].body) {
                b.set_translation(vector![0.0, -500.0, 0.0], false);
                b.set_enabled(false);
            }
        }
    }

    fn apply(w: &mut World, base: &[[f32; 3]], ox: f32, oz: f32, heights: Vec<f32>, shape: SharedShape) {
        w.terrain.ox = ox;
        w.terrain.oz = oz;
        w.terrain.heights = heights;
        let found = w.colliders.iter().find(|(_, c)| c.shape().as_trimesh().is_some() && c.compute_aabb().half_extents().x > 100.0).map(|(h, _)| h);
        if let Some(c) = found.and_then(|h| w.colliders.get_mut(h)) { c.set_shape(shape); }
        for (_, c) in w.colliders.iter_mut() {
            if c.shape().as_cuboid().map_or(false, |s| s.half_extents.x.max(s.half_extents.z) > 400.0) { c.set_enabled(false); }
        }
        let half = crate::terrain::TERRAIN_SIZE * 0.5;
        let inside = |px: f32, pz: f32| (px - ox - half).abs() < half - 10.0 && (pz - oz - half).abs() < half - 10.0;
        for (_, b) in w.bodies.iter_mut() {
            if b.is_dynamic() { let p = b.translation().clone(); b.set_enabled(p.y > -100.0 && inside(p.x, p.z)); b.wake_up(true); }
        }
        let mut ev: Vec<[f32; 3]> = base.iter().filter(|t| inside(t[0], t[1])).cloned().collect();
        let step = 45.0;
        for a in ((ox / step) as i32)..=(((ox + 2.0 * half) / step) as i32) {
            for b in ((oz / step) as i32)..=(((oz + 2.0 * half) / step) as i32) {
                let r = |k: u32| {
                    let mut n = (a as u32).wrapping_mul(73856093) ^ (b as u32).wrapping_mul(19349663) ^ k.wrapping_mul(83492791);
                    n ^= n >> 13;
                    n = n.wrapping_mul(1274126177);
                    (n >> 8) as f32 / 16777216.0
                };
                let (tx, tz) = ((a as f32 + r(1)) * step, (b as f32 + r(2)) * step);
                if ev.len() < 250 && (tx.abs() > 480.0 || tz.abs() > 480.0) && inside(tx, tz) && r(3) < crate::terrain::map_forest(tx, tz).unwrap_or(0.6) {
                    ev.push([tx, tz, 6.5 + 4.5 * r(4)]);
                }
            }
        }
        w.ev = ev;
    }
}
