package com.penfix;

import android.graphics.Path;
import android.graphics.RectF;

/**
 * 仿 iOS 的连续圆角：用超椭圆曲线代替普通四分之一圆。
 *
 * 普通圆角在直线与圆弧的接缝处曲率突变，放大看会“顿”一下；
 * 超椭圆 |x/r|^n + |y/r|^n = 1 的曲率过渡更连续，n 取 4 左右接近苹果图标/卡片的观感。
 * 胶囊（宽高不等且半径为短边一半）也走超椭圆端头，不再退回半圆；
 * 只有真正等宽的圆形保留正圆。
 */
public final class Squircle {

    /** 每个角的采样段数；段数越高，放大后越平滑。 */
    private static final int SEGMENTS = 28;
    /** 超椭圆指数，4.2 比标准 4 稍收一点，接近 iOS 卡片。 */
    private static final float EXPONENT = 4.2f;

    private Squircle() {
    }

    public static Path path(RectF r, float radius) {
        Path p = new Path();
        if (r == null || r.width() <= 0f || r.height() <= 0f) {
            return p;
        }
        float max = Math.min(r.width(), r.height()) / 2f;
        float rad = Math.max(0f, Math.min(radius, max));
        if (rad <= 0.01f) {
            p.addRect(r, Path.Direction.CW);
            return p;
        }
        if (rad >= max - 0.01f) {
            // 正圆/近正圆仍然画圆；宽高不等的胶囊端头继续走下面的超椭圆采样。
            if (Math.abs(r.width() - r.height()) <= 0.5f) {
                p.addOval(r, Path.Direction.CW);
                return p;
            }
        }

        float l = r.left, t = r.top, rr = r.right, b = r.bottom;
        p.moveTo(l + rad, t);
        p.lineTo(rr - rad, t);
        corner(p, rr - rad, t + rad, rad, -90f, 0f);

        p.lineTo(rr, b - rad);
        corner(p, rr - rad, b - rad, rad, 0f, 90f);

        p.lineTo(l + rad, b);
        corner(p, l + rad, b - rad, rad, 90f, 180f);

        p.lineTo(l, t + rad);
        corner(p, l + rad, t + rad, rad, 180f, 270f);
        p.close();
        return p;
    }

    private static void corner(Path p, float cx, float cy, float rad,
                               float startDeg, float endDeg) {
        for (int i = 1; i <= SEGMENTS; i++) {
            double a = Math.toRadians(startDeg + (endDeg - startDeg) * i / SEGMENTS);
            double cos = Math.cos(a);
            double sin = Math.sin(a);
            float x = (float) (Math.signum(cos) * Math.pow(Math.abs(cos), 2.0 / EXPONENT) * rad);
            float y = (float) (Math.signum(sin) * Math.pow(Math.abs(sin), 2.0 / EXPONENT) * rad);
            p.lineTo(cx + x, cy + y);
        }
    }
}
