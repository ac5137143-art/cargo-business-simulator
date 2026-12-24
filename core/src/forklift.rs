mod fork {
    use super::WORLD;
    use jni::objects::{JClass, JFloatArray};
    use jni::sys::{jfloat, jint};
    use jni::JNIEnv;
    use rapier3d::na::{Isometry3, UnitQuaternion, Vector3};
    use rapier3d::prelude::*;
    use std::sync::Mutex;

    struct Fork { body: Option<RigidBodyHandle>, x: f32, y: f32, z: f32, yaw: f32, lift: f32, load: Option<usize>, held: bool }
    const START: Fork = Fork { body: None, x: -5.0, y: 0.0, z: -11.0, yaw: 0.0, lift: 0.1, load: None, held: false };
    static FORK: Mutex<Fork> = Mutex::new(START);

    #[no_mangle]
    pub extern "system" fn Java_com_cbs_game_Native_fork(env: JNIEnv, _c: JClass, dt: jfloat, drive: jfloat, steer: jfloat, lift: jfloat, grab: jint, out: JFloatArray) {
        let (Ok(mut g), Ok(mut f)) = (WORLD.lock(), FORK.lock()) else { return };
        let Some(w) = g.as_mut() else { return };
        if !f.body.and_then(|h| w.bodies.get(h)).map_or(false, |b| b.user_data == 777) {
            *f = START;
            let h = w.bodies.insert(RigidBodyBuilder::kinematic_position_based().translation(vector![f.x, 0.7, f.z]).user_data(777));
            w.colliders.insert_with_parent(ColliderBuilder::cuboid(0.55, 0.4, 0.8), h, &mut w.bodies);
            f.body = Some(h);
        }
        let dt = dt.min(0.05);
        f.yaw += steer * 1.6 * dt;
        let (s, c) = f.yaw.sin_cos();
        f.x = (f.x + s * drive * 4.0 * dt).clamp(-112.0, 112.0);
        f.z = (f.z + c * drive * 4.0 * dt).clamp(-112.0, 112.0);
        f.lift = (f.lift + lift * 1.1 * dt).clamp(0.05, 2.2);
        f.y = w.terrain.height_at(f.x, f.z);
        let rot = UnitQuaternion::from_axis_angle(&Vector3::y_axis(), f.yaw);
        let pos = Vector3::new(f.x, f.y, f.z);
        let tip = pos + rot * Vector3::new(0.0, f.lift, 1.7);
        if let Some(b) = f.body.and_then(|h| w.bodies.get_mut(h)) {
            b.set_next_kinematic_position(Isometry3::from_parts((pos + Vector3::new(0.0, 0.7, 0.0)).into(), rot));
        }
        let press = grab != 0 && !f.held;
        f.held = grab != 0;
        if press {
            let (next, kind) = match f.load.take() {
                Some(i) => (Some(i), RigidBodyType::Dynamic),
                None => {
                    f.load = w.cargo.iter().position(|c| {
                        let d = w.bodies[c.body].translation() - tip;
                        d.x * d.x + d.z * d.z < 2.0 && d.y.abs() < 1.2
                    });
                    (f.load, RigidBodyType::KinematicPositionBased)
                }
            };
            if let Some(h) = next.and_then(|i| w.cargo.get(i)).map(|c| c.body) {
                if let Some(b) = w.bodies.get_mut(h) { b.set_body_type(kind, true); }
            }
        }
        if let Some(c) = f.load.and_then(|i| w.cargo.get(i)) {
            let p = tip + Vector3::new(0.0, c.dims.y * 0.5 + 0.05, 0.0);
            if let Some(b) = w.bodies.get_mut(c.body) { b.set_next_kinematic_position(Isometry3::from_parts(p.into(), rot)); }
        }
        let _ = env.set_float_array_region(&out, 0, &[f.x, f.y + 0.6, f.z, s, c]);
    }

    pub fn draw(buf: &mut [f32], mut n: usize) -> usize {
        let Ok(f) = FORK.lock() else { return n };
        if f.body.is_none() { return n; }
        let rot = UnitQuaternion::from_axis_angle(&Vector3::y_axis(), f.yaw);
        let base = Vector3::new(f.x, f.y, f.z);
        let (yel, dark, steel) = ([0.95, 0.68, 0.08], [0.12, 0.12, 0.14], [0.55, 0.57, 0.62]);
        let mut add = |p: [f32; 3], s: [f32; 3], col: [f32; 3], wheel: bool| {
            if (n + 1) * 14 > buf.len() { return; }
            let q = base + rot * Vector3::from(p);
            let r = if wheel { rot * UnitQuaternion::from_axis_angle(&Vector3::z_axis(), 1.5708) } else { rot };
            buf[n * 14..n * 14 + 14].copy_from_slice(&[q.x, q.y, q.z, r.i, r.j, r.k, r.w, s[0], s[1], s[2], col[0], col[1], col[2], if wheel { 1.0 } else { 0.0 }]);
            n += 1;
        };
        add([0.0, 0.6, -0.1], [1.1, 0.6, 1.5], yel, false);
        add([0.0, 0.75, -0.95], [1.2, 0.8, 0.4], yel, false);
        add([0.0, 1.05, -0.25], [0.45, 0.35, 0.35], dark, false);
        add([0.0, 2.15, -0.1], [1.1, 0.1, 1.2], dark, false);
        for x in [-0.5, 0.5] {
            for z in [-0.65, 0.45] { add([x, 1.55, z], [0.08, 1.2, 0.08], dark, false); }
        }
        for x in [-0.62, 0.62] {
            for z in [-0.7, 0.5] {
                add([x, 0.32, z], [0.64, 0.28, 0.64], dark, true);
                add([x, 0.32, z], [0.3, 0.3, 0.3], steel, true);
            }
        }
        for x in [-0.38, 0.38] { add([x, 1.35, 0.85], [0.1, 2.4, 0.1], dark, false); }
        add([0.0, f.lift + 0.35, 0.95], [0.9, 0.6, 0.08], dark, false);
        for x in [-0.25, 0.25] { add([x, f.lift + 0.03, 1.55], [0.14, 0.07, 1.2], steel, false); }
        n
    }
}
