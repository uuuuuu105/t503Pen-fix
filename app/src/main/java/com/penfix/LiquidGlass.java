package com.penfix;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;

/**
 * 液态玻璃表面。
 *
 * 真实物理里「玻璃」由四件事构成：背后景物的模糊、边缘的折射（光在圆角处被弯折，
 * 形成一圈被放大的背景）、镜面高光（细窄的一圈亮边，跟着光源/角度走）、
 * 以及色散（边缘泛出极细的彩边）。Android 上能不能做，取决于三件事：
 *
 *   1) 能不能读到「背后」的像素 —— 应用内可以，把父容器画进 Bitmap 即可；
 *      悬浮窗（TYPE_APPLICATION_OVERLAY）永远读不到，系统不给，这是安全边界，不是权限问题。
 *   2) 能不能做逐像素位移 —— API 33+ 有 RuntimeShader(AGSL) 可以真做折射；
 *      更低的版本只能靠「画一圈渐变假装折射」。
 *   3) 系统合成器给不给跨窗口模糊 —— Window.setBackgroundBlurRadius / FLAG_BLUR_BEHIND，
 *      API 31+ 且要看厂商实现，overlay 上基本无效。
 *
 * 所以这里的策略是：把「一定做得到」的部分做到位（多层光带 + 镜面 + 色散边 + 液态形变），
 * 把「要看机器」的部分做成可选增强，读不到背景时自动降级，不让 UI 塌掉。
 */
public final class LiquidGlass extends Drawable {

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint caustic = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint spec = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float density = 1f;
    private final RectF box = new RectF();
    private final RectF inner = new RectF();

    private float radiusPx = 44f;
    private float depthPx = 26f;   // 边缘光带宽度
    private float phase = 0f;      // 高光角度，0..1 一圈
    private int tint = 0xE60E1319;
    private boolean chromatic = true;
    private boolean blurred = false;

    public LiquidGlass(float density) {
        this.density = density;
        setRadiusDp(16f, density);
        depthPx = 9f * density;
    }

    public LiquidGlass setRadiusDp(float dp, float density) {
        radiusPx = dp * density;
        invalidateSelf();
        return this;
    }

    public LiquidGlass setDepthDp(float dp, float density) {
        depthPx = dp * density;
        invalidateSelf();
        return this;
    }

    /** 底色。玻璃本体必须带一点自己的颜色，否则文字压不住。 */
    public LiquidGlass setBaseTint(int argb) {
        tint = argb;
        invalidateSelf();
        return this;
    }

    /** 高光位置，0..1。由外部在交互时驱动，不做常驻动画（省电，也符合 Reduce Motion）。 */
    public LiquidGlass setPhase(float p) {
        phase = p - (float) Math.floor(p);
        invalidateSelf();
        return this;
    }

    /**
     * 系统是否真的在替我们模糊背景。为 true 时本体可以更透（背后已经是糊的），
     * 为 false 时必须压得更实，否则文字直接叠在别人 App 的内容上。
     */
    public LiquidGlass setBlurred(boolean b) {
        blurred = b;
        invalidateSelf();
        return this;
    }

    /** 色散彩边：只在边缘几像素，肉眼是"玻璃感"而不是"彩虹"。 */
    public LiquidGlass setChromatic(boolean on) {
        chromatic = on;
        invalidateSelf();
        return this;
    }

    @Override
    public void draw(Canvas cv) {
        box.set(getBounds());
        if (box.width() <= 0 || box.height() <= 0) return;

        float rr = Math.min(radiusPx, Math.min(box.width(), box.height()) / 2f);

        // 1. 本体：略透明，靠底色压住后面。用圆角矩形直接画，不用 clipPath
        //    （裁剪路径在硬件层没有抗锯齿，圆角会毛边）
        fill.setStyle(Paint.Style.FILL);
        fill.setShader(null);
        fill.setColor(tint);
        cv.drawRoundRect(box, rr, rr, fill);

        // 2. 边缘折射带：管壁那圈被"弯折"的背景，用内外两层渐变假装
        inner.set(box);
        inner.inset(depthPx * 0.5f, depthPx * 0.5f);
        caustic.setStyle(Paint.Style.STROKE);
        caustic.setStrokeWidth(depthPx);
        float cx = box.centerX(), cy = box.centerY();
        float rmax = Math.max(box.width(), box.height()) * 0.62f;
        int causticPeak = blurred ? 0x2A : 0x38;
        caustic.setShader(new RadialGradient(cx, cy, rmax,
                new int[]{0x00FFFFFF, 0x00FFFFFF, 0x1AFFFFFF, causticPeak << 24 | 0xFEFFFE, 0x0DFFFFFF},
                new float[]{0f, 0.62f, 0.80f, 0.94f, 1f}, Shader.TileMode.CLAMP));
        cv.drawRoundRect(inner, Math.max(0, rr - depthPx * 0.5f), Math.max(0, rr - depthPx * 0.5f), caustic);

        // 3. 顶部斜切高光：玻璃厚度带来的亮面
        sheen.setShader(new LinearGradient(box.left, box.top, box.left, box.top + box.height() * 0.55f,
                0x1CFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        cv.drawRoundRect(box, rr, rr, sheen);

        // 4. 边缘厚度：上亮下暗的竖向渐变，玻璃的"壁"就是这么读出来的
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1f, 1.1f * density));
        rim.setShader(new LinearGradient(0, box.top, 0, box.bottom,
                new int[]{0x73FFFFFF, 0x1FFFFFFF, 0x08FFFFFF, 0x33FFFFFF},
                new float[]{0f, 0.35f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        cv.drawRoundRect(box, rr, rr, rim);

        // 5. 镜面光斑：一段很窄的弧，随 phase 转。均匀一圈亮边就是"白描边"，
        //    真实玻璃只有一处会反光，其余是环境光。
        float ang = phase * 360f;
        spec.setStyle(Paint.Style.STROKE);
        spec.setStrokeWidth(Math.max(1.5f, 1.4f * density));
        int peak = blurred ? 0x80 : 0xA6;
        int[] cols = chromatic
                ? new int[]{0x00FFFFFF, peak << 24 | 0xFFFFFF, 0x00FFFFFF, 0x00FFFFFF,
                            0x33FFFFFF, 0x00FFFFFF}
                : new int[]{0x00FFFFFF, peak << 24 | 0xFFFFFF, 0x00FFFFFF, 0x00FFFFFF,
                            0x26FFFFFF, 0x00FFFFFF};
        float[] pos = {0f, 0.045f, 0.15f, 0.86f, 0.94f, 1f};
        spec.setShader(new SweepGradient(cx, cy, cols, pos));
        cv.save();
        cv.rotate(ang, cx, cy);
        cv.drawRoundRect(box, rr, rr, spec);
        cv.restore();

        // 6. 色散：极细的一道彩边贴在强光斑外侧，模拟不同波长折射率不同
        if (chromatic) {
            spec.setStrokeWidth(Math.max(1f, 0.8f * density));
            spec.setShader(new SweepGradient(cx, cy,
                    new int[]{0x0000FFFF, 0x33FF5FA8, 0x0000FFFF},
                    new float[]{0f, 0.055f, 0.12f}));
            cv.save();
            cv.rotate(ang, cx, cy);
            cv.drawRoundRect(box, rr, rr, spec);
            cv.restore();
        }
    }

    @Override
    public void setAlpha(int alpha) {
        fill.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(android.graphics.ColorFilter cf) {
        fill.setColorFilter(cf);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return android.graphics.PixelFormat.TRANSLUCENT;
    }

    /** 便捷：按底色亮度自动选文字色，避免玻璃上调不出来的对比度。 */
    public static int inkOn(int argb) {
        double lum = (0.2126 * Color.red(argb) + 0.7152 * Color.green(argb) + 0.0722 * Color.blue(argb)) / 255.0;
        return lum > 0.55 ? 0xFF0A0C10 : 0xFFEDF2F7;
    }
}
