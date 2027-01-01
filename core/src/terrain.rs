use rapier3d::na::Point3;
use rapier3d::prelude::*;

pub const TERRAIN_SIZE: f32 = 1000.0;
pub const TERRAIN_RES: usize = 251;

fn smoothstep(e0: f32, e1: f32, x: f32) -> f32 {
    let t = ((x - e0) / (e1 - e0)).clamp(0.0, 1.0);
    t * t * (3.0 - 2.0 * t)
}

fn hash2(x: f32, z: f32) -> f32 {
    let v = (x * 127.1 + z * 311.7).sin() * 43758.5453;
    v - v.floor()
}

fn vnoise(x: f32, z: f32) -> f32 {
    let ix = x.floor();
    let iz = z.floor();
    let fx = x - ix;
    let fz = z - iz;
    let u = fx * fx * (3.0 - 2.0 * fx);
    let v = fz * fz * (3.0 - 2.0 * fz);
    let a = hash2(ix, iz);
    let b = hash2(ix + 1.0, iz);
    let c = hash2(ix, iz + 1.0);
    let d = hash2(ix + 1.0, iz + 1.0);
    (a * (1.0 - u) + b * u) * (1.0 - v) + (c * (1.0 - u) + d * u) * v
}

fn fbm(x: f32, z: f32) -> f32 {
    let mut amp = 1.0f32;
    let mut freq = 1.0f32;
    let mut sum = 0.0f32;
    let mut norm = 0.0f32;
    for _ in 0..4 {
        sum += amp * vnoise(x * freq, z * freq);
        norm += amp;
        amp *= 0.5;
        freq *= 2.0;
    }
    sum / norm
}

pub fn pad_height() -> f32 {
    0.0
}

pub fn road_dist(x: f32, z: f32) -> f32 {
    let mut d = ring_sd(x, z).abs();
    d = d.min((x - (x / 800.0).round() * 800.0).abs()).min((z - (z / 800.0).round() * 800.0).abs());
    if z.abs() < 480.0 { d = d.min(x.abs()); }
    if x.abs() < 480.0 { d = d.min(z.abs()); }
    d
}

fn ring_sd(x: f32, z: f32) -> f32 {
    let (qx, qz) = (x.abs() - 40.0, (z - 15.0).abs() - 45.0);
    qx.max(0.0).hypot(qz.max(0.0)) + qx.max(qz).min(0.0) - 30.0
}

pub fn raw_height(x: f32, z: f32, region: u8) -> f32 {
    if let Some(h) = map_height(x, z) { return h; }
    let (hill, peak) = match region { 1 => (1.5, 10.0), 2 => (4.5, 34.0), _ => (3.0, 26.0) };
    let rolling = (fbm(x * 0.018 + 11.3, z * 0.018 + 4.7) - 0.45) * 2.0 * hill;
    let mountains = smoothstep(7.0, 45.0, ring_sd(x, z)) * peak * (1.0 - 0.75 * smoothstep(1300.0, 1800.0, x)) * (0.3 + 0.9 * fbm(x * 0.024 + 5.0, z * 0.024 + 1.0));
    let flat = smoothstep(7.0, 22.0, road_dist(x, z))
        * smoothstep(18.0, 32.0, x.hypot(z))
        * smoothstep(9.0, 20.0, x.hypot(z - 90.0));
    (rolling + mountains).max(-2.0) * flat
}

pub struct Terrain {
    pub nx: usize,
    pub nz: usize,
    pub cell: f32,
    pub ox: f32,
    pub oz: f32,
    pub heights: Vec<f32>,
}

impl Terrain {
    pub fn generate(region: u8) -> Self {
        let nx = TERRAIN_RES;
        let nz = TERRAIN_RES;
        let cell = TERRAIN_SIZE / (nx as f32 - 1.0);
        let ox = -TERRAIN_SIZE * 0.5;
        let oz = -TERRAIN_SIZE * 0.5;
        let mut heights = vec![0.0f32; nx * nz];
        for ix in 0..nx {
            for iz in 0..nz {
                let x = ox + ix as f32 * cell;
                let z = oz + iz as f32 * cell;
                heights[ix * nz + iz] = raw_height(x, z, region);
            }
        }
        Self { nx, nz, cell, ox, oz, heights }
    }

    pub fn height_at(&self, x: f32, z: f32) -> f32 {
        let fx = ((x - self.ox) / self.cell).clamp(0.0, (self.nx - 1) as f32);
        let fz = ((z - self.oz) / self.cell).clamp(0.0, (self.nz - 1) as f32);
        let ix = fx.floor() as usize;
        let iz = fz.floor() as usize;
        let ix1 = (ix + 1).min(self.nx - 1);
        let iz1 = (iz + 1).min(self.nz - 1);
        let tx = fx - ix as f32;
        let tz = fz - iz as f32;
        let h00 = self.heights[ix * self.nz + iz];
        let h10 = self.heights[ix1 * self.nz + iz];
        let h01 = self.heights[ix * self.nz + iz1];
        let h11 = self.heights[ix1 * self.nz + iz1];
        let a = h00 * (1.0 - tx) + h10 * tx;
        let b = h01 * (1.0 - tx) + h11 * tx;
        a * (1.0 - tz) + b * tz
    }

    pub fn vertices_and_indices(&self) -> (Vec<Point3<f32>>, Vec<[u32; 3]>) {
        let mut verts = Vec::with_capacity(self.nx * self.nz);
        for ix in 0..self.nx {
            for iz in 0..self.nz {
                let x = self.ox + ix as f32 * self.cell;
                let z = self.oz + iz as f32 * self.cell;
                verts.push(Point3::new(x, self.heights[ix * self.nz + iz], z));
            }
        }
        let mut idx = Vec::with_capacity((self.nx - 1) * (self.nz - 1) * 6);
        for ix in 0..self.nx - 1 {
            for iz in 0..self.nz - 1 {
                let a = (ix * self.nz + iz) as u32;
                let b = ((ix + 1) * self.nz + iz) as u32;
                let c = (ix * self.nz + iz + 1) as u32;
                let d = ((ix + 1) * self.nz + iz + 1) as u32;
                idx.push([a, c, b]);
                idx.push([b, c, d]);
            }
        }
        (verts, idx)
    }

    pub fn collider(&self) -> ColliderBuilder {
        let (v, i) = self.vertices_and_indices();
        let shape = SharedShape::trimesh(v, i).expect("terrain trimesh");
        ColliderBuilder::new(shape).friction(0.95)
    }

    pub fn info_flat(&self) -> Vec<f32> {
        vec![
            self.nx as f32,
            self.nz as f32,
            self.cell,
            self.ox,
            self.oz,
            (self.nx - 1) as f32 * self.cell,
        ]
    }
}

include!("world_map.rs");
