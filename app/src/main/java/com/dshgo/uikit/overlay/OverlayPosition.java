package com.dshgo.uikit.overlay;

import android.content.Context;
import android.content.SharedPreferences;

/** 悬浮条位置记忆：左/中/右 + 高度。 */
public final class OverlayPosition {

    private static final String PREF = "dshgo_overlay";

    private OverlayPosition() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static void save(Context c, int side, int y, boolean ball) {
        sp(c).edit().putInt("side", side).putInt("y", y).putBoolean("ball", ball).apply();
    }

    public static int side(Context c) {
        return sp(c).getInt("side", SnapCalculator.CENTER);
    }

    public static int y(Context c) {
        return sp(c).getInt("y", 0);
    }

    public static boolean ball(Context c) {
        return sp(c).getBoolean("ball", false);
    }
}
