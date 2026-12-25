from upgrade_java import sub, J, R, M

sub('GameSurface.java', 'public volatile boolean fork, up, down, grab;', 'public volatile boolean fork, up, down, grab;\n    public volatile int dig, slot;\n    public volatile float slotMoney = -1f;')

# renderer: ground editing and per-slot saves
p = J / R
s = p.read_text()
assert '        rebuildForest();' in s
p.write_text(s.replace('        rebuildForest();', '        loadTerrain();\n        rebuildForest();'))
sub(R, 'Native.setMoney(savedMoney);', 'Native.setMoney(surface.getContext().getSharedPreferences("cbs", 0).getFloat("money" + (surface.slot == 0 ? "" : "" + surface.slot), 0f));')
sub(R, 'float money = h[4];', 'float money = surface.slotMoney >= 0f ? surface.slotMoney : h[4];\n        surface.slotMoney = -1f;')
sub(R, 'fz = forkPose[4]; }', '''fz = forkPose[4]; }
        if (surface.dig != 0) {
            editTimer += dt;
            if (editTimer > 0.12f) { editTimer = 0f; editTerrain(px + fx * 8f, pz + fz * 8f, surface.dig); }
        } else if (editDirty) { editDirty = false; refreshScenery(); saveTerrain(); }''')
sub(R, 'private void rebuildWorld() {', '''private float editTimer;
    private boolean editDirty;

    private static void freeMesh(int vao) {
        int[] b = new int[2];
        GLES30.glBindVertexArray(vao);
        GLES30.glGetVertexAttribiv(0, GLES30.GL_VERTEX_ATTRIB_ARRAY_BUFFER_BINDING, b, 0);
        GLES30.glGetIntegerv(GLES30.GL_ELEMENT_ARRAY_BUFFER_BINDING, b, 1);
        GLES30.glBindVertexArray(0);
        GLES30.glDeleteBuffers(2, b, 0);
        GLES30.glDeleteVertexArrays(1, new int[] {vao}, 0);
    }

    private void rebuildGround() {
        freeMesh(terrain.vao);
        terrain = buildTerrainCol();
    }

    private void refreshScenery() {
        freeMesh(veg.vao);
        veg = buildVegetation();
        if (forest != null) freeMesh(forest.vao);
        forest = null;
        rebuildForest();
    }

    private void editTerrain(float cx, float cz, int mode) {
        float target = heightAt(cx, cz);
        for (int i = 0; i < heights.length; i++) {
            float dx = tox + (i / tnz) * tcell - cx, dz = toz + (i % tnz) * tcell - cz;
            float k = 1f - (float) Math.sqrt(dx * dx + dz * dz) / 6f;
            if (k <= 0f) continue;
            float h = mode == 1 ? heights[i] + 0.3f * k : mode == 2 ? heights[i] - 0.3f * k
                    : heights[i] + (target - heights[i]) * Math.min(1f, 2f * k) * 0.35f;
            heights[i] = Math.max(-3f, Math.min(35f, h));
        }
        Native.setMapHeights(heights);
        rebuildGround();
        editDirty = true;
    }

    private java.io.File terrainFile() {
        return new java.io.File(surface.getContext().getFilesDir(), "terrain_" + surface.slot + "_" + region + ".bin");
    }

    private void saveTerrain() {
        try {
            java.io.File f = terrainFile(), tmp = new java.io.File(f.getPath() + ".tmp");
            java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(heights.length * 4);
            b.asFloatBuffer().put(heights);
            java.io.FileOutputStream o = new java.io.FileOutputStream(tmp);
            try { o.write(b.array()); o.getFD().sync(); } finally { o.close(); }
            if (!tmp.renameTo(f)) android.util.Log.w("cbs", "terrain not saved");
        } catch (java.io.IOException e) { android.util.Log.w("cbs", e); }
    }

    private void loadTerrain() {
        java.io.File f = terrainFile();
        if (f.length() != heights.length * 4L) return;
        try {
            byte[] d = new byte[heights.length * 4];
            java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(f));
            try { in.readFully(d); } finally { in.close(); }
            java.nio.ByteBuffer.wrap(d).asFloatBuffer().get(heights);
            Native.setMapHeights(heights);
            rebuildGround();
            freeMesh(veg.vao);
            veg = buildVegetation();
        } catch (java.io.IOException e) { android.util.Log.w("cbs", e); }
    }

    private void rebuildWorld() {''')

# buttons and slot dialog
sub(M, 'import android.content.SharedPreferences;', 'import android.content.SharedPreferences;\nimport android.app.AlertDialog;\nimport android.content.DialogInterface;')
sub(M, 'surface.region = region;', 'surface.region = region;\n        surface.slot = prefs.getInt("slot", 0);')
sub(M, 'putFloat("money", hud[4])', 'putFloat(moneyKey(prefs.getInt("slot", 0)), hud[4])')
sub(M, 'case 63: surface.grab = on; break;', 'case 63: surface.grab = on; break;\n            case 64: surface.dig = on ? 1 : 0; break;\n            case 65: surface.dig = on ? 2 : 0; break;\n            case 66: surface.dig = on ? 3 : 0; break;\n            case 67: if (on) digPanel.setVisibility(digPanel.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE); break;\n            case 68: if (on) showSlots(); break;')
buttons = ''.join('holdButton(%s, "%s", 78, 44, %d, 12, COL_STEER, COL_STEER_P);\n        ' % b for b in (('topBar', 'ЗЕМЛЯ', 67), ('topBar', 'СЛОТЫ', 68), ('digPanel', 'НАСЫПАТЬ', 64), ('digPanel', 'РЫТЬ', 65), ('digPanel', 'РОВНЯТЬ', 66)))
sub(M, 'forkPanel.setVisibility(View.GONE);', '''forkPanel.setVisibility(View.GONE);
        LinearLayout topBar = new LinearLayout(this);
        digPanel = new LinearLayout(this);
        ''' + buttons + '''FrameLayout.LayoutParams tlp = frameLp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.RIGHT);
        tlp.topMargin = dp(10);
        tlp.rightMargin = dp(150);
        root.addView(topBar, tlp);
        FrameLayout.LayoutParams dlp = frameLp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.RIGHT);
        dlp.topMargin = dp(72);
        dlp.rightMargin = dp(150);
        root.addView(digPanel, dlp);
        digPanel.setVisibility(View.GONE);''')
sub(M, 'private LinearLayout forkPanel;', '''private LinearLayout forkPanel, digPanel;

    private static String moneyKey(int s) { return "money" + (s == 0 ? "" : "" + s); }

    private void showSlots() {
        if (surface == null || !surface.renderer.ready) return;
        float[] h = new float[16];
        Native.hud(h);
        final int cur = prefs.getInt("slot", 0);
        prefs.edit().putFloat(moneyKey(cur), h[4]).apply();
        String[] names = new String[5];
        for (int i = 0; i < names.length; i++) {
            names[i] = "Слот " + (i + 1) + ": $" + (int) prefs.getFloat(moneyKey(i), 0f) + (i == cur ? " (сейчас)" : "");
        }
        new AlertDialog.Builder(this).setTitle("Слоты сохранения").setItems(names, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int i) {
                if (i == cur) return;
                prefs.edit().putInt("slot", i).apply();
                surface.slotMoney = prefs.getFloat(moneyKey(i), 0f);
                surface.slot = i;
                surface.renderer.requestReload();
            }
        }).show();
    }''')
