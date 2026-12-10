package com.dshgo.uikit.core;

import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;

/** 全库唯一动效来源。 */
public final class Motion {

    public static final long POS = 160;    // 位移
    public static final long SIZE = 240;   // 尺寸 / 展开
    public static final long SHAPE = 260;  // 圆角 / 描边 / 着色
    public static final long LONG = 420;   // 大段转场

    public static final Interpolator EASE = new PathInterpolator(0.23f, 1f, 0.32f, 1f);

    /** 面板/大块位移的收尾：比 EASE 多留一段尾巴，最后一段落得更缓。 */
    public static final Interpolator DOCK = new PathInterpolator(0.22f, 1f, 0.72f, 1f);

    private static final Interpolator SPRING = new OvershootInterpolator(1.15f);
    /** 悬浮件轻回弹：约 5% 过冲，不是按钮那种橡皮筋。 */
    private static final Interpolator REBOUND = new OvershootInterpolator(1.15f);

    private Motion() {
    }

    public static Interpolator spring() {
        return SPRING;
    }

    public static Interpolator rebound() {
        return REBOUND;
    }

    /** 进场：淡入 + 上移。 */
    public static void enter(View v) {
        if (v == null) return;
        v.animate().cancel();
        v.setAlpha(0f);
        v.setTranslationY(Ui.dp(v, 10));
        v.animate().alpha(1f).translationY(0f)
                .setDuration(SIZE).setInterpolator(EASE).start();
    }

    /** 按下：缩到 0.96 并停在按下态，等抬手再弹回。 */
    public static void pressDown(View v) {
        if (v == null) return;
        v.animate().cancel();
        v.animate().scaleX(0.96f).scaleY(0.96f)
                .setDuration(POS / 2).setInterpolator(EASE).start();
    }

    /** 抬手：弹回原尺寸。 */
    public static void pressUp(View v) {
        if (v == null) return;
        v.animate().cancel();
        v.animate().scaleX(1f).scaleY(1f)
                .setDuration(POS).setInterpolator(EASE).start();
    }

    /** 按下回弹（没有按住态的一次性反馈）。 */
    public static void press(final View v) {
        if (v == null) return;
        v.animate().cancel();
        v.animate().scaleX(0.96f).scaleY(0.96f)
                .setDuration(POS / 2).setInterpolator(EASE)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        if (v == null) return;
                        v.animate().scaleX(1f).scaleY(1f)
                                .setDuration(POS).setInterpolator(EASE).start();
                    }
                }).start();
    }
}
