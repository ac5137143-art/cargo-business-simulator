// real world map (1000 km squeezed into 100 km): 12-byte header + 768x768 cells of height, biome, river, forest
static MAP: std::sync::OnceLock<Vec<u8>> = std::sync::OnceLock::new();
const MAP_G: usize = 768;

fn map_sample(d: &[u8], x: f32, z: f32, ch: usize) -> f32 {
    let f = |o: usize| f32::from_le_bytes([d[o], d[o + 1], d[o + 2], d[o + 3]]);
    let k = (MAP_G - 1) as f32 / 100_000.0;
    let u = (f(0) + x * k).clamp(0.0, (MAP_G - 2) as f32);
    let v = (f(4) + z * k).clamp(0.0, (MAP_G - 2) as f32);
    let (i, j) = (u as usize, v as usize);
    let (tu, tv) = (u - i as f32, v - j as f32);
    let at = |a: usize, b: usize| d[12 + (b * MAP_G + a) * 4 + ch] as f32;
    (at(i, j) * (1.0 - tu) + at(i + 1, j) * tu) * (1.0 - tv) + (at(i, j + 1) * (1.0 - tu) + at(i + 1, j + 1) * tu) * tv
}

pub fn map_height(x: f32, z: f32) -> Option<f32> {
    let d = MAP.get()?;
    let base = f32::from_le_bytes([d[8], d[9], d[10], d[11]]);
    let elev = map_sample(d, x, z, 0) * 3300.0 / 255.0 - 300.0;
    let mut h = (elev - base).max(0.0) * 0.06;
    // small hills away from the roads
    h += smoothstep(7.0, 30.0, road_dist(x, z)) * (fbm(x * 0.02, z * 0.02) - 0.4).max(0.0) * 8.0;
    Some(h * smoothstep(30.0, 220.0, x.hypot(z)))
}

pub fn map_forest(x: f32, z: f32) -> Option<f32> {
    MAP.get().map(|d| map_sample(d, x, z, 3) / 255.0)
}

#[no_mangle]
pub extern "system" fn Java_com_cbs_game_Native_setWorld(env: jni::JNIEnv, _c: jni::objects::JClass, data: jni::objects::JByteArray) {
    if let Ok(d) = env.convert_byte_array(&data) {
        if d.len() >= 12 + MAP_G * MAP_G * 4 { let _ = MAP.set(d); }
    }
}
