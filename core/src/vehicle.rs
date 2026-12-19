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
            suspend_rest: 0.6,
            suspend_k: 30000.0,
            suspend_c: 3200.0,
            engine_force: 12000.0,
            brake_force: 16000.0,
            max_steer: 0.55,
            steer_rate: 2.6,
            max_speed: 32.0,
            grip: 1.0,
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
                .can_sleep(false)
                .build(),
        );

        // Тяжёлая нижняя рама: масса и низкий центр тяжести.
        let chassis = ColliderBuilder::cuboid(0.95, 0.25, 2.3)
            .translation(vector![0.0, -0.25, 0.0])
            .density(400.0)
            .friction(0.7)
            .build();
        colliders.insert_with_parent(chassis, body, bodies);

        // Пол кузова.
        let floor = ColliderBuilder::cuboid(0.95, 0.03, 1.6)
            .translation(vector![0.0, 0.03, -0.6])
            .density(300.0)
            .friction(0.9)
            .build();
        colliders.insert_with_parent(floor, body, bodies);

        // Борта.
        for sx in [-0.92f32, 0.92] {
            let side = ColliderBuilder::cuboid(0.03, 0.22, 1.6)
                .translation(vector![sx, 0.25, -0.6])
                .density(250.0)
                .friction(0.8)
                .build();
            colliders.insert_with_parent(side, body, bodies);
        }
        let front_wall = ColliderBuilder::cuboid(0.95, 0.22, 0.03)
            .translation(vector![0.0, 0.25, 0.98])
            .density(250.0)
            .build();
        colliders.insert_with_parent(front_wall, body, bodies);
        let rear_wall = ColliderBuilder::cuboid(0.95, 0.22, 0.03)
            .translation(vector![0.0, 0.25, -2.2])
            .density(250.0)
            .build();
        colliders.insert_with_parent(rear_wall, body, bodies);

        // Кабина.
        let cabin = ColliderBuilder::cuboid(0.9, 0.6, 0.85)
            .translation(vector![0.0, 0.6, 1.5])
            .density(100.0)
            .friction(0.6)
            .build();
        colliders.insert_with_parent(cabin, body, bodies);

        let spec = TruckSpec::default();
        let mut wheels = [WheelState::default(); 4];
        for (i, w) in wheels.iter_mut().enumerate() {
            w.hub = Point3::new(
                pos.x + spec.wheel_attach[i].x,
                pos.y + spec.wheel_attach[i].y - spec.suspend_rest,
                pos.z + spec.wheel_attach[i].z,
            );
        }

        Self {
            body,
            spec,
            steer: 0.0,
            wheels,
            speed: 0.0,
            forward: Vector3::z(),
        }
    }

    pub fn apply_forces(
        &mut self,
        dt: f32,
        input: &Input,
        bodies: &mut RigidBodySet,
        colliders: &ColliderSet,
        broad_phase: &BroadPhaseBvh,
        narrow_phase: &NarrowPhase,
    ) {
        let (trans, rot, linvel, angvel, mass) = {
            let rb = match bodies.get(self.body) {
                Some(b) => b,
                None => return,
            };
            (
                rb.translation().coords,
                *rb.rotation(),
                *rb.linvel(),
                *rb.angvel(),
                rb.mass(),
            )
        };

        let up = rot * Vector3::y();
        let down = -up;
        let fwd_body = rot * Vector3::z();
        let speed = linvel.dot(&fwd_body);

        let max_steer = self.spec.max_steer / (1.0 + speed.abs() * 0.022);
        let target_steer = input.steer.clamp(-1.0, 1.0) * max_steer;
        let max_delta = self.spec.steer_rate * dt;
        self.steer += (target_steer - self.steer).clamp(-max_delta, max_delta);

        let mut impulses: Vec<(Point3<f32>, Vector3<f32>)> = Vec::with_capacity(8);

        {
            let filter = QueryFilter::new().exclude_rigid_body(self.body);
            let qp = broad_phase.as_query_pipeline(
                narrow_phase.query_dispatcher(),
                bodies,
                colliders,
                filter,
            );

            for i in 0..4 {
                let attach = trans + rot * self.spec.wheel_attach[i];
                let ray = Ray::new(
                    Point3::new(attach.x, attach.y, attach.z),
                    down,
                );
                let max_toi = self.spec.suspend_rest + self.spec.wheel_radius + 0.25;
                let hit = qp.cast_ray_and_get_normal(&ray, max_toi, true);

                let front = i < 2;
                let steer_angle = if front { self.steer } else { 0.0 };
                let wheel_fwd = rot
                    * (UnitQuaternion::from_axis_angle(&Vector3::y_axis(), steer_angle)
                        * Vector3::z());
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
                        let mu_load = (self.spec.grip * spring).max(1.0);

                        let mut long_f = 0.0f32;
                        if !front {
                            let taper = (1.0 - (v_f.abs() / self.spec.max_speed)).clamp(0.0, 1.0);
                            long_f += input.throttle.clamp(0.0, 1.0) * self.spec.engine_force * 0.5 * taper;
                        } else if input.throttle > 0.0 {
                            let taper = (1.0 - (v_f.abs() / self.spec.max_speed)).clamp(0.0, 1.0);
                            long_f += input.throttle.clamp(0.0, 1.0) * self.spec.engine_force * 0.15 * taper;
                        }

                        let mut brake = input.brake.clamp(0.0, 1.0);
                        if i >= 2 {
                            brake = (brake + input.handbrake.clamp(0.0, 1.0)).clamp(0.0, 1.0);
                        }
                        if brake > 0.01 && v_f.abs() > 0.05 {
                            long_f -= v_f.signum() * self.spec.brake_force * 0.5 * brake;
                        }
                        long_f -= v_f.signum() * 90.0;

                        let long_f = long_f.clamp(-mu_load, mu_load);
                        let grip_lat = if i >= 2 && input.handbrake > 0.5 {
                            self.spec.grip * 0.35
                        } else {
                            self.spec.grip
                        };
                        let lat_f = (-v_l * 3800.0).clamp(-grip_lat * spring, grip_lat * spring);

                        impulses.push((
                            Point3::new(contact_point.x, contact_point.y, contact_point.z),
                            wheel_fwd * (long_f * dt) + wheel_right * (lat_f * dt),
                        ));
                    }
                }

                self.wheels[i].hub = hub;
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
            // Аэродинамическое сопротивление.
            let v = *rb.linvel();
            let drag = -v * (0.012 * v.norm()) * mass * dt;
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
