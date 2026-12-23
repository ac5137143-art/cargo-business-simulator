from pathlib import Path
root = Path(__file__).resolve().parent.parent

def sub(rel, old, new):
    p = root / rel
    s = p.read_text()
    assert old in s, old
    p.write_text(s.replace(old, new))

# карта строится кодом: старые файлы карты из APK убираем
sub('scripts/build_apk.sh', '"$BT/aapt2" link', 'rm -f "$OUT"/stage/assets/map*\n"$BT/aapt2" link')

# ровно 3 груза
W = 'core/src/world.rs'
sub(W, 'Vector3<f32>, f32); 4]', 'Vector3<f32>, f32); 3]')
sub(W, '(CargoKind::Construction, vector![1.0, 0.5, 0.6], 180.0),', '')
sub(W, '[-7.5f32, -5.0, -2.5, 0.0]', '[-7.5f32, -5.0, -2.5]')

# в радиусе 14 м от базы груз не повреждается
sub(W, 'c.damage = (c.damage + dmg).clamp(0.0, 1.0);', 'let p = *self.bodies[c.body].translation(); if p.x * p.x + p.z * p.z > 196.0 { c.damage = (c.damage + dmg).clamp(0.0, 1.0); }')

# свет, насыщенность, листва
R = 'android/src/com/cbs/game/SceneRenderer.java'
for col in ('uColor', 'vCol'):
    sub(R, col + '*(0.35+0.62*diff)+' + col + '*0.12*sky;', col + '*(vec3(0.75,0.66,0.52)*diff+mix(vec3(0.30,0.26,0.22),vec3(0.44,0.52,0.66),n.y*0.5+0.5)); c=mix(vec3(dot(c,vec3(0.33))),c,1.2);')
sub(R, 't.a<0.5) discard', 't.a<0.22) discard')
