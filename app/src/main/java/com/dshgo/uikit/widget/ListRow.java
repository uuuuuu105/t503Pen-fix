package com.dshgo.uikit.widget;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;

/** 列表行：标题 + 副标题 + 右侧文字，底部分隔线。 */
public class ListRow extends LinearLayout implements Theme.Themed {

    private final TextView title, subtitle, right, chevron;
    private final View divider;

    public ListRow(Context c) {
        super(c);
        setOrientation(VERTICAL);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(c, 14);
        row.setPadding(p, Ui.dp(c, 12), p, Ui.dp(c, 12));
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(VERTICAL);
        title = new TextView(c);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 14));
        subtitle = new TextView(c);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 12));
        subtitle.setPadding(0, Ui.dp(c, 3), 0, 0);
        subtitle.setVisibility(GONE);
        col.addView(title);
        col.addView(subtitle);
        row.addView(col, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        right = new TextView(c);
        right.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 12));
        row.addView(right);
        chevron = new TextView(c);
        chevron.setText("›");
        chevron.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 18));
        chevron.setPadding(Ui.dp(c, 6), 0, 0, 0);
        chevron.setVisibility(GONE);
        row.addView(chevron);
        addView(row);
        divider = new View(c);
        addView(divider, new LayoutParams(LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(c, 0.5f))));
        applyTheme();
    }

    public ListRow setTitle(CharSequence s) {
        title.setText(s);
        return this;
    }

    public ListRow setSubtitle(CharSequence s) {
        subtitle.setText(s);
        subtitle.setVisibility(s == null ? GONE : VISIBLE);
        return this;
    }

    public ListRow setRight(CharSequence s) {
        right.setText(s);
        return this;
    }

    public ListRow setChevron(boolean on) {
        chevron.setVisibility(on ? VISIBLE : GONE);
        return this;
    }

    public ListRow divider(boolean on) {
        divider.setVisibility(on ? VISIBLE : GONE);
        return this;
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        title.setTextColor(t.text);
        subtitle.setTextColor(t.text3);
        right.setTextColor(t.text3);
        chevron.setTextColor(t.text3);
        divider.setBackgroundColor(t.divider);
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
