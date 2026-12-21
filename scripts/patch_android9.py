import pathlib, re

sr = pathlib.Path('android/src/com/cbs/game/SceneRenderer.java')
s = sr.read_text()

if 'volatile boolean freeCam' not in s:
    s = s.replace('    public volatile int camMode = 0;',
                  '    public volatile int camMode = 0;\n    public volatile boolean freeCam = false;', 1)
    print('patch9 field added')

if 'public volatile float camPitch' not in s:
    s = s.replace('    public volatile boolean freeCam = false;',
                  '    public volatile boolean freeCam = false;\n    public volatile float camPitch = 0.0f;', 1)
    print('patch9 camPitch added')

s = s.replace('        if (camMode == 4) {', '        if (camMode == 4 || freeCam) {', 1)
s = s.replace('if (camMode != 4) Native.step(', 'if (camMode != 4 && !freeCam) Native.step(', 1)

# подстраховка: если блока свободной камеры нет вовсе — добавить перед camMode == 2
if 'freeX' not in s:
    s = s.replace('    private int lastMode = -1;',
                  '    private int lastMode = -1;\n    private float freeX = 0f, freeY = 0f, freeZ = 0f;\n    private boolean freeInit = false;', 1)
    free = '''        if (camMode == 4 || freeCam) {
            if (!freeInit) { freeX = camX; freeY = camY; freeZ = camZ; freeInit = true; }
            float pit = Math.max(-1.3f, Math.min(1.3f, camPitch));
            float cp2 = (float) Math.cos(pit), sp2 = (float) Math.sin(pit);
            float ffx = (float) Math.sin(camYaw) * cp2, ffy = -sp2, ffz = (float) Math.cos(camYaw) * cp2;
            float spd = (surface.gas ? 16f : 0f) - (surface.brake ? 16f : 0f);
            float strf = (surface.left ? 1f : 0f) - (surface.right ? 1f : 0f);
            float hx = (float) Math.sin(camYaw), hz = (float) Math.cos(camYaw);
            freeX += (ffx * spd - hz * strf * 12f) * dt;
            freeY += (ffy * spd) * dt;
            freeZ += (ffz * spd + hx * strf * 12f) * dt;
            eyeX = freeX; eyeY = freeY; eyeZ = freeZ;
            tx = freeX + ffx * 10f; ty = freeY + ffy * 10f; tz = freeZ + ffz * 10f;
            snap = true;
        } else if (camMode == 2) {'''
    s = s.replace('        } else if (camMode == 2) {', free, 1)
    print('patch9 free block added')

sr.write_text(s)
print('patch9 done')
