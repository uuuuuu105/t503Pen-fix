package com.penfix;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;

/**
 * 页面容器：负责识别「左右划」。
 *
 * 只做手势判定，不动画、不持有页面状态，真正的切页由 MainActivity 处理，
 * 这样导航点按和手势滑动能共用同一套位移逻辑。
 */
public class SwipeDeck extends FrameLayout {

    public interface OnSwipeListener {
        /** dir > 0 表示手指往左划（下一页），dir < 0 往右划（上一页）。 */
        void onSwipe(int dir);
    }

    private final int slop;
    private final int minVelocity;
    /** 手机左右划，平板上下划（内容在平板上是左右双页，横向手势留给内容）。 */
    private final boolean vertical;

    private float downX;
    private float downY;
    private boolean dragging;
    private boolean blocked;
    private View downTarget;
    private VelocityTracker tracker;
    private OnSwipeListener listener;

    public SwipeDeck(Context c) {
        this(c, null);
    }

    public SwipeDeck(Context c, AttributeSet attrs) {
        super(c, attrs);
        ViewConfiguration vc = ViewConfiguration.get(c);
        slop = vc.getScaledTouchSlop();
        minVelocity = vc.getScaledMinimumFlingVelocity() * 2;
        vertical = c.getResources().getBoolean(R.bool.deck_vertical);
    }

    public void setOnSwipeListener(OnSwipeListener l) {
        listener = l;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                dragging = false;
                downTarget = hit(this, ev.getX(), ev.getY());
                // 手机：起手在滑块/开关/输入框/横向滚动条上时，让它们自己处理
                blocked = !vertical && hitsHorizontal(ev.getX(), ev.getY());
                track(ev);
                return false;
            case MotionEvent.ACTION_MOVE:
                if (blocked || listener == null) return false;
                float dx = ev.getX() - downX;
                float dy = ev.getY() - downY;
                if (dragging) return true;
                if (vertical) {
                    if (Math.abs(dy) > slop * 2 && Math.abs(dy) > Math.abs(dx) * 1.6f) {
                        // 手指上滑 = 下一页；页面还能往这个方向滚就先让它滚，滚到头才翻页
                        int dir = dy < 0 ? 1 : -1;
                        if (scrollerCanScroll(downTarget, dir)) {
                            blocked = true;
                            return false;
                        }
                        dragging = true;
                        return true;
                    }
                } else if (Math.abs(dx) > slop * 2 && Math.abs(dx) > Math.abs(dy) * 1.6f) {
                    dragging = true;
                    return true;
                }
                return false;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                blocked = false;
                release();
                return false;
            default:
                return false;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (listener == null) return super.onTouchEvent(ev);
        track(ev);
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                return true;
            case MotionEvent.ACTION_MOVE:
                return true;
            case MotionEvent.ACTION_UP:
                float delta = vertical ? ev.getY() - downY : ev.getX() - downX;
                float vel = 0f;
                if (tracker != null) {
                    tracker.computeCurrentVelocity(1000);
                    vel = vertical ? tracker.getYVelocity() : tracker.getXVelocity();
                }
                float span = vertical ? getHeight() : getWidth();
                boolean far = Math.abs(delta) > span * 0.22f;
                boolean fling = Math.abs(vel) > minVelocity;
                if (dragging && Math.abs(delta) > slop * 2 && (far || fling)) {
                    listener.onSwipe(delta < 0 ? 1 : -1);
                }
                dragging = false;
                blocked = false;
                release();
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                blocked = false;
                release();
                return true;
            default:
                return true;
        }
    }

    /** 从命中点往上找 ScrollView，看它还能不能往 dir 方向滚（1 向下，-1 向上）。 */
    private boolean scrollerCanScroll(View v, int dir) {
        while (v != null && v != this) {
            if (v instanceof ScrollView) {
                return ((ScrollView) v).canScrollVertically(dir);
            }
            if (!(v.getParent() instanceof View)) break;
            v = (View) v.getParent();
        }
        return false;
    }

    private void track(MotionEvent ev) {
        if (tracker == null) tracker = VelocityTracker.obtain();
        tracker.addMovement(ev);
    }

    private void release() {
        if (tracker != null) {
            tracker.recycle();
            tracker = null;
        }
    }

    /** 命中点是不是横向控件（不能被翻页手势抢走）。 */
    private boolean hitsHorizontal(float x, float y) {
        View hit = hit(this, x, y);
        return hit instanceof SeekBar || hit instanceof Switch
                || hit instanceof EditText || hit instanceof HorizontalScrollView;
    }

    private View hit(View v, float x, float y) {
        if (!(v instanceof ViewGroup)) return v;
        ViewGroup g = (ViewGroup) v;
        for (int i = g.getChildCount() - 1; i >= 0; i--) {
            View c = g.getChildAt(i);
            if (c.getVisibility() != View.VISIBLE) continue;
            float cx = x - c.getX();
            float cy = y - c.getY();
            if (cx >= 0 && cy >= 0 && cx < c.getWidth() && cy < c.getHeight()) {
                return hit(c, cx, cy);
            }
        }
        return v;
    }
}
