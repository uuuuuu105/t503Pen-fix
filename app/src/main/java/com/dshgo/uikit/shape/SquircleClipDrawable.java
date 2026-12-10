package com.dshgo.uikit.shape;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;

/** 把任意 Drawable 裁进超椭圆（保留原颜色、状态与按压反馈）。 */
public class SquircleClipDrawable extends DrawableWrapper {

    private final float radiusPx;
    private final Path path = new Path();
    private final RectF box = new RectF();
    private final Paint mask = new Paint(Paint.ANTI_ALIAS_FLAG);

    public SquircleClipDrawable(Drawable content, float radiusPx) {
        super(content);
        this.radiusPx = radiusPx;
        mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) {
            super.draw(canvas);
            return;
        }
        box.set(b);
        path.reset();
        path.addPath(Squircle.path(box, radiusPx));
        int save = canvas.saveLayer(box, null);
        super.draw(canvas);
        mask.setColor(Color.BLACK);
        canvas.drawPath(path, mask);
        canvas.restoreToCount(save);
    }
}
