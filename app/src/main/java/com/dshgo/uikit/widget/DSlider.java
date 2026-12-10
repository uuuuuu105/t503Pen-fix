package com.dshgo.uikit.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;

import com.dshgo.uikit.core.Haptics;
import com.dshgo.uikit.core.Spring;
import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;

/**
 * 果冻滑块。
 *
 * 拇指位置、拉伸、按下放大、气泡都是阻尼弹簧驱动的：
 *  - 拖快了横向拉长、纵向变薄（体积守恒），松手过冲一次再稳住；
 *  - 拖出两端有橡皮筋，松手弹回；
 *  - 每跨过一格轻震一次。
 *
 * 数值语义不变：拖动中按手指位置回调，松手后按刻度吸附再回调一次。
 */
public class DSlider extends View implements Theme.Themed {

    public interface OnChangeListener {
        void onChange(DSlider v, float value, boolean fromUser);
    }

    private static final float STIFF = 520f, DAMP = 0.72f, RELEASE_DAMP = 0.42f;
    private static final float RUBBER = 0.28f;
    private static final float SQUASH_VEL = 2400f;

    private float min = 0f, max = 1f, value = 0.5f;
    private float step = 0f;
    private boolean showBubble = true;
    private boolean dragging;
    private boolean slopPassed;
    private float downX, downY;
    private final int touchSlop;
    private OnChangeListener listener;

    private final Spring pos = new Spring(STIFF, DAMP);
    private final Spring stretch = new Spring(320f, 0.55f).setRest(0.002f, 0.02f);
    private final Spring press = new Spring(700f, 0.7f).setRest(0.002f, 0.02f);
    private final Spring bubble = new Spring(600f, 0.7f).setRest(0.002f, 0.02f);

    private float jelly = 1f;
    private float dragStiff = STIFF, dragDamp = DAMP, releaseDamp = RELEASE_DAMP;
    private boolean hapticSteps = true;
    private int lastStepIdx = Integer.MIN_VALUE;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bar = new RectF();
    private final RectF on = new RectF();
    private final RectF bub = new RectF();

    private boolean ticking;
    private long lastNs;

    /** 兜底：1.2s 还没收敛就强制收尾，绝不留半截果冻。 */
    private final Runnable watchdog = new Runnable() {
        @Override
        public void run() {
            if (!ticking) return;
            forceRest();
        }
    };

    private final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long ns) {
            if (!ticking) return;
            float dt = lastNs == 0 ? 1f / 60f : (ns - lastNs) / 1e9f;
            lastNs = ns;
            boolean a, b, c, d;
            try {
                a = pos.step(dt);
                b = stretch.step(dt);
                c = press.step(dt);
                d = bubble.step(dt);
            } catch (Throwable t) {
                forceRest();
                return;
            }
            invalidate();
            if (a || b || c || d) {
                Choreographer.getInstance().postFrameCallback(this);
            } else {
                ticking = false;
                lastNs = 0;
                removeCallbacks(watchdog);
            }
        }
    };

    public DSlider(Context c) {
        super(c);
        bubbleText.setTextAlign(Paint.Align.CENTER);
        bubbleText.setTextSize(Ui.sp(c, 11));
        touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        press.snapTo(1f);
        stretch.snapTo(0f);
        bubble.snapTo(0f);
        applyTheme();
    }

    // ---------------- 公开 API ----------------

    public DSlider setRange(float min, float max, float step) {
        this.min = min;
        this.max = max;
        this.step = step;
        setValue(this.value, false);
        return this;
    }

    public float getValue() {
        return value;
    }

    public DSlider setValue(float v) {
        return setValue(v, false);
    }

    public DSlider setValue(float v, boolean notify) {
        value = snap(Ui.clamp(v, min, max));
        if (!dragging && getWidth() > 0) pos.snapTo(valueToX(value));
        invalidate();
        if (notify && listener != null) listener.onChange(this, value, false);
        return this;
    }

    public DSlider setShowBubble(boolean on) {
        showBubble = on;
        return this;
    }

    /** 果冻强度：0 = 硬跟手，1 = 默认，1.5 = 夸张。 */
    public DSlider setJelly(float amount) {
        jelly = Ui.clamp(amount, 0f, 1.5f);
        return this;
    }

    public float getJelly() {
        return jelly;
    }

    /** 跟手弹簧：stiffness 越大越硬，dampingRatio 越小越黏。 */
    public DSlider setSpring(float stiffness, float dampingRatio) {
        dragStiff = Math.max(50f, stiffness);
        dragDamp = Ui.clamp(dampingRatio, 0.1f, 1.2f);
        if (dragging) pos.set(dragStiff, dragDamp);
        return this;
    }

    public float getStiffness() {
        return dragStiff;
    }

    public float getDamping() {
        return dragDamp;
    }

    public DSlider setReleaseDamping(float ratio) {
        releaseDamp = Ui.clamp(ratio, 0.1f, 1.2f);
        return this;
    }

    public DSlider setHapticSteps(boolean on) {
        hapticSteps = on;
        return this;
    }

    /** 调试：拇指弹簧现场状态。 */
    public String debugState() {
        return String.format(java.util.Locale.US, "pos %.1f→%.1f v%.0f s%.2f pr%.2f %s",
                pos.position(), pos.target(), pos.velocity(), stretch.position(),
                press.position(), ticking ? "run" : "idle");
    }

    public DSlider setOnChangeListener(OnChangeListener l) {
        listener = l;
        return this;
    }

    // ---------------- 主题 / 生命周期 ----------------

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        trackPaint.setColor(t.track);
        activePaint.setColor(t.accent);
        thumbPaint.setColor(t.thumb);
        bubbleBg.setColor(t.surface);
        bubbleText.setColor(t.text);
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
        ticking = false;
        removeCallbacks(watchdog);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (!dragging) pos.snapTo(valueToX(value));
    }

    @Override
    protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws);
        int h = MeasureSpec.getMode(hs) == MeasureSpec.EXACTLY
                ? MeasureSpec.getSize(hs)
                : Ui.dp(this, 66);
        setMeasuredDimension(w, h);
    }

    // ---------------- 几何 ----------------

    private float pad() {
        return Ui.dp(this, 14);
    }

    private float lo() {
        return pad();
    }

    private float hi() {
        return Math.max(pad() + 1f, getWidth() - pad());
    }

    private float valueToX(float v) {
        float t = (max - min) <= 0.0001f ? 0f : (v - min) / (max - min);
        return lo() + (hi() - lo()) * Ui.clamp(t, 0f, 1f);
    }

    private float xToValue(float x) {
        float t = Ui.clamp((x - lo()) / (hi() - lo()), 0f, 1f);
        return min + (max - min) * t;
    }

    private float rubberX(float x) {
        if (x < lo()) return lo() - (lo() - x) * RUBBER;
        if (x > hi()) return hi() + (x - hi()) * RUBBER;
        return x;
    }

    private float snap(float v) {
        if (step <= 0.0001f) return v;
        return Math.round(v / step) * step;
    }

    // ---------------- 绘制 ----------------

    @Override
    protected void onDraw(Canvas c) {
        if (getWidth() <= 0) return;
        float h = getHeight();
        float cy = h / 2f + Ui.dp(this, 8);
        float baseH = Ui.dp(this, 5);
        float pressAmt = press.position() - 1f;
        float barH = baseH + Ui.dp(this, 30) * pressAmt;

        bar.set(lo(), cy - barH / 2f, hi(), cy + barH / 2f);
        float r = barH / 2f;
        c.drawRoundRect(bar, r, r, trackPaint);

        float x = Ui.clamp(pos.position(), lo(), hi());
        on.set(bar.left, bar.top, Math.max(bar.left + r, x), bar.bottom);
        c.drawRoundRect(on, r, r, activePaint);

        float base = Ui.dp(this, 10) * press.position();
        float s = stretch.position();                 // 有符号：>0 往右拉，<0 往左拉
        float extra = base * s;
        float leftEdge = x - base + Math.min(0f, extra);
        float rightEdge = x + base + Math.max(0f, extra);
        float ry = base / (float) Math.sqrt(1f + Math.abs(s) * 2f);
        c.drawRoundRect(leftEdge, cy - ry, rightEdge, cy + ry, ry, ry, thumbPaint);

        float bs = bubble.position();
        if (showBubble && bs > 0.02f) {
            float alpha = Ui.clamp(bs, 0f, 1f);
            String labelText = format(value);
            float tw = bubbleText.measureText(labelText);
            float bw = tw + Ui.dp(this, 18);
            float bh = Ui.dp(this, 22);
            float scale = 0.86f + 0.14f * alpha;
            float cx = Ui.clamp(x, bw / 2f + Ui.dp(this, 2), getWidth() - bw / 2f - Ui.dp(this, 2));
            float bottom = cy - base - Ui.dp(this, 6);
            float top = bottom - bh * scale;
            if (top < Ui.dp(this, 2)) {
                // 高度不够时整体下移，宁可靠着拇指也别被裁掉
                bottom += Ui.dp(this, 2) - top;
                top = Ui.dp(this, 2);
            }
            float halfW = bw * scale / 2f;
            bub.set(cx - halfW, top, cx + halfW, bottom);
            bubbleBg.setAlpha(Math.round(255 * alpha));
            bubbleText.setAlpha(Math.round(255 * alpha));
            c.drawRoundRect(bub, bh * scale / 2f, bh * scale / 2f, bubbleBg);
            c.drawText(labelText, cx,
                    bub.centerY() - (bubbleText.ascent() + bubbleText.descent()) / 2f, bubbleText);
            bubbleBg.setAlpha(255);
            bubbleText.setAlpha(255);
        }
    }

    private String format(float v) {
        if (step >= 1f) return String.valueOf(Math.round(v));
        return String.format(java.util.Locale.US, "%.1f", v);
    }

    private void kick() {
        if (!ticking) {
            ticking = true;
            lastNs = 0;
            Choreographer.getInstance().postFrameCallback(frame);
        }
        removeCallbacks(watchdog);
        postDelayed(watchdog, 1200);
    }

    /** 立刻把弹簧按到目标位：兜底 + 手势被抢时的收尾。 */
    private void forceRest() {
        pos.snapTo(pos.target());
        stretch.snapTo(0f);
        press.snapTo(1f);
        bubble.snapTo(0f);
        ticking = false;
        lastNs = 0;
        removeCallbacks(watchdog);
        invalidate();
    }

    // ---------------- 手势 ----------------

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                dragging = false;
                slopPassed = false;
                // 从按下就锁住父容器：不然滑到一半 ScrollView 会把手势抢走，拇指就卡住了
                ViewParent parentDown = getParent();
                if (parentDown != null) parentDown.requestDisallowInterceptTouchEvent(true);
                press.setTarget(1.10f);
                pos.set(dragStiff, dragDamp);
                kick();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!slopPassed) {
                    float dx = Math.abs(e.getX() - downX);
                    float dy = Math.abs(e.getY() - downY);
                    if (dx > touchSlop && dx > dy) {
                        slopPassed = true;
                        dragging = true;
                        bubble.setTarget(1f);
                        press.setTarget(1.10f);
                        ViewParent p = getParent();
                        if (p != null) p.requestDisallowInterceptTouchEvent(true);
                        applyFinger(e.getX());
                        return true;
                    } else if (dy > touchSlop && dy > dx) {
                        ViewParent p = getParent();
                        if (p != null) p.requestDisallowInterceptTouchEvent(false);
                        slopPassed = true;
                        dragging = false;
                        press.setTarget(1f);
                        stretch.set(260f, 0.60f).setTarget(0f);
                        bubble.setTarget(0f);
                        return false;
                    }
                    return true;
                }
                if (dragging) applyFinger(e.getX());
                return true;
            case MotionEvent.ACTION_UP:
                boolean wasDragging = dragging;
                dragging = false;
                slopPassed = false;
                if (!wasDragging) {
                    applyFinger(e.getX());
                    performClick();
                }
                settle();
                Haptics.press(this);
                if (listener != null) listener.onChange(this, value, true);
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                slopPassed = false;
                settle();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private void applyFinger(float fingerX) {
        value = snap(xToValue(Ui.clamp(fingerX, lo(), hi())));
        pos.set(dragStiff, dragDamp);
        pos.setTarget(rubberX(fingerX));

        float v = pos.velocity();
        float s = Ui.clamp(v / SQUASH_VEL, -0.38f, 0.38f) * jelly;
        stretch.set(320f, 0.55f).setTarget(s);

        if (hapticSteps && step > 0.0001f) {
            int idx = Math.round(value / step);
            if (idx != lastStepIdx) {
                if (lastStepIdx != Integer.MIN_VALUE) Haptics.press(this);
                lastStepIdx = idx;
            }
        }
        if (listener != null) listener.onChange(this, value, true);
        kick();
    }

    private void settle() {
        press.setTarget(1f);
        stretch.set(260f, 0.60f).setTarget(0f);
        bubble.setTarget(0f);
        pos.set(dragStiff * 0.8f, releaseDamp);
        pos.setTarget(valueToX(value));
        lastStepIdx = Integer.MIN_VALUE;
        kick();
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
