package com.penfix;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * 悬浮圆钮的绘制：一枚玻璃球，可以换成用户导入的图片，运行时外圈变绿。
 *
 * 用 BitmapShader + drawCircle 而不是 clipPath 裁圆 —— 裁剪路径在硬件层没有抗锯齿，
 * 54dp 的球边缘会看出毛刺。
 */
public final class BallDrawable extends Drawable {

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint head = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path icon = new Path();
    private final RectF box = new RectF();

    private final float density;
    private Bitmap image;
    private boolean running;
    private boolean iconVisible = true;

    public BallDrawable(float density) {
        this.density = density;
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(1.2f * density);
        head.setStyle(Paint.Style.FILL);
    }

    public BallDrawable setImage(Bitmap b) {
        image = b;
        invalidateSelf();
        return this;
    }

    public BallDrawable setRunning(boolean r) {
        if (running != r) {
            running = r;
            invalidateSelf();
        }
        return this;
    }

    /** 有自己的图标时不需要播放/停止图形，只留状态点。 */
    public BallDrawable setIconVisible(boolean v) {
        iconVisible = v;
        invalidateSelf();
        return this;
    }

    @Override
    public void draw(Canvas cv) {
        box.set(getBounds());
        float cx = box.centerX();
        float cy = box.centerY();
        float r = Math.min(box.width(), box.height()) / 2f;

        // 球体
        if (image != null) {
            BitmapShader bs = new BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float scale = Math.max(2 * r / image.getWidth(), 2 * r / image.getHeight());
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(scale, scale);
            m.postTranslate(cx - image.getWidth() * scale / 2f, cy - image.getHeight() * scale / 2f);
            bs.setLocalMatrix(m);
            fill.setShader(bs);
            cv.drawCircle(cx, cy, r, fill);
            fill.setShader(null);
        } else {
            fill.setShader(new LinearGradient(0, box.top, 0, box.bottom,
                    running ? 0xFF1B5340 : 0xFF2A3541,
                    running ? 0xFF0E2A21 : 0xFF141A21, Shader.TileMode.CLAMP));
            cv.drawCircle(cx, cy, r, fill);
            fill.setShader(null);
        }

        // 顶部亮面：玻璃球的体积感
        head.setShader(new LinearGradient(0, box.top + r * 0.18f, 0, cy,
                running ? 0x40F3FFE9 : 0x33FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        cv.save();
        cv.scale(0.78f, 0.62f, cx, cy);
        cv.drawCircle(cx, cy - r * 0.28f, r * 0.92f, head);
        cv.restore();
        head.setShader(null);

        // 图标
        if (image == null && iconVisible) {
            icon.reset();
            float s = r * 0.52f;
            if (running) {
                icon.addRoundRect(new RectF(cx - s * 0.8f, cy - s * 0.8f, cx + s * 0.8f, cy + s * 0.8f),
                        s * 0.22f, s * 0.22f, Path.Direction.CW);
            } else {
                icon.moveTo(cx - s * 0.62f, cy - s * 0.92f);
                icon.lineTo(cx + s * 0.95f, cy);
                icon.lineTo(cx - s * 0.62f, cy + s * 0.92f);
                icon.close();
            }
            shot.setColor(running ? 0xFF7BF7C4 : 0xFFDCE7F0);
            cv.drawPath(icon, shot);
        }

        // 外圈
        ring.setColor(running ? 0x8C7BF7C4 : 0x665F6E7C);
        cv.drawCircle(cx, cy, r - ring.getStrokeWidth() / 2f, ring);

        // 自带动图时，右下角补一个状态点
        if (image != null && running) {
            shot.setColor(0xFF7BF7C4);
            cv.drawCircle(box.right - r * 0.30f, box.bottom - r * 0.30f, r * 0.16f, shot);
        }
    }

    @Override
    public void setAlpha(int alpha) {
        fill.setAlpha(alpha);
        ring.setAlpha(alpha);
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
