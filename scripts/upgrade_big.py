from upgrade_java import J, R, M

def edit(name, pairs):
    p = J / name
    s = p.read_text()
    for old, new in pairs:
        assert old in s, old
        s = s.replace(old, new)
    p.write_text(s)

edit(R, (
    ('0.2f, 420.0f', '0.3f, 900.0f'),
    ('(d-90.0)/190.0', '(d-150.0)/600.0'),
    ('(d-110.0)/200.0', '(d-150.0)/600.0'),
    ('new float[1 + 200 * 3]', 'new float[1 + 600 * 3]'),
    ('if(p.y>-3.0&&p.y<90.0) d=min(d,abs(p.x)); if(abs(p.x)<70.0)', 'if(abs(p.y)<480.0) d=min(d,abs(p.x)); if(abs(p.x)<480.0)'),
    ('p.y>-3.0&&p.y<84.0)?p.y', 'abs(p.y)<480.0)?p.y'),
    ('abs(p.x)<64.0)?p.x', 'abs(p.x)<480.0)?p.x'),
    ('if (z > -3f && z < 90f) d', 'if (Math.abs(z) < 480f) d'),
    ('if (Math.abs(x) < 70f) d', 'if (Math.abs(x) < 480f) d'),
    ('editTimer > 0.12f', 'editTimer > 0.3f'),
    ('px + fx * 8f, pz + fz * 8f', 'px + fx * 13f, pz + fz * 13f'),
    ('dz * dz) / 6f;', 'dz * dz) / 9f;'),
    # triangles grouped into 10 x 10 chunks so off-screen ones are skipped
    ('for (int ix = 0; ix < nx - 1; ix++) {\n            for (int iz = 0; iz < nz - 1; iz++) {\n                int a = ix * nz + iz, b',
     'for (int q = 0; q < 100; q++) for (int ix = q / 10 * 25; ix < q / 10 * 25 + 25; ix++) {\n            for (int iz = q % 10 * 25; iz < q % 10 * 25 + 25; iz++) {\n                int a = ix * nz + iz, b'),
    ('terrain.draw();', 'drawTerrain();'),
    ('private void rebuildGround() {', '''private void drawTerrain() {
        GLES30.glBindVertexArray(terrain.vao);
        float[] c = new float[4], p = new float[4];
        float size = 25 * tcell;
        for (int q = 0; q < 100; q++) {
            float x0 = tox + q / 10 * size, z0 = toz + q % 10 * size;
            int outside = 63;
            for (int k = 0; k < 8 && outside != 0; k++) {
                p[0] = x0 + (k & 1) * size;
                p[1] = (k & 2) == 0 ? -4f : 40f;
                p[2] = z0 + (k >> 2) * size;
                p[3] = 1f;
                Matrix.multiplyMV(c, 0, projView, 0, p, 0);
                outside &= (c[0] < -c[3] ? 1 : 0) | (c[0] > c[3] ? 2 : 0) | (c[1] < -c[3] ? 4 : 0)
                        | (c[1] > c[3] ? 8 : 0) | (c[2] < -c[3] ? 16 : 0) | (c[2] > c[3] ? 32 : 0);
            }
            if (outside == 0) GLES30.glDrawElements(GLES30.GL_TRIANGLES, 3750, GLES30.GL_UNSIGNED_INT, q * 3750 * 4);
        }
        GLES30.glBindVertexArray(0);
    }

    private void rebuildGround() {'''),
))

edit(M, (('78, 44, 6', '66, 44, 6'), ('tlp.rightMargin = dp(150);', 'tlp.rightMargin = dp(162);')))

# 4x anti-aliasing, with a fallback without it
edit('GameSurface.java', (('setRenderer(renderer);', '''setEGLConfigChooser(new android.opengl.GLSurfaceView.EGLConfigChooser() {
            public javax.microedition.khronos.egl.EGLConfig chooseConfig(javax.microedition.khronos.egl.EGL10 egl, javax.microedition.khronos.egl.EGLDisplay d) {
                int[] n = new int[1];
                javax.microedition.khronos.egl.EGLConfig[] c = new javax.microedition.khronos.egl.EGLConfig[1];
                for (int samples = 4; samples >= 0; samples -= 4) {
                    int[] a = {0x3024, 8, 0x3023, 8, 0x3022, 8, 0x3025, 24, 0x3040, 0x40, 0x3032, samples > 0 ? 1 : 0, 0x3031, samples, 0x3038};
                    if (egl.eglChooseConfig(d, a, c, 1, n) && n[0] > 0) break;
                }
                return c[0];
            }
        });
        setRenderer(renderer);'''),))
