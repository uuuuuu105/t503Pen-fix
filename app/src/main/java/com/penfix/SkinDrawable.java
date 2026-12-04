package com.penfix;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * 用户背景图 + 压暗层 + 发丝边的窗口底板。
 * 背景图不读背后像素，只是自己的一张图，所以没有"全屏模糊"那类问题。
 */
public final class SkinDrawable extends Drawable {

    private final Paint img = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint scrim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path clip = new Path();
    private final Bitmap bitmap;
    private final float radius;
    private final int scrimColor;

    public SkinDrawable(Bitmap bmp, float radiusPx, int scrimColor) {
        bitmap = bmp;
        radius = radiusPx;
        this.scrimColor = scrimColor;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(1f);
        line.setColor(0x553F4A57);
        if (bmp != null) {
            img.setShader(new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        }
    }

    @Override
    public void draw(Canvas cv) {
        box.set(getBounds());
        clip.reset();
        clip.addRoundRect(box, radius, radius, Path.Direction.CW);
        cv.save();
        cv.clipPath(clip);
        if (bitmap != null) {
            // center-crop
            float scale = Math.max(box.width() / bitmap.getWidth(), box.height() / bitmap.getHeight());
            Matrix m = new Matrix();
            m.setScale(scale, scale);
            m.postTranslate(box.left + (box.width() - bitmap.getWidth() * scale) / 2f,
                    box.top + (box.height() - bitmap.getHeight() * scale) / 2f);
            img.getShader().setLocalMatrix(m);
            cv.drawRect(box, img);
        }
        scrim.setColor(scrimColor);
        cv.drawRect(box, scrim);
        cv.restore();
        cv.drawRoundRect(box, radius, radius, line);
    }

    @Override
    public void setAlpha(int alpha) {
        scrim.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(android.graphics.ColorFilter cf) {
        scrim.setColorFilter(cf);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return android.graphics.PixelFormat.TRANSLUCENT;
    }
}
