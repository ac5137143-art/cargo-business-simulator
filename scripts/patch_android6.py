import pathlib

sr = pathlib.Path('android/src/com/cbs/game/SceneRenderer.java')
s = sr.read_text()

if 'freeCam' not in s:
    s = s.replace('    public volatile int camMode = 0;',
                  '    public volatile int camMode = 0;\n    public volatile boolean freeCam = false;\n    public volatile float camPitch = -0.12f;', 1)
    s = s.replace('        float eyeX, eyeY, eyeZ, tx, ty, tz;\n        boolean snap = false;\n        if (camMode == 2) {',
                  '''        float eyeX, eyeY, eyeZ, tx, ty, tz;
        boolean snap = false;
        boolean freeHandled = false;
        if (freeCam) {
            float cyw = (float) Math.cos(camYaw), syw = (float) Math.sin(camYaw);
            float cp = (float) Math.cos(camPitch), spp = (float) Math.sin(camPitch);
            float fwdX = cyw * cp, fwdY = spp, fwdZ = syw * cp;
            float rgtX = -syw, rgtZ = cyw;
            float spd = (surface.brake ? 4.0f : 16.0f) * dt;
            float mx = 0f, my = 0f, mz = 0f;
            if (surface.gas) { mx += fwdX; my += fwdY; mz += fwdZ; }
            if (surface.reverse) { mx -= fwdX; my -= fwdY; mz -= fwdZ; }
            if (surface.left) { mx -= rgtX; mz -= rgtZ; }
            if (surface.right) { mx += rgtX; mz += rgtZ; }
            camX += mx * spd; camY += my * spd; camZ += mz * spd;
            tx = camX + fwdX * 12f; ty = camY + fwdY * 12f; tz = camZ + fwdZ * 12f;
            freeHandled = true;
        } else if (camMode == 2) {''', 1)
    s = s.replace('''        float k = 1.0f - (float) Math.exp(-6.0f * dt);
        camX += (eyeX - camX) * k;
        camY += (eyeY - camY) * k;
        camZ += (eyeZ - camZ) * k;''',
                  '''        if (!freeHandled) {
            float k = 1.0f - (float) Math.exp(-6.0f * dt);
            camX += (eyeX - camX) * k;
            camY += (eyeY - camY) * k;
            camZ += (eyeZ - camZ) * k;
        }''', 1)
    s = s.replace('            float throttle = surface.gas ? 1.0f : (surface.reverse ? -1.0f : 0.0f);',
                  '            float throttle = surface.freeCam ? 0.0f : (surface.gas ? 1.0f : (surface.reverse ? -1.0f : 0.0f));', 1)
    sr.write_text(s)
    print('renderer free camera ok')

gs = pathlib.Path('android/src/com/cbs/game/GameSurface.java')
g = gs.read_text()
if 'lastY' not in g:
    g = g.replace('    private float lastX = 0.0f;', '    private float lastX = 0.0f;\n    private float lastY = 0.0f;', 1)
    g = g.replace('''            lastX = e.getX();
            return true;''', '''            lastX = e.getX();
            lastY = e.getY();
            return true;''', 1)
    g = g.replace('''            float dx = e.getX() - lastX;
            lastX = e.getX();
            renderer.camYaw += dx * 0.006f;''', '''            float dx = e.getX() - lastX;
            float dy = e.getY() - lastY;
            lastX = e.getX();
            lastY = e.getY();
            if (renderer.freeCam) {
                renderer.camYaw += dx * 0.006f;
                renderer.camPitch = (float) Math.max(-1.45, Math.min(1.45, renderer.camPitch - dy * 0.005f));
            } else {
                renderer.camYaw += dx * 0.006f;
            }''', 1)
    gs.write_text(g)
    print('surface look ok')

ma = pathlib.Path('android/src/com/cbs/game/MainActivity.java')
m = ma.read_text()
if 'СВОБОД' not in m:
    m = m.replace('        actionButton(col, "КАМЕРА", -1);',
                  '        actionButton(col, "СВОБОД.КАМ.", -3);\n        actionButton(col, "КАМЕРА", -1);', 1)
    m = m.replace('                if (action == -1) { if (surface != null) surface.renderer.cycleCamera(); }',
                  '''                if (action == -3) {
                    if (surface != null) {
                        surface.renderer.freeCam = !surface.renderer.freeCam;
                        if (surface.renderer.freeCam) surface.clearInput();
                    }
                } else if (action == -1) { if (surface != null) surface.renderer.cycleCamera(); }''', 1)
    ma.write_text(m)
    print('menu button ok')
