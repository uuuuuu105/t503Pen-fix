package com.penfix;

import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

/** 全局缓动曲线：所有窗口/面板/气泡过渡统一走这里，避免默认线性或各写一套。 */
public final class Anim {
    /** iOS 式 ease-out-strong，适合位移、尺寸、边框形变。 */
    public static final Interpolator EASE = new PathInterpolator(0.23f, 1f, 0.32f, 1f);
    /** 标准对称缓动，适合淡入淡出。 */
    public static final Interpolator EASE_IN_OUT = new PathInterpolator(0.4f, 0f, 0.2f, 1f);
    /** 收拢：先慢后快。 */
    public static final Interpolator EASE_IN = new PathInterpolator(0.4f, 0f, 1f, 1f);
    /** 释放：先快后慢。 */
    public static final Interpolator EASE_OUT = new PathInterpolator(0f, 0f, 0.2f, 1f);

    private Anim() {
    }
}
