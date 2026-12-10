package com.dshgo.uikit.core;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import com.dshgo.uikit.shape.Squircle;

/** 画图小工具：超椭圆、文字居中。 */
public final class Draw {

    private static final Path P = new Path();

    private Draw() {
    }

    public static Path squircle(RectF box, float radiusPx) {
        P.reset();
        P.addPath(Squircle.path(box, radiusPx));
        return P;
    }

    public static void fillSquircle(Canvas c, RectF box, float radiusPx, Paint p) {
        c.drawPath(squircle(box, radiusPx), p);
    }

    public static void strokeSquircle(Canvas c, RectF box, float radiusPx, Paint p) {
        c.drawPath(squircle(box, radiusPx), p);
    }

    /** 让文字在 box 里垂直居中时用的 baseline。 */
    public static float baseline(Paint p, RectF box) {
        Paint.FontMetrics fm = p.getFontMetrics();
        return box.centerY() - (fm.ascent + fm.descent) / 2f;
    }
}
