package com.penfix;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

/**
 * 仿留声机的圆形封面：慢速自转，中间一个小孔，外面一圈细环。
 *
 * 封面一次性裁成圆位图（BitmapShader 画圆），之后每帧只做 canvas.rotate + drawBitmap，
 * 不给每帧留 shader 重建的开销。
 */
public class DiscView extends View {

    private static final float DEG_PER_SEC = 33f;   // 11 秒左右一圈

    private final Paint art = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hole = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint note = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();

    private Bitmap disc;          // 已裁成圆的成品
    private Bitmap src;           // 用来判断是不是同一张图
    private float angle;
    private long last;
    private boolean spin;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!spin) return;
            long now = SystemClock.uptimeMillis();
            if (last == 0) last = now;
            float dt = (now - last) / 1000f;
            if (dt < 0) dt = 0;
            if (dt > 0.2f) dt = 0.2f;
            last = now;
            angle = (angle + dt * DEG_PER_SEC) % 360f;
            invalidate();
            postOnAnimation(this);
        }
    };

    public DiscView(Context c) {
        this(c, null);
    }

    public DiscView(Context c, AttributeSet a) {
        super(c, a);
        ring.setStyle(Paint.Style.STROKE);
        hole.setStyle(Paint.Style.FILL);
        note.setTypeface(Typeface.DEFAULT_BOLD);
        note.setTextAlign(Paint.Align.CENTER);
    }

    /** 传 null 就画占位符。同一张图重复传不会重新裁。 */
    public void setArt(Bitmap b) {
        if (b == src) return;
        src = b;
        disc = b == null ? null : circleCrop(b);
        invalidate();
    }

    public void setSpin(boolean on) {
        if (on == spin) return;
        spin = on;
        last = 0;
        removeCallbacks(tick);
        if (spin) postOnAnimation(tick);
        else invalidate();
    }

    private Bitmap circleCrop(Bitmap s) {
        int d = Math.max(2, Math.round(getResources().getDisplayMetrics().density * 96));
        Bitmap out = Bitmap.createBitmap(d, d, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        BitmapShader sh = new BitmapShader(s, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        // center-crop：短边铺满
        float sc = Math.max((float) d / s.getWidth(), (float) d / s.getHeight());
        m.setScale(sc, sc);
        m.postTranslate((d - s.getWidth() * sc) / 2f, (d - s.getHeight() * sc) / 2f);
        sh.setLocalMatrix(m);
        p.setShader(sh);
        c.drawCircle(d / 2f, d / 2f, d / 2f, p);
        return out;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float r = Math.min(cx, cy);
        float dens = getResources().getDisplayMetrics().density;

        if (disc != null) {
            canvas.save();
            canvas.rotate(angle, cx, cy);
            dst.set(cx - r, cy - r, cx + r, cy + r);
            canvas.drawBitmap(disc, null, dst, art);
            canvas.restore();
        } else {
            art.setColor(0xFF1B222B);
            canvas.drawCircle(cx, cy, r, art);
            note.setColor(0x88FFFFFF);
            note.setTextSize(r * 1.15f);
            Paint.FontMetrics fm = note.getFontMetrics();
            float ty = cy - (fm.ascent + fm.descent) / 2f;
            canvas.drawText("\u266A", cx, ty, note);
        }

        ring.setStrokeWidth(Math.max(1f, dens));
        ring.setColor(0x33FFFFFF);
        canvas.drawCircle(cx, cy, r - dens * 0.5f, ring);

        float hr = Math.max(2f, r * 0.14f);
        hole.setColor(0xF00A0E13);
        canvas.drawCircle(cx, cy, hr, hole);
        ring.setColor(0x40FFFFFF);
        canvas.drawCircle(cx, cy, hr, ring);
    }

    @Override
    protected void onDetachedFromWindow() {
        spin = false;
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }
}
