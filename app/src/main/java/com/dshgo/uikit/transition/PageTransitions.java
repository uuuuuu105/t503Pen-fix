package com.dshgo.uikit.transition;

import android.view.View;
import android.view.ViewGroup;

import com.dshgo.uikit.core.Motion;
import com.dshgo.uikit.core.Ui;

/** 页面进场/退场：淡入 + 上移 + 轻微缩放，时长走 Motion。 */
public final class PageTransitions {

    private PageTransitions() {
    }

    public static void pushIn(View v) {
        if (v == null) return;
        v.animate().cancel();
        v.setAlpha(0f);
        v.setTranslationY(Ui.dp(v, 14));
        v.setScaleX(0.99f);
        v.setScaleY(0.99f);
        v.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                .setDuration(Motion.SIZE).setInterpolator(Motion.EASE).start();
    }

    public static void popOut(View v, Runnable end) {
        if (v == null) return;
        v.animate().cancel();
        v.animate().alpha(0f).translationY(Ui.dp(v, 8))
                .setDuration(Motion.POS).setInterpolator(Motion.EASE)
                .withEndAction(end).start();
    }

    /** 子项依次进场：给列表用。 */
    public static void stagger(final ViewGroup group, final long stepMs) {
        if (group == null) return;
        for (int i = 0; i < group.getChildCount(); i++) {
            final View child = group.getChildAt(i);
            child.setAlpha(0f);
            child.setTranslationY(Ui.dp(child, 10));
            child.animate().alpha(1f).translationY(0f)
                    .setDuration(Motion.SIZE).setInterpolator(Motion.EASE)
                    .setStartDelay(i * stepMs).start();
        }
    }
}
