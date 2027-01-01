use jni::objects::{JClass, JFloatArray};
use jni::sys::{jfloat, jint, jstring};
use jni::JNIEnv;
use std::sync::Mutex;

use crate::terrain::TERRAIN_RES;
use crate::world::{Input, World};

static WORLD: Mutex<Option<World>> = Mutex::new(None);

#[no_mangle]
pub extern "system" fn Java_com_cbs_game_Native_create(_env: JNIEnv, _class: JClass, region: jint) {
    if let Ok(mut g) = WORLD.lock() { *g = Some(World::new_region(region.clamp(0, 2) as u8)); }
}

#[no_mangle]
pub extern "system" fn Java_com_cbs_game_Native_destroy(_env: JNIEnv, _class: JClass) {
    if let Ok(mut g) = WORLD.lock() { *g = None; }
}

#[no_mangle]
pub extern "system" fn Java_com_cbs_game_Native_step(_env: JNIEnv, _class: JClass, dt: jfloat, throttle: jfloat, brake: jfloat, steer: jfloat, handbrake: jfloat) {
    if let Ok(mut g) = WORLD.lock() {
        if let Some(w) = g.as_mut() { w.step(dt, Input { throttle, brake, steer, handbrake }); }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_cbs_game_Native_action(_env: JNIEnv, _class: JClass, code: jint) {
    if let Ok(mut g) = WORLD.lock() { if let Some(w) = g.as_mut() { w.action(code); } }
}

#[no_mangle]
pub extern "system" fn Java_com_cbs_game_Native_fillObjects(mut env: JNIEnv, _class: JClass, out: JFloatArray) -> jint {
    let mut buf = vec![0.0f32; 512 * 14];
    let n = match WORLD.lock() {
        Ok(g) => match g.as_ref() { Some(w) => { let n = w.fill_objects(&mut buf); fork::draw(&mut buf, n) }, None => 0 },
        Err(_) => 0,
    };
    if n > 0 { let _ = env.set_float_array_region(&out, 0, &buf[..n * 14]); }
    n as jint
}

#[no_mangle]
pub extern "system" fn Java_com_cbs_game_Native_hud(mut env: JNIEnv, _class: JClass, out: JFloatArray) {
    let mut buf = [0.0f32; 16];
    if let Ok(g) = WORLD.lock() { if let Some(w) = g.as_ref() { w.hud(&mut buf); } }
    let _ = env.set_float_array_region(&out, 0, &buf);
}

#[no_mangle]
pub extern "system" fn Java_com_cbs_game_Native_truckPose(mut env: JNIEnv, _class: JClass, out: JFloatArray) {
    let mut buf = [0.0f32; 12];
    if let Ok(g) = WORLD.lock() { if let Some(w) = g.as_ref() { w.truck_pose(&mut buf); } }
    let _ = env.set_float_array_region(&out, 0, &buf);
}

#[no_mangle]
pub extern "system" fn Java_com_cbs_game_Native_terrainInfo(mut env: JNIEnv, _class: JClass, out: JFloatArray) {
    let mut buf = [0.0f32; 6];
    if let Ok(g) = WORLD.lock() { if let Some(w) = g.as_ref() { w.terrain_info(&mut buf); } }
    let _ = env.set_float_array_region(&out, 0, &buf);
}

#[no_mangle]
pub extern "system" fn Java_com_cbs_game_Native_terrainHeights(mut env: JNIEnv, _class: JClass, out: JFloatArray) {
    let mut buf = vec![0.0f32; TERRAIN_RES * TERRAIN_RES];
    if let Ok(g) = WORLD.lock() { if let Some(w) = g.as_ref() { w.fill_heights(&mut buf); } }
    let _ = env.set_float_array_region(&out, 0, &buf);
}

#[no_mangle]
pub extern "system" fn Java_com_cbs_game_Native_mudInfo(mut env: JNIEnv, _class: JClass, out: JFloatArray) {
    let mut buf = [0.0f32; 1 + 12 * 3];
    if let Ok(g) = WORLD.lock() {
        if let Some(w) = g.as_ref() {
            let n = w.mud.len().min(12);
            buf[0] = n as f32;
            for (i, m) in w.mud.iter().take(n).enumerate() {
                buf[1 + i * 3] = m[0]; buf[2 + i * 3] = m[1]; buf[3 + i * 3] = m[2];
            }
        }
    }
    let _ = env.set_float_array_region(&out, 0, &buf);
}

#[no_mangle]
pub extern "system" fn Java_com_cbs_game_Native_vegInfo(mut env: JNIEnv, _class: JClass, out: JFloatArray) {
    let mut buf = [0.0f32; 1 + 600 * 3];
    if let Ok(g) = WORLD.lock() {
        if let Some(w) = g.as_ref() {
            let n = w.ev.len().min(600);
            buf[0] = n as f32;
            for (i, t) in w.ev.iter().take(n).enumerate() {
                buf[1 + i * 3] = t[0]; buf[2 + i * 3] = t[1]; buf[3 + i * 3] = t[2];
            }
        }
    }
    let _ = env.set_float_array_region(&out, 0, &buf);
}

#[no_mangle]
pub extern "system" fn Java_com_cbs_game_Native_message(mut env: JNIEnv, _class: JClass) -> jstring {
    let msg = match WORLD.lock() {
        Ok(g) => match g.as_ref() { Some(w) => w.message().to_string(), None => String::new() },
        Err(_) => String::new(),
    };
    match env.new_string(msg) { Ok(s) => s.into_raw(), Err(_) => std::ptr::null_mut() }
}

#[no_mangle]
pub extern "system" fn Java_com_cbs_game_Native_setMoney(_env: JNIEnv, _class: JClass, m: jfloat) {
    if let Ok(mut g) = WORLD.lock() { if let Some(w) = g.as_mut() { w.set_money(m); } }
}

include!("stream.rs");

#[no_mangle]
pub extern "system" fn Java_com_cbs_game_Native_setMapHeights(mut env: JNIEnv, _class: JClass, arr: JFloatArray) {
    let mut buf = vec![0.0f32; crate::terrain::TERRAIN_RES * crate::terrain::TERRAIN_RES];
    if env.get_float_array_region(&arr, 0, &mut buf).is_ok() {
        if let Ok(mut g) = WORLD.lock() {
            if let Some(w) = g.as_mut() { w.set_map_heights(buf); }
        }
    }
}

include!("forklift.rs");
