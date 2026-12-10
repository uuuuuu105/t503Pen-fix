package com.dshgo.uikit.widget;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import com.dshgo.uikit.core.Haptics;
import com.dshgo.uikit.core.Motion;
import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;

/**
 * 分段控件（拖动选择）：
 * 轨道是浅色超椭圆，选中的白色药丸跟手移动，松手吸附最近的一段；
 * 轻点直接切换，甩动带惯性。
 */
public class SegmentedControl extends View implements Theme.Themed {

    public interface OnSegmentChangeListener {
        void onSegmentChanged(SegmentedControl v, int index, boolean byUser);
    }

    private CharSequence[] items = new CharSequence[0];
    private int selected;
    private float pos;          // 连续位置（段为单位）
    private float downX;
    private boolean dragging;
    private boolean moved;
    private ValueAnimator anim;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumb = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final RectF pillow = new RectF();
    private final RectF shadowBox = new RectF();

    private float heightDp = 38f;
    private float textSizeSp = 13f;
    private int trackColor, thumbColor, textColor, textColorOff, shadowColor;
    private boolean draggable = true;
    private OnSegmentChangeListener listener;

    public SegmentedControl(Context c) {
        this(c, null);
    }

    public SegmentedControl(Context c, AttributeSet attrs) {
        super(c, attrs);
        label.setTextAlign(Paint.Align.CENTER);
        applyTheme();
    }

    public void setItems(CharSequence... list) {
        items = list == null ? new CharSequence[0] : list;
        selected = Math.min(selected, Math.max(0, items.length - 1));
        pos = selected;
        requestLayout();
        invalidate();
    }

    public int getSelectedIndex() {
        return selected;
    }

    public void setSelectedIndex(int index, boolean animate) {
        if (items.length == 0) return;
        index = Ui.clamp(index, 0, items.length - 1);
        selected = index;
        if (!animate) {
            pos = index;
            invalidate();
        } else {
            animateTo(index);
        }
        if (listener != null) listener.onSegmentChanged(this, index, false);
    }

    public void setDraggable(boolean on) {
        draggable = on;
    }

    public void setOnSegmentChangeListener(OnSegmentChangeListener l) {
        listener = l;
    }

    public void setTextSizeSp(float sp) {
        textSizeSp = sp;
        requestLayout();
        invalidate();
    }

    private void animateTo(float target) {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(pos, target);
        anim.setDuration(Motion.SIZE);
        anim.setInterpolator(Motion.EASE);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                pos = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        anim.start();
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        trackColor = t.track;
        thumbColor = t.thumb;
        textColor = t.text;
        textColorOff = t.text2;
        shadowColor = t.shadow;
        label.setTextSize(Ui.sp(getContext(), textSizeSp));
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
        int w = MeasureSpec.getSize(ws);
        int h = Math.round(Ui.dp(this, heightDp));
        int mode = MeasureSpec.getMode(hs);
        if (mode == MeasureSpec.EXACTLY) h = Math.max(h, MeasureSpec.getSize(hs));
        setMeasuredDimension(w, h);
    }

    private float segmentWidth() {
        float w = getWidth() - Ui.dp(this, 6);
        return items.length == 0 ? w : w / items.length;
    }

    private RectF pillowAt(float index) {
        float inset = Ui.dp(this, 3);
        float sw = segmentWidth();
        float left = inset + index * sw + Ui.dp(this, 2);
        float right = inset + (index + 1) * sw - Ui.dp(this, 2);
        pillow.set(left, inset, right, getHeight() - inset);
        return pillow;
    }

    @Override
    protected void onDraw(Canvas c) {
        float h = getHeight(), w = getWidth();
        box.set(0, 0, w, h);
        float r = h / 2f;

        track.setColor(trackColor);
        c.drawRoundRect(box, r, r, track);

        RectF p = pillowAt(pos);
        // 便宜的柔影：两层半透明外扩
        shadow.setColor(shadowColor);
        shadowBox.set(p);
        float grow = Ui.dp(this, 1.6f);
        shadowBox.inset(-grow, -grow);
        shadow.setAlpha(Math.round(255 * 0.35f));
        c.drawRoundRect(shadowBox, (p.height() + grow * 2) / 2f, (p.height() + grow * 2) / 2f, shadow);
        shadow.setAlpha(Math.round(255 * 0.5f));
        c.drawRoundRect(p, p.height() / 2f, p.height() / 2f, shadow);

        thumb.setColor(thumbColor);
        c.drawRoundRect(p, p.height() / 2f, p.height() / 2f, thumb);

        if (items.length == 0) return;
        float sw = segmentWidth();
        float baseline = p.centerY() - (label.ascent() + label.descent()) / 2f;
        for (int i = 0; i < items.length; i++) {
            boolean on = Math.abs(pos - i) < 0.5f;
            label.setColor(on ? textColor : textColorOff);
            label.setFakeBoldText(on);
            float cx = Ui.dp(this, 3) + sw * i + sw / 2f;
            c.drawText(items[i].toString(), cx, baseline, label);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (items.length == 0) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                dragging = true;
                moved = false;
                if (anim != null) anim.cancel();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!draggable) return true;
                float dx = Math.abs(e.getX() - downX);
                if (dx > Ui.dp(this, 4)) moved = true;
                if (moved) {
                    float sw = segmentWidth();
                    float p = (e.getX() - Ui.dp(this, 3) - sw / 2f) / sw;
                    pos = Ui.clamp(p, 0, items.length - 1);
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                dragging = false;
                int target = moved ? Math.round(pos) : indexAt(e.getX());
                target = Ui.clamp(target, 0, items.length - 1);
                boolean changed = target != selected;
                selected = target;
                animateTo(target);
                if (changed) {
                    Haptics.press(this);
                    if (listener != null) listener.onSegmentChanged(this, target, true);
                }
                if (!moved) performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                animateTo(selected);
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private int indexAt(float x) {
        float sw = segmentWidth();
        return Ui.clamp((int) ((x - Ui.dp(this, 3)) / sw), 0, items.length - 1);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
