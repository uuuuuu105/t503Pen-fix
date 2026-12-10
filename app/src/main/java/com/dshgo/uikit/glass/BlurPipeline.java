package com.dshgo.uikit.glass;

import android.graphics.Bitmap;

/**
 * 纯 Java 三次盒式模糊（近似高斯），不依赖 RenderScript。
 * 输入输出都是 ARGB_8888；半径以像素计，内部按降采样后的尺寸工作。
 */
public final class BlurPipeline {

    private BlurPipeline() {
    }

    public static Bitmap blur(Bitmap in, float radiusPx) {
        if (in == null || in.getWidth() < 2 || in.getHeight() < 2) return in;
        int w = in.getWidth(), h = in.getHeight();
        int r = Math.max(1, Math.round(radiusPx));
        Bitmap out = in.copy(Bitmap.Config.ARGB_8888, true);
        int[] px = new int[w * h];
        out.getPixels(px, 0, w, 0, 0, w, h);
        int[] tmp = new int[w * h];
        for (int pass = 0; pass < 3; pass++) {
            boxH(px, tmp, w, h, r);
            boxV(tmp, px, w, h, r);
        }
        out.setPixels(px, 0, w, 0, 0, w, h);
        in.recycle();
        return out;
    }

    private static void boxH(int[] src, int[] dst, int w, int h, int r) {
        int div = r * 2 + 1;
        for (int y = 0; y < h; y++) {
            int base = y * w;
            int a = 0, rr = 0, g = 0, b = 0;
            for (int i = -r; i <= r; i++) {
                int p = src[base + clamp(i, 0, w - 1)];
                a += p >>> 24;
                rr += (p >> 16) & 0xFF;
                g += (p >> 8) & 0xFF;
                b += p & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                dst[base + x] = ((a / div) << 24) | ((rr / div) << 16) | ((g / div) << 8) | (b / div);
                int out = src[base + clamp(x - r, 0, w - 1)];
                int in = src[base + clamp(x + r + 1, 0, w - 1)];
                a += (in >>> 24) - (out >>> 24);
                rr += ((in >> 16) & 0xFF) - ((out >> 16) & 0xFF);
                g += ((in >> 8) & 0xFF) - ((out >> 8) & 0xFF);
                b += (in & 0xFF) - (out & 0xFF);
            }
        }
    }

    private static void boxV(int[] src, int[] dst, int w, int h, int r) {
        int div = r * 2 + 1;
        for (int x = 0; x < w; x++) {
            int a = 0, rr = 0, g = 0, b = 0;
            for (int i = -r; i <= r; i++) {
                int p = src[clamp(i, 0, h - 1) * w + x];
                a += p >>> 24;
                rr += (p >> 16) & 0xFF;
                g += (p >> 8) & 0xFF;
                b += p & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                dst[y * w + x] = ((a / div) << 24) | ((rr / div) << 16) | ((g / div) << 8) | (b / div);
                int out = src[clamp(y - r, 0, h - 1) * w + x];
                int in = src[clamp(y + r + 1, 0, h - 1) * w + x];
                a += (in >>> 24) - (out >>> 24);
                rr += ((in >> 16) & 0xFF) - ((out >> 16) & 0xFF);
                g += ((in >> 8) & 0xFF) - ((out >> 8) & 0xFF);
                b += (in & 0xFF) - (out & 0xFF);
            }
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
