package com.penfix;

import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

/**
 * 全局动效口径：iOS 那种「先冲出去再慢慢收」的曲线。
 * 位置 160ms、尺寸 240ms、形状 260ms，页面进场统一 240ms。
 */
public final class Motion {

    public static final Interpolator EASE = new PathInterpolator(0.23f, 1.0f, 0.32f, 1.0f);
    public static final long POS = 160;
    public static final long SHAPE = 260;
    public static final long SIZE = 240;

    private Motion() {
    }

    /** 页面进场：淡入 + 下移 10dp 归位。 */
    public static void enter(View v) {
        if (v == null) return;
        v.animate().cancel();
        v.setAlpha(0f);
        v.setTranslationY(dp(v, 10f));
        v.animate().alpha(1f).translationY(0f).setDuration(SIZE).setInterpolator(EASE).start();
    }

    /** 点按反馈：先缩到 0.96，再弹回。 */
    public static void press(final View v) {
        if (v == null) return;
        v.animate().cancel();
        v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(80).setInterpolator(EASE)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        if (v == null) return;
                        v.animate().scaleX(1f).scaleY(1f).setDuration(160)
                                .setInterpolator(EASE).start();
                    }
                }).start();
    }

    static int dp(View v, float dp) {
        return Math.round(dp * v.getResources().getDisplayMetrics().density);
    }
}
