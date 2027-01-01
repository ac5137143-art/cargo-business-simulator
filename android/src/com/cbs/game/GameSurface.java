package com.cbs.game;

import android.content.Context;
import android.opengl.GLSurfaceView;
import android.view.MotionEvent;

public class GameSurface extends GLSurfaceView {
    public final SceneRenderer renderer;
    public volatile boolean gas = false;
    public volatile boolean brake = false;
    public volatile boolean left = false;
    public volatile boolean fork, up, down, grab;
    public volatile int dig, slot, quality = 1;
    public volatile boolean locked, firstPerson;
    final Bike bikeSim = new Bike();
    volatile float camYaw, camPitch = 0.28f, camDist = 9f;
    volatile float fpPitch = 0.10f;
    volatile long camTouch;
    public volatile float axis;
    public volatile float slotMoney = -1f;
    public volatile boolean right = false;
    public volatile boolean reverse = false;
    public volatile boolean paused = false;
    public volatile int region = 0;

    private float lastX = 0.0f;
    private float lastY = 0.0f;

    public GameSurface(Context context, float savedMoney) {
        super(context);
        setEGLContextClientVersion(3);
        renderer = new SceneRenderer(this, savedMoney);
        setEGLConfigChooser(new android.opengl.GLSurfaceView.EGLConfigChooser() {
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
        setRenderer(renderer);
        setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
    }

    public void clearInput() {
        gas = false;
        brake = false;
        left = false;
        right = false;
        reverse = false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            lastX = e.getX();
            lastY = e.getY();
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            float dx = e.getX() - lastX;
            float dy = e.getY() - lastY;
            lastX = e.getX();
            lastY = e.getY();
            renderer.camYaw += dx * 0.006f;
            renderer.camPitch -= dy * 0.004f;
            if (renderer.camYaw > 3.14159f) renderer.camYaw -= 6.28318f;
            if (renderer.camYaw < -3.14159f) renderer.camYaw += 6.28318f;
            return true;
        }
        return true;
    }
}
