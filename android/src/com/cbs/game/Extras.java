package com.cbs.game;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Minimap, analog steering pad and cabin view overlay. */
final class Extras {
    static final String[] NAMES = {"Деревня", "Восточный порт", "Южный склад", "Западная ферма", "Фабрика", "Лесопилка",
            "Аэродром", "Карьер", "Северный рынок", "Старый хутор", "Дальний терминал", "Полярная база"};
    private static final float[][] PLACES = {{0, 90}, {1600, 0}, {0, -2400}, {-3200, 0}, {2400, 1600}, {-1600, -2400},
            {4000, -800}, {-2400, 3200}, {800, 4800}, {-4800, -1600}, {6400, 2400}, {0, 8000}};

    static void attach(Activity a, FrameLayout root, ViewGroup column, final GameSurface surface) {
        final float d = a.getResources().getDisplayMetrics().density;
        for (int i = 0; i < column.getChildCount(); i++) {
            View v = column.getChildAt(i);
            if (v instanceof TextView) {
                String t = ((TextView) v).getText().toString();
                if (t.equals("ЛЕБЁДКА") || t.equals("СВОБОД.КАМ.")) v.setVisibility(View.GONE);
            }
        }
        root.addView(new Cabin(a, surface), 1, new FrameLayout.LayoutParams(-1, -1));

        FrameLayout.LayoutParams pad = new FrameLayout.LayoutParams((int) (170 * d), (int) (84 * d), Gravity.BOTTOM | Gravity.LEFT);
        pad.leftMargin = (int) (36 * d);
        pad.bottomMargin = (int) (13 * d);
        root.addView(new Wheel(a, surface), pad);

        FrameLayout.LayoutParams map = new FrameLayout.LayoutParams((int) (96 * d), (int) (96 * d), Gravity.TOP | Gravity.LEFT);
        map.leftMargin = (int) (38 * d);
        map.topMargin = (int) (102 * d);
        root.addView(new Map(a, surface), map);
    }

    private static final class Wheel extends View {
        private final GameSurface surface;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Wheel(Activity a, GameSurface s) { super(a); surface = s; }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                surface.axis = 0f;
            } else {
                float x = (e.getX() - getWidth() / 2f) / (getWidth() * 0.4f);
                x = Math.max(-1f, Math.min(1f, x));
                surface.axis = -x * (0.4f + 0.6f * Math.abs(x));
            }
            invalidate();
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            p.setColor(0xF0203650);
            c.drawRoundRect(0, 0, w, h, h / 4, h / 4, p);
            p.setColor(0x66FFFFFF);
            c.drawRect(w * 0.1f, h / 2 - 3, w * 0.9f, h / 2 + 3, p);
            float a = Math.abs(surface.axis);
            float x = -Math.signum(surface.axis) * ((float) Math.sqrt(0.111f + a / 0.6f) - 0.333f);
            p.setColor(0xFFE8EEF5);
            c.drawCircle(w / 2 + x * w * 0.4f, h / 2, h * 0.3f, p);
        }
    }

    private static final class Map extends View {
        private final GameSurface surface;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] pose = new float[12], hud = new float[16];
        private float px, pz, fx, fz, scale;

        Map(Activity a, GameSurface s) { super(a); surface = s; }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) surface.firstPerson = !surface.firstPerson;
            return true;
        }

        private float sx(float x, float z) { return getWidth() / 2f + (-fz * (x - px) + fx * (z - pz)) * scale; }
        private float sy(float x, float z) { return getHeight() / 2f - (fx * (x - px) + fz * (z - pz)) * scale; }
        private void road(Canvas c, float ax, float az, float bx, float bz) {
            c.drawLine(sx(ax, az), sy(ax, az), sx(bx, bz), sy(bx, bz), p);
        }

        @Override protected void onDraw(Canvas c) {
            postInvalidateDelayed(100);
            if (!surface.renderer.ready) return;
            Native.truckPose(pose);
            Native.hud(hud);
            px = pose[0]; pz = pose[2]; fx = pose[3]; fz = pose[5];
            scale = getWidth() / 1100f;
            c.drawColor(px > 1500 ? 0xDD9A8048 : px < -1500 ? 0xDD8A5220 : pz < -1500 ? 0xDDAAB4C0 : 0xDD2F5522);
            p.setStrokeWidth(getWidth() / 28f);
            p.setColor(0xFF24262B);
            float gx = Math.round(px / 800f) * 800f, gz = Math.round(pz / 800f) * 800f;
            for (int k = -1; k <= 1; k++) {
                road(c, gx + k * 800, pz - 900, gx + k * 800, pz + 900);
                road(c, px - 900, gz + k * 800, px + 900, gz + k * 800);
            }
            road(c, -70, -60, 70, -60);
            road(c, 70, -60, 70, 90);
            road(c, 70, 90, -70, 90);
            road(c, -70, 90, -70, -60);
            float[] q = PLACES[(int) hud[12]];
            float dx = sx(q[0], q[1]) - getWidth() / 2f, dy = sy(q[0], q[1]) - getHeight() / 2f;
            float k = Math.min(1f, getWidth() * 0.42f / Math.max(1f, (float) Math.hypot(dx, dy)));
            p.setColor(0xFF39F070);
            c.drawCircle(getWidth() / 2f + dx * k, getHeight() / 2f + dy * k, getWidth() / 16f, p);
            p.setColor(0xFFFF4040);
            float m = getWidth() / 2f;
            c.drawCircle(m, m, getWidth() / 24f, p);
            c.drawRect(m - 3, m - getWidth() / 8f, m + 3, m, p);
            p.setColor(0xFFFFFFFF);
            p.setTextSize(getWidth() / 9f);
            c.drawText(surface.firstPerson ? "вид: кабина" : "вид: сзади", 8, getHeight() - 8, p);
        }
    }

    private static final class Cabin extends View {
        private final GameSurface surface;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Cabin(Activity a, GameSurface s) { super(a); surface = s; }

        @Override protected void onDraw(Canvas c) {
            postInvalidateDelayed(50);
            if (!surface.firstPerson) return;
            float w = getWidth(), h = getHeight();
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF15171C);
            c.drawRoundRect(-40, h * 0.76f, w + 40, h + 60, 60, 60, p);
            p.setStrokeWidth(h * 0.07f);
            c.drawLine(w * 0.06f, h * 0.8f, w * 0.14f, 0, p);
            c.drawLine(w * 0.94f, h * 0.8f, w * 0.86f, 0, p);
            float cx = w * 0.4f, cy = h * 0.92f, r = h * 0.24f;
            c.save();
            c.rotate(-surface.axis * 110f, cx, cy);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(r * 0.17f);
            p.setColor(0xFF33363F);
            c.drawCircle(cx, cy, r, p);
            c.drawLine(cx - r, cy, cx + r, cy, p);
            c.drawLine(cx, cy, cx, cy + r, p);
            c.restore();
        }
    }
}
