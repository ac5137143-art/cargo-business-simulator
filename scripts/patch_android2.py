# world streaming: the 1 km ground patch follows the truck (replaces the unused map rocks/credit patch)
from pathlib import Path

def sub(path, old, new):
    p = Path(path)
    s = p.read_text()
    assert old in s, old
    p.write_text(s.replace(old, new, 1))

j = Path('core/src/jni.rs')
j.write_text(j.read_text() + '\ninclude!("stream.rs");\n')

P8 = 'scripts/patch_android8.py'
sub(P8, 'fn raw_height(x: f32', 'pub fn raw_height(x: f32')
sub(P8, 'let mut d = ring_sd(x, z).abs();', 'let mut d = ring_sd(x, z).abs();\n    d = d.min((x - (x / 800.0).round() * 800.0).abs()).min((z - (z / 800.0).round() * 800.0).abs());')
sub(P8, 'ring_sd(x, z)) * peak', 'ring_sd(x, z)) * peak * (1.0 - 0.75 * smoothstep(1300.0, 1800.0, x))')
P7 = 'scripts/patch_android7.py'
sub(P7, '(400.0, 0.0), (0.0, -400.0), (-400.0, 0.0)', '(1600.0, 0.0), (0.0, -2400.0), (-3200.0, 0.0)')
sub(P7, 'dx.hypot(dz) * 14.0', 'dx.hypot(dz) * 4.0')
