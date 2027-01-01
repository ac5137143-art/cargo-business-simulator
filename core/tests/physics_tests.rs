use cbs::world::{Input, World};

fn run(world: &mut World, seconds: f32, input: Input) {
    let dt = 1.0f32 / 60.0;
    let n = (seconds / dt) as usize;
    for _ in 0..n {
        world.step(dt, input);
    }
}

#[test]
fn terrain_is_stable() {
    let w = World::new();
    let mut info = [0.0f32; 6];
    w.terrain_info(&mut info);
    assert!(info[0] > 100.0);
    assert!(w.terrain_height(0.0, 0.0).abs() < 0.4);
    assert!(w.terrain_height(-70.0, -30.0).is_finite());
}

#[test]
fn truck_settles_on_suspension() {
    let mut w = World::new();
    run(&mut w, 3.0, Input::default());
    let p = w.truck_position();
    assert!(p.y > 0.3 && p.y < 1.8, "truck y = {}", p.y);
    assert!(w.truck_speed().abs() < 0.6, "speed = {}", w.truck_speed());
}

#[test]
fn truck_drives_forward() {
    let mut w = World::new();
    let start = w.truck_position();
    run(&mut w, 5.0, Input { throttle: 1.0, ..Default::default() });
    let end = w.truck_position();
    assert!(end.z - start.z > 10.0, "dz = {}, end = {:?}", end.z - start.z, end);
    assert!(w.truck_speed() > 5.0, "speed = {}, dz = {}, end = {:?}", w.truck_speed(), end.z - start.z, end);
}

#[test]
fn truck_brakes() {
    let mut w = World::new();
    run(&mut w, 3.0, Input { throttle: 1.0, ..Default::default() });
    assert!(w.truck_speed() > 3.0, "speed = {}", w.truck_speed());
    run(&mut w, 4.0, Input { brake: 1.0, ..Default::default() });
    assert!(w.truck_speed().abs() < 1.5, "speed = {}", w.truck_speed());
}

#[test]
fn cargo_damages_on_drop() {
    let mut w = World::new();
    run(&mut w, 4.0, Input::default());
    w.test_drop_cargo(0, 4.0);
    run(&mut w, 3.0, Input::default());
    assert!(w.cargo_damage(0) > 0.001, "damage = {}", w.cargo_damage(0));
}

#[test]
fn crane_loads_crate_into_bed() {
    let mut w = World::new();
    w.action(2);
    run(&mut w, 45.0, Input::default());
    assert!(w.crane_idle(), "crane is not idle");
    assert!(w.in_bed_count() >= 1, "in bed = {}", w.in_bed_count());
}

#[test]
fn strap_attaches_to_cargo_in_bed() {
    let mut w = World::new();
    w.action(2);
    run(&mut w, 45.0, Input::default());
    assert!(w.in_bed_count() >= 1, "in bed = {}", w.in_bed_count());
    w.action(0);
    assert_eq!(w.strapped_count(), 2);
}

#[test]
fn delivery_pays_money() {
    let mut w = World::new();
    for _ in 0..3 {
        w.action(2);
        run(&mut w, 45.0, Input::default());
    }
    assert!(w.in_bed_count() >= 3, "in bed = {}", w.in_bed_count());
    w.teleport_truck(0.0, 90.0);
    run(&mut w, 1.0, Input::default());
    assert!(w.job_done(), "job not done");
    assert!(w.money() > 0.0, "money = {}", w.money());
    assert!(w.in_bed_count() == 0, "in bed after unload = {}", w.in_bed_count());
}

#[test]
fn job_state_is_per_world_and_timer_runs() {
    let mut w = World::new();
    assert_eq!(w.dest_index(), 0);
    assert!(w.job_elapsed() < 0.01);
    run(&mut w, 2.0, Input::default());
    assert!(w.job_elapsed() > 1.5, "timer should count from job start, got {}", w.job_elapsed());
    assert!((w.time_limit() - 43.0).abs() < 0.01, "yard limit = 25 + 90/5 s, got {}", w.time_limit());
}

#[test]
fn delivery_counts_any_cargo_in_bed() {
    let mut w = World::new();
    w.action(2);
    run(&mut w, 45.0, Input::default());
    assert!(w.in_bed_count() >= 1, "in bed = {}", w.in_bed_count());
    w.teleport_truck(0.0, 90.0);
    run(&mut w, 0.5, Input::default());
    assert!(w.job_done(), "delivery with cargo in the bed must pay");
    assert!(w.money() > 0.0, "money = {}", w.money());
    assert_eq!(w.jobs_done(), 1);
    assert_eq!(w.in_bed_count(), 0, "cargo unloads on delivery");
}

#[test]
fn new_job_moves_destination_and_resets_timer() {
    let mut w = World::new();
    w.new_job();
    let first = w.dest_index();
    assert_eq!(first, 0, "fresh job without a delivery keeps the yard");
    w.action(2);
    run(&mut w, 45.0, Input::default());
    w.teleport_truck(0.0, 90.0);
    run(&mut w, 0.5, Input::default());
    assert!(w.job_done());
    w.new_job();
    assert_ne!(w.dest_index(), first, "next job must go to another point");
    assert!(!w.job_done());
    assert!(w.job_elapsed() < 0.01, "timer reset on new job");
}
