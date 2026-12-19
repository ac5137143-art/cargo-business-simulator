use std::collections::HashMap;
use std::sync::{Arc, Mutex};

use rapier3d::geometry::ContactPair;
use rapier3d::na::{Isometry3, Point3, UnitQuaternion, Vector3};
use rapier3d::prelude::*;

use crate::cargo::{Cargo, CargoKind};
use crate::crane::{Crane, CraneState};
use crate::straps::{step_links, Link};
use crate::terrain::{Terrain, TERRAIN_RES};
use crate::vehicle::Truck;

pub const FIXED_DT: f32 = 1.0 / 120.0;
pub const GRAVITY: f32 = 9.81;
pub const DELIVERY_X: f32 = 0.0;
pub const DELIVERY_Z: f32 = 90.0;
pub const REQUIRED_CARGO: usize = 3;

#[derive(Clone, Copy, Default)]
pub struct Input {
    pub throttle: f32,
    pub brake: f32,
    pub steer: f32,
    pub handbrake: f32,
}

struct DamageHandler {
    hits: Mutex<Vec<(ColliderHandle, f32)>>,
}

impl EventHandler for DamageHandler {
    fn handle_collision_event(
        &self,
        _bodies: &RigidBodySet,
        _colliders: &ColliderSet,
        _event: CollisionEvent,
        _pair: Option<&ContactPair>,
    ) {
    }

    fn handle_contact_force_event(
        &self,
        _dt: f32,
        _bodies: &RigidBodySet,
        _colliders: &ColliderSet,
        pair: &ContactPair,
        total_force_magnitude: f32,
    ) {
        if let Ok(mut h) = self.hits.lock() {
            h.push((pair.collider1, total_force_magnitude));
            h.push((pair.collider2, total_force_magnitude));
        }
    }
}

pub struct World {
    gravity: Vector3<f32>,
    integration: IntegrationParameters,
    islands: IslandManager,
    broad_phase: BroadPhaseBvh,
    narrow_phase: NarrowPhase,
    bodies: RigidBodySet,
    colliders: ColliderSet,
    impulse_joints: ImpulseJointSet,
    multibody_joints: MultibodyJointSet,
    ccd_solver: CCDSolver,
    pipeline: PhysicsPipeline,
    events: Arc<DamageHandler>,
    terrain: Terrain,
    truck: Truck,
    cargo: Vec<Cargo>,
    cargo_by_collider: HashMap<ColliderHandle, usize>,
    straps: Vec<Link>,
    anchors: Vec<Vector3<f32>>,
    crane: Crane,
    money: f32,
    job_done: bool,
    last_payout: f32,
    accumulator: f32,
    message: String,
    message_timer: f32,
}

impl Default for World {
    fn default() -> Self {
        Self::new()
    }
}

impl World {
    pub fn new() -> Self {
        let mut bodies = RigidBodySet::new();
        let mut colliders = ColliderSet::new();
        let terrain = Terrain::generate();

        let ground = bodies.insert(RigidBodyBuilder::fixed());
        let terrain_collider = terrain.collider().build();
        colliders.insert_with_parent(terrain_collider, ground, &mut bodies);

        let start_y = terrain.height_at(0.0, 0.0) + 1.0;
        let truck = Truck::spawn(&mut bodies, &mut colliders, vector![0.0, start_y, 0.0]);

        let hook_pos = vector![-4.0, 5.5, -6.0];
        let hook = bodies.insert(
            RigidBodyBuilder::kinematic_position_based()
                .translation(hook_pos)
                .build(),
        );
        let hook_collider = ColliderBuilder::cuboid(0.2, 0.15, 0.2)
            .friction(0.4)
            .build();
        colliders.insert_with_parent(hook_collider, hook, &mut bodies);

        let anchors = vec![
            vector![-0.85, 0.5, -2.0],
            vector![0.85, 0.5, -2.0],
            vector![-0.85, 0.5, -1.1],
            vector![0.85, 0.5, -1.1],
            vector![-0.85, 0.5, -0.2],
            vector![0.85, 0.5, -0.2],
            vector![-0.85, 0.5, 0.7],
            vector![0.85, 0.5, 0.7],
            vector![-0.5, 0.8, 0.95],
            vector![0.5, 0.8, 0.95],
        ];

        let mut integration = IntegrationParameters::default();
        integration.dt = FIXED_DT;

        let mut world = World {
            gravity: vector![0.0, -GRAVITY, 0.0],
            integration,
            islands: IslandManager::new(),
            broad_phase: BroadPhaseBvh::new(),
            narrow_phase: NarrowPhase::new(),
            bodies,
            colliders,
            impulse_joints: ImpulseJointSet::new(),
            multibody_joints: MultibodyJointSet::new(),
            ccd_solver: CCDSolver::new(),
            pipeline: PhysicsPipeline::new(),
            events: Arc::new(DamageHandler {
                hits: Mutex::new(Vec::new()),
            }),
            terrain,
            truck,
            cargo: Vec::new(),
            cargo_by_collider: HashMap::new(),
            straps: Vec::new(),
            anchors,
            crane: Crane {
                hook,
                state: CraneState::Idle,
                pick: Vector3::zeros(),
                bed: Vector3::zeros(),
                cargo: None,
                timer: 0.0,
                slings: Vec::new(),
            },
            money: 0.0,
            job_done: false,
            last_payout: 0.0,
            accumulator: 0.0,
            message: String::new(),
            message_timer: 0.0,
        };

        world.spawn_cargo();
        world.set_message("Погрузи 3 ящика краном и закрепи ремнями");
        world
    }

    pub fn step(&mut self, frame_dt: f32, input: Input) {
        let dt = frame_dt.clamp(0.0, 0.1);
        self.accumulator += dt;
        let mut steps = 0;
        while self.accumulator >= FIXED_DT && steps < 10 {
            self.substep(FIXED_DT, &input);
            self.accumulator -= FIXED_DT;
            steps += 1;
        }
        if steps >= 10 {
            self.accumulator = 0.0;
        }
        if self.message_timer > 0.0 {
            self.message_timer -= dt;
        }
        self.check_delivery();
    }

    fn substep(&mut self, dt: f32, input: &Input) {
        self.truck.apply_forces(
            dt,
            input,
            &mut self.bodies,
            &self.colliders,
            &self.broad_phase,
            &self.narrow_phase,
        );
        self.update_crane(dt);
        step_links(&mut self.straps, dt, &mut self.bodies);
        step_links(&mut self.crane.slings, dt, &mut self.bodies);

        self.pipeline.step(
            &self.gravity,
            &self.integration,
            &mut self.islands,
            &mut self.broad_phase,
            &mut self.narrow_phase,
            &mut self.bodies,
            &mut self.colliders,
            &mut self.impulse_joints,
            &mut self.multibody_joints,
            &mut self.ccd_solver,
            &(),
            &*self.events,
        );

        self.process_damage();
        self.update_truck_state();
    }

    fn process_damage(&mut self) {
        let hits: Vec<(ColliderHandle, f32)> = match self.events.hits.lock() {
            Ok(mut h) => h.drain(..).collect(),
            Err(_) => Vec::new(),
        };
        for (h, force) in hits {
            if let Some(&idx) = self.cargo_by_collider.get(&h) {
                let c = &mut self.cargo[idx];
                let thr = c.mass * GRAVITY * 3.5;
                if force > thr {
                    let excess = force - thr;
                    let dmg = excess / (c.mass * c.kind.strength()) * 0.05;
                    c.damage = (c.damage + dmg).clamp(0.0, 1.0);
                }
            }
        }
    }

    fn update_truck_state(&mut self) {
        if let Some(rb) = self.bodies.get(self.truck.body) {
            let rot = *rb.rotation();
            let fwd = rot * Vector3::z();
            self.truck.forward = fwd;
            self.truck.speed = rb.linvel().dot(&fwd);
        }
    }

    fn body_pos(&self, h: RigidBodyHandle) -> Vector3<f32> {
        self.bodies
            .get(h)
            .map(|b| b.translation().coords)
            .unwrap_or_else(Vector3::zeros)
    }

    fn body_rot(&self, h: RigidBodyHandle) -> UnitQuaternion<f32> {
        self.bodies
            .get(h)
            .map(|b| *b.rotation())
            .unwrap_or_else(UnitQuaternion::identity)
    }

    fn set_message(&mut self, s: &str) {
        self.message = s.to_string();
        self.message_timer = 4.5;
    }

    fn spawn_cargo(&mut self) {
        for c in self.cargo.drain(..) {
            self.bodies.remove(
                c.body,
                &mut self.islands,
                &mut self.colliders,
                &mut self.impulse_joints,
                &mut self.multibody_joints,
                true,
            );
        }
        self.cargo_by_collider.clear();
        self.straps.clear();
        self.crane.slings.clear();
        self.crane.state = CraneState::Idle;
        self.crane.cargo = None;

        let specs: [(CargoKind, Vector3<f32>, f32); 4] = [
            (CargoKind::Furniture, vector![0.8, 0.8, 1.2], 110.0),
            (CargoKind::Appliance, vector![0.75, 0.85, 0.75], 85.0),
            (CargoKind::Glass, vector![1.2, 0.25, 0.8], 45.0),
            (CargoKind::Construction, vector![1.0, 0.5, 0.6], 180.0),
        ];
        let xs = [-7.5f32, -5.0, -2.5, 0.0];
        for (i, (kind, dims, mass)) in specs.iter().enumerate() {
            let x = xs[i];
            let z = -6.0;
            let y = self.terrain.height_at(x, z) + dims.y * 0.5 + 0.05;
            let body = self.bodies.insert(
                RigidBodyBuilder::dynamic()
                    .translation(vector![x, y, z])
                    .can_sleep(false)
                    .build(),
            );
            let hx = dims.x * 0.5;
            let hy = dims.y * 0.5;
            let hz = dims.z * 0.5;
            let vol = dims.x * dims.y * dims.z;
            let density = mass / vol;
            let col = ColliderBuilder::cuboid(hx, hy, hz)
                .density(density)
                .friction(0.85)
                .restitution(0.05)
                .active_events(ActiveEvents::CONTACT_FORCE_EVENTS)
                .contact_force_event_threshold(mass * GRAVITY * 3.5)
                .build();
            let ch = self.colliders.insert_with_parent(col, body, &mut self.bodies);
            let idx = self.cargo.len();
            self.cargo_by_collider.insert(ch, idx);
            self.cargo.push(Cargo {
                body,
                collider: ch,
                dims: *dims,
                mass: *mass,
                kind: *kind,
                damage: 0.0,
            });
        }
    }

    fn bed_floor_world(&self) -> Vector3<f32> {
        let tp = self.body_pos(self.truck.body);
        let tr = self.body_rot(self.truck.body);
        tp + tr * vector![0.0, 0.06, -0.6]
    }

    fn cargo_in_bed(&self, i: usize) -> bool {
        let c = match self.cargo.get(i) {
            Some(c) => c,
            None => return false,
        };
        let tp = self.body_pos(self.truck.body);
        let tr = self.body_rot(self.truck.body);
        let cp = self.body_pos(c.body);
        let local = tr.inverse_transform_vector(&(cp - tp));
        local.x.abs() < 1.25 && local.z > -2.5 && local.z < 1.5 && local.y > -0.4 && local.y < 2.6
    }

    pub fn in_bed_count(&self) -> usize {
        (0..self.cargo.len())
            .filter(|&i| self.cargo_in_bed(i))
            .count()
    }

    fn check_delivery(&mut self) {
        if self.job_done {
            return;
        }
        let tp = self.body_pos(self.truck.body);
        let dx = (tp.x - DELIVERY_X).abs();
        let dz = (tp.z - DELIVERY_Z).abs();
        let loaded = self.in_bed_count();
        if dx < 9.0 && dz < 9.0 && loaded >= REQUIRED_CARGO {
            let mut total = 0.0;
            let mut cnt = 0;
            for i in 0..self.cargo.len() {
                if self.cargo_in_bed(i) {
                    total += self.cargo[i].damage;
                    cnt += 1;
                }
            }
            let avg = if cnt > 0 { total / cnt as f32 } else { 1.0 };
            let payout = 1800.0 * (1.0 - avg) + 600.0;
            self.money += payout;
            self.last_payout = payout;
            self.job_done = true;
            self.set_message(&format!("Доставлено! +{:.0} $", payout));
        }
    }

    pub fn action(&mut self, code: i32) {
        match code {
            0 => self.strap_one(),
            1 => self.unstrap_all(),
            2 => self.request_load(),
            3 => self.reset_vehicle(),
            4 => self.new_job(),
            _ => {}
        }
    }

    fn strap_one(&mut self) {
        let used = self.straps.iter().filter(|s| !s.broken).count();
        if used >= self.anchors.len() {
            self.set_message("Нет свободных точек крепления");
            return;
        }
        let bed = self.bed_floor_world();
        let mut best: Option<(usize, f32)> = None;
        for i in 0..self.cargo.len() {
            if !self.cargo_in_bed(i) {
                continue;
            }
            if self.straps.iter().any(|s| s.is_cargo && s.cargo == i && !s.broken) {
                continue;
            }
            let p = self.body_pos(self.cargo[i].body);
            let d = (p - bed).norm();
            if best.map_or(true, |(_, bd)| d < bd) {
                best = Some((i, d));
            }
        }
        let ci = match best {
            Some((i, _)) => i,
            None => {
                self.set_message("В кузове нет груза для крепления");
                return;
            }
        };
        let tp = self.body_pos(self.truck.body);
        let tr = self.body_rot(self.truck.body);
        let cp = self.body_pos(self.cargo[ci].body);
        let mut chosen: Option<Vector3<f32>> = None;
        let mut best_d = f32::MAX;
        for a in &self.anchors {
            if self
                .straps
                .iter()
                .any(|s| !s.broken && (s.truck_local - *a).norm() < 1e-3)
            {
                continue;
            }
            let wp = tp + tr * *a;
            let d = (cp - wp).norm();
            if d < best_d {
                best_d = d;
                chosen = Some(*a);
            }
        }
        let anchor = match chosen {
            Some(a) => a,
            None => {
                self.set_message("Нет свободных точек крепления");
                return;
            }
        };
        let hy = self.cargo[ci].dims.y * 0.5;
        let local = vector![0.0, hy, 0.0];
        let cargo_top = cp + self.body_rot(self.cargo[ci].body) * local;
        let anchor_world = tp + tr * anchor;
        let rest = (cargo_top - anchor_world).norm() * 0.97;
        let cargo_body = self.cargo[ci].body;
        self.straps.push(Link::new(
            cargo_body,
            local,
            self.truck.body,
            anchor,
            rest,
            90000.0,
            2500.0,
            12000.0,
            true,
            ci,
        ));
        self.set_message("Ремень закреплён");
    }

    fn unstrap_all(&mut self) {
        self.straps.clear();
        self.set_message("Ремни сняты");
    }

    fn reset_vehicle(&mut self) {
        let y = self.terrain.height_at(0.0, 0.0) + 1.0;
        self.truck
            .reset(&mut self.bodies, vector![0.0, y, 0.0]);
        self.set_message("Грузовик возвращён в зону погрузки");
    }

    fn new_job(&mut self) {
        self.job_done = false;
        self.last_payout = 0.0;
        self.spawn_cargo();
        let y = self.terrain.height_at(0.0, 0.0) + 1.0;
        self.truck.reset(&mut self.bodies, vector![0.0, y, 0.0]);
        self.set_message("Новый заказ: 3 ящика в зону доставки");
    }

    fn request_load(&mut self) {
        if self.crane.state != CraneState::Idle {
            self.set_message("Кран занят");
            return;
        }
        let bed = self.bed_floor_world();
        if bed.x.abs() > 9.0 || bed.z < -12.0 || bed.z > 5.0 {
            self.set_message("Загони грузовик в зону погрузки под кран");
            return;
        }
        let mut pick_idx = None;
        for i in 0..self.cargo.len() {
            if !self.cargo_in_bed(i) {
                pick_idx = Some(i);
                break;
            }
        }
        let ci = match pick_idx {
            Some(i) => i,
            None => {
                self.set_message("Все грузы уже в кузове");
                return;
            }
        };
        self.crane.cargo = Some(ci);
        self.crane.pick = self.body_pos(self.cargo[ci].body);
        self.crane.bed = bed;
        self.crane.slings.clear();
        self.crane.state = CraneState::ToPick;
        self.set_message("Кран поднимает груз...");
    }

    fn move_hook(&mut self, target: Vector3<f32>, speed: f32, dt: f32) -> bool {
        let cur = self.body_pos(self.crane.hook);
        let delta = target - cur;
        let dist = delta.norm();
        let step = speed * dt;
        let next = if dist <= step || dist < 1e-4 {
            target
        } else {
            cur + delta / dist * step
        };
        if let Some(rb) = self.bodies.get_mut(self.crane.hook) {
            rb.set_next_kinematic_translation(point![next.x, next.y, next.z]);
        }
        dist <= step
    }

    fn attach_slings(&mut self) {
        let ci = match self.crane.cargo {
            Some(i) => i,
            None => return,
        };
        let hook = self.crane.hook;
        let hook_pos = self.body_pos(hook);
        let dims = self.cargo[ci].dims;
        let cargo_body = self.cargo[ci].body;
        let cargo_pos = self.body_pos(cargo_body);
        let cargo_rot = self.body_rot(cargo_body);
        let hy = dims.y * 0.5;
        let hx = dims.x * 0.5;
        self.crane.slings.clear();
        for sx in [-hx * 0.45, hx * 0.45] {
            let local = vector![sx, hy, 0.0];
            let world = cargo_pos + cargo_rot * local;
            let hook_local = vector![sx * 0.5, -0.15, 0.0];
            let hp = hook_pos + hook_local;
            let rest = (world - hp).norm() * 0.98;
            self.crane.slings.push(Link::new(
                hook,
                hook_local,
                cargo_body,
                local,
                rest,
                220000.0,
                6000.0,
                60000.0,
                false,
                ci,
            ));
        }
    }

    fn update_crane(&mut self, dt: f32) {
        match self.crane.state {
            CraneState::Idle => {}
            CraneState::ToPick => {
                let t = vector![self.crane.pick.x, 5.6, self.crane.pick.z];
                if self.move_hook(t, 2.5, dt) {
                    self.crane.state = CraneState::Lower;
                }
            }
            CraneState::Lower => {
                let ci = match self.crane.cargo {
                    Some(i) => i,
                    None => {
                        self.crane.state = CraneState::Idle;
                        return;
                    }
                };
                let hy = self.cargo[ci].dims.y * 0.5;
                let center = self.body_pos(self.cargo[ci].body);
                let t = vector![center.x, center.y + hy + 0.95, center.z];
                if self.move_hook(t, 1.4, dt) {
                    self.crane.state = CraneState::Grab;
                    self.crane.timer = 0.25;
                }
            }
            CraneState::Grab => {
                self.crane.timer -= dt;
                if self.crane.timer <= 0.0 {
                    self.attach_slings();
                    self.crane.state = CraneState::Lift;
                }
            }
            CraneState::Lift => {
                let t = vector![self.crane.pick.x, 5.6, self.crane.pick.z];
                if self.move_hook(t, 1.5, dt) {
                    self.crane.state = CraneState::ToBed;
                }
            }
            CraneState::ToBed => {
                let t = vector![self.crane.bed.x, 5.6, self.crane.bed.z];
                if self.move_hook(t, 1.8, dt) {
                    self.crane.state = CraneState::Settle;
                    self.crane.timer = 0.6;
                }
            }
            CraneState::Settle => {
                self.crane.timer -= dt;
                if self.crane.timer <= 0.0 {
                    self.crane.state = CraneState::LowerBed;
                }
            }
            CraneState::LowerBed => {
                let ci = match self.crane.cargo {
                    Some(i) => i,
                    None => {
                        self.crane.state = CraneState::Idle;
                        return;
                    }
                };
                let hy = self.cargo[ci].dims.y * 0.5;
                let t = vector![
                    self.crane.bed.x,
                    self.crane.bed.y + hy * 2.0 + 0.9,
                    self.crane.bed.z
                ];
                if self.move_hook(t, 0.9, dt) {
                    self.crane.state = CraneState::Release;
                    self.crane.timer = 0.4;
                }
            }
            CraneState::Release => {
                self.crane.timer -= dt;
                if self.crane.timer <= 0.0 {
                    self.crane.slings.clear();
                    self.crane.state = CraneState::Return;
                }
            }
            CraneState::Return => {
                let t = vector![self.crane.bed.x, 5.6, self.crane.bed.z];
                if self.move_hook(t, 2.0, dt) {
                    self.crane.state = CraneState::Idle;
                    self.crane.cargo = None;
                }
            }
        }
    }

    // ------------------------- данные для рендера и HUD -------------------------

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

            // Кран: рельсы, стойки, мост, тележка, трос, крюк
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
            // Зона погрузки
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
        let info = self.terrain.normals_and_heights_flat();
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

    // ------------------------- доступ для тестов -------------------------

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
        self.crane.state == CraneState::Idle
    }

    pub fn money(&self) -> f32 {
        self.money
    }

    pub fn job_done(&self) -> bool {
        self.job_done
    }

    pub fn teleport_truck(&mut self, x: f32, z: f32) {
        let y = self.terrain.height_at(x, z) + 1.0;
        self.truck.reset(&mut self.bodies, vector![x, y, z]);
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

fn quat_from_y(dir: Vector3<f32>) -> UnitQuaternion<f32> {
    let len = dir.norm();
    if len < 1e-6 {
        return UnitQuaternion::identity();
    }
    UnitQuaternion::from_rotation_arc(Vector3::y(), dir / len)
}
