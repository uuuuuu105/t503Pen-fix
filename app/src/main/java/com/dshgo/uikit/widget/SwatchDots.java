package com.dshgo.uikit.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

import com.dshgo.uikit.core.Palette;
import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;

/**
 * 一排没有文字的小色点，点了直接换色（自定义配色下面的推荐色）。
 * 选中的那一个外面加一圈淡描边。
 */
public class SwatchDots extends View implements Theme.Themed {

    public interface OnPick {
        void onPick(int index, int color);
    }

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int[] colors = Palette.PASTELS;
    private int selected = -1;
    private OnPick listener;

    public SwatchDots(Context c) {
        super(c);
        ring.setStyle(Paint.Style.STROKE);
        applyTheme();
    }

    public SwatchDots setColors(int[] list) {
        colors = list == null ? new int[0] : list;
        if (selected >= colors.length) selected = -1;
        requestLayout();
        invalidate();
        return this;
    }

    public SwatchDots setSelected(int index) {
        selected = index;
        invalidate();
        return this;
    }

    public void setOnPick(OnPick l) {
        listener = l;
    }

    private float dotR() {
        return Ui.dp(this, 12);
    }

    @Override
    protected void onMeasure(int ws, int hs) {
        setMeasuredDimension(MeasureSpec.getSize(ws), Ui.dp(this, 34));
    }

    private float slot() {
        return colors.length == 0 ? getWidth() : getWidth() / (float) colors.length;
    }

    private float cy() {
        return getHeight() / 2f;
    }

    private float cx(int i) {
        return slot() * (i + 0.5f);
    }

    @Override
    protected void onDraw(Canvas c) {
        Tokens t = Theme.t();
        for (int i = 0; i < colors.length; i++) {
            fill.setColor(colors[i]);
            c.drawCircle(cx(i), cy(), dotR(), fill);
            if (i == selected) {
                ring.setStrokeWidth(Ui.dp(this, 1.5f));
                ring.setColor(Ui.alpha(t.accent, 0.75f));
                c.drawCircle(cx(i), cy(), dotR() + Ui.dp(this, 3), ring);
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_DOWN) return true;
        int hit = (int) (e.getX() / Math.max(1f, slot()));
        if (hit < 0 || hit >= colors.length) return true;
        selected = hit;
        invalidate();
        if (listener != null) listener.onPick(hit, colors[hit]);
        return true;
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
}
