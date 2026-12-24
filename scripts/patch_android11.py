from pathlib import Path
root = Path(__file__).resolve().parent.parent

def sub(rel, old, new):
    p = root / rel
    s = p.read_text()
    assert old in s, old
    p.write_text(s.replace(old, new))

# procedural map + GLB models
sub('scripts/build_apk.sh', '"$BT/aapt2" link', 'rm -f "$OUT"/stage/assets/map*\npython3 scripts/glb2cbt.py "$OUT/stage/assets"\n"$BT/aapt2" link')

# 3 cargo items, no damage near the base
W = 'core/src/world.rs'
sub(W, 'Vector3<f32>, f32); 4]', 'Vector3<f32>, f32); 3]')
sub(W, '(CargoKind::Construction, vector![1.0, 0.5, 0.6], 180.0),', '')
sub(W, '[-7.5f32, -5.0, -2.5, 0.0]', '[-7.5f32, -5.0, -2.5]')
sub(W, 'c.damage = (c.damage + dmg).clamp(0.0, 1.0);', 'let p = *self.bodies[c.body].translation(); if p.x * p.x + p.z * p.z > 196.0 { c.damage = (c.damage + dmg).clamp(0.0, 1.0); }')

# lighting and leaves
R = 'android/src/com/cbs/game/SceneRenderer.java'
for col in ('uColor', 'vCol'):
    sub(R, col + '*(0.35+0.62*diff)+' + col + '*0.12*sky;', col + '*(vec3(0.75,0.66,0.52)*diff+mix(vec3(0.30,0.26,0.22),vec3(0.44,0.52,0.66),n.y*0.5+0.5)); c=mix(vec3(dot(c,vec3(0.33))),c,1.2);')
sub(R, 't.a<0.5) discard', 't.a<0.22) discard')

# cargo models instead of boxes
sub(R, 'truckBody, truckWheel;', 'truckBody, truckWheel, sofa, washer;')
sub(R, 'truckOk = true;', 'truckOk = true;\n            try { sofa = loadCbt(am, "cargo_furniture.cbt"); washer = loadCbt(am, "cargo_appliance.cbt"); } catch (Throwable t) {}')
anchor = 'GLES30.glUniform3f(uColor, objBuf[o + 10]'
sub(R, anchor, '''float cw = objBuf[o + 7], ch = objBuf[o + 8], cl = objBuf[o + 9];
            MeshCol cm = Math.abs(cw - 0.8f) < 0.01f && Math.abs(ch - 0.8f) < 0.01f && Math.abs(cl - 1.2f) < 0.01f ? sofa
                    : Math.abs(cw - 0.75f) < 0.01f && Math.abs(ch - 0.85f) < 0.01f && Math.abs(cl - 0.75f) < 0.01f ? washer : null;
            if (cm != null) {
                buildModel(objBuf[o], objBuf[o + 1], objBuf[o + 2], objBuf[o + 3], objBuf[o + 4], objBuf[o + 5], objBuf[o + 6], 1f, 1f, 1f, model);
                GLES30.glUseProgram(prog2);
                GLES30.glUniformMatrix4fv(u2Model, 1, false, model, 0);
                cm.draw();
                GLES30.glUseProgram(prog);
                continue;
            }
            ''' + anchor)

# new truck has a wider wheel track
if (root / 'cargo-business-simulator-assets.zip').exists() or (root / 'android/assets/models/truck.glb').exists():
    sub(R, '0.6192f', '0.82f')
