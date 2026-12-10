package com.dshgo.uikit.widget;

import android.content.Context;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.shape.SquircleDrawable;

/** 空状态/建议卡：标题 + 说明 + 若干可点建议。 */
public class EmptyStateCard extends LinearLayout implements Theme.Themed {

    public EmptyStateCard(Context c) {
        super(c);
        setOrientation(VERTICAL);
        int p = Ui.dp(c, 18);
        setPadding(p, p, p, p);
        applyTheme();
    }

    public EmptyStateCard title(String s) {
        TextView tv = new TextView(getContext());
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(getContext(), 15));
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        tv.setTextColor(Theme.t().text);
        addView(tv);
        return this;
    }

    public EmptyStateCard hint(String s) {
        TextView tv = new TextView(getContext());
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(getContext(), 12));
        tv.setTextColor(Theme.t().text3);
        tv.setPadding(0, Ui.dp(getContext(), 6), 0, 0);
        addView(tv);
        return this;
    }

    public EmptyStateCard suggestion(String title, String subtitle, View.OnClickListener l) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(VERTICAL);
        int p = Ui.dp(getContext(), 14);
        row.setPadding(p, Ui.dp(getContext(), 12), p, Ui.dp(getContext(), 12));
        row.setClickable(true);
        row.setOnClickListener(l);
        Tokens t = Theme.t();
        row.setBackground(new SquircleDrawable(getContext(), t.surfaceAlt, 14));
        TextView a = new TextView(getContext());
        a.setText(title);
        a.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(getContext(), 14));
        a.setTextColor(t.text);
        row.addView(a);
        if (subtitle != null) {
            TextView b = new TextView(getContext());
            b.setText(subtitle);
            b.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(getContext(), 12));
            b.setTextColor(t.text3);
            b.setPadding(0, Ui.dp(getContext(), 4), 0, 0);
            row.addView(b);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(getContext(), 10);
        addView(row, lp);
        return this;
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        setBackground(new SquircleDrawable(getContext(), t.surface, Tokens.R22));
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
