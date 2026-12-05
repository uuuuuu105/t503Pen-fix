package com.penfix;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.FrameLayout;

/**
 * 悬浮窗根容器：灯带 View 用 match_parent 叠在窗口上，但它不能参与测量。
 *
 * 直接用 FrameLayout 会出事：wrap_content 的父容器遇到 match_parent 的子 View 时，
 * 子 View 按 AT_MOST(屏幕) 测量会返回整块屏幕，父容器跟着撑满，
 * 结果灯带比窗口大一大圈（v3.11 的 bug）。这里测尺寸时跳过灯带，再按最终尺寸
 * 用 EXACTLY 单独测它。
 */
public class OverlayFrame extends FrameLayout {

    public interface TouchWatcher {
        void onTouchEvent(android.view.MotionEvent e);
    }

    private TouchWatcher touchWatcher;

    public void setTouchWatcher(TouchWatcher w) {
        touchWatcher = w;
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        if (touchWatcher != null) touchWatcher.onTouchEvent(ev);
        return super.dispatchTouchEvent(ev);
    }

    public OverlayFrame(Context c) {
        super(c);
    }

    public OverlayFrame(Context c, AttributeSet a) {
        super(c, a);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int maxW = 0;
        int maxH = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c.getId() == R.id.rgb_border) continue;
            measureChild(c, wSpec, hSpec);
            maxW = Math.max(maxW, c.getMeasuredWidth());
            maxH = Math.max(maxH, c.getMeasuredHeight());
        }
        int w = resolveSize(maxW, wSpec);
        int h = resolveSize(maxH, hSpec);
        setMeasuredDimension(w, h);

        View border = findViewById(R.id.rgb_border);
        if (border != null) {
            border.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        }
    }
}
