package com.penfix;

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

/**
 * 把任意已有的圆角 Drawable 裁进超椭圆路径。
 *
 * 直接用 SquircleDrawable 重建会丢渐变、描边、ripple、selector 状态；
 * 这里只加一层裁剪，原 Drawable 的颜色/状态/按压反馈全部保留。
 */
public class SquircleClipDrawable extends DrawableWrapper {

    private final float radius;
    private final Path path = new Path();
    private final RectF box = new RectF();
    private final Paint mask = new Paint(Paint.ANTI_ALIAS_FLAG);

    public SquircleClipDrawable(Drawable content, float radiusPx) {
        super(content);
        radius = radiusPx;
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
        path.addPath(Squircle.path(box, radius));
        // clipPath 在硬件层没有抗锯齿，圆角边缘会起毛；用 saveLayer + DST_IN 做带抗锯齿的遮罩。
        int save = canvas.saveLayer(box, null);
        super.draw(canvas);
        mask.setColor(Color.BLACK);
        mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        canvas.drawPath(path, mask);
        canvas.restoreToCount(save);
    }
}
