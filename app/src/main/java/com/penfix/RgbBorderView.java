package com.penfix;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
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
    private final Path ringGlow = new Path();
    private final Path ringCore = new Path();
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
        core.setStyle(Paint.Style.FILL);
        glow.setStyle(Paint.Style.FILL);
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

        long now = SystemClock.uptimeMillis();
        float phase = (now % 6000L) / 6000f * 360f * speed;
        matrix.setRotate(phase, getWidth() / 2f, getHeight() / 2f);
        shader.setLocalMatrix(matrix);

        // 用「外圈减内圈」的环，整条带子都在 View 里面，不靠裁剪。
        // 之前把描边中心压在边界上，外侧半圈被裁掉，左右两侧和圆角就会缺。
        glow.setAlpha(70);
        canvas.drawPath(buildRing(ringGlow, widthPx * 3f), glow);

        core.setAlpha(255);
        canvas.drawPath(buildRing(ringCore, widthPx), core);

        lastFrame = now;
        postInvalidateDelayed(33);
    }

    /** 外沿 = View 边界（圆角 r），内沿 = 向内缩 t（圆角 r-t）。 */
    private Path buildRing(Path ring, float t) {
        float w = getWidth();
        float h = getHeight();
        float max = Math.min(w, h) / 2f;
        if (t > max) t = max - 0.01f;
        ring.reset();
        ring.setFillType(Path.FillType.EVEN_ODD);
        ring.addRoundRect(0, 0, w, h, radiusPx, radiusPx, Path.Direction.CW);
        float ir = Math.max(0, radiusPx - t);
        ring.addRoundRect(t, t, w - t, h - t, ir, ir, Path.Direction.CW);
        return ring;
    }
}
