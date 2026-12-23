use rapier3d::na::Point3;
use rapier3d::prelude::*;

pub const TERRAIN_SIZE: f32 = 240.0;
pub const TERRAIN_RES: usize = 121;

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

fn raw_height(x: f32, z: f32, region: u8) -> f32 {
    let yard_d = (x * x + z * z).sqrt();
    let outside = smoothstep(24.0, 50.0, yard_d);

    let (a1, a2, peak) = match region {
        1 => (3.0, 0.8, 7.0),
        2 => (13.0, 4.0, 30.0),
        _ => (7.0, 2.0, 22.0),
    };
    let big = (fbm(x * 0.016 + 11.3, z * 0.016 + 4.7) - 0.5) * a1;
    let med = (fbm(x * 0.06 + 2.1, z * 0.06 + 9.4) - 0.5) * a2;
    let ridge = 1.0 - (2.0 * fbm(x * 0.028 + 5.0, z * 0.028 + 1.0) - 1.0).abs();
    let mut hills = big + med + smoothstep(48.0, 112.0, yard_d) * ridge.powi(3) * peak;

    if region == 1 {
        hills += 1.3 * (x * 0.11 + z * 0.05 + 3.0 * vnoise(x * 0.03, z * 0.03)).sin().abs();
    }
    if region == 2 {
        let t = hills / 4.0;
        hills = (t.floor() + smoothstep(0.55, 1.0, t - t.floor())) * 4.0;
    }

    let river_x = 38.0 + 12.0 * (z * 0.045).sin();
    hills -= 2.5 * (1.0 - smoothstep(3.0, 11.0, (x - river_x).abs()));

    let mut h = outside * hills.max(-3.0);

    let ph = pad_height();
    let pd = (x * x + (z - 90.0) * (z - 90.0)).sqrt();
    let pad_k = 1.0 - smoothstep(7.0, 18.0, pd);
    h = h * (1.0 - pad_k) + ph * pad_k;

    let corridor = (1.0 - smoothstep(7.0, 17.0, x.abs()))
        * smoothstep(-16.0, 0.0, z)
        * (1.0 - smoothstep(78.0, 92.0, z));
    h = h * (1.0 - corridor) + ph * corridor;

    let waves = 0.12 * (z * 0.28).sin() * smoothstep(20.0, 34.0, z) * corridor;
    let bumps = 0.15 * (x * 0.8).sin() * (z * 0.7).cos() * outside * (1.0 - corridor);
    h + waves + bumps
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
