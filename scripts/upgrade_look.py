from upgrade_java import sub, J, R, M

sub('GameSurface.java', 'final Bike bikeSim = new Bike();', 'final Bike bikeSim = new Bike();\n    volatile float camYaw, camPitch = 0.28f, camDist = 9f;\n    volatile long camTouch;')
sub(R, 'private float heightAt(float x, float z) {', 'float heightAt(float x, float z) {')
sub(R, 'private MeshCol bikeBody, bikeWheel;', 'private MeshCol bikeBody, bikeWheel;\n    private final Scenery scenery = new Scenery();\n    private float camHeading;')
sub(R, 'drawBike(); ', 'drawBike(); scenery.draw(this, projView, camX, camY, camZ, tox, toz, surface.quality); GLES30.glUseProgram(prog2); ')
sub(R, 'Matrix.setLookAtM(view, 0, camX', '''if (!surface.firstPerson) {
            float want = (float) Math.atan2(fx, fz);
            camHeading += (float) Math.atan2(Math.sin(want - camHeading), Math.cos(want - camHeading)) * Math.min(1f, 5f * dt);
            if (System.currentTimeMillis() - surface.camTouch > 3500L) surface.camYaw *= Math.max(0f, 1f - 2f * dt);
            float yaw = camHeading + surface.camYaw, level = (float) Math.cos(surface.camPitch), far = surface.camDist;
            camX = px - (float) Math.sin(yaw) * level * far;
            camZ = pz - (float) Math.cos(yaw) * level * far;
            camY = Math.max(py + 0.6f + (float) Math.sin(surface.camPitch) * far, heightAt(camX, camZ) + 0.8f);
            tx = px; ty = py + 1.4f; tz = pz;
        }
        Matrix.setLookAtM(view, 0, camX''')

p = J / R
s = p.read_text()
for old, new in (
        ('(d-150.0)/600.0', '(d-90.0)/520.0'),
        ('0.07f, 0.27f, 0.42f', '0.10f, 0.33f, 0.38f'),
        ('uGround>0.5?ground(vWorld,n.y,vCol):vCol;', 'uGround>0.5?ground(vWorld,n.y,vCol):(uGround<-0.5?mix(vCol,vec3(0.62,0.74,0.86),0.15+0.6*ns(vWorld.xz*0.06)*ns(vWorld.xz*0.5)):vCol);'),
        ('GLES30.glUniform1f(flat, 0f);', 'GLES30.glUniform1f(flat, -1f);'),
        ('water.draw();\n        if (town != null)', 'water.draw();\n        GLES30.glUniform1f(flat, 0f);\n        if (town != null)'),
        ('g, g * tone, g * 0.6f', 'g * 0.80f, g * (0.52f + tone * 0.22f), g * 0.46f'),
        ('cx > 1500f ? "_palm" : cx < -1500f ? "_birch" : cz < -1500f ? "_pine" : "";', '"";')):
    s = s.replace(old, new)
p.write_text(s)

# top buttons no longer cover the HUD text
sub(M, 'tlp.topMargin = dp(10);', 'tlp.topMargin = dp(70);')
sub(M, 'dlp.topMargin = dp(72);', 'dlp.topMargin = dp(122);')
sub(M, 'Extras.attach(this, root, col, surface);', 'Extras.attach(this, root, col, surface);\n        root.addView(new Scenery.Look(this, surface), 1, new FrameLayout.LayoutParams(-1, -1));')
