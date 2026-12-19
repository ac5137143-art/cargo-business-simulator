package com.cbs.game;

import android.content.Context;
import android.opengl.GLSurfaceView;
import android.view.MotionEvent;

public class GameSurface extends GLSurfaceView {
    public final SceneRenderer renderer;
    public volatile boolean gas = false;
    public volatile boolean brake = false;
    public volatile boolean left = false;
    public volatile boolean right = false;
    public volatile boolean reverse = false;
    public volatile boolean paused = false;
    public volatile int region = 0;

    private float lastX = 0.0f;

    public GameSurface(Context context, float savedMoney) {
        super(context);
        setEGLContextClientVersion(3);
        renderer = new SceneRenderer(this, savedMoney);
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
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            float dx = e.getX() - lastX;
            lastX = e.getX();
            renderer.camYaw += dx * 0.006f;
            if (renderer.camYaw > 3.14159f) renderer.camYaw -= 6.28318f;
            if (renderer.camYaw < -3.14159f) renderer.camYaw += 6.28318f;
            return true;
        }
        return true;
    }
}
