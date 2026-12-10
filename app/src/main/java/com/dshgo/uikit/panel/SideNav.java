package com.dshgo.uikit.panel;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.shape.SquircleDrawable;

/** 侧边面板里的导航列表：图标 + 文字，选中项垫一层强调色。 */
public class SideNav extends LinearLayout implements Theme.Themed {

    public interface OnItemSelected {
        void onSelected(int index, CharSequence label);
    }

    private int selected;
    private OnItemSelected listener;

    public SideNav(Context c) {
        super(c);
        setOrientation(VERTICAL);
        setPadding(Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8));
    }

    public SideNav addItem(String glyph, String label) {
        final int index = getChildCount();
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(getContext(), 14), Ui.dp(getContext(), 13),
                Ui.dp(getContext(), 14), Ui.dp(getContext(), 13));
        row.setClickable(true);
        row.setTag(label);

        TextView icon = new TextView(getContext());
        icon.setText(glyph);
        icon.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(getContext(), 16));
        icon.setLayoutParams(new LayoutParams(Ui.dp(getContext(), 28),
                LayoutParams.WRAP_CONTENT));
        row.addView(icon);

        TextView text = new TextView(getContext());
        text.setText(label);
        text.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(getContext(), 14));
        text.setPadding(Ui.dp(getContext(), 6), 0, 0, 0);
        row.addView(text);

        row.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                setSelected(index);
                if (listener != null) {
                    listener.onSelected(index, (CharSequence) v.getTag());
                }
            }
        });
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(getContext(), 2);
        addView(row, lp);
        style();
        return this;
    }

    public SideNav setOnItemSelected(OnItemSelected l) {
        listener = l;
        return this;
    }

    public void setSelected(int index) {
        selected = Ui.clamp(index, 0, Math.max(0, getChildCount() - 1));
        style();
    }

    public int selectedIndex() {
        return selected;
    }

    private void style() {
        Tokens t = Theme.t();
        int onText = Ui.lerpColor(t.accent, t.text, 0.25f);
        int onBg = t.accentSoft;
        int normalText = t.text2;
        int normalIcon = t.text3;
        for (int i = 0; i < getChildCount(); i++) {
            LinearLayout row = (LinearLayout) getChildAt(i);
            boolean on = i == selected;
            TextView icon = (TextView) row.getChildAt(0);
            TextView text = (TextView) row.getChildAt(1);
            text.setTextColor(on ? onText : normalText);
            icon.setTextColor(on ? onText : normalIcon);
            row.setBackground(new RippleDrawable(
                    ColorStateList.valueOf(Ui.alpha(t.text, 0.08f)),
                    new SquircleDrawable(getContext(),
                            on ? onBg : 0x00000000, 14),
                    new SquircleDrawable(getContext(), 0xFFFFFFFF, 14)));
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
