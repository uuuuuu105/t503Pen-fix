package com.dshgo.uikit.widget;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.Interpolator;

import com.dshgo.uikit.core.Motion;
import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;

/** 自绘开关：强调色轨道、弹簧拇指。 */
public class DSwitch extends View implements Theme.Themed {

    public interface OnCheckedChangeListener {
        void onCheckedChanged(DSwitch v, boolean checked);
    }

    private static final float W = 46f, H = 28f;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumb = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final RectF knob = new RectF();

    private boolean checked;
    private float pos;
    private ValueAnimator anim;
    private OnCheckedChangeListener listener;

    public DSwitch(Context c) {
        super(c);
        setClickable(true);
        applyTheme();
    }

    public boolean isChecked() {
        return checked;
    }

    public DSwitch setChecked(boolean on) {
        setChecked(on, true);
        return this;
    }

    public void setChecked(boolean on, boolean animate) {
        if (checked == on) return;
        checked = on;
        float target = on ? 1f : 0f;
        if (anim != null) anim.cancel();
        if (!animate) {
            pos = target;
            invalidate();
        } else {
            anim = ValueAnimator.ofFloat(pos, target);
            anim.setDuration(Motion.SIZE);
            anim.setInterpolator(Motion.spring());
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    pos = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            anim.start();
        }
        if (listener != null) listener.onCheckedChanged(this, checked);
    }

    public DSwitch setOnCheckedChangeListener(OnCheckedChangeListener l) {
        listener = l;
        return this;
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        track.setColor(checked ? t.accent : t.track);
        thumb.setColor(t.thumb);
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
        setMeasuredDimension(Ui.dp(this, W), Ui.dp(this, H));
    }

    @Override
    protected void onDraw(Canvas c) {
        Tokens t = Theme.t();
        float h = getHeight(), w = getWidth();
        box.set(0, 0, w, h);
        track.setColor(checked ? t.accent : t.track);
        c.drawRoundRect(box, h / 2f, h / 2f, track);

        float pad = Ui.dp(this, 3);
        float d = h - pad * 2;
        float left = pad + pos * (w - pad * 2 - d);
        knob.set(left, pad, left + d, pad + d);
        thumb.setColor(t.thumb);
        c.drawCircle(knob.centerX(), knob.centerY(), d / 2f, thumb);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                return true;
            case MotionEvent.ACTION_UP:
                if (e.getX() >= 0 && e.getX() <= getWidth()) {
                    setChecked(!checked);
                    performClick();
                }
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
