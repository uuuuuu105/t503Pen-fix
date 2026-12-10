package com.dshgo.uikit.glass;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.view.View;

import com.dshgo.uikit.shape.Squircle;

import java.lang.ref.WeakReference;
import java.util.ArrayList;

/**
 * 玻璃背景源：把 Activity 内容画进一张复用位图，供 GlassView 采样模糊。
 * 只有注册了 GlassView 才抓帧，并且限制刷新频率。
 */
public final class GlassHost {

    public static final int CAP_NONE = 0;   // 不能模糊（无宿主 / 被 FLAG_SECURE 挡住）
    public static final int CAP_FAKE = 1;   // 只能假玻璃
    public static final int CAP_REAL = 2;   // 可以真模糊

    private static final long MIN_INTERVAL_MS = 33;

    private final WeakReference<View> sourceRef;
    private final ArrayList<WeakReference<GlassView>> views = new ArrayList<WeakReference<GlassView>>();
    private Bitmap shot;
    private int scale = 3;
    private long lastCapture;
    private boolean pending;

    private GlassHost(View source) {
        sourceRef = new WeakReference<View>(source);
    }

    /** 在 Activity.onCreate 里挂一次；默认抓整个内容区（会连玻璃自己一起抓，通常该用下面那个）。 */
    public static GlassHost attach(Activity a) {
        View content = a.findViewById(android.R.id.content);
        return attach(a, content != null ? content : a.getWindow().getDecorView());
    }

    /**
     * 指定背景层：只抓这一层，避免把玻璃自己画进去造成反馈。
     * 背景层一般是壁纸 / 渐变 / 列表内容那一层，玻璃卡片放在它上面。
     */
    public static GlassHost attach(Activity a, View backdrop) {
        GlassHost h = new GlassHost(backdrop);
        GlassLookup.put(a, h);
        return h;
    }

    public int capability() {
        View src = sourceRef.get();
        if (src == null) return CAP_NONE;
        return Build.VERSION.SDK_INT >= 21 ? CAP_REAL : CAP_FAKE;
    }

    void register(GlassView v) {
        views.add(new WeakReference<GlassView>(v));
        request();
    }

    void unregister(GlassView v) {
        for (int i = views.size() - 1; i >= 0; i--) {
            GlassView x = views.get(i).get();
            if (x == null || x == v) views.remove(i);
        }
    }

    /** 内容变了（滚动、切页、动画）时调一次。 */
    public void request() {
        if (pending) return;
        View src = sourceRef.get();
        if (src == null) return;
        long now = android.os.SystemClock.uptimeMillis();
        long wait = Math.max(0, MIN_INTERVAL_MS - (now - lastCapture));
        pending = true;
        src.postDelayed(new Runnable() {
            @Override
            public void run() {
                pending = false;
                capture();
                for (int i = views.size() - 1; i >= 0; i--) {
                    GlassView v = views.get(i).get();
                    if (v == null) views.remove(i);
                    else v.invalidate();
                }
            }
        }, wait);
    }

    private void capture() {
        View src = sourceRef.get();
        if (src == null || src.getWidth() <= 0 || src.getHeight() <= 0) return;
        int w = Math.max(1, src.getWidth() / scale);
        int h = Math.max(1, src.getHeight() / scale);
        try {
            if (shot == null || shot.getWidth() != w || shot.getHeight() != h) {
                if (shot != null) shot.recycle();
                shot = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            }
            Canvas c = new Canvas(shot);
            c.scale(1f / scale, 1f / scale);
            src.draw(c);
            lastCapture = android.os.SystemClock.uptimeMillis();
        } catch (Throwable ignored) {
            if (shot != null) {
                shot.recycle();
                shot = null;
            }
        }
    }

    /** GlassView 绘制时调用：把自己区域里的背景画进 canvas（模糊后裁剪成超椭圆）。 */
    boolean drawBackdrop(Canvas canvas, View target, float radiusPx, float blurDp, int tint) {
        View src = sourceRef.get();
        if (src == null || shot == null) return false;
        int[] locSrc = new int[2], locT = new int[2];
        src.getLocationInWindow(locSrc);
        target.getLocationInWindow(locT);
        float sx = (locT[0] - locSrc[0]) / (float) scale;
        float sy = (locT[1] - locSrc[1]) / (float) scale;
        float sw = target.getWidth() / (float) scale;
        float sh = target.getHeight() / (float) scale;
        Rect srcRect = new Rect((int) sx, (int) sy,
                Math.min(shot.getWidth(), (int) (sx + sw)), Math.min(shot.getHeight(), (int) (sy + sh)));
        if (srcRect.isEmpty()) return false;
        int density = target.getResources().getDisplayMetrics().density > 0
                ? Math.round(target.getResources().getDisplayMetrics().density) : 1;
        int radius = Math.max(1, Math.round(blurDp * Math.max(1, density)) / scale);
        Bitmap crop = Bitmap.createBitmap(shot, srcRect.left, srcRect.top,
                srcRect.width(), srcRect.height()).copy(Bitmap.Config.ARGB_8888, true);
        Bitmap blurred = BlurPipeline.blur(crop, radius);

        RectF box = new RectF(0, 0, target.getWidth(), target.getHeight());
        canvas.save();
        canvas.clipPath(Squircle.path(box, radiusPx));
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        canvas.drawBitmap(blurred, new Rect(0, 0, blurred.getWidth(), blurred.getHeight()), box, p);
        if (tint != 0) {
            p.setColor(tint);
            canvas.drawRect(box, p);
        }
        blurred.recycle();
        canvas.restore();
        return true;
    }

    public boolean hasShot() {
        return shot != null;
    }
}
