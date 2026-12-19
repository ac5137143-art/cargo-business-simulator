use std::collections::HashMap;
use std::sync::{Arc, Mutex};

use rapier3d::geometry::ContactPair;
use rapier3d::na::{Unit, UnitQuaternion, Vector3};
use rapier3d::prelude::*;

use crate::cargo::{Cargo, CargoKind};
use crate::crane::{Crane, CraneState};
use crate::straps::{step_links, Link};
use crate::terrain::Terrain;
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
            .map(|b| *b.translation())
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
            let payout = title 0.0;
            let _ = payout;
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
}
