package com.dshgo.uikit.widget;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import com.dshgo.uikit.core.Haptics;
import com.dshgo.uikit.core.Motion;
import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;

/** 按住 1 秒触发（停止手机操控那种），中途松手取消，进度画在按钮外圈。 */
public class HoldButton extends View implements Theme.Themed {

    public interface OnHoldListener {
        void onHold();
    }

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final RectF circle = new RectF();

    private long holdMs = 1000;
    private float progress;
    private ValueAnimator anim;
    private OnHoldListener listener;
    private String text = "停止";
    private int tone; // 0 danger, 1 neutral

    public HoldButton(Context c) {
        super(c);
        ring.setStyle(Paint.Style.STROKE);
        label.setTextAlign(Paint.Align.CENTER);
        label.setTextSize(Ui.sp(c, 13));
        applyTheme();
    }

    public HoldButton setText(String s) {
        text = s;
        invalidate();
        return this;
    }

    public HoldButton setHoldMs(long ms) {
        holdMs = ms;
        return this;
    }

    public HoldButton setTone(int t) {
        tone = t;
        applyTheme();
        return this;
    }

    public HoldButton setOnHoldListener(OnHoldListener l) {
        listener = l;
        return this;
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        int c = tone == 0 ? t.danger : t.text;
        fill.setColor(Ui.alpha(c, 0.14f));
        ring.setColor(c);
        label.setColor(c);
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
        int w = Math.max(Ui.dp(this, 96), MeasureSpec.getSize(ws));
        setMeasuredDimension(w, Ui.dp(this, 44));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        box.set(0, 0, w, h);
        c.drawRoundRect(box, h / 2f, h / 2f, fill);
        c.drawText(text, w / 2f, h / 2f - (label.ascent() + label.descent()) / 2f, label);
        if (progress > 0) {
            float stroke = Ui.dp(this, 2.5f);
            circle.set(stroke, stroke, w - stroke, h - stroke);
            ring.setStrokeWidth(stroke);
            c.drawArc(circle, -90, 360 * progress, false, ring);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                start();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                cancel();
                return true;
            default:
                return true;
        }
    }

    private void start() {
        cancel();
        Haptics.press(this);
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(holdMs);
        anim.setInterpolator(Motion.EASE);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                progress = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(android.animation.Animator a) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(android.animation.Animator a) {
                progress = 0f;
                invalidate();
                if (!cancelled) {
                    Haptics.error(HoldButton.this);
                    if (listener != null) listener.onHold();
                }
            }
        });
        anim.start();
    }

    private void cancel() {
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
        progress = 0f;
        invalidate();
    }
}
