from pathlib import Path

def sub(path, old, new):
    p = Path(path)
    s = p.read_text()
    assert old in s, old
    p.write_text(s.replace(old, new, 1))

# forklift
jni = Path('core/src/jni.rs')
jni.write_text(jni.read_text() + '\ninclude!("forklift.rs");\n')
sub(jni, 'Some(w) => w.fill_objects(&mut buf)', 'Some(w) => { let n = w.fill_objects(&mut buf); fork::draw(&mut buf, n) }')

# road network: level the ground under it, taller mountains
T = 'core/src/terrain.rs'
sub(T, 'ridge.powi(3) * peak;', 'ridge.powi(3) * peak * 1.4;')
sub(T, '    let ph = pad_height();', '''    let main = if z > -3.0 && z < 92.0 { x.abs() } else { 1000.0 };
    let side = if x.abs() < 80.0 { (z - 7.0 * (x * 0.06).sin()).abs() } else { 1000.0 };
    let a = (z - 10.0).atan2(x);
    let ring = ((x * x + (z - 10.0) * (z - 10.0)).sqrt() - 78.0 - 9.0 * (3.0 * a).sin()).abs();
    let k = 1.0 - smoothstep(5.0, 13.0, main.min(side).min(ring));
    h = h * (1.0 - k) + outside * big.max(-2.0) * k;

    let ph = pad_height();''')

# old box road (terrain showed through it)
r = Path('core/src/render.rs')
r.write_text(''.join(l for l in r.read_text().splitlines(True) if 'vector![7.5, 0.05, 78.0]' not in l))
