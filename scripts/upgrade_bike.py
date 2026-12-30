from upgrade_java import sub, R, M

sub('GameSurface.java', 'public volatile boolean locked, firstPerson;', 'public volatile boolean locked, firstPerson;\n    final Bike bikeSim = new Bike();')

# physics before the truck step; the truck is held on the brake while riding
sub(R, 'if (camMode != 4 && !freeCam) { float tk', '''Bike bike = surface.bikeSim;
        if (bike.riding && camMode != 4 && !freeCam) {
            float sn = (float) Math.sin(bike.heading), cs = (float) Math.cos(bike.heading);
            bike.update(dt, throttle > 0.5f, brake > 0.5f, throttle < -0.5f, steer, heightAt(bike.x, bike.z), heightAt(bike.x + sn, bike.z + cs));
            throttle = 0f;
            steer = 0f;
            brake = 1f;
        }
        if (camMode != 4 && !freeCam) { float tk''')
sub(R, 'fz = forkPose[4]; }', 'fz = forkPose[4]; }\n        if (bike.riding) { px = bike.x; py = bike.y + 0.8f; pz = bike.z; fx = (float) Math.sin(bike.heading); fz = (float) Math.cos(bike.heading); }')
sub(R, 'if (surface.firstPerson) {', 'if (surface.firstPerson && bike.riding) { camX = px; camY = bike.y + 1.3f; camZ = pz; tx = px + fx * 10f; ty = camY - 1f; tz = pz + fz * 10f; }\n        if (surface.firstPerson && !bike.riding) {')
# the ground streams around whatever you are driving
sub(R, 'if (Math.abs(pose[0] - (tox + 500f)) > 230f || Math.abs(pose[2] - (toz + 500f)) > 230f) streamTo(pose[0], pose[2]);', 'float actX = bike.riding ? bike.x : pose[0], actZ = bike.riding ? bike.z : pose[2];\n        if (Math.abs(actX - (tox + 500f)) > 230f || Math.abs(actZ - (toz + 500f)) > 230f) streamTo(actX, actZ);')

sub(R, 'loadWorldMap();', 'loadWorldMap();\n        try { bikeBody = loadCbt(surface.getContext().getAssets(), "bike_body.cbt"); bikeWheel = loadCbt(surface.getContext().getAssets(), "bike_wheel.cbt"); } catch (Throwable t) { bikeBody = null; }')
sub(R, 'GLES30.glUniform1f(ug, 0f); ', 'GLES30.glUniform1f(ug, 0f); drawBike(); ')
sub(R, 'private void updateRoads() {', '''private MeshCol bikeBody, bikeWheel;

    private void drawBike() {
        Bike bike = surface.bikeSim;
        if (!bike.riding || bikeBody == null) return;
        GLES30.glDisable(GLES30.GL_CULL_FACE);
        Matrix.setIdentityM(model, 0);
        Matrix.translateM(model, 0, bike.x, bike.y, bike.z);
        Matrix.rotateM(model, 0, (float) Math.toDegrees(bike.heading), 0, 1, 0);
        Matrix.rotateM(model, 0, (float) Math.toDegrees(-bike.lean), 0, 0, 1);
        Matrix.rotateM(model, 0, (float) Math.toDegrees(-bike.pitch), 1, 0, 0);
        GLES30.glUniformMatrix4fv(u2Model, 1, false, model, 0);
        bikeBody.draw();
        for (float wz = -0.72f; wz < 1f; wz += 1.44f) {
            float[] w = model.clone();
            Matrix.translateM(w, 0, 0f, 0.325f, wz);
            Matrix.rotateM(w, 0, (float) Math.toDegrees(bike.spin), 1, 0, 0);
            GLES30.glUniformMatrix4fv(u2Model, 1, false, w, 0);
            bikeWheel.draw();
        }
        Matrix.setIdentityM(model, 0);
        GLES30.glUniformMatrix4fv(u2Model, 1, false, model, 0);
        GLES30.glEnable(GLES30.GL_CULL_FACE);
    }

    private void updateRoads() {''')

sub('Extras.java', 'px = pose[0]; pz = pose[2]; fx = pose[3]; fz = pose[5];', 'px = pose[0]; pz = pose[2]; fx = pose[3]; fz = pose[5];\n            Bike bk = surface.bikeSim; if (bk.riding) { px = bk.x; pz = bk.z; fx = (float) Math.sin(bk.heading); fz = (float) Math.cos(bk.heading); }')

# buy and ride button
sub(M, 'Extras.attach(this, root, col, surface);', 'actionButton(col, "МОТОЦИКЛ", -6);\n        Extras.attach(this, root, col, surface);\n        root.addView(new Bike.Speedo(this, surface), 1, new FrameLayout.LayoutParams(-1, -1));')
sub(M, 'if (action == -4) {', 'if (action == -6) { bikeToggle(); } else if (action == -4) {')
sub(M, 'private void showSlots() {', '''private void mountBike() {
        float[] p = new float[12];
        Native.truckPose(p);
        surface.bikeSim.mount(p);
    }

    private void bikeToggle() {
        if (surface == null || !surface.renderer.ready) return;
        if (surface.bikeSim.riding) { surface.bikeSim.riding = false; return; }
        final String key = "bike" + prefs.getInt("slot", 0);
        if (prefs.getBoolean(key, false)) { mountBike(); return; }
        new AlertDialog.Builder(this).setTitle("Спортбайк, до 340 км/ч").setMessage("Купить за $" + Bike.PRICE + "?")
                .setPositiveButton("Купить", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        float[] h = new float[16];
                        Native.hud(h);
                        if (h[4] < Bike.PRICE) {
                            android.widget.Toast.makeText(MainActivity.this, "Не хватает денег", android.widget.Toast.LENGTH_SHORT).show();
                            return;
                        }
                        Native.setMoney(h[4] - Bike.PRICE);
                        prefs.edit().putBoolean(key, true).apply();
                        mountBike();
                    }
                }).setNegativeButton("Отмена", null).show();
    }

    private void showSlots() {''')
