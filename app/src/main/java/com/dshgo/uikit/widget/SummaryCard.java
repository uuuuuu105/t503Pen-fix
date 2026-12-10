package com.dshgo.uikit.widget;

import android.content.Context;
import android.util.TypedValue;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.shape.SquircleDrawable;

/** 顶部摘要卡：第一行标题、第二行状态。 */
public class SummaryCard extends LinearLayout implements Theme.Themed {

    private final TextView title;
    private final TextView status;

    public SummaryCard(Context c) {
        super(c);
        setOrientation(VERTICAL);
        int p = Ui.dp(c, 16);
        setPadding(p, p, p, p);
        setClickable(true);
        title = new TextView(c);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 15));
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        status = new TextView(c);
        status.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 12));
        status.setPadding(0, Ui.dp(c, 5), 0, 0);
        addView(title);
        addView(status);
        applyTheme();
    }

    public SummaryCard setTitle(CharSequence s) {
        title.setText(s);
        return this;
    }

    public SummaryCard setStatus(CharSequence s) {
        status.setText(s);
        return this;
    }

    public SummaryCard setStatusColor(int color) {
        status.setTextColor(color);
        return this;
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        setBackground(new SquircleDrawable(getContext(), t.surface, Tokens.R22));
        title.setTextColor(t.text);
        status.setTextColor(t.text3);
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
