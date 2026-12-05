package com.penfix;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

/**
 * 悬浮窗四周的 RGB 灯带。
 *
 * 不能真画到窗口外面：overlay 的窗口边界就是这块 View 的边界，越界会被裁掉，
 * 所以灯带是贴着窗口内缘的一圈描边，外面再叠一层低透明度粗描边当辉光。
 *
 * 颜色用 SweepGradient 绕中心铺一圈，旋转矩阵随时间转，看起来就是流动的彩虹。
 */
public class RgbBorderView extends View {

    private static final int[] RAINBOW = {
            0xFFFF3B30, 0xFFFF9500, 0xFFFFE100, 0xFF34C759,
            0xFF00E5FF, 0xFF0A84FF, 0xFFAF52DE, 0xFFFF2D55, 0xFFFF3B30
    };

    private final Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final RectF rect = new RectF();

    private SweepGradient shader;
    private float radiusPx;
    private float widthPx = 0;
    private float speed = 1f;
    private boolean running;
    private long lastFrame;

    public RgbBorderView(Context c) {
        this(c, null);
    }

    public RgbBorderView(Context c, AttributeSet a) {
        super(c, a);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        core.setStyle(Paint.Style.STROKE);
        glow.setStyle(Paint.Style.STROKE);
    }

    /** on=false 时彻底不画、不重绘，省电。 */
    public void configure(int radiusDp, int widthDp, float speed, boolean on) {
        float d = getResources().getDisplayMetrics().density;
        radiusPx = radiusDp * d;
        widthPx = Math.max(0, widthDp) * d;
        this.speed = speed <= 0 ? 1f : speed;
        boolean changed = on != running;
        running = on;
        if (changed) {
            if (running) {
                lastFrame = 0;
                postInvalidateOnAnimation();
            } else {
                invalidate();
            }
        } else if (running) {
            invalidate();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (w > 0 && h > 0) {
            shader = new SweepGradient(w / 2f, h / 2f, RAINBOW, null);
            core.setShader(shader);
            glow.setShader(shader);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!running || widthPx <= 0 || shader == null || getWidth() == 0) return;

        // 描边中心线压在视图边缘上，外半圈被裁掉，留下的带宽正好 = widthPx，
        // 紧贴窗口外沿，不会在灯带外面再露出一圈底板。
        float inset = -0.5f;
        rect.set(inset, inset, getWidth() - inset, getHeight() - inset);

        // 一圈 6 秒，speed 倍率；限制到 30fps，60fps 对这层没意义
        long now = SystemClock.uptimeMillis();
        float phase = (now % 6000L) / 6000f * 360f * speed;
        matrix.setRotate(phase, getWidth() / 2f, getHeight() / 2f);
        shader.setLocalMatrix(matrix);

        glow.setStrokeWidth(widthPx * 6f);
        glow.setAlpha(70);
        canvas.drawRoundRect(rect, radiusPx, radiusPx, glow);

        core.setStrokeWidth(widthPx * 2f);
        core.setAlpha(255);
        canvas.drawRoundRect(rect, radiusPx, radiusPx, core);

        lastFrame = now;
        postInvalidateDelayed(33);
    }
}
