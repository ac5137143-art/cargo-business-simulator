# world streaming, far delivery points, real world map
from pathlib import Path

def sub(path, old, new):
    p = Path(path)
    s = p.read_text()
    assert old in s, old
    p.write_text(s.replace(old, new, 1))

j = Path('core/src/jni.rs')
j.write_text(j.read_text() + '\ninclude!("stream.rs");\n')
t = Path('core/src/terrain.rs')
t.write_text(t.read_text() + '\ninclude!("world_map.rs");\n')

P8 = 'scripts/patch_android8.py'
sub(P8, 'fn raw_height(x: f32', 'pub fn raw_height(x: f32')
sub(P8, 'pub fn raw_height(x: f32, z: f32, region: u8) -> f32 {', 'pub fn raw_height(x: f32, z: f32, region: u8) -> f32 {\n    if let Some(h) = map_height(x, z) { return h; }')
sub(P8, 'let mut d = ring_sd(x, z).abs();', 'let mut d = ring_sd(x, z).abs();\n    d = d.min((x - (x / 800.0).round() * 800.0).abs()).min((z - (z / 800.0).round() * 800.0).abs());')
sub(P8, 'ring_sd(x, z)) * peak', 'ring_sd(x, z)) * peak * (1.0 - 0.75 * smoothstep(1300.0, 1800.0, x))')
P7 = 'scripts/patch_android7.py'
sub(P7, '(400.0, 0.0), (0.0, -400.0), (-400.0, 0.0)', '(1600.0, 0.0), (0.0, -2400.0), (-3200.0, 0.0), (2400.0, 1600.0), (-1600.0, -2400.0), (4000.0, -800.0), (-2400.0, 3200.0), (800.0, 4800.0), (-4800.0, -1600.0), (6400.0, 2400.0), (0.0, 8000.0)')
sub(P7, '[(f32, f32); 4]', '[(f32, f32); 12]')
sub(P7, 'dx.hypot(dz) * 14.0', 'dx.hypot(dz) * 4.0')
sub(P7, ', 6.0, crate::world::dest().1]', ', self.terrain.height_at(crate::world::dest().0, crate::world::dest().1) + 6.0, crate::world::dest().1]')
p = Path(P7)
p.write_text(p.read_text().replace('% 4', '% 12').replace('AtomicUsize::new(0)', 'AtomicUsize::new(1)').replace('DEST.fetch_add(1,', 'DEST.fetch_add(5,'))
sub('core/src/stream.rs', 'let density = if tx > 1500.0 { 0.04 } else if tz < -1500.0 { 0.35 } else { 0.65 };', 'let density = crate::terrain::map_forest(tx, tz).unwrap_or(0.65);')
