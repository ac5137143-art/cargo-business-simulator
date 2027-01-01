package com.cbs.game;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Sport bike with arcade physics; the truck stays parked while you ride. */
final class Bike {
    static final int PRICE = 50000;
    volatile boolean riding;
    volatile float x, y, z, heading, speed, lean, pitch, spin;
    private float turn, fall;

    void mount(float[] pose) {
        x = pose[0] + pose[5] * 2.5f;
        z = pose[2] - pose[3] * 2.5f;
        y = pose[1];
        heading = (float) Math.atan2(pose[3], pose[5]);
        speed = lean = pitch = turn = fall = 0f;
        riding = true;
    }

    void update(float dt, boolean gas, boolean brake, boolean back, float input, float ground, float ahead) {
        dt = Math.min(dt, 0.05f);
        float v = speed;
        float drag = 0.35f + v * v * 0.0002f;
        if (brake) v = Math.signum(v) * Math.max(0f, Math.abs(v) - 14f * dt);
        else if (gas) v += (12f * (1f - (float) Math.pow(Math.max(v, 0f) / 101f, 3)) - (v > 0 ? drag : 0f)) * dt;
        else if (back && v < 0.5f) v = -3f;
        else v = Math.signum(v) * Math.max(0f, Math.abs(v) - (back ? 9f : drag) * dt);
        if (ground < -0.9f) v *= 1f - 1.5f * dt;
        speed = v;

        // the faster you go, the wider the turn
        float target = input * Math.min(1.9f, 17f / (Math.abs(v) + 5f));
        turn += (target - turn) * Math.min(1f, 7f * dt);
        heading += turn * dt * Math.max(-1f, Math.min(1f, v / 3f));
        float want = (float) Math.atan(v * turn / 9.81f);
        lean += (Math.max(-0.85f, Math.min(0.85f, want)) - lean) * Math.min(1f, 8f * dt);

        x = Math.max(-49000f, Math.min(49000f, x + (float) Math.sin(heading) * v * dt));
        z = Math.max(-49000f, Math.min(49000f, z + (float) Math.cos(heading) * v * dt));
        if (y - ground < 1.5f) {
            y += (ground - y) * Math.min(1f, 22f * dt);
            y = Math.max(y, ground - 0.12f);
            fall = 0f;
        } else {
            fall -= 22f * dt;
            y = Math.max(ground, y + fall * dt);
        }
        pitch += ((float) Math.atan(ahead - ground) - pitch) * Math.min(1f, 8f * dt);
        spin = (spin + v * dt / 0.325f) % 6.2832f;
    }

    static final class Speedo extends View {
        private final GameSurface surface;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Speedo(Activity a, GameSurface s) { super(a); surface = s; }

        @Override protected void onDraw(Canvas c) {
            postInvalidateDelayed(60);
            Bike b = surface.bikeSim;
            if (!b.riding) return;
            float w = getWidth(), h = getHeight(), kmh = Math.abs(b.speed) * 3.6f;
            p.setTextAlign(Paint.Align.CENTER);
            p.setShadowLayer(6f, 0f, 2f, 0xFF000000);
            p.setColor(0xFFFFFFFF);
            p.setTextSize(h * 0.14f);
            c.drawText(String.valueOf((int) kmh), w * 0.5f, h * 0.88f, p);
            p.setTextSize(h * 0.045f);
            c.drawText("км/ч   передача " + (1 + Math.min(5, (int) (kmh / 58f))), w * 0.5f, h * 0.95f, p);
        }
    }
}
