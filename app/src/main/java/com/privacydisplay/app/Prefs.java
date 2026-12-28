package com.privacydisplay.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

public final class Prefs {
    public static final String PREF_NAME = "privacy_display_prefs";

    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_MODE = "mode";
    public static final String KEY_DARKNESS = "darkness";       // 15..100
    public static final String KEY_SIDE_WIDTH = "side_width";   // 10..48 (% per side)
    public static final String KEY_SOFTNESS = "softness";       // 0..100
    public static final String KEY_KEYBOARD_PCT = "kb_pct";     // 20..55 (% from bottom)
    public static final String KEY_TINT = "tint";
    public static final String KEY_TILT_ENABLED = "tilt_enabled";
    public static final String KEY_BUBBLE_ENABLED = "bubble_enabled";
    public static final String KEY_KEEP_TOUCH = "keep_touch";
    public static final String KEY_BUBBLE_X = "bubble_x";
    public static final String KEY_BUBBLE_Y = "bubble_y";

    public static final int MODE_VIGNETTE = 0;
    public static final int MODE_CURTAIN = 1;
    public static final int MODE_KEYBOARD = 2;
    public static final int MODE_LOUVERS = 3;
    public static final int MODE_FULL = 4;

    public static final int TINT_BLACK = 0;
    public static final int TINT_NAVY = 1;
    public static final int TINT_WARM = 2;

    public static final int PRESET_LIGHT = 0;
    public static final int PRESET_BALANCED = 1;
    public static final int PRESET_MAX = 2;

    private final SharedPreferences sp;

    public Prefs(Context context) {
        this.sp = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public SharedPreferences raw() {
        return sp;
    }

    public boolean isEnabled() {
        return sp.getBoolean(KEY_ENABLED, false);
    }

    public void setEnabled(boolean enabled) {
        sp.edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    public int getMode() {
        return sp.getInt(KEY_MODE, MODE_VIGNETTE);
    }

    public void setMode(int mode) {
        sp.edit().putInt(KEY_MODE, clamp(mode, MODE_VIGNETTE, MODE_FULL)).apply();
    }

    public int getDarkness() {
        return sp.getInt(KEY_DARKNESS, 70);
    }

    public void setDarkness(int darkness) {
        sp.edit().putInt(KEY_DARKNESS, clamp(darkness, 15, 100)).apply();
    }

    public int getSideWidth() {
        return sp.getInt(KEY_SIDE_WIDTH, 28);
    }

    public void setSideWidth(int widthPct) {
        sp.edit().putInt(KEY_SIDE_WIDTH, clamp(widthPct, 10, 48)).apply();
    }

    public int getSoftness() {
        return sp.getInt(KEY_SOFTNESS, 55);
    }

    public void setSoftness(int softness) {
        sp.edit().putInt(KEY_SOFTNESS, clamp(softness, 0, 100)).apply();
    }

    public int getKeyboardPct() {
        return sp.getInt(KEY_KEYBOARD_PCT, 38);
    }

    public void setKeyboardPct(int pct) {
        sp.edit().putInt(KEY_KEYBOARD_PCT, clamp(pct, 20, 55)).apply();
    }

    public int getTint() {
        return sp.getInt(KEY_TINT, TINT_BLACK);
    }

    public void setTint(int tint) {
        sp.edit().putInt(KEY_TINT, clamp(tint, TINT_BLACK, TINT_WARM)).apply();
    }

    public boolean isTiltEnabled() {
        return sp.getBoolean(KEY_TILT_ENABLED, false);
    }

    public void setTiltEnabled(boolean enabled) {
        sp.edit().putBoolean(KEY_TILT_ENABLED, enabled).apply();
    }

    public boolean isBubbleEnabled() {
        return sp.getBoolean(KEY_BUBBLE_ENABLED, false);
    }

    public void setBubbleEnabled(boolean enabled) {
        sp.edit().putBoolean(KEY_BUBBLE_ENABLED, enabled).apply();
    }

    public boolean isKeepTouchSafe() {
        return sp.getBoolean(KEY_KEEP_TOUCH, true);
    }

    public void setKeepTouchSafe(boolean safe) {
        sp.edit().putBoolean(KEY_KEEP_TOUCH, safe).apply();
    }

    public int getBubbleX(int defaultVal) {
        return sp.getInt(KEY_BUBBLE_X, defaultVal);
    }

    public int getBubbleY(int defaultVal) {
        return sp.getInt(KEY_BUBBLE_Y, defaultVal);
    }

    public void setBubblePos(int x, int y) {
        sp.edit().putInt(KEY_BUBBLE_X, x).putInt(KEY_BUBBLE_Y, y).apply();
    }

    public void applyPreset(int preset) {
        SharedPreferences.Editor ed = sp.edit();
        if (preset == PRESET_LIGHT) {
            ed.putInt(KEY_MODE, MODE_VIGNETTE)
              .putInt(KEY_DARKNESS, 48)
              .putInt(KEY_SIDE_WIDTH, 22)
              .putInt(KEY_SOFTNESS, 70);
        } else if (preset == PRESET_MAX) {
            ed.putInt(KEY_MODE, MODE_KEYBOARD)
              .putInt(KEY_DARKNESS, 92)
              .putInt(KEY_SIDE_WIDTH, 34)
              .putInt(KEY_SOFTNESS, 32)
              .putInt(KEY_KEYBOARD_PCT, 42);
        } else {
            // Balanced
            ed.putInt(KEY_MODE, MODE_VIGNETTE)
              .putInt(KEY_DARKNESS, 72)
              .putInt(KEY_SIDE_WIDTH, 28)
              .putInt(KEY_SOFTNESS, 52);
        }
        ed.apply();
    }

    public int getTintBaseColor() {
        switch (getTint()) {
            case TINT_NAVY:
                return Color.rgb(4, 9, 24);
            case TINT_WARM:
                return Color.rgb(24, 12, 2);
            case TINT_BLACK:
            default:
                return Color.BLACK;
        }
    }

    public static String getModeLabel(Context ctx, int mode) {
        switch (mode) {
            case MODE_CURTAIN:
                return ctx.getString(R.string.mode_curtain);
            case MODE_KEYBOARD:
                return ctx.getString(R.string.mode_keyboard);
            case MODE_LOUVERS:
                return ctx.getString(R.string.mode_louvers);
            case MODE_FULL:
                return ctx.getString(R.string.mode_full);
            case MODE_VIGNETTE:
            default:
                return ctx.getString(R.string.mode_vignette);
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
