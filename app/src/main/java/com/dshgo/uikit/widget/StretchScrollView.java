package com.dshgo.uikit.widget;

import android.content.Context;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ScrollView;

import com.dshgo.uikit.core.Spring;
import com.dshgo.uikit.core.Ui;

/**
 * 带橡皮筋的滚动容器。
 *
 * 顶部可以一直往下拉，不设硬上限：位移按对数增长，等效阻力随拉伸距离
 * 指数上升（一阶导在 0 处仍等于 resistance），越拉越沉但永远拉得动。
 * 松手回弹，末端切一段速度连续的 ease-out 尾巴，落地不带硬刹。
 * 底部保持原来的限幅橡皮筋。
 */
public class StretchScrollView extends ScrollView {

    private static final float TAIL_DP = 10f;
    private static final long TAIL_MIN_NS = 1_000_000L;
    private static final long TAIL_MAX_NS = 300_000_000L;
    private static final long TAIL_DEFAULT_NS = 180_000_000L;

    private final Spring offset = new Spring(520f, 0.72f).setRest(0.2f, 8f);
    private float resistance = 0.45f;
    private float maxDp = 110f;
    private boolean ticking;
    private boolean tracking;
    private long lastNs;

    /** 顶部累计下拉量（手指位移，未压缩），用于对数映射。 */
    private float topPull;

    /** 回弹末尾的缓动段。 */
    private boolean tailing;
    private float tailFrom;
    private float tailV;
    private long tailStartNs;
    private long tailDurNs;

    private final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long ns) {
            if (!ticking) return;

            if (tailing) {
                float u = (ns - tailStartNs) / (float) tailDurNs;
                if (u >= 1f) {
                    tailing = false;
                    ticking = false;
                    offset.snapTo(0f);
                    applyOffset();
                    return;
                }
                // 三次 Hermite：起点速度连续，终点速度 0，尾部自然收住
                float u2 = u * u;
                float u3 = u2 * u;
                float h00 = 2f * u3 - 3f * u2 + 1f;
                float h10 = u3 - 2f * u2 + u;
                float p = tailFrom * h00 + tailV * (tailDurNs / 1e9f) * h10;
                offset.snapTo(p);
                applyOffset();
                Choreographer.getInstance().postFrameCallback(this);
                return;
            }

            float dt = lastNs == 0 ? 1f / 60f : (ns - lastNs) / 1e9f;
            lastNs = ns;
            boolean moving = offset.step(dt);
            applyOffset();
            if (moving && shouldStartTail()) {
                startTail(ns);
                Choreographer.getInstance().postFrameCallback(this);
                return;
            }
            if (moving) {
                Choreographer.getInstance().postFrameCallback(this);
            } else {
                ticking = false;
                offset.snapTo(0f);
                applyOffset();
            }
        }
    };

    public StretchScrollView(Context c) {
        super(c);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setVerticalScrollBarEnabled(false);
    }

    /** 0 = 拖不动，1 = 完全跟手；顶部对数映射的初始斜率也用它。 */
    public StretchScrollView setResistance(float r) {
        resistance = Ui.clamp(r, 0.05f, 1f);
        return this;
    }

    /** 顶部是软尺度：不封顶，只决定拉伸增长的快慢；底部仍是硬限幅。 */
    public StretchScrollView setMaxStretchDp(float dp) {
        maxDp = Math.max(1f, dp);
        return this;
    }

    /**
     * 顶部映射：offset = s·ln(1 + r·pull/s)。
     * 导数 r/(1 + r·pull/s)，在 0 处等于 resistance；
     * 换算成 offset 的导数就是 r·e^(-offset/s)，随拉伸指数衰减。
     */
    private float topOffset(float pull) {
        float s = Ui.dp(this, maxDp);
        if (s <= 0f || pull <= 0f) return 0f;
        return s * (float) Math.log(1f + resistance * pull / s);
    }

    /** 反解 topOffset，手指在回弹途中按下时保持位置连续。 */
    private float topPullFromOffset(float off) {
        float s = Ui.dp(this, maxDp);
        if (s <= 0f || off <= 0f) return 0f;
        return (s / resistance) * (float) (Math.exp(resistance * off / s) - 1.0);
    }

    @Override
    protected boolean overScrollBy(int dx, int dy, int sx, int sy, int srx, int sry,
                                   int mx, int my, boolean isTouch) {
        if (!isTouch || dy == 0) {
            return super.overScrollBy(dx, dy, sx, sy, srx, sry, mx, my, isTouch);
        }

        // 顶部回拉：先把已经拉出来的部分收回去，再交还给正常滚动
        if (topPull > 0f && dy > 0) {
            topPull = Math.max(0f, topPull - dy);
            offset.snapTo(topOffset(topPull));
            applyOffset();
            return true;
        }

        boolean clamped = super.overScrollBy(dx, dy, sx, sy, srx, sry, mx, my, isTouch);
        if (!clamped) return false;

        float limit = Ui.dp(this, maxDp);
        if (dy < 0) {
            topPull += -dy;                 // 顶部不封顶，只压缩位移
            offset.snapTo(topOffset(topPull));
        } else {
            float next = offset.position() - dy * resistance;
            if (next < -limit) next = -limit + (next + limit) * 0.25f;
            offset.snapTo(next);
        }
        applyOffset();
        return true;
    }

    private boolean shouldStartTail() {
        if (tailing || offset.target() != 0f) return false;
        float p = offset.position();
        float v = offset.velocity();
        return p > 0f && p <= Ui.dp(this, TAIL_DP)
                && v < 0f && -v >= Ui.dp(this, 12f);
    }

    private void startTail(long ns) {
        tailing = true;
        tailFrom = offset.position();
        tailV = offset.velocity();
        float speed = Math.abs(tailV);
        long dur = speed > 1f ? (long) (3f * tailFrom / speed * 1e9f) : TAIL_DEFAULT_NS;
        tailDurNs = Math.max(TAIL_MIN_NS, Math.min(TAIL_MAX_NS, dur));
        tailStartNs = ns;
    }

    private void applyOffset() {
        if (getChildCount() == 0) return;
        View child = getChildAt(0);
        if (child != null) child.setTranslationY(offset.position());
    }

    private void beginTouch() {
        tailing = false;
        ticking = false;
        topPull = topPullFromOffset(offset.position());
    }

    private void settle() {
        tailing = false;
        topPull = 0f;
        if (Math.abs(offset.position()) < 0.5f) return;
        offset.setTarget(0f);
        if (!ticking) {
            ticking = true;
            lastNs = 0;
            Choreographer.getInstance().postFrameCallback(frame);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        // 子 View 先吃掉 DOWN、ScrollView 后面才拦截时，第一个事件是 MOVE，
        // 这里补一次 beginTouch，保证回弹途中接手时位置连续。
        if (a == MotionEvent.ACTION_DOWN || (a == MotionEvent.ACTION_MOVE && !tracking)) {
            beginTouch();
            tracking = true;
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            if (tracking) settle();
            tracking = false;
        }
        return super.onTouchEvent(e);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        tailing = false;
        ticking = false;
        tracking = false;
        topPull = 0f;
        offset.snapTo(0f);
        applyOffset();
    }
}
