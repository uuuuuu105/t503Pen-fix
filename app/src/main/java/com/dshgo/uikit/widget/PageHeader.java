package com.dshgo.uikit.widget;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.shape.SquircleDrawable;

/**
 * 页头：左边一个圆形返回键，标题在整条中间（不是「返回键 + 标题」那种偏右的排法）。
 * 适合「主题」「设置」这类二级页。
 */
public class PageHeader extends FrameLayout implements Theme.Themed {

    private final LinearLayout back;
    private final TextView arrow;
    private final TextView title;

    public PageHeader(Context c) {
        super(c);
        int p = Ui.dp(c, 12);
        setPadding(p, Ui.dp(c, 8), p, Ui.dp(c, 8));

        back = new LinearLayout(c);
        back.setOrientation(LinearLayout.VERTICAL);
        back.setGravity(Gravity.CENTER);
        back.setClickable(true);
        back.setFocusable(true);
        back.setVisibility(GONE);
        int size = Ui.dp(c, 44);
        LayoutParams blp = new LayoutParams(size, size, Gravity.START | Gravity.CENTER_VERTICAL);
        addView(back, blp);

        arrow = new TextView(c);
        arrow.setText("←");
        arrow.setGravity(Gravity.CENTER);
        arrow.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 20));
        back.addView(arrow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        title = new TextView(c);
        title.setGravity(Gravity.CENTER);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 17));
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        LayoutParams tlp = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.gravity = Gravity.CENTER;
        addView(title, tlp);

        setMinimumHeight(Ui.dp(c, 56));
        applyTheme();
    }

    public PageHeader setTitle(CharSequence s) {
        title.setText(s);
        return this;
    }

    public PageHeader setOnBack(View.OnClickListener l) {
        back.setVisibility(l == null ? GONE : VISIBLE);
        back.setOnClickListener(l);
        return this;
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        arrow.setTextColor(t.accent);
        title.setTextColor(t.text);
        back.setBackground(new SquircleDrawable(getContext(), t.accentSoft, 999)
                .setStroke(0.5f, t.hairline));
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
