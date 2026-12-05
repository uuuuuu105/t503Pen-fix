package com.penfix;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** 用超椭圆路径画背景，给编辑器按钮/对话框做苹果式自然圆角。 */
public class SquircleDrawable extends Drawable {

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF box = new RectF();
    private float radius;
    private boolean dirty = true;

    public SquircleDrawable(int color, int strokeColor, float strokeWidth, float radiusPx) {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(color);
        line.setStyle(Paint.Style.STROKE);
        line.setColor(strokeColor);
        line.setStrokeWidth(strokeWidth);
        radius = radiusPx;
    }

    @Override
    public void draw(Canvas canvas) {
        if (dirty) {
            box.set(getBounds());
            path.reset();
            path.addPath(Squircle.path(box, radius));
            dirty = false;
        }
        if (fill.getAlpha() > 0) canvas.drawPath(path, fill);
        if (line.getAlpha() > 0 && line.getStrokeWidth() > 0f) canvas.drawPath(path, line);
    }

    @Override
    public void setAlpha(int alpha) {
        fill.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        fill.setColorFilter(cf);
        line.setColorFilter(cf);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        dirty = true;
    }
}
