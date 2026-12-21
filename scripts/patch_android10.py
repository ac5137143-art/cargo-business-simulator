import pathlib

sr = pathlib.Path('android/src/com/cbs/game/SceneRenderer.java')
s = sr.read_text()

if 'volatile boolean freeCam' not in s:
    s = s.replace('    public volatile int camMode = 0;',
                  '    public volatile int camMode = 0;\n    public volatile boolean freeCam = false;', 1)
if 'volatile float camPitch' not in s:
    s = s.replace('    public volatile boolean freeCam = false;',
                  '    public volatile boolean freeCam = false;\n    public volatile float camPitch = 0.0f;', 1)
if 'private float freeX' not in s:
    s = s.replace('    private int lastMode = -1;',
                  '    private int lastMode = -1;\n    private float freeX = 0f, freeY = 0f, freeZ = 0f;\n    private boolean freeInit = false;', 1)

if 'if (camMode == 4) {' in s:
    s = s.replace('if (camMode == 4) {', 'if (freeCam || camMode == 4) {', 1)
    print('patch10 linked freeCam to mode 4')

if 'if (camMode != 4) Native.step' in s:
    s = s.replace('if (camMode != 4) Native.step', 'if (!freeCam && camMode != 4) Native.step', 1)
    print('patch10 step guard')

if 'if (camMode == 4 || freeCam) {' not in s and 'if (freeCam || camMode == 4) {' not in s:
    anchor = '''        float eyeX, eyeY, eyeZ, tx, ty, tz;
        boolean snap = false;
        if (camMode == 2) {'''
    block = '''        float eyeX, eyeY, eyeZ, tx, ty, tz;
        boolean snap = false;
        if (freeCam) {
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
    if anchor in s:
        s = s.replace(anchor, block, 1)
        print('patch10 block inserted')
    else:
        print('patch10 anchor MISSING (block already there?)')

sr.write_text(s)

ma = pathlib.Path('android/src/com/cbs/game/MainActivity.java')
m = ma.read_text()
if 'СВОБОД' not in m:
    m = m.replace('        actionButton(col, "КАМЕРА", -1);',
                  '        actionButton(col, "СВОБОД.КАМ.", -3);\n        actionButton(col, "КАМЕРА", -1);', 1)
    m = m.replace('                if (action == -1) { if (surface != null) surface.renderer.cycleCamera(); }',
                  '''                if (action == -3) {
                    if (surface != null) { surface.renderer.freeCam = !surface.renderer.freeCam; surface.clearInput(); }
                } else if (action == -1) { if (surface != null) surface.renderer.cycleCamera(); }''', 1)
    ma.write_text(m)
    print('patch10 button ok')
