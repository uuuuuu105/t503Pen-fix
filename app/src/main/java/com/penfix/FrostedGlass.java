package com.penfix;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.BitmapShader;
import android.graphics.drawable.Drawable;

/**
 * 毛玻璃（哑光磨砂）底板。
 *
 * 不读背后的像素——悬浮窗是 TYPE_APPLICATION_OVERLAY，系统根本不把下层内容给到我们，
 * 之前用 FLAG_BLUR_BEHIND 让合成器代劳，结果在平板上把整屏都糊了，所以整条路砍掉。
 * 这里只做一件事：一层半透明的实色 + 极细的磨砂颗粒 + 一圈发丝描边。
 * 视觉上是"毛玻璃"，物理上它只是块不透明的板，永远不会传染整个屏幕。
 */
public final class FrostedGlass extends Drawable {

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grain = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final float density;

    private float radius;
    private int tint = 0xF20E1319;
    private Bitmap grainTex;
    /** 尺寸动画期间用普通圆角矩形，跳过每帧超椭圆采样。 */
    private boolean fast;
    private android.graphics.Path shapeCache;
    private int cacheW = -1, cacheH = -1;
    private float cacheRadius = -1f;

    public FrostedGlass(float density) {
        this.density = density;
        radius = 16f * density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Math.max(1f, 1f * density));
        line.setColor(0x333F4A57);
    }

    public FrostedGlass setRadiusDp(float dp, float dens) {
        radius = dp * dens;
        return this;
    }

    public FrostedGlass setBaseTint(int color) {
        tint = color;
        invalidateSelf();
        return this;
    }

    /** 灵动岛有 RGB 灯带压在外缘，底板不要再画自己的发丝线，否则会露出一条浅缝。 */
    public FrostedGlass setHairlineColor(int color) {
        line.setColor(color);
        invalidateSelf();
        return this;
    }

    public FrostedGlass setFast(boolean value) {
        if (fast == value) return this;
        fast = value;
        invalidateSelf();
        return this;
    }

    /** 64×64 的随机透明噪点，平铺成细磨砂面。只生成一次。 */
    private void ensureGrain() {
        if (grainTex != null) return;
        int n = 64;
        Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        int[] px = new int[n * n];
        java.util.Random r = new java.util.Random(0x9E3779B9L);
        for (int i = 0; i < px.length; i++) {
            int a = (int) (r.nextFloat() * 16);          // 0..15/255 的颗粒
            px[i] = (a << 24) | 0x00FFFFFF;
        }
        b.setPixels(px, 0, n, 0, 0, n, n);
        grainTex = b;
        grain.setShader(new BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
    }

    @Override
    public void draw(Canvas cv) {
        box.set(getBounds());
        fill.setColor(tint);
        if (fast) {
            // 动画帧只走原生圆角矩形，避免每帧重建 112 段超椭圆 Path。
            cv.drawRoundRect(box, radius, radius, fill);
            ensureGrain();
            cv.save();
            cv.clipRect(box);
            cv.drawRect(box, grain);
            cv.restore();
            cv.drawRoundRect(box, radius, radius, line);
            return;
        }
        android.graphics.Path shape = shapePath();
        cv.drawPath(shape, fill);

        ensureGrain();
        cv.save();
        cv.clipPath(shape);
        cv.drawRect(box, grain);
        cv.restore();

        // 只有一圈发丝线，没有内发光/斜面/色散——扁平的边界就靠这条线
        cv.drawPath(shape, line);
    }

    /** 尺寸/圆角没变时复用 Path，避免每次重绘都重新采样超椭圆。 */
    private android.graphics.Path shapePath() {
        int w = Math.round(box.width());
        int h = Math.round(box.height());
        if (shapeCache == null || cacheW != w || cacheH != h || cacheRadius != radius) {
            shapeCache = Squircle.path(box, radius);
            cacheW = w;
            cacheH = h;
            cacheRadius = radius;
        }
        return shapeCache;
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
}
