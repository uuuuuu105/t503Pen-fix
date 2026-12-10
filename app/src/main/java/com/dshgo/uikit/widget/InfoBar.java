package com.dshgo.uikit.widget;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.shape.SquircleDrawable;

/**
 * 通栏长条：主标题 + 副标题，右侧一个小符号（文字或图标）。
 * 比如「问题反馈 / GitHub Issues ↗」「社区页上线 / 10月24日」。
 */
public class InfoBar extends LinearLayout implements Theme.Themed {

    private final TextView icon, title, subtitle, trailing;
    private int circleColor = 0xFF2E4A3A;

    public InfoBar(Context c) {
        super(c);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setClickable(true);
        int p = Ui.dp(c, 14);
        setPadding(p, Ui.dp(c, 14), p, Ui.dp(c, 14));

        icon = new TextView(c);
        icon.setGravity(Gravity.CENTER);
        icon.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 16));
        int size = Ui.dp(c, 38);
        icon.setVisibility(GONE);
        LayoutParams ilp = new LayoutParams(size, size);
        ilp.rightMargin = Ui.dp(c, 12);
        addView(icon, ilp);

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(VERTICAL);
        title = new TextView(c);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 15));
        subtitle = new TextView(c);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 12));
        subtitle.setPadding(0, Ui.dp(c, 4), 0, 0);
        col.addView(title);
        col.addView(subtitle);
        addView(col, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        trailing = new TextView(c);
        trailing.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 13));
        trailing.setPadding(Ui.dp(c, 10), 0, 0, 0);
        addView(trailing);
        applyTheme();
    }

    public InfoBar setGlyph(String s, int color) {
        circleColor = color;
        icon.setText(s);
        icon.setVisibility(VISIBLE);
        applyTheme();
        return this;
    }

    public InfoBar setTitle(String s) {
        title.setText(s);
        return this;
    }

    public InfoBar setSubtitle(String s) {
        subtitle.setText(s);
        return this;
    }

    public InfoBar setTrailing(String s) {
        trailing.setText(s);
        return this;
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        SquircleDrawable bg = new SquircleDrawable(getContext(),
                t.dark ? 0x14FFFFFF : t.surface, 18);
        if (!t.dark) bg.setStroke(1f, t.hairline);
        setBackground(bg);

        icon.setBackground(new SquircleDrawable(getContext(), circleColor, 999));
        icon.setTextColor(Tokens.contrast(circleColor));

        title.setTextColor(t.text);
        subtitle.setTextColor(t.dark ? t.text2 : t.text3);
        trailing.setTextColor(t.dark ? t.text2 : t.text3);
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

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
