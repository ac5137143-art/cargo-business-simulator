import pathlib

sr = pathlib.Path('android/src/com/cbs/game/SceneRenderer.java')
s = sr.read_text()
old_rock = '''            float y = heightAt(x, z);
            float R = 0.5f + rnd01() * 1.1f;
            float gr = 0.38f + rnd01() * 0.14f;
            float[] cb = {gr * 0.9f, gr * 0.88f, gr * 0.82f};
            float[] ct = {gr, gr * 0.97f, gr * 0.9f};
            addPart(b, gSph, x, y + R * 0.35f, z, R * 2.2f, R * 1.1f, R * 1.8f, rnd01() * 6.28f, cb, ct);
            rocks++;'''
new_rock = '''            float y = heightAt(x, z);
            float R = 0.4f + rnd01() * 0.6f;
            float gr = 0.36f + rnd01() * 0.12f;
            float rw = rnd01() * 0.08f;
            float[] cb = {gr * 0.82f, gr * 0.80f + rw, gr * 0.74f};
            float[] ct = {gr * 1.05f + rw, gr * 1.03f, gr * 0.95f + rw};
            float ry = rnd01() * 6.28f;
            addPart(b, gSph, x, y + R * 0.32f, z, R * 2.2f, R * 1.05f, R * 1.7f, ry, cb, ct);
            addPart(b, gSph, x + R * 0.7f, y + R * 0.22f, z + rnd(-0.4f, 0.4f), R * 1.3f, R * 0.7f, R * 1.1f, ry + 1.1f, cb, ct);
            addPart(b, gSph, x - R * 0.55f, y + R * 0.2f, z + rnd(-0.5f, 0.5f), R * 1.1f, R * 0.65f, R * 1.0f, ry + 2.3f, cb, ct);
            rocks++;'''
if 'float rw = rnd01()' not in s and old_rock in s:
    s = s.replace(old_rock, new_rock, 1)
    sr.write_text(s)
    print('rocks patched')

ma = pathlib.Path('android/src/com/cbs/game/MainActivity.java')
m = ma.read_text()
if 'Dirt Road Through Forest' not in m:
    anchor = '        panel.addView(title);\n'
    credit = anchor + '''        TextView credit = new TextView(this);
        credit.setText("Dirt Road Through Forest | Author: 99.Miles | License: CC BY 4.0\\nhttps://sketchfab.com/3d-models/update-dirt-road-through-forest-c4676cdf7715484382400ff63faffd45\\nhttps://creativecommons.org/licenses/by/4.0/");
        credit.setTextColor(0xFF9AA4B2);
        credit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8);
        credit.setGravity(Gravity.CENTER);
        credit.setPadding(0, 0, 0, dp(6));
        panel.addView(credit);
'''
    m = m.replace(anchor, credit, 1)
    ma.write_text(m)
    print('credit patched')
