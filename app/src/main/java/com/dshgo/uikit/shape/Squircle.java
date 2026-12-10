package com.dshgo.uikit.shape;

import android.graphics.Path;
import android.graphics.RectF;

/** 超椭圆（连续圆角）路径：|x/r|^n + |y/r|^n = 1，n≈4.2 接近 iOS 观感。 */
public final class Squircle {

    private static final int SEGMENTS = 28;
    private static final float EXPONENT = 4.2f;

    private Squircle() {
    }

    public static Path path(RectF r, float radius) {
        return path(r, radius, 0f, 0f, 0f, 0f);
    }

    /** 每角可单独指定半径；0 表示取 radius。 */
    public static Path path(RectF r, float radius, float tl, float tr, float br, float bl) {
        Path p = new Path();
        if (r == null || r.width() <= 0f || r.height() <= 0f) return p;
        float max = Math.min(r.width(), r.height()) / 2f;
        float base = Math.max(0f, Math.min(radius, max));
        float rtl = tl > 0 ? Math.min(tl, max) : base;
        float rtr = tr > 0 ? Math.min(tr, max) : base;
        float rbr = br > 0 ? Math.min(br, max) : base;
        float rbl = bl > 0 ? Math.min(bl, max) : base;
        if (rtl + rtr + rbr + rbl <= 0.01f) {
            p.addRect(r, Path.Direction.CW);
            return p;
        }
        float l = r.left, t = r.top, rr = r.right, b = r.bottom;
        p.moveTo(l + rtl, t);
        p.lineTo(rr - rtr, t);
        corner(p, rr - rtr, t + rtr, rtr, -90f, 0f);
        p.lineTo(rr, b - rbr);
        corner(p, rr - rbr, b - rbr, rbr, 0f, 90f);
        p.lineTo(l + rbl, b);
        corner(p, l + rbl, b - rbl, rbl, 90f, 180f);
        p.lineTo(l, t + rtl);
        corner(p, l + rtl, t + rtl, rtl, 180f, 270f);
        p.close();
        return p;
    }

    private static void corner(Path p, float cx, float cy, float rad, float from, float to) {
        if (rad <= 0.01f) {
            p.lineTo(cx, cy);
            return;
        }
        for (int i = 1; i <= SEGMENTS; i++) {
            double a = Math.toRadians(from + (to - from) * i / SEGMENTS);
            double cos = Math.cos(a), sin = Math.sin(a);
            p.lineTo(cx + (float) (Math.signum(cos) * Math.pow(Math.abs(cos), 2.0 / EXPONENT) * rad),
                    cy + (float) (Math.signum(sin) * Math.pow(Math.abs(sin), 2.0 / EXPONENT) * rad));
        }
    }
}
