use rapier3d::na::Vector3;
use rapier3d::prelude::*;

/// Физическая связь-ремень: пружина с демпфером между точкой на грузе и точкой на кузове/кране.
pub struct Link {
    pub body_a: RigidBodyHandle,
    pub local_a: Vector3<f32>,
    pub body_b: RigidBodyHandle,
    pub local_b: Vector3<f32>,
    pub rest: f32,
    pub k: f32,
    pub c: f32,
    pub max_force: f32,
    pub tension: f32,
    pub broken: bool,
    pub is_cargo: bool,
    pub cargo: usize,
}

impl Link {
    #[allow(clippy::too_many_arguments)]
    pub fn new(
        body_a: RigidBodyHandle,
        local_a: Vector3<f32>,
        body_b: RigidBodyHandle,
        local_b: Vector3<f32>,
        rest: f32,
        k: f32,
        c: f32,
        max_force: f32,
        is_cargo: bool,
        cargo: usize,
    ) -> Self {
        // Ремень груза мягче стропы крана: затяжка не должна бить по грузу.
        let (k, c) = if is_cargo { (k * 0.3, c * 0.6) } else { (k, c) };
        Self {
            body_a,
            local_a,
            body_b,
            local_b,
            rest: (rest * 1.03).max(0.05),
            k,
            c,
            max_force,
            tension: 0.0,
            broken: false,
            is_cargo,
            cargo,
        }
    }
}

fn point_velocity(b: &RigidBody, world_point: Vector3<f32>) -> Vector3<f32> {
    let origin = *b.translation();
    *b.linvel() + b.angvel().cross(&(world_point - origin))
}

/// Применяет натяжение всех ремней как импульсы. Должно вызываться до шага физики.
pub fn step_links(links: &mut [Link], dt: f32, bodies: &mut RigidBodySet) {
    for l in links.iter_mut() {
        if l.broken {
            continue;
        }
        let (pa, ra) = match bodies.get(l.body_a) {
            Some(b) => (*b.translation(), *b.rotation()),
            None => continue,
        };
        let (pb, rb) = match bodies.get(l.body_b) {
            Some(b) => (*b.translation(), *b.rotation()),
            None => continue,
        };
        let wa = pa + ra * l.local_a;
        let wb = pb + rb * l.local_b;
        let d = wa - wb;
        let len = d.norm();
        if len <= l.rest + 1e-4 {
            l.tension = 0.0;
            continue;
        }
        let dir = d / len;
        let stretch = len - l.rest;
        let va = bodies
            .get(l.body_a)
            .map(|b| point_velocity(b, wa))
            .unwrap_or_default();
        let vb = bodies
            .get(l.body_b)
            .map(|b| point_velocity(b, wb))
            .unwrap_or_default();
        let rel = (va - vb).dot(&dir);
        let tension = l.k * stretch + l.c * rel;
        if tension <= 0.0 {
            l.tension = 0.0;
            continue;
        }
        l.tension = tension;
        if tension > l.max_force {
            l.broken = true;
            l.tension = 0.0;
            continue;
        }
        let imp = dir * (tension * dt);
        if let Some(b) = bodies.get_mut(l.body_a) {
            b.apply_impulse_at_point(-imp, point![wa.x, wa.y, wa.z], true);
        }
        if let Some(b) = bodies.get_mut(l.body_b) {
            b.apply_impulse_at_point(imp, point![wb.x, wb.y, wb.z], true);
        }
    }
}
