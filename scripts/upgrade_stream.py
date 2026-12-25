from upgrade_java import J, R, M
from upgrade_big import edit

edit('Native.java', (('public static native void truckPose(float[] out);', 'public static native void truckPose(float[] out);\n    public static native void stream(float x, float z, float[] out);'),))

edit('GameSurface.java', (('public volatile int dig, slot;', 'public volatile int dig, slot, quality = 1;'),))

edit(R, (
    ('if (surface.dig != 0) {', 'if (Math.abs(pose[0] - (tox + 500f)) > 230f || Math.abs(pose[2] - (toz + 500f)) > 230f) streamTo(pose[0], pose[2]);\n        if (surface.dig != 0) {'),
    ('private void drawTerrain() {', '''private void streamTo(float x, float z) {
        float[] o = {tox, toz};
        Native.stream(x, z, o);
        if (o[0] == tox && o[1] == toz) return;
        tox = o[0];
        toz = o[1];
        Native.terrainHeights(heights);
        rebuildGround();
        Native.vegInfo(vegBuf);
        refreshScenery();
        loadTerrain();
    }

    private void drawTerrain() {'''),
    ('"terrain2_"', '(tox == -500f && toz == -500f ? "terrain2_" : "terrain3_" + (int) tox + "_" + (int) toz + "_")'),
    # big regions: desert east, autumn west, snow south
    ('g*=0.72+0.35*b+0.21*c;', 'g*=0.72+0.35*b+0.21*c; g=mix(g,vec3(0.78,0.62,0.36)*(0.8+0.3*b),smoothstep(1300.0,1800.0,p.x)); g=mix(g,vec3(0.62,0.36,0.10)*(0.7+0.6*b),smoothstep(1300.0,1800.0,-p.x)); g=mix(g,vec3(0.90,0.93,0.97)*(0.85+0.2*b),smoothstep(1300.0,1800.0,-p.y));'),
    # highways every 800 m
    ('float d=abs(length(max(q,0.0))+min(max(q.x,q.y),0.0)-30.0);', 'float d=abs(length(max(q,0.0))+min(max(q.x,q.y),0.0)-30.0); vec2 gr=abs(p-floor(p/800.0+0.5)*800.0); d=min(d,min(gr.x,gr.y));'),
    ('abs(p.x)<5.0&&abs(p.y)<480.0', 'abs(p.x-floor(p.x/800.0+0.5)*800.0)<5.0'),
    ('abs(p.y)<5.0&&abs(p.x)<480.0', 'abs(p.y-floor(p.y/800.0+0.5)*800.0)<5.0'),
    ('if (Math.abs(x) < 480f) d = Math.min(d, Math.abs(z));', 'if (Math.abs(x) < 480f) d = Math.min(d, Math.abs(z));\n        d = Math.min(d, Math.min(Math.abs(x - Math.round(x / 800f) * 800f), Math.abs(z - Math.round(z / 800f) * 800f)));'),
    # graphics levels
    ('0.3f, 900.0f', '0.3f, 350f + surface.quality * 183f'),
    ('GLES30.glUniform1f(ug, 0f); veg.draw();', 'GLES30.glUniform1f(ug, 0f); if (surface.quality > 0) veg.draw();'),
))

edit(M, (
    ('String[] names = new String[5];', 'String[] names = new String[9];\n        String[] levels = {"низкая", "средняя", "высокая", "ультра"};\n        for (int i = 5; i < 9; i++) names[i] = "Графика: " + levels[i - 5] + (surface.quality == i - 5 ? " (сейчас)" : "");'),
    ('i < names.length', 'i < 5'),
    ('if (i == cur) return;', 'if (i >= 5) { prefs.edit().putInt("quality", i - 5).apply(); applyQuality(i - 5); return; }\n                if (i == cur) return;'),
    ('"Слоты сохранения"', '"Слоты и графика"'),
    ('"СЛОТЫ"', '"ОПЦИИ"'),
    ('surface.slot = prefs.getInt("slot", 0);', 'surface.slot = prefs.getInt("slot", 0);\n        applyQuality(prefs.getInt("quality", 1));'),
    ('private void showSlots() {', '''private void applyQuality(final int q) {
        surface.quality = q;
        surface.postDelayed(new Runnable() {
            @Override public void run() {
                float k = 0.6f + 0.1334f * q;
                if (surface.getWidth() > 0) surface.getHolder().setFixedSize(Math.round(surface.getWidth() * Math.min(1f, k)), Math.round(surface.getHeight() * Math.min(1f, k)));
            }
        }, 300);
    }

    private void showSlots() {'''),
))
