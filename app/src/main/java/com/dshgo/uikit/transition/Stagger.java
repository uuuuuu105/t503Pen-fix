package com.dshgo.uikit.transition;

import android.view.View;
import android.view.ViewGroup;

import com.dshgo.uikit.core.Motion;
import com.dshgo.uikit.core.Ui;

/**
 * 列表依次进场：从上到下逐个浮现，每个都从透明淡入并轻微上浮。
 * 用于「Agent 预设」这种一列卡片的页面。
 */
public final class Stagger {

    private Stagger() {
    }

    public static void play(ViewGroup group) {
        play(group, 45);
    }

    public static void play(ViewGroup group, long stepMs) {
        if (group == null) return;
        int n = group.getChildCount();
        for (int i = 0; i < n; i++) {
            final View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            child.animate().cancel();
            child.setAlpha(0f);
            child.setTranslationY(Ui.dp(child, 14));
            child.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(Motion.SIZE)
                    .setInterpolator(Motion.DOCK)
                    .setStartDelay(i * stepMs)
                    .start();
        }
    }
}
