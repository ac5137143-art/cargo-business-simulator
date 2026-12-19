package com.cbs.game;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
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

    private GameSurface surface;
    private TextView hudText;
    private FrameLayout root;
    private final float[] hud = new float[16];
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);

        prefs = getSharedPreferences("cbs", Context.MODE_PRIVATE);
        float money = prefs.getFloat("money", 0.0f);

        root = new FrameLayout(this);
        surface = new GameSurface(this, money);
        root.addView(surface, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        hudText = new TextView(this);
        hudText.setTextColor(Color.WHITE);
        hudText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hudText.setBackgroundColor(0x99000000);
        hudText.setPadding(dp(10), dp(6), dp(10), dp(6));
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.LEFT);
        hlp.topMargin = dp(8);
        hlp.leftMargin = dp(8);
        root.addView(hudText, hlp);

        addHoldButton("\u25C0", Gravity.BOTTOM | Gravity.LEFT, 16, 16, 84, 84, FLAG_LEFT);
        addHoldButton("\u25B6", Gravity.BOTTOM | Gravity.LEFT, 108, 16, 84, 84, FLAG_RIGHT);
        addHoldButton("\u25B2", Gravity.BOTTOM | Gravity.RIGHT, 16, 116, 96, 84, FLAG_GAS);
        addHoldButton("\u25BC", Gravity.BOTTOM | Gravity.RIGHT, 120, 16, 96, 84, FLAG_BRAKE);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(dp(132),
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.RIGHT);
        clp.topMargin = dp(8);
        clp.rightMargin = dp(8);
        root.addView(col, clp);
        addActionButton(col, "ПОГРУЗИТЬ", 2);
        addActionButton(col, "РЕМЕНЬ", 0);
        addActionButton(col, "СНЯТЬ РЕМНИ", 1);
        addActionButton(col, "СБРОС МАШИНЫ", 3);
        addActionButton(col, "НОВЫЙ ЗАКАЗ", 4);

        setContentView(root);
        hideSystemUi();

        handler.post(hudTick);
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

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void addHoldButton(String label, int gravity, int marginX, int marginBottom,
                               int w, int h, final int flag) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setIncludeFontPadding(false);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(w), dp(h), gravity);
        if ((gravity & Gravity.RIGHT) != 0) {
            lp.rightMargin = dp(marginX);
        } else {
            lp.leftMargin = dp(marginX);
        }
        lp.bottomMargin = dp(marginBottom);
        b.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    setFlag(flag, true);
                    v.setPressed(true);
                    return true;
                }
                if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    setFlag(flag, false);
                    v.setPressed(false);
                    return true;
                }
                return false;
            }
        });
        root.addView(b, lp);
    }

    private void setFlag(int flag, boolean on) {
        switch (flag) {
            case FLAG_GAS:
                surface.gas = on;
                break;
            case FLAG_BRAKE:
                surface.brake = on;
                break;
            case FLAG_LEFT:
                surface.left = on;
                break;
            case FLAG_RIGHT:
                surface.right = on;
                break;
            default:
                break;
        }
    }

    private void addActionButton(LinearLayout col, String label, final int action) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setIncludeFontPadding(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        lp.topMargin = dp(2);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Native.action(action);
            }
        });
        col.addView(b, lp);
    }

    private final Runnable hudTick = new Runnable() {
        @Override
        public void run() {
            try {
                if (surface != null && surface.renderer.ready) {
                    Native.hud(hud);
                    String msg = Native.message();
                    String status = (hud[7] > 0.5f)
                            ? String.format(Locale.US, "ЗАКАЗ ВЫПОЛНЕН +%.0f $", hud[9])
                            : String.format(Locale.US, "в кузове %d/%d, ремни %d", (int) hud[8], 3, (int) hud[2]);
                    hudText.setText(String.format(Locale.US,
                            "%3.0f км/ч   |   %s\nУрон: %.0f%%   |   натяжение: %.0f Н   |   $%.0f\n%s",
                            hud[0], status, hud[3] * 100.0f, hud[5], hud[4], msg));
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
            case KeyEvent.KEYCODE_DPAD_UP:
                surface.gas = down;
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                surface.brake = down;
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                surface.left = down;
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                surface.right = down;
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (down) {
                    Native.action(2);
                }
                return true;
            case KeyEvent.KEYCODE_BUTTON_A:
                if (down) {
                    Native.action(0);
                }
                return true;
            case KeyEvent.KEYCODE_MENU:
                if (down) {
                    Native.action(3);
                }
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (down) {
                    finish();
                }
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
            prefs.edit().putFloat("money", hud[4]).apply();
        }
        if (surface != null) {
            surface.onPause();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemUi();
        if (surface != null) {
            surface.onResume();
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(hudTick);
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            hideSystemUi();
        }
    }
}
