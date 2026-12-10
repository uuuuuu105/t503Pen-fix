package com.dshgo.uikit.core;

import android.content.Context;
import android.graphics.Color;
import android.util.TypedValue;
import android.view.View;

/** 尺寸换算：全库只用 dp/sp，不读死屏幕密度。 */
public final class Ui {

    private Ui() {
    }

    public static float density(Context c) {
        return c.getResources().getDisplayMetrics().density;
    }

    public static int dp(Context c, float v) {
        return Math.round(v * density(c));
    }

    public static int dp(View v, float x) {
        return Math.round(x * v.getResources().getDisplayMetrics().density);
    }

    public static int sp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v,
                c.getResources().getDisplayMetrics()));
    }

    public static float clamp(float v, float a, float b) {
        return v < a ? a : (v > b ? b : v);
    }

    public static int clamp(int v, int a, int b) {
        return v < a ? a : (v > b ? b : v);
    }

    public static int lerpColor(int a, int b, float t) {
        t = clamp(t, 0f, 1f);
        return Color.argb(
                Math.round(Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t),
                Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    /** 在 color 上叠一层 alpha 的蒙版。 */
    public static int alpha(int color, float a) {
        return (color & 0x00FFFFFF) | (Math.round(255f * clamp(a, 0f, 1f)) << 24);
    }
}
