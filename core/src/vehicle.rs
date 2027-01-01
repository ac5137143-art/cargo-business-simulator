use crate::world::Input;
use rapier3d::na::{Point3, UnitQuaternion, Vector3};
use rapier3d::prelude::*;

pub struct TruckSpec {
    pub wheel_radius: f32,
    pub wheel_width: f32,
    pub suspend_rest: f32,
    pub suspend_k: f32,
    pub suspend_c: f32,
    pub engine_force: f32,
    pub brake_force: f32,
    pub max_steer: f32,
    pub steer_rate: f32,
    pub max_speed: f32,
    pub grip: f32,
    pub wheel_attach: [Vector3<f32>; 4],
}

impl Default for TruckSpec {
    fn default() -> Self {
        Self {
            wheel_radius: 0.36,
            wheel_width: 0.28,
            suspend_rest: 0.57,
            suspend_k: 38000.0,
            suspend_c: 5200.0,
            engine_force: 10500.0,
            brake_force: 7200.0,
            max_steer: 0.5,
            steer_rate: 1.6,
            max_speed: 42.0,
            grip: 0.95,
            wheel_attach: [
                vector![-0.82, 0.0, 1.45],
                vector![0.82, 0.0, 1.45],
                vector![-0.82, 0.0, -1.5],
                vector![0.82, 0.0, -1.5],
            ],
        }
    }
}

#[derive(Clone, Copy, Default)]
pub struct WheelState {
    pub hub: Point3<f32>,
    pub steer: f32,
    pub spin: f32,
    pub load: f32,
    pub contact: bool,
}

pub struct Truck {
    pub body: RigidBodyHandle,
    pub spec: TruckSpec,
    pub steer: f32,
    pub wheels: [WheelState; 4],
    pub speed: f32,
    pub forward: Vector3<f32>,
}

impl Truck {
    pub fn spawn(
        bodies: &mut RigidBodySet,
        colliders: &mut ColliderSet,
        pos: Vector3<f32>,
    ) -> Self {
        let body = bodies.insert(
            RigidBodyBuilder::dynamic()
                .translation(pos)
                .can_sleep(false).angular_damping(0.15)
                .build(),
        );

        let chassis = ColliderBuilder::cuboid(0.95, 0.25, 2.3)
            .translation(vector![0.0, -0.25, 0.0]).density(400.0).friction(0.7).build();
        colliders.insert_with_parent(chassis, body, bodies);

        // Кузов пикапа: пол и борта только в зоне кузова (позади кабины)
        let floor = ColliderBuilder::cuboid(0.95, 0.03, 0.92)
            .translation(vector![0.0, 0.03, -1.27]).density(300.0).friction(0.9).build();
        colliders.insert_with_parent(floor, body, bodies);
        for sx in [-0.92f32, 0.92] {
            let side = ColliderBuilder::cuboid(0.03, 0.22, 0.92)
                .translation(vector![sx, 0.25, -1.27]).density(250.0).friction(0.8).build();
            colliders.insert_with_parent(side, body, bodies);
        }
        let front_wall = ColliderBuilder::cuboid(0.95, 0.22, 0.03)
            .translation(vector![0.0, 0.25, -0.34]).density(250.0).build();
        colliders.insert_with_parent(front_wall, body, bodies);
        let rear_wall = ColliderBuilder::cuboid(0.95, 0.22, 0.03)
            .translation(vector![0.0, 0.25, -2.2]).density(250.0).build();
        colliders.insert_with_parent(rear_wall, body, bodies);

        // Кабина и капот по габаритам модели
        let cabin = ColliderBuilder::cuboid(0.9, 0.33, 0.7)
            .translation(vector![0.0, 0.33, 0.9]).density(100.0).friction(0.6).build();
        colliders.insert_with_parent(cabin, body, bodies);
        let hood = ColliderBuilder::cuboid(0.88, 0.2, 0.42)
            .translation(vector![0.0, 0.05, 1.95]).density(60.0).friction(0.6).build();
        colliders.insert_with_parent(hood, body, bodies);

        let spec = TruckSpec::default();
        let mut wheels = [WheelState::default(); 4];
        for (i, w) in wheels.iter_mut().enumerate() {
            w.hub = Point3::new(
                pos.x + spec.wheel_attach[i].x,
                pos.y + spec.wheel_attach[i].y - spec.suspend_rest,
                pos.z + spec.wheel_attach[i].z,
            );
        }

        Self { body, spec, steer: 0.0, wheels, speed: 0.0, forward: Vector3::z() }
    }

    #[allow(clippy::too_many_arguments)]
    pub fn apply_forces(
        &mut self,
        dt: f32,
        input: &Input,
        bodies: &mut RigidBodySet,
        colliders: &ColliderSet,
        broad_phase: &BroadPhaseBvh,
        narrow_phase: &NarrowPhase,
        mud: &[[f32; 3]],
    ) {
        let (trans, rot, linvel, angvel, mass) = {
            let rb = match bodies.get(self.body) { Some(b) => b, None => return };
            (*rb.translation(), *rb.rotation(), *rb.linvel(), *rb.angvel(), rb.mass())
        };

        let up = rot * Vector3::y();
        let down = -up;
        let fwd_body = rot * Vector3::z();
        let speed = linvel.dot(&fwd_body);

        let max_steer = self.spec.max_steer / (1.0 + speed * speed * 0.006);
        let target_steer = input.steer.clamp(-1.0, 1.0) * max_steer;
        let max_delta = self.spec.steer_rate * dt;
        self.steer += (target_steer - self.steer).clamp(-max_delta, max_delta);

        let mut impulses: Vec<(Point3<f32>, Vector3<f32>)> = Vec::with_capacity(8);

        {
            let filter = QueryFilter::new().exclude_rigid_body(self.body);
            let qp = broad_phase.as_query_pipeline(
                narrow_phase.query_dispatcher(), bodies, colliders, filter);

            for i in 0..4 {
                let attach = trans + rot * self.spec.wheel_attach[i];
                let ray = Ray::new(Point3::new(attach.x, attach.y, attach.z), down);
                let max_toi = self.spec.suspend_rest + self.spec.wheel_radius + 0.25;
                let hit = qp.cast_ray_and_get_normal(&ray, max_toi, true);

                let front = i < 2;
                let steer_angle = if front { self.steer } else { 0.0 };
                let wheel_fwd = rot
                    * (UnitQuaternion::from_axis_angle(&Vector3::y_axis(), steer_angle) * Vector3::z());
                let wheel_right = up.cross(&wheel_fwd);

                let mut hub = attach + down * self.spec.suspend_rest;
                let mut contact = false;
                let mut load = 0.0f32;
                let mut v_f = 0.0f32;

                if let Some((_handle, inter)) = hit {
                    let toi = inter.time_of_impact;
                    let comp = (self.spec.suspend_rest + self.spec.wheel_radius - toi)
                        .clamp(0.0, self.spec.suspend_rest);
                    if comp > 0.0 {
                        contact = true;
                        hub = attach + down * (toi - self.spec.wheel_radius);
                        let contact_point = attach + down * toi;
                        let mut mudf = 1.0f32;
                        for m in mud {
                            let dx = contact_point.x - m[0];
                            let dz = contact_point.z - m[1];
                            if dx * dx + dz * dz < m[2] * m[2] && crate::terrain::road_dist(contact_point.x, contact_point.z) > 4.2 { mudf = 0.45; break; }
                        }
                        let rel = contact_point - trans;
                        let v = linvel + angvel.cross(&rel);
                        let v_up = v.dot(&up);
                        let spring = (self.spec.suspend_k * comp - self.spec.suspend_c * v_up)
                            .clamp(0.0, mass * 9.81 * 3.0);
                        load = spring;
                        impulses.push((
                            Point3::new(contact_point.x, contact_point.y, contact_point.z),
                            up * (spring * dt),
                        ));

                        v_f = v.dot(&wheel_fwd);
                        let v_l = v.dot(&wheel_right);
                        let mu_load = (mudf * spring).max(1.0);

                        let thr = input.throttle.clamp(-1.0, 1.0);
                        let max_sp = if thr < 0.0 { 7.0 } else { self.spec.max_speed };
                        let taper = (1.0 - (v_f.abs() / max_sp).powi(3)).clamp(0.0, 1.0);
                        let drive = thr * self.spec.engine_force * (0.55 + 0.45 * mudf) * taper;
                        let mut long_f = if !front { drive * 0.34 } else { drive * 0.2 };

                        let mut brake = input.brake.clamp(0.0, 1.0);
                        if i >= 2 {
                            brake = (brake + input.handbrake.clamp(0.0, 1.0)).clamp(0.0, 1.0);
                        }
                        if brake > 0.01 && v_f.abs() > 0.05 {
                            let bf = self.spec.brake_force * (0.3 + 0.7 * (v_f.abs() / 9.0).min(1.0));
                            long_f -= v_f.signum() * bf * 0.5 * brake;
                        }
                        let mut roll = 140.0;
                        if mudf < 0.9 {
                            roll += (1500.0 / (0.6 + v_f.abs())).min(2600.0);
                        }
                        long_f -= v_f.clamp(-1.0, 1.0) * roll;
                        if thr == 0.0 && v_f.abs() < 1.5 { long_f -= v_f * 2500.0; }

                        let long_f = long_f.clamp(-mu_load, mu_load);
                        let grip_lat = if i >= 2 && input.handbrake > 0.5 { mudf * 0.35 } else { mudf };
                        let lat_f = (-v_l * 6000.0).clamp(-grip_lat * spring * 1.15, grip_lat * spring * 1.15);

                        impulses.push((
                            Point3::from(contact_point + up * 0.55),
                            wheel_fwd * (long_f * dt) + wheel_right * (lat_f * dt),
                        ));
                    }
                }

                self.wheels[i].hub = Point3::new(hub.x, hub.y, hub.z);
                self.wheels[i].contact = contact;
                self.wheels[i].load = load;
                self.wheels[i].steer = steer_angle;
                self.wheels[i].spin += if contact { v_f / self.spec.wheel_radius * dt } else { 0.0 };
            }
        }

        if let Some(rb) = bodies.get_mut(self.body) {
            for (p, imp) in impulses {
                rb.apply_impulse_at_point(imp, p, true);
            }
            let v = *rb.linvel();
            let drag = -v * (0.0004 * v.norm()) * mass * dt;
            rb.apply_impulse(drag, true);
        }
    }

    pub fn reset(&mut self, bodies: &mut RigidBodySet, pos: Vector3<f32>) {
        if let Some(rb) = bodies.get_mut(self.body) {
            rb.set_translation(pos, true);
            rb.set_rotation(UnitQuaternion::identity(), true);
            rb.set_linvel(Vector3::zeros(), true);
            rb.set_angvel(Vector3::zeros(), true);
        }
        self.steer = 0.0;
        self.speed = 0.0;
    }
}
