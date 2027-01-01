use std::collections::HashMap;
use std::sync::{Arc, Mutex};
use rapier3d::geometry::ContactPair;
use rapier3d::na::{UnitQuaternion, Vector3};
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
pub const POINTS: [(f32, f32); 12] = [(DELIVERY_X, DELIVERY_Z), (1600.0, 0.0), (0.0, -2400.0), (-3200.0, 0.0), (2400.0, 1600.0), (-1600.0, -2400.0), (4000.0, -800.0), (-2400.0, 3200.0), (800.0, 4800.0), (-4800.0, -1600.0), (6400.0, 2400.0), (0.0, 8000.0)];
pub const DELIVERY_RADIUS: f32 = 18.0;
pub const REQUIRED_CARGO: usize = 3;

#[derive(Clone, Copy, Default)]
pub struct Input { pub throttle: f32, pub brake: f32, pub steer: f32, pub handbrake: f32 }

pub(crate) struct DamageHandler { pub(crate) hits: Mutex<Vec<(ColliderHandle, f32)>> }
impl EventHandler for DamageHandler {
    fn handle_collision_event(&self, _b: &RigidBodySet, _c: &ColliderSet, _e: CollisionEvent, _p: Option<&ContactPair>) {}
    fn handle_contact_force_event(&self, _dt: f32, _b: &RigidBodySet, _c: &ColliderSet, pair: &ContactPair, f: f32) {
        if let Ok(mut h) = self.hits.lock() { h.push((pair.collider1, f)); h.push((pair.collider2, f)); }
    }
}

pub struct World {
    pub(crate) gravity: Vector3<f32>, pub(crate) integration: IntegrationParameters,
    pub(crate) islands: IslandManager, pub(crate) broad_phase: BroadPhaseBvh, pub(crate) narrow_phase: NarrowPhase,
    pub(crate) bodies: RigidBodySet, pub(crate) colliders: ColliderSet,
    pub(crate) impulse_joints: ImpulseJointSet, pub(crate) multibody_joints: MultibodyJointSet,
    pub(crate) ccd_solver: CCDSolver, pub(crate) pipeline: PhysicsPipeline, pub(crate) events: Arc<DamageHandler>,
    pub(crate) terrain: Terrain, pub(crate) truck: Truck,
    pub(crate) cargo: Vec<Cargo>, pub(crate) cargo_by_collider: HashMap<ColliderHandle, usize>,
    pub(crate) straps: Vec<Link>, pub(crate) anchors: Vec<Vector3<f32>>, pub(crate) crane: Crane,
    pub(crate) money: f32, pub(crate) job_done: bool, pub(crate) last_payout: f32, pub(crate) accumulator: f32, pub(crate) grace: f32,
    pub(crate) message: String, pub(crate) message_timer: f32, pub(crate) region: u8, pub(crate) mud: Vec<[f32; 3]>,
    pub(crate) ev: Vec<[f32; 3]>, pub(crate) winch_timer: f32, pub(crate) stuck_timer: f32,
    pub(crate) dest_idx: usize, pub(crate) job_ms: f32, pub(crate) jobs_done: u32,
}

impl Default for World { fn default() -> Self { Self::new() } }

impl World {
    pub fn dest(&self) -> (f32, f32) { POINTS[self.dest_idx % POINTS.len()] }
    pub fn dest_index(&self) -> usize { self.dest_idx % POINTS.len() }
    pub fn time_limit(&self) -> f32 { let (x, z) = self.dest(); 25.0 + x.hypot(z) / 5.0 }
    pub fn job_elapsed(&self) -> f32 { self.job_ms }
    pub fn jobs_done(&self) -> u32 { self.jobs_done }
}

fn in_zones(mud: &[[f32; 3]], x: f32, z: f32) -> bool {
    mud.iter().any(|m| { let dx = x - m[0]; let dz = z - m[1]; dx * dx + dz * dz < m[2] * m[2] })
}

fn gen_veg(region: u8, mud: &[[f32; 3]]) -> Vec<[f32; 3]> {
    let mut out = Vec::new();
    let mut s: u64 = 88172645463325252;
    let mut rnd = move || -> f32 {
        s ^= s << 13; s ^= s >> 7; s ^= s << 17;
        (((s >> 40) & 0xFFFFFF) as f32) / 16777216.0
    };
    let target: usize = match region { 1 => 115, 2 => 170, _ => 155 };
    let target = target * 2;
    let mut k = 0;
    while out.len() < target && k < target * 9 {
        k += 1;
        let x = -480.0 + 960.0 * rnd();
        let z = -480.0 + 960.0 * rnd();
        let ax = x.abs();
        if ax < 18.0 && z > -20.0 && z < 22.0 { continue; }
        if ax < 10.5 && z > -14.0 && z < 98.0 { continue; }
        if x * x + (z - 90.0) * (z - 90.0) < 169.0 { continue; }
        if crate::terrain::road_dist(x, z) > 45.0 && rnd() < 0.85 { continue; }
        if in_zones(mud, x, z) || crate::terrain::road_dist(x, z) < 8.0 { continue; }
        let mut sc = 6.5 + 4.5 * rnd();
        if region == 2 { sc *= 0.9; }
        let _ = rnd();
        out.push([x, z, sc]);
    }
    out
}

impl World {
    pub fn new() -> Self { Self::new_region(0) }

    pub fn new_region(region: u8) -> Self {
        let region = region.min(2);
        let mut bodies = RigidBodySet::new();
        let mut colliders = ColliderSet::new();
        let terrain = Terrain::generate(region);
        let mud: Vec<[f32; 3]> = Vec::new();
        let ev = gen_veg(region, &mud);

        let ground = bodies.insert(RigidBodyBuilder::fixed());
        colliders.insert_with_parent(terrain.collider().build(), ground, &mut bodies);

        for t in &ev {
            let r = 0.30 + 0.022 * t[2];
            let hh = t[2] * 0.5;
            let y = terrain.height_at(t[0], t[1]) + hh;
            let c = ColliderBuilder::cylinder(hh, r).translation(vector![t[0], y, t[1]]).friction(0.8).build();
            colliders.insert_with_parent(c, ground, &mut bodies);
        }
        let walls = [(-499.0f32, 0.0f32, 0.6f32, 500.0f32), (499.0, 0.0, 0.6, 500.0), (0.0, -499.0, 500.0, 0.6), (0.0, 499.0, 500.0, 0.6)];
        for (px, pz, hx, hz) in walls {
            let wb = bodies.insert(RigidBodyBuilder::fixed());
            let wc = ColliderBuilder::cuboid(hx, 6.0, hz).translation(vector![px, 6.0, pz]).build();
            colliders.insert_with_parent(wc, wb, &mut bodies);
        }

        let start_y = terrain.height_at(0.0, 0.0) + 1.0;
        let truck = Truck::spawn(&mut bodies, &mut colliders, vector![0.0, start_y, 0.0]);
        let hook = bodies.insert(RigidBodyBuilder::kinematic_position_based().translation(vector![-4.0, 5.5, -6.0]).build());
        let hc = ColliderBuilder::cuboid(0.2, 0.15, 0.2).friction(0.4).build();
        colliders.insert_with_parent(hc, hook, &mut bodies);

        let anchors = vec![
            vector![-0.85, 0.5, -2.0], vector![0.85, 0.5, -2.0], vector![-0.85, 0.5, -1.5], vector![0.85, 0.5, -1.5],
            vector![-0.85, 0.5, -1.0], vector![0.85, 0.5, -1.0], vector![-0.85, 0.5, -0.5], vector![0.85, 0.5, -0.5],
            vector![-0.6, 0.6, -0.38], vector![0.6, 0.6, -0.38],
        ];
        let mut integration = IntegrationParameters::default();
        integration.dt = FIXED_DT;

        let mut world = World {
            gravity: vector![0.0, -GRAVITY, 0.0], integration, islands: IslandManager::new(),
            broad_phase: BroadPhaseBvh::new(), narrow_phase: NarrowPhase::new(), bodies, colliders,
            impulse_joints: ImpulseJointSet::new(), multibody_joints: MultibodyJointSet::new(), ccd_solver: CCDSolver::new(),
            pipeline: PhysicsPipeline::new(), events: Arc::new(DamageHandler { hits: Mutex::new(Vec::new()) }),
            terrain, truck, cargo: Vec::new(), cargo_by_collider: HashMap::new(), straps: Vec::new(), anchors,
            crane: Crane { hook, state: CraneState::Idle, pick: Vector3::zeros(), bed: Vector3::zeros(), cargo: None, timer: 0.0, slings: Vec::new() },
            money: 0.0, job_done: false, last_payout: 0.0, accumulator: 0.0, grace: 3.0, message: String::new(), message_timer: 0.0,
            region, mud, ev, winch_timer: 0.0, stuck_timer: 0.0, dest_idx: 0, job_ms: 0.0, jobs_done: 0,
        };
        world.spawn_cargo();
        let msg = match region {
            1 => "Болото: грязь топит колёса. Есть ЛЕБЁДКА",
            2 => "Горы: крутые склоны — осторожнее на спусках",
            _ => "Погрузи 3 ящика краном и закрепи ремнями",
        };
        world.set_message(msg);
        world
    }

    pub fn set_map_heights(&mut self, h: Vec<f32>) {
        if h.len() != self.terrain.heights.len() { return; }
        self.terrain.heights = h;
        let (v, i) = self.terrain.vertices_and_indices();
        if let Ok(shape) = SharedShape::trimesh(v, i) {
            let found = self.colliders.iter().find(|(_, c)| c.shape().as_trimesh().is_some() && c.compute_aabb().half_extents().x > 100.0).map(|(h, _)| h);
            if let Some(c) = found.and_then(|h| self.colliders.get_mut(h)) { c.set_shape(shape); }
        }
        for (_, b) in self.bodies.iter_mut() { b.wake_up(true); }
    }

    pub fn step(&mut self, frame_dt: f32, input: Input) {
        let dt = frame_dt.clamp(0.0, 0.1);
        if !self.job_done { self.job_ms += dt; }
        self.accumulator += dt;
        let mut steps = 0;
        while self.accumulator >= FIXED_DT && steps < 10 {
            self.substep(FIXED_DT, &input);
            self.accumulator -= FIXED_DT;
            steps += 1;
        }
        if steps >= 10 { self.accumulator = 0.0; }
        if self.message_timer > 0.0 { self.message_timer -= dt; }
        if self.grace > 0.0 { self.grace -= dt; }
        self.check_delivery();
        let tp = self.body_pos(self.truck.body);
        let th = self.terrain.height_at(tp.x, tp.z);
        if tp.y < th - 3.0 || tp.y < -4.0 { self.reset_vehicle(); self.set_message("Машина упала — возврат на базу"); }
        self.stuck_timer -= dt;
        if self.stuck_timer <= 0.0 {
            let tp = self.body_pos(self.truck.body);
            if in_zones(&self.mud, tp.x, tp.z) && self.truck.speed.abs() < 0.4 {
                self.set_message("Застрял в грязи! Жми ЛЕБЁДКА");
                self.stuck_timer = 3.0;
            }
        }
    }

    fn substep(&mut self, dt: f32, input: &Input) {
        self.truck.apply_forces(dt, input, &mut self.bodies, &self.colliders, &self.broad_phase, &self.narrow_phase, &self.mud);
        if self.winch_timer > 0.0 {
            self.winch_timer -= dt;
            if let Some(rb) = self.bodies.get_mut(self.truck.body) {
                let f = *rb.rotation() * Vector3::z();
                if rb.linvel().dot(&f) < 2.2 { rb.apply_impulse(f * (4600.0 * dt), true); }
            }
        }
        self.update_crane(dt);
        step_links(&mut self.straps, dt, &mut self.bodies);
        step_links(&mut self.crane.slings, dt, &mut self.bodies);
        self.pipeline.step(&self.gravity, &self.integration, &mut self.islands, &mut self.broad_phase,
            &mut self.narrow_phase, &mut self.bodies, &mut self.colliders, &mut self.impulse_joints,
            &mut self.multibody_joints, &mut self.ccd_solver, &(), &*self.events);
        self.process_damage();
        self.update_truck_state();
    }

    fn process_damage(&mut self) {
        let hits: Vec<(ColliderHandle, f32)> = match self.events.hits.lock() { Ok(mut h) => h.drain(..).collect(), Err(_) => Vec::new() };
        if self.grace > 0.0 { return; }
        for (h, force) in hits {
            if let Some(&idx) = self.cargo_by_collider.get(&h) {
                let c = &mut self.cargo[idx];
                let thr = c.mass * GRAVITY * 3.5;
                if force > thr {
                    let dmg = (force - thr) / (c.mass * c.kind.strength()) * 0.05;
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

    pub(crate) fn body_pos(&self, h: RigidBodyHandle) -> Vector3<f32> { self.bodies.get(h).map(|b| *b.translation()).unwrap_or_else(Vector3::zeros) }
    pub(crate) fn body_rot(&self, h: RigidBodyHandle) -> UnitQuaternion<f32> { self.bodies.get(h).map(|b| *b.rotation()).unwrap_or_else(UnitQuaternion::identity) }

    fn set_message(&mut self, s: &str) { self.message = s.to_string(); self.message_timer = 4.5; }

    fn spawn_cargo(&mut self) {
        for c in self.cargo.drain(..) {
            self.bodies.remove(c.body, &mut self.islands, &mut self.colliders, &mut self.impulse_joints, &mut self.multibody_joints, true);
        }
        self.cargo_by_collider.clear(); self.straps.clear(); self.crane.slings.clear();
        self.crane.state = CraneState::Idle; self.crane.cargo = None; self.grace = 3.0;
        let specs: [(CargoKind, Vector3<f32>, f32); 3] = [
            (CargoKind::Furniture, vector![0.8, 0.8, 1.2], 110.0),
            (CargoKind::Appliance, vector![0.75, 0.85, 0.75], 85.0),
            (CargoKind::Glass, vector![1.2, 0.25, 0.8], 45.0),
            
        ];
        let xs = [-7.5f32, -5.0, -2.5];
        for (i, (kind, dims, mass)) in specs.iter().enumerate() {
            let x = xs[i]; let z = -6.0;
            let y = self.terrain.height_at(x, z) + dims.y * 0.5;
            let body = self.bodies.insert(RigidBodyBuilder::dynamic().translation(vector![x, y, z]).can_sleep(false).build());
            let col = ColliderBuilder::cuboid(dims.x * 0.5, dims.y * 0.5, dims.z * 0.5)
                .density(mass / (dims.x * dims.y * dims.z)).friction(0.85).restitution(0.05)
                .active_events(ActiveEvents::CONTACT_FORCE_EVENTS).contact_force_event_threshold(mass * GRAVITY * 3.5).build();
            let ch = self.colliders.insert_with_parent(col, body, &mut self.bodies);
            let idx = self.cargo.len(); self.cargo_by_collider.insert(ch, idx);
            self.cargo.push(Cargo { body, collider: ch, dims: *dims, mass: *mass, kind: *kind, damage: 0.0 });
        }
    }

    fn bed_floor_world(&self) -> Vector3<f32> {
        let tp = self.body_pos(self.truck.body);
        let tr = self.body_rot(self.truck.body);
        tp + tr * vector![0.0, 0.06, -1.27]
    }

    pub(crate) fn cargo_in_bed(&self, i: usize) -> bool {
        let c = match self.cargo.get(i) { Some(c) => c, None => return false };
        let tp = self.body_pos(self.truck.body);
        let tr = self.body_rot(self.truck.body);
        let local = tr.inverse_transform_vector(&(self.body_pos(c.body) - tp));
        local.x.abs() < 1.2 && local.z > -2.45 && local.z < -0.2 && local.y > -0.4 && local.y < 3.2
    }

    pub fn in_bed_count(&self) -> usize { (0..self.cargo.len()).filter(|&i| self.cargo_in_bed(i)).count() }
    pub fn in_mud(&self, x: f32, z: f32) -> bool { in_zones(&self.mud, x, z) }

    fn check_delivery(&mut self) {
        if self.job_done { return; }
        let tp = self.body_pos(self.truck.body);
        let (dx, dz) = self.dest();
        let dist = (tp.x - dx).hypot(tp.z - dz);
        if dist > DELIVERY_RADIUS { return; }
        let loaded: Vec<usize> = (0..self.cargo.len()).filter(|&i| self.cargo_in_bed(i)).collect();
        if loaded.is_empty() { return; }
        let damage = loaded.iter().map(|&i| self.cargo[i].damage).sum::<f32>() / loaded.len() as f32;
        let loaded_frac = (loaded.len() as f32 / REQUIRED_CARGO as f32).min(1.0);
        let fast = self.job_ms <= self.time_limit();
        let base = 600.0 + dx.hypot(dz) * 4.0;
        let payout = base * loaded_frac * (1.5 - damage) + if fast { base * 0.5 } else { 0.0 };
        self.money += payout;
        self.last_payout = payout;
        self.job_done = true;
        self.jobs_done += 1;
        self.straps.clear();
        self.crane.slings.clear();
        self.crane.state = CraneState::Idle;
        self.crane.cargo = None;
        let handles: Vec<RigidBodyHandle> = loaded.iter().map(|&i| self.cargo[i].body).collect();
        for h in &handles {
            self.bodies.remove(*h, &mut self.islands, &mut self.colliders, &mut self.impulse_joints, &mut self.multibody_joints, true);
        }
        self.cargo.retain(|c| !handles.contains(&c.body));
        self.cargo_by_collider.clear();
        for (idx, c) in self.cargo.iter().enumerate() { self.cargo_by_collider.insert(c.collider, idx); }
        self.set_message(&format!("Доставлено! +{:.0} $. Кузов пуст — жми НОВЫЙ ЗАКАЗ", payout));
    }

    pub fn action(&mut self, code: i32) {
        match code {
            0 => self.strap_one(), 1 => self.unstrap_all(), 2 => self.request_load(),
            3 => self.reset_vehicle(), 4 => self.new_job(),
            5 => { self.winch_timer = 4.0; self.set_message("Лебёдка тянет..."); }
            _ => {}
        }
    }

    fn strap_one(&mut self) {
        let bed = self.bed_floor_world();
        let mut best: Option<(usize, f32)> = None;
        for i in 0..self.cargo.len() {
            if !self.cargo_in_bed(i) { continue; }
            if self.straps.iter().any(|s| s.is_cargo && s.cargo == i && !s.broken) { continue; }
            let d = (self.body_pos(self.cargo[i].body) - bed).norm();
            if best.map_or(true, |(_, bd)| d < bd) { best = Some((i, d)); }
        }
        let ci = match best { Some((i, _)) => i, None => { self.set_message("В кузове нет груза для крепления"); return; } };
        let tp = self.body_pos(self.truck.body); let tr = self.body_rot(self.truck.body);
        let cp = self.body_pos(self.cargo[ci].body); let cr = self.body_rot(self.cargo[ci].body); let dims = self.cargo[ci].dims;
        let mut free: Vec<(Vector3<f32>, f32)> = Vec::new();
        for a in &self.anchors {
            if self.straps.iter().any(|s| !s.broken && (s.local_b - *a).norm() < 1e-3) { continue; }
            free.push((*a, (cp - (tp + tr * *a)).norm()));
        }
        free.sort_by(|a, b| a.1.partial_cmp(&b.1).unwrap_or(std::cmp::Ordering::Equal));
        if free.is_empty() { self.set_message("Нет свободных точек крепления"); return; }
        let cargo_body = self.cargo[ci].body;
        let mut made = 0;
        for (anchor, _) in free.iter().take(2) {
            let aw = tp + tr * *anchor;
            let rel = cr.inverse_transform_vector(&(aw - cp));
            let local = if rel.x.abs() > rel.z.abs() { vector![rel.x.signum() * dims.x * 0.45, dims.y * 0.5, 0.0] }
                        else { vector![0.0, dims.y * 0.5, rel.z.signum() * dims.z * 0.45] };
            let cpt = cp + cr * local;
            let rest = (cpt - aw).norm() * 0.96;
            self.straps.push(Link::new(cargo_body, local, self.truck.body, *anchor, rest, 90000.0, 2500.0, 12000.0, true, ci));
            made += 1;
        }
        self.set_message(&format!("Закреплено ремней: +{}", made));
    }

    fn unstrap_all(&mut self) { self.straps.clear(); self.set_message("Ремни сняты"); }
    fn reset_vehicle(&mut self) { let y = self.terrain.height_at(0.0, 0.0) + 1.0; self.truck.reset(&mut self.bodies, vector![0.0, y, 0.0]); }
    pub fn new_job(&mut self) { if self.job_done { self.dest_idx = (self.dest_idx + 5) % POINTS.len(); } self.job_ms = 0.0; self.job_done = false; self.last_payout = 0.0; self.spawn_cargo(); self.reset_vehicle(); let (x, z) = self.dest(); self.set_message(&format!("Новый заказ: 3 ящика в точку {:.0}, {:.0}", x, z)); }

    fn request_load(&mut self) {
        if self.crane.state != CraneState::Idle { self.set_message("Кран занят"); return; }
        let bed = self.bed_floor_world();
        if bed.x.abs() > 9.0 || bed.z < -12.0 || bed.z > 5.0 { self.set_message("Загони грузовик в зону погрузки под кран"); return; }
        let mut pick_idx = None;
        for i in 0..self.cargo.len() { if !self.cargo_in_bed(i) { pick_idx = Some(i); break; } }
        let ci = match pick_idx { Some(i) => i, None => { self.set_message("Все грузы уже в кузове"); return; } };
        self.crane.cargo = Some(ci);
        self.crane.pick = self.body_pos(self.cargo[ci].body);
        self.crane.bed = bed;
        self.crane.slings.clear();
        self.crane.state = CraneState::ToPick;
        self.set_message("Кран поднимает груз...");
    }

    /// Верх стопки грузов, уже лежащих в кузове (кроме груза `except`), в локальных координатах кузова.
    fn bed_stack_top(&self, except: usize) -> f32 {
        let tp = self.body_pos(self.truck.body);
        let tr = self.body_rot(self.truck.body);
        let mut top = 0.0f32;
        for (i, c) in self.cargo.iter().enumerate() {
            if i == except { continue; }
            let local = tr.inverse_transform_vector(&(self.body_pos(c.body) - tp));
            if local.x.abs() < 1.05 && local.z > -2.3 && local.z < -0.3 && local.y > -0.4 {
                top = top.max(local.y + c.dims.y * 0.5 + 0.05);
            }
        }
        top
    }

    fn move_hook(&mut self, target: Vector3<f32>, speed: f32, dt: f32) -> bool {
        let cur = self.body_pos(self.crane.hook);
        let delta = target - cur; let dist = delta.norm(); let step = speed * dt;
        let next = if dist <= step || dist < 1e-4 { target } else { cur + delta / dist * step };
        if let Some(rb) = self.bodies.get_mut(self.crane.hook) { rb.set_next_kinematic_translation(next); }
        dist <= step
    }

    fn attach_slings(&mut self) {
        let ci = match self.crane.cargo { Some(i) => i, None => return };
        let hook = self.crane.hook; let hook_pos = self.body_pos(hook);
        let dims = self.cargo[ci].dims; let cargo_body = self.cargo[ci].body;
        let cargo_pos = self.body_pos(cargo_body); let cargo_rot = self.body_rot(cargo_body);
        let hy = dims.y * 0.5; let hx = dims.x * 0.5;
        self.crane.slings.clear();
        for sx in [-hx * 0.45, hx * 0.45] {
            let local = vector![sx, hy, 0.0];
            let world = cargo_pos + cargo_rot * local;
            let hook_local = vector![sx * 0.5, -0.15, 0.0];
            let hp = hook_pos + hook_local;
            let rest = (world - hp).norm() * 0.98;
            self.crane.slings.push(Link::new(hook, hook_local, cargo_body, local, rest, 220000.0, 6000.0, 60000.0, false, ci));
        }
    }

    fn update_crane(&mut self, dt: f32) {
        match self.crane.state {
            CraneState::Idle => {}
            CraneState::ToPick => { let t = vector![self.crane.pick.x, 5.6, self.crane.pick.z]; if self.move_hook(t, 2.5, dt) { self.crane.state = CraneState::Lower; } }
            CraneState::Lower => {
                let ci = match self.crane.cargo { Some(i) => i, None => { self.crane.state = CraneState::Idle; return; } };
                let hy = self.cargo[ci].dims.y * 0.5; let c = self.body_pos(self.cargo[ci].body);
                if self.move_hook(vector![c.x, c.y + hy + 0.95, c.z], 1.4, dt) { self.crane.state = CraneState::Grab; self.crane.timer = 0.25; }
            }
            CraneState::Grab => { self.crane.timer -= dt; if self.crane.timer <= 0.0 { self.attach_slings(); self.crane.state = CraneState::Lift; } }
            CraneState::Lift => { let t = vector![self.crane.pick.x, 5.6, self.crane.pick.z]; if self.move_hook(t, 1.5, dt) { self.crane.state = CraneState::ToBed; } }
            CraneState::ToBed => { let t = vector![self.crane.bed.x, 5.6, self.crane.bed.z]; if self.move_hook(t, 1.8, dt) { self.crane.state = CraneState::Settle; self.crane.timer = 0.6; } }
            CraneState::Settle => { self.crane.timer -= dt; if self.crane.timer <= 0.0 { self.crane.state = CraneState::LowerBed; } }
            CraneState::LowerBed => {
                let ci = match self.crane.cargo { Some(i) => i, None => { self.crane.state = CraneState::Idle; return; } };
                let hy = self.cargo[ci].dims.y * 0.5;
                // кладём поверх уже стоящих в кузове ящиков, а не на фиксированную высоту
                let top = self.bed_stack_top(ci);
                let ty = self.body_pos(self.truck.body).y;
                let t = vector![self.crane.bed.x, ty + top + hy + 0.45, self.crane.bed.z];
                if self.move_hook(t, 0.9, dt) { self.crane.state = CraneState::Release; self.crane.timer = 0.4; }
            }
            CraneState::Release => { self.crane.timer -= dt; if self.crane.timer <= 0.0 { self.crane.slings.clear(); self.crane.state = CraneState::Return; } }
            CraneState::Return => { let t = vector![self.crane.bed.x, 5.6, self.crane.bed.z]; if self.move_hook(t, 2.0, dt) { self.crane.state = CraneState::Idle; self.crane.cargo = None; } }
        }
    }
}
