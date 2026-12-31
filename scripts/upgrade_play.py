from upgrade_java import J, R, M
from upgrade_big import edit

def cut(name, start, end, new):
    p = J / name
    s = p.read_text()
    i = s.index(start)
    p.write_text(s[:i] + new + s[s.index(end, i) + len(end):])

# the stream call runs every frame now
edit(R, (
    ('if (Math.abs(actX - (tox + 500f)) > 230f || Math.abs(actZ - (toz + 500f)) > 230f) streamTo(actX, actZ);', 'streamTo(actX, actZ);'),
    ('if (detail == null || Math.abs(cx - detailX) > 12f || Math.abs(cz - detailZ) > 12f) {', 'if (detail == null || (System.currentTimeMillis() - detailAt > 2000 && (Math.abs(cx - detailX) > 12f || Math.abs(cz - detailZ) > 12f))) {\n            detailAt = System.currentTimeMillis();'),
    ('private MeshCol detail;', 'private MeshCol detail, town;\n    private long detailAt;\n    private Thread roadJob;\n    private byte[] roadData;\n    private float jobX, jobZ;'),
    ('Math.min(600, (int) vegBuf[0])', 'Math.min(250, (int) vegBuf[0])'),
    ('"uOrigin"), tox, toz);', '"uOrigin"), roadOx, roadOz);'),
    ('water.draw();', 'water.draw();\n        if (town != null) town.draw();'),
))

# road texture is computed off the render thread; towns with houses at every delivery point
cut(R, 'private void updateRoads() {', 'water = new MeshCol(Arrays.copyOf(b.f, b.fn), Arrays.copyOf(b.ix, b.in));\n    }', '''private void updateRoads() {
        if (!GLES30.glIsTexture(roadTex)) {
            int[] id = new int[1];
            GLES30.glGenTextures(1, id, 0);
            roadTex = id[0];
            roadOx = 1e9f;
            water = null;
            town = null;
            roadJob = null;
        }
        if (roadJob == null && (roadOx != tox || roadOz != toz)) {
            final float ox = tox, oz = toz;
            final byte[] data = new byte[512 * 512 * 4];
            jobX = ox;
            jobZ = oz;
            roadData = data;
            roadJob = new Thread(new Runnable() {
                @Override public void run() { Native.roadMap(ox, oz, data); }
            });
            roadJob.start();
            if (roadOx > 1e8f) {
                try { roadJob.join(); } catch (InterruptedException e) { return; }
            }
        }
        if (roadJob == null || roadJob.isAlive()) return;
        roadJob = null;
        roadOx = jobX;
        roadOz = jobZ;
        java.nio.ByteBuffer px = java.nio.ByteBuffer.allocateDirect(roadData.length);
        px.put(roadData);
        px.position(0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, roadTex);
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 512, 512, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, px);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
        if (water != null) freeMesh(water.vao);
        if (town != null) freeMesh(town.vao);
        town = null;
        Buf b = new Buf();
        float x0 = roadOx, z0 = roadOz, x1 = roadOx + 1000f, z1 = roadOz + 1000f;
        tri(b, x0, -1.1f, z0, x1, -1.1f, z0, x1, -1.1f, z1, 0.07f, 0.27f, 0.42f, 1f);
        tri(b, x0, -1.1f, z0, x1, -1.1f, z1, x0, -1.1f, z1, 0.07f, 0.27f, 0.42f, 1f);
        water = new MeshCol(Arrays.copyOf(b.f, b.fn), Arrays.copyOf(b.ix, b.in));
        Buf t = new Buf();
        for (float[] q : Extras.PLACES) {
            if (Math.abs(q[0] - x0 - 500f) > 500f || Math.abs(q[1] - z0 - 500f) > 500f) continue;
            for (int k = 0; k < 14; k++) {
                float x = q[0] + (k % 7 - 3) * 17f, z = q[1] + (k < 7 ? 26f : -26f);
                if (Native.netDist(x, z) < 12f) continue;
                float y = heightAt(x, z) - 0.6f, w = 4f + k % 3, h = 4f + (k * 7) % 6;
                float[][] c = {{x - w, z - 4f}, {x + w, z - 4f}, {x + w, z + 4f}, {x - w, z + 4f}};
                for (int s = 0; s < 4; s++) {
                    float[] a = c[s], n = c[(s + 1) % 4];
                    float g = 0.72f + 0.09f * s, tone = k % 2 == 0 ? 0.85f : 0.6f;
                    tri(t, a[0], y, a[1], n[0], y, n[1], n[0], y + h, n[1], g, g * tone, g * 0.6f, 1f);
                    tri(t, a[0], y, a[1], n[0], y + h, n[1], a[0], y + h, a[1], g, g * tone, g * 0.6f, 1f);
                    tri(t, a[0], y + h, a[1], n[0], y + h, n[1], x, y + h + 2.8f, z, g * 0.7f, g * 0.2f, g * 0.14f, 1f);
                }
            }
        }
        if (t.in > 0) town = new MeshCol(Arrays.copyOf(t.f, t.fn), Arrays.copyOf(t.ix, t.in));
    }''')

edit('Extras.java', (
    ('root.addView(new Cabin(a, surface), 1, new FrameLayout.LayoutParams(-1, -1));', ''),
    ('private static final float[][] PLACES', 'static final float[][] PLACES'),
))

# bike sticks to the ground instead of being thrown by bumps; it is expensive now
cut('Bike.java', 'fall -= 9.81f * dt;', 'y = next;', '''if (y - ground < 1.5f) {
            y += (ground - y) * Math.min(1f, 22f * dt);
            y = Math.max(y, ground - 0.12f);
            fall = 0f;
        } else {
            fall -= 22f * dt;
            y = Math.max(ground, y + fall * dt);
        }
        pitch += ((float) Math.atan(ahead - ground) - pitch) * Math.min(1f, 8f * dt);''')
edit('Bike.java', (('PRICE = 3000;', 'PRICE = 50000;'),))
