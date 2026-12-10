package com.penfix;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * 胶囊分段控件（dsh-Go segmented_pill 的 Java 复刻）。
 *
 * 一条胶囊底槽，选中项是一颗会滑动的胶囊：
 * - 各段等宽，滑块与底槽四周留同样的 inset，两端同心；
 * - 文字永远一行，放不下时整体缩字号，不会折成竖排；
 * - 点一段直接选中；按住滑块左右拖，松手吸附到最近的一段。
 */
public class SegmentedPill extends View {

    public interface OnPick {
        void onPick(int index);
    }

    private static final float INSET_DP = 3f;
    private static final float LABEL_PAD_DP = 14f;
    private static final float HEIGHT_DP = 38f;
    private static final float TEXT_DP = 13f;
    private static final long SNAP_MS = 180L;
    private static final float FLING_V = 700f;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();

    private String[] items = new String[0];
    private int selected = 0;
    private float pos = 0f;
    private float segW = 0f;
    private float inset, padLabel, density;
    private float baseText, textSize;
    private boolean hasShadow;

    private float downX, downY, downPos;
    private boolean dragging, slopPassed;
    private VelocityTracker vt;
    private ValueAnimator anim;
    private OnPick listener;

    private int colorTrack, colorThumb, colorSelText, colorUnselText;

    public SegmentedPill(Context c) {
        this(c, null);
    }

    public SegmentedPill(Context c, AttributeSet a) {
        super(c, a);
        density = c.getResources().getDisplayMetrics().density;
        inset = INSET_DP * density;
        padLabel = LABEL_PAD_DP * density;
        baseText = TEXT_DP * c.getResources().getDisplayMetrics().scaledDensity;
        textSize = baseText;

        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(true);
        textPaint.setSubpixelText(true);

        colorTrack = Theme.dark(c) ? 0x1AFFFFFF : 0x0D000000;
        colorThumb = Theme.dark(c) ? 0xFF2A313C : 0xFFFFFFFF;
        colorSelText = Theme.dark(c) ? 0xFFF2F6FB : 0xFF14181F;
        colorUnselText = Theme.dark(c) ? 0xFF8C96A4 : 0xFF6C7887;
        hasShadow = !Theme.dark(c);
    }

    public void setItems(String[] labels, int selectedIndex) {
        items = labels == null ? new String[0] : labels;
        selected = clampIndex(selectedIndex);
        pos = selected;
        textSize = baseText;
        requestLayout();
        invalidate();
    }

    public void setOnPick(OnPick l) {
        listener = l;
    }

    public void setColors(int track, int thumb, int selText, int unselText, boolean shadow) {
        colorTrack = track;
        colorThumb = thumb;
        colorSelText = selText;
        colorUnselText = unselText;
        hasShadow = shadow;
        invalidate();
    }

    public int getSelectedIndex() {
        return selected;
    }

    private int clampIndex(int i) {
        if (i < 0) return 0;
        if (i > items.length - 1) return Math.max(0, items.length - 1);
        return i;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int n = Math.max(1, items.length);
        float widest = 0f;
        for (int i = 0; i < items.length; i++) {
            widest = Math.max(widest, baseTextWidth(items[i]));
        }
        float want = widest + padLabel * 2f;
        want = Math.max(want, 56f * density);

        int mode = MeasureSpec.getMode(wSpec);
        int size = MeasureSpec.getSize(wSpec);
        if (mode == MeasureSpec.EXACTLY) {
            segW = (size - inset * 2f) / n;
        } else if (mode == MeasureSpec.AT_MOST) {
            segW = Math.min(want, (size - inset * 2f) / n);
        } else {
            segW = want;
        }
        if (segW < 1f) segW = 1f;

        // 单行放不下：整体缩字号，最低 9sp 兜底
        float avail = segW - padLabel * 1.4f;
        textSize = baseText;
        if (widest > avail && widest > 0f) {
            textSize = baseText * (avail / widest);
            textSize = Math.max(textSize, 9f * getResources().getDisplayMetrics().scaledDensity);
        }

        int w = mode == MeasureSpec.EXACTLY ? size
                : (int) Math.ceil(segW * n + inset * 2f);
        int h = (int) Math.ceil(HEIGHT_DP * density);
        if (MeasureSpec.getMode(hSpec) == MeasureSpec.EXACTLY) {
            h = MeasureSpec.getSize(hSpec);
        }
        setMeasuredDimension(w, h);
    }

    private float baseTextWidth(String s) {
        Paint p = textPaint;
        float keep = p.getTextSize();
        p.setTextSize(baseText);
        p.setFakeBoldText(true);
        float w = p.measureText(s == null ? "" : s);
        p.setTextSize(keep);
        return w;
    }

    @Override
    protected void onDraw(Canvas cv) {
        int h = getHeight();
        int w = getWidth();
        float r = h / 2f;

        rf.set(0, 0, w, h);
        trackPaint.setColor(colorTrack);
        cv.drawRoundRect(rf, r, r, trackPaint);

        float left = inset + pos * segW;
        float right = left + segW;
        float thumbR = (h - inset * 2f) / 2f;
        rf.set(left, inset, right, h - inset);

        if (hasShadow) {
            thumbPaint.setColor(0x12000000);
            rf.offset(0, 1.4f * density);
            cv.drawRoundRect(rf, thumbR, thumbR, thumbPaint);
            rf.offset(0, -1.4f * density);
        }
        thumbPaint.setColor(colorThumb);
        cv.drawRoundRect(rf, thumbR, thumbR, thumbPaint);

        textPaint.setTextSize(textSize);
        textPaint.setFakeBoldText(true);
        float baseline = h / 2f - (textPaint.descent() + textPaint.ascent()) / 2f;
        for (int i = 0; i < items.length; i++) {
            float cx = inset + segW * i + segW / 2f;
            boolean on = Math.abs(pos - i) < 0.5f;
            textPaint.setColor(on ? colorSelText : colorUnselText);
            cv.drawText(items[i] == null ? "" : items[i], cx, baseline, textPaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (items.length == 0) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                downPos = pos;
                dragging = false;
                slopPassed = false;
                stopAnim();
                if (vt == null) vt = VelocityTracker.obtain();
                vt.clear();
                vt.addMovement(e);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (vt != null) vt.addMovement(e);
                if (!slopPassed) {
                    float dx = Math.abs(e.getX() - downX);
                    float dy = Math.abs(e.getY() - downY);
                    if (dx > 6f * density && dx > dy) {
                        slopPassed = true;
                        dragging = insideThumb(downX);
                        if (!dragging) {
                            // 从槽上其它位置按下也算拖，只是不跟手起步
                            dragging = true;
                        }
                    }
                }
                if (dragging) {
                    float p = (e.getX() - inset - segW / 2f) / segW;
                    pos = clampF(p, 0f, items.length - 1);
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                float vx = 0f;
                if (vt != null) {
                    vt.addMovement(e);
                    vt.computeCurrentVelocity(1000);
                    vx = vt.getXVelocity();
                    vt.recycle();
                    vt = null;
                }
                if (slopPassed && dragging) {
                    int target = Math.round(pos);
                    if (Math.abs(vx) > FLING_V) {
                        target = vx > 0 ? (int) Math.floor(pos) + 1 : (int) Math.ceil(pos) - 1;
                    }
                    target = clampIndex(target);
                    snapTo(target, SNAP_MS);
                } else {
                    int idx = (int) Math.floor((e.getX() - inset) / segW);
                    snapTo(clampIndex(idx), SNAP_MS);
                }
                dragging = false;
                slopPassed = false;
                return true;
        }
        return super.onTouchEvent(e);
    }

    private boolean insideThumb(float x) {
        float left = inset + pos * segW;
        return x >= left && x <= left + segW;
    }

    private void snapTo(final int target, long ms) {
        anim = ValueAnimator.ofFloat(pos, (float) target);
        anim.setDuration(ms);
        anim.setInterpolator(new DecelerateInterpolator(1.6f));
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                pos = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator a) {
                pos = target;
                if (target != selected) {
                    selected = target;
                    if (listener != null) listener.onPick(selected);
                }
                invalidate();
            }
        });
        anim.start();
    }

    private void stopAnim() {
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
    }

    private static float clampF(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAnim();
        if (vt != null) {
            vt.recycle();
            vt = null;
        }
        super.onDetachedFromWindow();
    }
}
