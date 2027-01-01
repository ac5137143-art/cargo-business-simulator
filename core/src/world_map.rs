// own world generation: curved roads between the delivery points, hills, mountain ranges, lakes, biomes
use jni::objects::{JByteArray, JClass, JFloatArray};
use jni::JNIEnv;

const NODES: [(f32, f32); 13] = [(0.0, 0.0), (0.0, 90.0), (1600.0, 0.0), (0.0, -2400.0), (-3200.0, 0.0), (2400.0, 1600.0), (-1600.0, -2400.0),
    (4000.0, -800.0), (-2400.0, 3200.0), (800.0, 4800.0), (-4800.0, -1600.0), (6400.0, 2400.0), (0.0, 8000.0)];
const EDGES: [(usize, usize); 17] = [(0, 1), (0, 2), (0, 3), (0, 4), (1, 5), (3, 6), (2, 7), (1, 8), (5, 9), (4, 10), (5, 11), (9, 12), (6, 10), (7, 11), (4, 8), (3, 7), (2, 5)];

// chord start, direction and length of an edge
fn chord(e: usize) -> (f32, f32, f32, f32, f32) {
    let (a, b) = (NODES[EDGES[e].0], NODES[EDGES[e].1]);
    let len = (b.0 - a.0).hypot(b.1 - a.1);
    (a.0, a.1, (b.0 - a.0) / len, (b.1 - a.1) / len, len)
}

// sideways bend of a road; straight close to the base
fn bend(e: usize, t: f32) -> f32 {
    let (ax, az, ux, uz, len) = chord(e);
    let far = smoothstep(450.0, 1100.0, (ax + ux * len * t).hypot(az + uz * len * t));
    let s = (std::f32::consts::PI * t).sin();
    far * s * len * (0.1 * (e as f32 * 2.7).sin() + 0.035 * (t * len / 170.0 + e as f32).sin())
}

fn edge_dist(e: usize, x: f32, z: f32) -> (f32, f32) {
    let (ax, az, ux, uz, len) = chord(e);
    let along = (x - ax) * ux + (z - az) * uz;
    let t = (along / len).clamp(0.0, 1.0);
    let off = bend(e, t);
    let slope = (bend(e, t + 0.005) - off) / (0.005 * len);
    let side = ((x - ax) * -uz + (z - az) * ux - off).abs() / (1.0 + slope * slope).sqrt();
    (side.hypot(along - t * len), along)
}

fn net(edges: &[usize], x: f32, z: f32) -> (f32, f32) {
    edges.iter().map(|&e| edge_dist(e, x, z)).fold((1.0e9, 0.0), |best, d| if d.0 < best.0 { d } else { best })
}

fn all_edges() -> [usize; 17] {
    std::array::from_fn(|i| i)
}

fn gen_height(x: f32, z: f32, d: f32) -> f32 {
    let n = |s: f32, o: f32| fbm(x / s + o, z / s + o * 1.7);
    let range = smoothstep(0.49, 0.66, n(1500.0, 21.0)) * smoothstep(300.0, 900.0, x.hypot(z));
    let ridge = 1.0 - (2.0 * n(380.0, 5.0) - 1.0).abs();
    let mut h = (n(240.0, 3.0) - 0.42) * 17.0 + (n(45.0, 8.0) - 0.5) * 1.6 + range * ridge * ridge * (150.0 + 110.0 * n(140.0, 2.0));
    let lake = smoothstep(0.39, 0.31, n(600.0, 40.0)) * smoothstep(350.0, 650.0, x.hypot(z));
    h = (h * (1.0 - lake) - 3.0 * lake).max(-3.0);
    let river = smoothstep(0.030, 0.010, (n(900.0, 61.0) - 0.5).abs()) * smoothstep(220.0, 420.0, x.hypot(z));
    h = h * (1.0 - river) - 3.0 * river;
    let town = NODES.iter().map(|p| (x - p.0).hypot(z - p.1)).fold(1.0e9, f32::min);
    let road_h = (n(520.0, 13.0) - 0.45).max(0.0) * 22.0 * smoothstep(80.0, 450.0, town);
    let k = smoothstep(6.0, 34.0 + range * 40.0, d);
    (road_h * (1.0 - k) + h * k) * smoothstep(30.0, 90.0, town)
}

fn biome_noise(x: f32, z: f32) -> (f32, f32) {
    let home = smoothstep(500.0, 1200.0, x.hypot(z));
    let t = fbm(x / 2600.0 + 5.0, z / 2600.0 + 2.0);
    let u = fbm(x / 1900.0 + 31.0, z / 1900.0 + 7.0);
    (0.49 + (t - 0.49) * home, 0.5 + (u - 0.5) * home)
}

pub fn map_height(x: f32, z: f32) -> Option<f32> {
    Some(gen_height(x, z, net(&all_edges(), x, z).0))
}

// tree density
pub fn map_forest(x: f32, z: f32) -> Option<f32> {
    let d = net(&all_edges(), x, z).0;
    let (t, u) = biome_noise(x, z);
    Some(if d < 11.0 || gen_height(x, z, d) < 0.0 { 0.0 } else if t > 0.6 { 0.05 } else if u < 0.42 { 0.08 } else { 0.7 })
}

#[no_mangle]
pub extern "system" fn Java_com_cbs_game_Native_setWorld(_env: JNIEnv, _c: JClass, _data: JByteArray) {}

#[no_mangle]
pub extern "system" fn Java_com_cbs_game_Native_netDist(_env: JNIEnv, _c: JClass, x: f32, z: f32) -> f32 {
    net(&all_edges(), x, z).0
}

#[no_mangle]
pub extern "system" fn Java_com_cbs_game_Native_netLines(env: JNIEnv, _c: JClass, out: JFloatArray) {
    let mut pts = Vec::with_capacity(17 * 40 * 2);
    for e in 0..17 {
        let (ax, az, ux, uz, len) = chord(e);
        for k in 0..40 {
            let t = k as f32 / 39.0;
            let off = bend(e, t);
            pts.push(ax + ux * len * t - uz * off);
            pts.push(az + uz * len * t + ux * off);
        }
    }
    let _ = env.set_float_array_region(&out, 0, &pts);
}

// 512x512 texels over the loaded ground: road distance, dash phase, biome
#[no_mangle]
pub extern "system" fn Java_com_cbs_game_Native_roadMap(env: JNIEnv, _c: JClass, ox: f32, oz: f32, out: JByteArray) {
    let near: Vec<usize> = (0..17).filter(|&e| edge_dist(e, ox + 500.0, oz + 500.0).0 < 900.0).collect();
    let mut px = vec![0i8; 512 * 512 * 4];
    for j in 0..512 {
        for i in 0..512 {
            let (x, z) = (ox + (i as f32 + 0.5) * 1000.0 / 512.0, oz + (j as f32 + 0.5) * 1000.0 / 512.0);
            let (d, along) = net(&near, x, z);
            let (t, u) = biome_noise(x, z);
            let o = (j * 512 + i) * 4;
            px[o] = (d * 8.0).min(255.0) as u8 as i8;
            px[o + 1] = (127.0 + 127.0 * (along * 0.785).cos()) as u8 as i8;
            px[o + 2] = (t * 255.0) as u8 as i8;
            px[o + 3] = (u * 255.0) as u8 as i8;
        }
    }
    let _ = env.set_byte_array_region(&out, 0, &px);
}
