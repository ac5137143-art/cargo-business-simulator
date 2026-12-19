use rapier3d::na::Point3;
use rapier3d::prelude::*;

pub const TERRAIN_SIZE: f32 = 240.0;
pub const TERRAIN_RES: usize = 121;

fn smoothstep(e0: f32, e1: f32, x: f32) -> f32 {
    let t = ((x - e0) / (e1 - e0)).clamp(0.0, 1.0);
    t * t * (3.0 - 2.0 * t)
}

fn base_hills(x: f32, z: f32) -> f32 {
    1.8 * (x * 0.045).sin() * (z * 0.037).cos()
        + 1.1 * ((x * 0.11 + z * 0.07).sin())
        + 0.6 * ((x * 0.23 - z * 0.19).cos())
        + 0.35 * ((x * 0.6).sin() * (z * 0.5).cos())
}

fn raw_height(x: f32, z: f32) -> f32 {
    let yard_d = (x * x + z * z).sqrt();
    let outside = smoothstep(26.0, 50.0, yard_d);
    let mut h = outside * base_hills(x, z);

    // Площадка доставки на (0, 90) — выравниваем пятно.
    let pd = (x * x + (z - 90.0) * (z - 90.0)).sqrt();
    let pad_h = base_hills(0.0, 90.0);
    let pad_k = 1.0 - smoothstep(7.0, 18.0, pd);
    h = h * (1.0 - pad_k) + pad_h * pad_k;

    // Дорожный коридор вдоль +Z от двора до площадки (с разумным уклоном,
    // но без крутых холмов, чтобы грузовик проезжал).
    let corridor = (1.0 - smoothstep(6.0, 16.0, x.abs()))
        * smoothstep(-16.0, 0.0, z)
        * (1.0 - smoothstep(78.0, 92.0, z));
    h = h * (1.0 - corridor) + pad_h * corridor;

    // Неровности: в дворе слабые, на дороге и холмах заметнее (для подвески).
    let bump_amp = 0.05 + 0.22 * corridor;
    h + bump_amp * (x * 1.1).sin() * (z * 0.9).cos()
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
    pub fn generate() -> Self {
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
                heights[ix * nz + iz] = raw_height(x, z);
            }
        }
        Self {
            nx,
            nz,
            cell,
            ox,
            oz,
            heights,
        }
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
