package com.dshgo.uikit.core;

import android.os.Build;
import android.view.HapticFeedbackConstants;
import android.view.View;

/** dsh-go 的四种触感节奏：完成、等确认、提问、出错。 */
public final class Haptics {

    private Haptics() {
    }

    public static void press(View v) {
        if (v == null) return;
        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY,
                HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
    }

    public static void done(View v) {
        tick(v, HapticFeedbackConstants.CLOCK_TICK);
        later(v, 90, HapticFeedbackConstants.LONG_PRESS);
    }

    public static void confirm(View v) {
        tick(v, HapticFeedbackConstants.CLOCK_TICK);
        later(v, 110, HapticFeedbackConstants.CLOCK_TICK);
    }

    public static void ask(View v) {
        tick(v, HapticFeedbackConstants.CLOCK_TICK);
        later(v, 110, HapticFeedbackConstants.LONG_PRESS);
    }

    public static void error(View v) {
        tick(v, HapticFeedbackConstants.LONG_PRESS);
        later(v, 90, HapticFeedbackConstants.LONG_PRESS);
        later(v, 180, HapticFeedbackConstants.LONG_PRESS);
    }

    private static void tick(View v, int type) {
        if (v == null) return;
        v.performHapticFeedback(type, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
    }

    private static void later(final View v, long delay, final int type) {
        if (v == null) return;
        v.postDelayed(new Runnable() {
            @Override
            public void run() {
                tick(v, type);
            }
        }, delay);
    }

    static boolean supported() {
        return Build.VERSION.SDK_INT >= 21;
    }
}
