package com.dshgo.uikit.widget;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.dshgo.uikit.core.Haptics;
import com.dshgo.uikit.core.Motion;
import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.shape.SquircleDrawable;

/**
 * 一排小按钮（药丸页签）。
 *
 * 切换时：旧按钮立刻变色（不做缩放），新按钮从 0.85 稍微放大到 1 ——
 * 这样视线会自然落到新选中的那颗上。
 */
public class PillTabs extends LinearLayout implements Theme.Themed {

    public interface OnSelect {
        void onSelect(int index, CharSequence label);
    }

    private int selected;
    private boolean onDark = true;
    private OnSelect listener;

    public PillTabs(Context c) {
        super(c);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
    }

    public PillTabs setOnDark(boolean on) {
        onDark = on;
        style();
        return this;
    }

    public PillTabs addItem(String label) {
        final int index = getChildCount();
        TextView chip = new TextView(getContext());
        chip.setText(label);
        chip.setTag(label);
        chip.setGravity(Gravity.CENTER);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(getContext(), 12));
        chip.setPadding(Ui.dp(getContext(), 13), Ui.dp(getContext(), 7),
                Ui.dp(getContext(), 13), Ui.dp(getContext(), 7));
        chip.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                select(index, true);
            }
        });
        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Ui.dp(getContext(), 8);
        addView(chip, lp);
        style();
        return this;
    }

    public int selectedIndex() {
        return selected;
    }

    public void setOnSelect(OnSelect l) {
        listener = l;
    }

    public void select(int index, boolean animate) {
        if (getChildCount() == 0) return;
        int old = selected;
        selected = Ui.clamp(index, 0, getChildCount() - 1);
        style();
        if (animate && old != selected) {
            Haptics.press(this);
            final View chip = getChildAt(selected);
            chip.animate().cancel();
            chip.setScaleX(0.85f);
            chip.setScaleY(0.85f);
            chip.animate().scaleX(1f).scaleY(1f)
                    .setDuration(Motion.SIZE)
                    .setInterpolator(Motion.spring())
                    .start();
        }
        if (listener != null) {
            listener.onSelect(selected, (CharSequence) getChildAt(selected).getTag());
        }
    }

    private void style() {
        Tokens t = Theme.t();
        for (int i = 0; i < getChildCount(); i++) {
            TextView chip = (TextView) getChildAt(i);
            boolean on = i == selected;
            if (onDark) {
                chip.setTextColor(on ? Ui.lerpColor(t.accent, 0xFFFFFFFF, 0.35f) : 0xFF9BA1AA);
                chip.setBackground(new SquircleDrawable(getContext(),
                        on ? Ui.alpha(t.accent, 0.22f) : 0x00000000, 999));
            } else {
                chip.setTextColor(on ? t.accent : t.text3);
                chip.setBackground(new SquircleDrawable(getContext(),
                        on ? t.accentSoft : 0x00000000, 999));
            }
            chip.setTypeface(null, on ? android.graphics.Typeface.BOLD
                    : android.graphics.Typeface.NORMAL);
            if (i != selected) chip.setScaleX(1f);
        }
    }

    @Override
    public void applyTheme() {
        style();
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
