use rapier3d::na::{Unit, UnitQuaternion, Vector3};

use crate::straps::Link;
use crate::world::{World, DELIVERY_X, DELIVERY_Z};

fn quat_from_y(dir: Vector3<f32>) -> UnitQuaternion<f32> {
    let len = dir.norm();
    if len < 1e-6 {
        return UnitQuaternion::identity();
    }
    let d = dir / len;
    let y = Vector3::y();
    let dot = y.dot(&d).clamp(-1.0, 1.0);
    if dot > 0.99999 {
        return UnitQuaternion::identity();
    }
    if dot < -0.99999 {
        return UnitQuaternion::from_axis_angle(&Vector3::x_axis(), std::f32::consts::PI);
    }
    let axis = Unit::new_normalize(y.cross(&d));
    UnitQuaternion::from_axis_angle(&axis, dot.acos())
}

impl World {
    pub fn fill_objects(&self, buf: &mut [f32]) -> usize {
        let max = buf.len() / 14;
        let mut n = 0usize;
        {
            let mut push = |pos: Vector3<f32>,
                            rot: UnitQuaternion<f32>,
                            scale: Vector3<f32>,
                            color: [f32; 3],
                            shape: f32| {
                if n >= max {
                    return;
                }
                let o = n * 14;
                buf[o] = pos.x;
                buf[o + 1] = pos.y;
                buf[o + 2] = pos.z;
                buf[o + 3] = rot.i;
                buf[o + 4] = rot.j;
                buf[o + 5] = rot.k;
                buf[o + 6] = rot.w;
                buf[o + 7] = scale.x;
                buf[o + 8] = scale.y;
                buf[o + 9] = scale.z;
                buf[o + 10] = color[0];
                buf[o + 11] = color[1];
                buf[o + 12] = color[2];
                buf[o + 13] = shape;
                n += 1;
            };

            let tp = self.body_pos(self.truck.body);
            let tr = self.body_rot(self.truck.body);
            let body_col = [0.16, 0.36, 0.72];
            let dark = [0.12, 0.13, 0.15];
            let gray = [0.45, 0.47, 0.5];

            // Грузовик
            push(tp + tr * vector![0.0, -0.25, 0.0], tr, vector![1.9, 0.5, 4.6], dark, 0.0);
            push(tp + tr * vector![0.0, 0.03, -0.6], tr, vector![1.9, 0.06, 3.2], gray, 0.0);
            for sx in [-0.92f32, 0.92] {
                push(tp + tr * vector![sx, 0.25, -0.6], tr, vector![0.06, 0.44, 3.2], body_col, 0.0);
            }
            push(tp + tr * vector![0.0, 0.25, 0.98], tr, vector![1.9, 0.44, 0.06], body_col, 0.0);
            push(tp + tr * vector![0.0, 0.25, -2.2], tr, vector![1.9, 0.44, 0.06], body_col, 0.0);
            push(tp + tr * vector![0.0, 0.6, 1.5], tr, vector![1.8, 1.2, 1.7], [0.22, 0.5, 0.85], 0.0);
            push(tp + tr * vector![0.0, 0.85, 2.36], tr, vector![1.6, 0.5, 0.05], [0.1, 0.18, 0.3], 0.0);

            for w in self.truck.wheels.iter() {
                let q = tr
                    * UnitQuaternion::from_axis_angle(&Vector3::y_axis(), w.steer)
                    * UnitQuaternion::from_axis_angle(&Vector3::z_axis(), -std::f32::consts::FRAC_PI_2)
                    * UnitQuaternion::from_axis_angle(&Vector3::y_axis(), w.spin);
                push(
                    w.hub.coords,
                    q,
                    vector![
                        self.truck.spec.wheel_radius * 2.0,
                        self.truck.spec.wheel_width,
                        self.truck.spec.wheel_radius * 2.0
                    ],
                    [0.07, 0.07, 0.08],
                    1.0,
                );
            }

            // Грузы
            for c in self.cargo.iter() {
                let p = self.body_pos(c.body);
                let r = self.body_rot(c.body);
                let base = c.kind.color();
                let d = c.damage;
                let col = [
                    base[0] * (1.0 - d) + 0.85 * d,
                    base[1] * (1.0 - d) + 0.1 * d,
                    base[2] * (1.0 - d) + 0.1 * d,
                ];
                push(p, r, c.dims, col, 0.0);
            }

            // Ремни и стропы
            for l in self.straps.iter().chain(self.crane.slings.iter()) {
                if l.broken {
                    continue;
                }
                if let Some((wa, wb)) = self.link_endpoints(l) {
                    let dir = wb - wa;
                    let len = dir.norm();
                    if len < 0.02 {
                        continue;
                    }
                    let mid = (wa + wb) * 0.5;
                    let q = quat_from_y(dir);
                    let col = if l.tension > l.max_force * 0.7 {
                        [0.95, 0.2, 0.1]
                    } else {
                        [0.95, 0.8, 0.15]
                    };
                    push(mid, q, vector![0.05, len, 0.05], col, 1.0);
                }
            }

            // Кран
            let hook = self.body_pos(self.crane.hook);
            let steel = [0.55, 0.58, 0.62];
            let yellow = [0.92, 0.72, 0.1];
            let ident = UnitQuaternion::identity();
            for sx in [-10.6f32, 10.6] {
                push(vector![sx, 6.2, -3.0], ident, vector![0.4, 0.3, 21.0], steel, 0.0);
                for sz in [-13.0f32, 7.0] {
                    push(vector![sx, 3.1, sz], ident, vector![0.5, 6.2, 0.5], steel, 0.0);
                }
            }
            push(vector![0.0, 6.1, hook.z], ident, vector![21.6, 0.4, 0.7], yellow, 0.0);
            push(vector![hook.x, 5.85, hook.z], ident, vector![1.2, 0.6, 1.2], [0.85, 0.6, 0.1], 0.0);
            push(hook, ident, vector![0.5, 0.35, 0.5], [0.2, 0.2, 0.22], 0.0);
            let cable_top = vector![hook.x, 5.55, hook.z];
            let cable_bot = vector![hook.x, hook.y + 0.25, hook.z];
            let cdir = cable_bot - cable_top;
            if cdir.norm() > 0.05 {
                push(
                    (cable_top + cable_bot) * 0.5,
                    quat_from_y(cdir),
                    vector![0.06, cdir.norm(), 0.06],
                    [0.15, 0.15, 0.15],
                    1.0,
                );
            }

            // Зона доставки
            let dy = self.terrain.height_at(DELIVERY_X, DELIVERY_Z);
            let zone_col = if self.job_done {
                [0.95, 0.8, 0.2]
            } else {
                [0.2, 0.8, 0.3]
            };
            push(
                vector![DELIVERY_X, dy + 0.06, DELIVERY_Z],
                ident,
                vector![12.0, 0.06, 12.0],
                zone_col,
                0.0,
            );
            push(
                vector![0.0, 0.03, -3.0],
                ident,
                vector![19.0, 0.04, 15.0],
                [0.32, 0.33, 0.35],
                0.0,
            );
        }
        n
    }

    fn link_endpoints(&self, l: &Link) -> Option<(Vector3<f32>, Vector3<f32>)> {
        let pa = self.body_pos(l.body_a);
        let ra = self.body_rot(l.body_a);
        let pb = self.body_pos(l.body_b);
        let rb = self.body_rot(l.body_b);
        Some((pa + ra * l.local_a, pb + rb * l.local_b))
    }

    pub fn hud(&self, out: &mut [f32]) {
        for v in out.iter_mut() {
            *v = 0.0;
        }
        if out.len() < 12 {
            return;
        }
        out[0] = self.truck.speed * 3.6;
        out[1] = self.cargo.len() as f32;
        out[2] = self.straps.iter().filter(|s| !s.broken).count() as f32;
        let mut dsum = 0.0;
        let mut dcnt = 0.0;
        for c in &self.cargo {
            dsum += c.damage;
            dcnt += 1.0;
        }
        out[3] = if dcnt > 0.0 { dsum / dcnt } else { 0.0 };
        out[4] = self.money;
        out[5] = self.straps.iter().map(|s| s.tension).fold(0.0, f32::max);
        out[6] = if self.crane.is_busy() { 1.0 } else { 0.0 };
        out[7] = if self.job_done { 1.0 } else { 0.0 };
        out[8] = self.in_bed_count() as f32;
        out[9] = self.last_payout;
        out[10] = self.message_timer;
        out[11] = self.truck.steer;
    }

    pub fn truck_pose(&self, out: &mut [f32]) {
        let p = self.body_pos(self.truck.body);
        let f = self.truck.forward;
        if out.len() >= 7 {
            out[0] = p.x;
            out[1] = p.y;
            out[2] = p.z;
            out[3] = f.x;
            out[4] = f.y;
            out[5] = f.z;
            out[6] = self.truck.speed;
        }
    }

    pub fn terrain_info(&self, out: &mut [f32]) {
        let info = self.terrain.info_flat();
        for (i, v) in info.iter().enumerate() {
            if i < out.len() {
                out[i] = *v;
            }
        }
    }

    pub fn fill_heights(&self, out: &mut [f32]) {
        for (i, h) in self.terrain.heights.iter().enumerate() {
            if i < out.len() {
                out[i] = *h;
            }
        }
    }

    pub fn message(&self) -> &str {
        if self.message_timer > 0.0 {
            &self.message
        } else {
            ""
        }
    }

    pub fn set_money(&mut self, m: f32) {
        self.money = m.max(0.0);
    }

    pub fn truck_position(&self) -> Vector3<f32> {
        self.body_pos(self.truck.body)
    }

    pub fn truck_speed(&self) -> f32 {
        self.truck.speed
    }

    pub fn cargo_damage(&self, i: usize) -> f32 {
        self.cargo.get(i).map(|c| c.damage).unwrap_or(0.0)
    }

    pub fn cargo_position(&self, i: usize) -> Vector3<f32> {
        self.cargo
            .get(i)
            .map(|c| self.body_pos(c.body))
            .unwrap_or_else(Vector3::zeros)
    }

    pub fn terrain_height(&self, x: f32, z: f32) -> f32 {
        self.terrain.height_at(x, z)
    }

    pub fn strapped_count(&self) -> usize {
        self.straps.iter().filter(|s| !s.broken).count()
    }

    pub fn crane_idle(&self) -> bool {
        self.crane.state == crate::crane::CraneState::Idle
    }

    pub fn money(&self) -> f32 {
        self.money
    }

    pub fn job_done(&self) -> bool {
        self.job_done
    }

    pub fn teleport_truck(&mut self, x: f32, z: f32) {
        let old = self.truck_position();
        let y = self.terrain.height_at(x, z) + 1.0;
        let delta = vector![x - old.x, y - old.y, z - old.z];
        let in_bed: Vec<usize> = (0..self.cargo.len())
            .filter(|&i| self.cargo_in_bed(i))
            .collect();
        self.truck.reset(&mut self.bodies, vector![x, y, z]);
        for i in in_bed {
            let body = self.cargo[i].body;
            let p = self.body_pos(body);
            if let Some(rb) = self.bodies.get_mut(body) {
                rb.set_translation(p + delta, true);
                rb.set_linvel(Vector3::zeros(), true);
                rb.set_angvel(Vector3::zeros(), true);
            }
        }
    }

    pub fn test_drop_cargo(&mut self, i: usize, height: f32) {
        if let Some(c) = self.cargo.get(i) {
            let p = self.body_pos(c.body);
            if let Some(rb) = self.bodies.get_mut(c.body) {
                rb.set_translation(vector![p.x, p.y + height, p.z], true);
                rb.set_linvel(Vector3::zeros(), true);
            }
        }
    }
}
