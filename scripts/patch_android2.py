# world streaming, far delivery points, own world generation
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

# tall ridged mountains and winding rivers
W = 'core/src/world_map.rs'
sub(W, 'smoothstep(0.54, 0.72, n(1600.0, 21.0))', 'smoothstep(0.49, 0.66, n(1500.0, 21.0))')
sub(W, 'range * ridge * ridge * ridge * 120.0', 'range * ridge * ridge * (150.0 + 110.0 * n(140.0, 2.0))')
sub(W, 'h = (h * (1.0 - lake) - 3.0 * lake).max(-3.0);', 'h = (h * (1.0 - lake) - 3.0 * lake).max(-3.0);\n    let river = smoothstep(0.030, 0.010, (n(900.0, 61.0) - 0.5).abs()) * smoothstep(220.0, 420.0, x.hypot(z));\n    h = h * (1.0 - river) - 3.0 * river;')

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
