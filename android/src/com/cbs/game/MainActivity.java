package com.cbs.game;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

public class MainActivity extends Activity {
    private static final int FLAG_GAS = 1;
    private static final int FLAG_BRAKE = 2;
    private static final int FLAG_LEFT = 3;
    private static final int FLAG_RIGHT = 4;
    private static final int FLAG_REVERSE = 5;

    private static final int COL_STEER = 0xCC1B3A5A;
    private static final int COL_STEER_P = 0xEE2B5C8C;
    private static final int COL_PEDAL = 0xCC243336;
    private static final int COL_PEDAL_P = 0xEE375055;
    private static final int COL_ACTION = 0xCC2C3036;
    private static final int COL_ACTION_P = 0xEE4A515A;
    private static final String[] REGION_NAMES = {"ДЕРЕВНЯ", "БОЛОТО", "ГОРЫ"};

    private GameSurface surface;
    private TextView hudText;
    private FrameLayout root;
    private FrameLayout menu;
    private Button regionBtn;
    private final float[] hud = new float[16];
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private int region = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);

        prefs = getSharedPreferences("cbs", Context.MODE_PRIVATE);
        float money = prefs.getFloat("money", 0.0f);
        region = prefs.getInt("region", 0) % REGION_NAMES.length;

        root = new FrameLayout(this);
        root.setFitsSystemWindows(true);
        surface = new GameSurface(this, money);
        surface.region = region;
        root.addView(surface, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        hudText = new TextView(this);
        hudText.setTextColor(Color.WHITE);
        hudText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hudText.setBackgroundColor(0x99000000);
        hudText.setPadding(dp(10), dp(6), dp(10), dp(6));
        FrameLayout.LayoutParams hlp = frameLp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT);
        hlp.leftMargin = dp(38);
        hlp.topMargin = dp(10);
        root.addView(hudText, hlp);

        LinearLayout steer = row();
        FrameLayout.LayoutParams slp = frameLp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.LEFT);
        slp.leftMargin = dp(38);
        slp.bottomMargin = dp(16);
        root.addView(steer, slp);
        holdButton(steer, "\u25C0", 78, 78, FLAG_LEFT, 26, COL_STEER, COL_STEER_P);
        holdButton(steer, "\u25B6", 78, 78, FLAG_RIGHT, 26, COL_STEER, COL_STEER_P);

        LinearLayout pedals = row();
        FrameLayout.LayoutParams plp = frameLp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.RIGHT);
        plp.rightMargin = dp(38);
        plp.bottomMargin = dp(16);
        root.addView(pedals, plp);
        holdButton(pedals, "ЗАД", 66, 78, FLAG_REVERSE, 12, COL_STEER, COL_STEER_P);
        holdButton(pedals, "ТОРМОЗ", 82, 78, FLAG_BRAKE, 12, COL_PEDAL, COL_PEDAL_P);
        holdButton(pedals, "ГАЗ", 82, 78, FLAG_GAS, 16, COL_PEDAL, COL_PEDAL_P);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        FrameLayout.LayoutParams clp = frameLp(dp(128), ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.RIGHT);
        clp.rightMargin = dp(38);
        clp.topMargin = dp(10);
        root.addView(col, clp);
        actionButton(col, "ПОГРУЗИТЬ", 2);
        actionButton(col, "РЕМЕНЬ", 0);
        actionButton(col, "ЛЕБЁДКА", 5);
        actionButton(col, "КАМЕРА", -1);
        actionButton(col, "МЕНЮ", -2);

        buildMenu();
        setContentView(root);
        hideSystemUi();
        handler.post(hudTick);
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    private FrameLayout.LayoutParams frameLp(int w, int h, int gravity) {
        return new FrameLayout.LayoutParams(w, h, gravity);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private Drawable stateBg(int fill, int pressed, int stroke) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable gp = new GradientDrawable();
        gp.setColor(pressed); gp.setCornerRadius(dp(12)); gp.setStroke(dp(2), stroke);
        GradientDrawable gn = new GradientDrawable();
        gn.setColor(fill); gn.setCornerRadius(dp(12)); gn.setStroke(dp(2), stroke);
        s.addState(new int[]{android.R.attr.state_pressed}, gp);
        s.addState(new int[]{}, gn);
        return s;
    }

    private Button baseButton(String text, int sp) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setTransformationMethod(null);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setIncludeFontPadding(false);
        b.setPadding(0, 0, 0, 0);
        return b;
    }

    private void holdButton(LinearLayout parent, String text, int w, int h,
                            final int flag, int sp, int fill, int pressed) {
        Button b = baseButton(text, sp);
        b.setBackground(stateBg(fill, pressed, 0x66FFFFFF));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(w), dp(h));
        lp.rightMargin = dp(8);
        b.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) { setFlag(flag, true); v.setPressed(true); return true; }
                if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { setFlag(flag, false); v.setPressed(false); return true; }
                return false;
            }
        });
        parent.addView(b, lp);
    }

    private void setFlag(int flag, boolean on) {
        switch (flag) {
            case FLAG_GAS: surface.gas = on; break;
            case FLAG_BRAKE: surface.brake = on; break;
            case FLAG_LEFT: surface.left = on; break;
            case FLAG_RIGHT: surface.right = on; break;
            case FLAG_REVERSE: surface.reverse = on; break;
            default: break;
        }
    }

    private void actionButton(LinearLayout col, String label, final int action) {
        Button b = baseButton(label, 11);
        b.setBackground(stateBg(COL_ACTION, COL_ACTION_P, 0x55FFFFFF));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(34));
        lp.topMargin = dp(4);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (action == -1) { if (surface != null) surface.renderer.cycleCamera(); }
                else if (action == -2) { toggleMenu(); }
                else { Native.action(action); }
            }
        });
        col.addView(b, lp);
    }

    private void buildMenu() {
        menu = new FrameLayout(this);
        menu.setBackgroundColor(0xCC000000);
        menu.setVisibility(View.GONE);
        menu.setClickable(true);
        root.addView(menu, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(14), dp(18), dp(16));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1A1D24);
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(2), 0x66FFFFFF);
        panel.setBackground(bg);
        menu.addView(panel, frameLp(dp(320), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        TextView title = new TextView(this);
        title.setText("ПАУЗА");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, dp(8));
        panel.addView(title);

        menuButton(panel, "ПРОДОЛЖИТЬ", new Runnable() {
            @Override public void run() { toggleMenu(); }
        });
        menuButton(panel, "СБРОС МАШИНЫ", new Runnable() {
            @Override public void run() { Native.action(3); toggleMenu(); }
        });
        menuButton(panel, "НОВЫЙ ЗАКАЗ", new Runnable() {
            @Override public void run() { Native.action(4); toggleMenu(); }
        });
        regionBtn = menuButton(panel, "", new Runnable() {
            @Override public void run() { cycleRegion(); }
        });
        regionBtn.setText("ЛОКАЦИЯ: " + REGION_NAMES[region]);
        menuButton(panel, "ВЫХОД", new Runnable() {
            @Override public void run() { finish(); }
        });
    }

    private Button menuButton(LinearLayout panel, String label, final Runnable r) {
        Button b = baseButton(label, 13);
        b.setBackground(stateBg(COL_ACTION, COL_ACTION_P, 0x55FFFFFF));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        lp.topMargin = dp(6);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { r.run(); }
        });
        panel.addView(b, lp);
        return b;
    }

    private void cycleRegion() {
        region = (region + 1) % REGION_NAMES.length;
        surface.region = region;
        if (regionBtn != null) regionBtn.setText("ЛОКАЦИЯ: " + REGION_NAMES[region]);
        prefs.edit().putInt("region", region).apply();
        surface.renderer.requestReload();
        toggleMenu();
    }

    private void toggleMenu() {
        if (menu.getVisibility() == View.VISIBLE) {
            menu.setVisibility(View.GONE);
            surface.paused = false;
        } else {
            surface.clearInput();
            surface.paused = true;
            menu.setVisibility(View.VISIBLE);
        }
    }

    private void hideSystemUi() {
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    private final Runnable hudTick = new Runnable() {
        @Override
        public void run() {
            try {
                if (surface != null && surface.renderer.ready) {
                    Native.hud(hud);
                    String msg = Native.message();
                    String status = hud[7] > 0.5f
                            ? String.format(Locale.US, "ЗАКАЗ ВЫПОЛНЕН +%.0f $", hud[9])
                            : String.format(Locale.US, "кузов %d/3   ремни %d", (int) hud[8], (int) hud[2]);
                    hudText.setText(String.format(Locale.US,
                            "%3.0f км/ч  [%s]  %s\nурон %.0f%%   $%.0f\n%s",
                            hud[0], REGION_NAMES[region], status, hud[3] * 100.0f, hud[4], msg));
                }
            } catch (Throwable t) {
                hudText.setText("native error: " + t);
            }
            handler.postDelayed(this, 200);
        }
    };

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_UP: surface.gas = down; return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: surface.brake = down; return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: surface.left = down; return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: surface.right = down; return true;
            case KeyEvent.KEYCODE_BUTTON_B: surface.reverse = down; return true;
            case KeyEvent.KEYCODE_BUTTON_X:
                if (down) Native.action(5);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (down) Native.action(2);
                return true;
            case KeyEvent.KEYCODE_BUTTON_A:
                if (down) Native.action(0);
                return true;
            case KeyEvent.KEYCODE_BUTTON_Y:
                if (down && surface != null) surface.renderer.cycleCamera();
                return true;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_BACK:
                if (down) toggleMenu();
                return true;
            default:
                break;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (surface != null && surface.renderer.ready) {
            Native.hud(hud);
            prefs.edit().putFloat("money", hud[4]).putInt("region", region).apply();
        }
        if (surface != null) surface.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemUi();
        if (surface != null) surface.onResume();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(hudTick);
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }
}
