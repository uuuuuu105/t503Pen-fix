package com.dshgo.uikit.sheet;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.core.Motion;
import com.dshgo.uikit.shape.SquircleDrawable;

/** 悬浮底栏：超椭圆条 + 滑动指示药丸。 */
public class DBottomBar extends FrameLayout implements Theme.Themed {

    public interface OnItemSelected {
        void onSelected(int index);
    }

    private final LinearLayout row;
    private final Indicator indicator;
    private OnItemSelected listener;
    private int selected;
    private int lastWidth = -1;

    public DBottomBar(Context c) {
        super(c);
        int p = Ui.dp(c, 5);
        setPadding(p, p, p, p);
        indicator = new Indicator(c);
        addView(indicator, new LayoutParams(0, LayoutParams.MATCH_PARENT));
        row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        applyTheme();
        addOnLayoutChangeListener(new OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b,
                                       int ol, int ot, int or, int ob) {
                if (r - l != lastWidth) {
                    lastWidth = r - l;
                    placeIndicator(false);
                }
            }
        });
    }

    public DBottomBar addItem(String label) {
        final int index = row.getChildCount();
        TextView tv = new TextView(getContext());
        tv.setText(label);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(getContext(), 11));
        tv.setPadding(0, Ui.dp(getContext(), 14), 0, Ui.dp(getContext(), 14));
        tv.setClickable(true);
        tv.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                select(index, true);
            }
        });
        row.addView(tv, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        post(new Runnable() {
            @Override
            public void run() {
                placeIndicator(false);
            }
        });
        return this;
    }

    public DBottomBar setOnItemSelected(OnItemSelected l) {
        listener = l;
        return this;
    }

    public void select(int index, boolean animate) {
        selected = Math.max(0, Math.min(row.getChildCount() - 1, index));
        placeIndicator(animate);
        for (int i = 0; i < row.getChildCount(); i++) {
            ((TextView) row.getChildAt(i)).setTextColor(
                    i == selected ? Theme.t().accent : Theme.t().text3);
        }
        if (listener != null) listener.onSelected(selected);
    }

    public int selectedIndex() {
        return selected;
    }

    private void placeIndicator(boolean animate) {
        if (row.getChildCount() == 0 || row.getWidth() == 0) return;
        float seg = row.getWidth() / (float) row.getChildCount();
        float left = getPaddingLeft() + seg * selected + Ui.dp(this, 4);
        float right = getPaddingLeft() + seg * (selected + 1) - Ui.dp(this, 4);
        indicator.animateTo((int) left, (int) right, animate);
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        setBackground(new SquircleDrawable(getContext(), t.surface, Tokens.R26));
        indicator.color(t.accentSoft);
        for (int i = 0; i < row.getChildCount(); i++) {
            ((TextView) row.getChildAt(i)).setTextColor(
                    i == selected ? t.accent : t.text3);
        }
        invalidate();
    }

    static final class Indicator extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private int left, right;
        private ValueAnimator anim;

        Indicator(Context c) {
            super(c);
        }

        void color(int c) {
            p.setColor(c);
            invalidate();
        }

        void animateTo(int l, int r, boolean animate) {
            if (anim != null) anim.cancel();
            final int fl = left, fr = right;
            if (!animate) {
                left = l;
                right = r;
                invalidate();
                return;
            }
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(Motion.SIZE);
            anim.setInterpolator(Motion.EASE);
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    float t = (Float) a.getAnimatedValue();
                    left = Math.round(fl + (l - fl) * t);
                    right = Math.round(fr + (r - fr) * t);
                    invalidate();
                }
            });
            anim.start();
        }

        @Override
        protected void onDraw(Canvas c) {
            if (right <= left) return;
            box.set(left, 0, right, getHeight());
            c.drawRoundRect(box, getHeight() / 2f, getHeight() / 2f, p);
        }
    }
}
