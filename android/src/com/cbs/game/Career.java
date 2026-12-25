package com.cbs.game;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.util.Locale;

/** Rules of the current save slot: fuel, truck condition, repairs and recovery after a crash. */
final class Career {
    private static final String[] MODES = {"Свободный", "Стандартный", "Сложный", "Хардкор", "Одна жизнь"};
    private static final float[] PRICE = {0f, 1f, 1.8f, 2.5f, 2.5f};
    private static final long HOUR = 3_600_000L;

    private final Activity activity;
    private final SharedPreferences prefs;
    private final GameSurface surface;
    private final TextView view;
    private final float[] pose = new float[12];
    private int slot = -1, mode;
    private float fuel, health, lastSpeed;
    private long lastTick, settleUntil, towAt, saveAt;
    private String note = "";

    Career(Activity activity, SharedPreferences prefs, GameSurface surface) {
        this.activity = activity;
        this.prefs = prefs;
        this.surface = surface;
        float d = activity.getResources().getDisplayMetrics().density;
        view = new TextView(activity);
        view.setTextColor(Color.WHITE);
        view.setTextSize(11);
        view.setBackgroundColor(0x99000000);
        view.setPadding((int) (8 * d), (int) (5 * d), (int) (8 * d), (int) (5 * d));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT);
        lp.leftMargin = (int) (38 * d);
        lp.topMargin = (int) (72 * d);
        activity.addContentView(view, lp);
        view.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { choose(); }
        });
    }

    /** Called on the UI thread every time the HUD refreshes. */
    void tick(float[] hud) {
        long now = System.currentTimeMillis();
        long gap = now - lastTick;
        lastTick = now;
        if (slot != prefs.getInt("slot", 0)) { load(now); return; }
        if (now < settleUntil) return;
        if (gap > 1500L) lastSpeed = 0f;
        float dt = Math.max(0.05f, Math.min(1f, gap / 1000f));
        float speed = Math.abs(hud[0]) / 3.6f;
        float lost = lastSpeed - speed;
        lastSpeed = speed;
        surface.locked = blocked(now);
        if (prefs.getBoolean("dead" + slot, false)) {
            view.setText("Игра окончена. Нажми, чтобы начать слот заново");
            return;
        }
        if (surface.locked) {
            long s = (prefs.getLong("lock" + slot, 0L) - now) / 1000L;
            view.setText(String.format(Locale.US, "Восстановление после аварии: %d:%02d:%02d", s / 3600, s / 60 % 60, s % 60));
            return;
        }
        if (mode == 0) { view.setText(MODES[0] + " режим ▾"); return; }

        Native.truckPose(pose);
        fuel = Math.max(0f, fuel - speed * dt * 0.012f);
        if (lost > 4f && lost / dt > 16f) {
            health -= (lost - 4f) * 5f;
            note = "Удар!";
        }
        float money = hud[4];
        boolean atBase = Math.hypot(pose[0], pose[2]) < 18 && speed < 0.5f;
        if (health <= 0f) {
            crash(now, money);
        } else if (atBase && (fuel < 95f || health < 100f)) {
            float cost = ((100f - fuel) * 5f + (100f - health) * 40f) * PRICE[mode];
            pay(money, cost);
            fuel = 100f;
            health = 100f;
            note = "База: заправка и ремонт $" + (int) cost;
            saveAt = 0L;
        } else if (fuel <= 0f) {
            surface.locked = true;
            if (towAt == 0L) { towAt = now + 8000L; note = "Топливо кончилось, едет помощь"; }
            if (now >= towAt) {
                pay(money, 300f * PRICE[mode]);
                fuel = 25f;
                towAt = 0L;
                note = "Привезли топливо";
            }
        }
        if (now >= saveAt) {
            prefs.edit().putFloat("fuel" + slot, fuel).putFloat("hp" + slot, health).apply();
            saveAt = now + 2000L;
        }
        view.setText(MODES[mode] + " ▾  топливо " + (int) fuel + "%  машина " + (int) Math.max(0f, health) + "%"
                + (note.isEmpty() ? "" : "\n" + note));
    }

    private boolean blocked(long now) {
        return prefs.getBoolean("dead" + slot, false) || now < prefs.getLong("lock" + slot, 0L);
    }

    private void load(long now) {
        slot = prefs.getInt("slot", 0);
        mode = prefs.getInt("mode" + slot, 0);
        fuel = prefs.getFloat("fuel" + slot, 100f);
        health = prefs.getFloat("hp" + slot, 100f);
        lastSpeed = 0f;
        towAt = 0L;
        note = "";
        settleUntil = now + 2000L;
        surface.locked = blocked(now);
    }

    private void crash(long now, float money) {
        health = 30f;
        saveAt = 0L;
        pay(money, 1000f * PRICE[mode]);
        SharedPreferences.Editor e = prefs.edit();
        if (mode == 2) e.putLong("lock" + slot, now + HOUR);
        if (mode == 3) e.putLong("lock" + slot, now + 48 * HOUR);
        if (mode == 4) e.putBoolean("dead" + slot, true);
        e.apply();
        note = "Тяжёлая авария";
    }

    private void pay(float money, float cost) {
        Native.setMoney(Math.max(0f, money - cost));
    }

    private void choose() {
        if (slot < 0) return;
        String[] items = new String[MODES.length + 1];
        for (int i = 0; i < MODES.length; i++) items[i] = MODES[i] + (i == mode ? " (сейчас)" : "");
        items[MODES.length] = "Начать слот заново (деньги сгорят)";
        new AlertDialog.Builder(activity).setTitle("Режим слота " + (slot + 1)).setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int i) {
                if (i == MODES.length) {
                    prefs.edit().remove("lock" + slot).remove("dead" + slot).remove("mode" + slot)
                            .remove("fuel" + slot).remove("hp" + slot).apply();
                    Native.setMoney(0f);
                    slot = -1;
                } else if (!blocked(System.currentTimeMillis())) {
                    mode = i;
                    note = "";
                    prefs.edit().putInt("mode" + slot, i).apply();
                }
            }
        }).show();
    }
}
