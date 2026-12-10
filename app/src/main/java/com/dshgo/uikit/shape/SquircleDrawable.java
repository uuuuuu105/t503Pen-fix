package com.dshgo.uikit.shape;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import com.dshgo.uikit.core.Ui;

/** 实色/描边超椭圆底板。 */
public class SquircleDrawable extends Drawable {

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path path = new Path();
    private final float density;
    private float radiusDp = 22f;
    private boolean hasStroke;

    public SquircleDrawable(Context c, int color, float radiusDp) {
        density = Ui.density(c);
        this.radiusDp = radiusDp;
        fill.setColor(color);
        stroke.setStyle(Paint.Style.STROKE);
    }

    public SquircleDrawable setColor(int color) {
        fill.setColor(color);
        invalidateSelf();
        return this;
    }

    public int color() {
        return fill.getColor();
    }

    public SquircleDrawable setRadiusDp(float dp) {
        radiusDp = dp;
        invalidateSelf();
        return this;
    }

    public SquircleDrawable setStroke(float widthDp, int color) {
        hasStroke = widthDp > 0;
        stroke.setStrokeWidth(Math.max(0f, widthDp * density));
        stroke.setColor(color);
        invalidateSelf();
        return this;
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        box.set(b);
        path.reset();
        path.addPath(Squircle.path(box, radiusDp * density));
        canvas.drawPath(path, fill);
        if (hasStroke) canvas.drawPath(path, stroke);
    }

    @Override
    public void setAlpha(int alpha) {
        fill.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        fill.setColorFilter(cf);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
