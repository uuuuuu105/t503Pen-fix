package com.dshgo.uikit.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

import com.dshgo.uikit.core.Palette;
import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Ui;

/**
 * 自定义配色的色相条：整条彩虹渐变 + 白色圆环旋钮，拖动取色。
 * 旋钮外环恒白，内芯跟着色相走，和主题页那张图一致。
 */
public class HueBar extends View implements Theme.Themed {

    public interface OnHueListener {
        void onHue(float hue, int color);
    }

    private static final int STOPS = 24;
    private static final float KNOB_R = 13f;

    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint inner = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final RectF knobBox = new RectF();
    private float hue = 0.6f;
    private OnHueListener listener;
    private OnHueListener picked;

    public HueBar(Context c) {
        super(c);
        applyTheme();
    }

    public void setHue(float h) {
        hue = ((h % 1f) + 1f) % 1f;
        invalidate();
    }

    public float hue() {
        return hue;
    }

    public void setOnHueListener(OnHueListener l) {
        listener = l;
    }

    /** 抬手时回调一次（拖动过程中的连续回调仍走 setOnHueListener）。 */
    public void setOnHuePicked(OnHueListener l) {
        picked = l;
    }

    @Override
    public void applyTheme() {
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Theme.register(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        Theme.unregister(this);
    }

    @Override
    protected void onMeasure(int ws, int hs) {
        setMeasuredDimension(MeasureSpec.getSize(ws), Ui.dp(this, 44));
    }

    private float knobPad() {
        return Ui.dp(this, KNOB_R);
    }

    @Override
    protected void onDraw(Canvas c) {
        float h = getHeight();
        float pad = knobPad();
        float trackH = Ui.dp(this, 12);
        box.set(pad, (h - trackH) / 2f, getWidth() - pad, (h + trackH) / 2f);
        int[] colors = new int[STOPS];
        for (int i = 0; i < colors.length; i++) {
            colors[i] = Palette.byHue(i / (float) (colors.length - 1));
        }
        bar.setShader(new LinearGradient(box.left, 0, box.right, 0, colors, null, Shader.TileMode.CLAMP));
        c.drawRoundRect(box, box.height() / 2f, box.height() / 2f, bar);

        float x = box.left + box.width() * hue;
        float r = Ui.dp(this, KNOB_R);
        knob.setColor(0xFFFFFFFF);
        c.drawCircle(x, box.centerY(), r, knob);
        inner.setColor(Palette.byHue(hue));
        c.drawCircle(x, box.centerY(), r - Ui.dp(this, 4.5f), inner);
        // 内外之间留一层很淡的阴影，旋钮看起来是浮在条上的
        knob.setStyle(Paint.Style.STROKE);
        knob.setStrokeWidth(Math.max(1f, Ui.dp(this, 0.5f)));
        knob.setColor(0x22000000);
        c.drawCircle(x, box.centerY(), r, knob);
        knob.setStyle(Paint.Style.FILL);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // 父容器可能已经被上一帧的 reskin 移除，不能直接解引用
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                pick(e.getX(), false);
                return true;
            case MotionEvent.ACTION_MOVE:
                pick(e.getX(), false);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                // 先拿住旧的 parent 再回调：回调里的 reskin 会把本 View 从树上摘掉，
                // 事后再 getParent() 就是 null，之前就是在这里 NPE 闪退。
                android.view.ViewParent parent = getParent();
                if (parent != null) parent.requestDisallowInterceptTouchEvent(false);
                pick(e.getX(), true);
                return true;
            default:
                return true;
        }
    }

    private void pick(float x, boolean up) {
        float pad = knobPad();
        float t = Ui.clamp((x - pad) / Math.max(1f, getWidth() - pad * 2), 0f, 1f);
        int color = Palette.byHue(t);
        if (Math.abs(t - hue) > 0.0005f) {
            hue = t;
            invalidate();
        }
        if (listener != null) listener.onHue(hue, color);
        if (up && picked != null) picked.onHue(hue, color);
    }
}
