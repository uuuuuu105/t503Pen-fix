package com.dshgo.uikit.widget;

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

/**
 * 深色卡片里的一行：图标 + 标题（可带角标）+ 说明 + 箭头。
 * 默认按「深色卡片」配色，也可以 setOnDark(false) 放到普通卡片里。
 */
public class ListTile extends LinearLayout implements Theme.Themed {

    private final TextView icon, title, subtitle, chevron;
    private final TextView badge;
    private final LinearLayout titleRow;
    private boolean onDark = true;

    public ListTile(Context c) {
        super(c);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(c, 12);
        setPadding(p, Ui.dp(c, 14), p, Ui.dp(c, 14));
        setClickable(true);
        setFocusable(true);

        icon = new TextView(c);
        icon.setGravity(Gravity.CENTER);
        icon.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 18));
        LayoutParams ilp = new LayoutParams(Ui.dp(c, 30), LayoutParams.WRAP_CONTENT);
        ilp.rightMargin = Ui.dp(c, 14);
        addView(icon, ilp);

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(VERTICAL);

        titleRow = new LinearLayout(c);
        titleRow.setOrientation(HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        title = new TextView(c);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 15));
        titleRow.addView(title);

        badge = new TextView(c);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 10));
        badge.setPadding(Ui.dp(c, 8), Ui.dp(c, 3), Ui.dp(c, 8), Ui.dp(c, 3));
        badge.setVisibility(GONE);
        LayoutParams blp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        blp.leftMargin = Ui.dp(c, 8);
        titleRow.addView(badge, blp);

        subtitle = new TextView(c);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 12));
        subtitle.setLineSpacing(Ui.dp(c, 3), 1f);
        subtitle.setPadding(0, Ui.dp(c, 5), 0, 0);

        col.addView(titleRow);
        col.addView(subtitle);
        addView(col, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        chevron = new TextView(c);
        chevron.setText("›");
        chevron.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 20));
        chevron.setPadding(Ui.dp(c, 8), 0, 0, 0);
        addView(chevron);
        applyTheme();
    }

    public ListTile setGlyph(String s) {
        icon.setText(s);
        return this;
    }

    public ListTile setTitle(CharSequence s) {
        title.setText(s);
        return this;
    }

    public ListTile setSubtitle(CharSequence s) {
        subtitle.setText(s);
        subtitle.setVisibility(s == null || s.length() == 0 ? GONE : VISIBLE);
        return this;
    }

    public ListTile setBadge(CharSequence s) {
        badge.setText(s);
        badge.setVisibility(s == null || s.length() == 0 ? GONE : VISIBLE);
        applyBadge();
        return this;
    }

    public ListTile setChevron(boolean on) {
        chevron.setVisibility(on ? VISIBLE : GONE);
        return this;
    }

    public ListTile setOnDark(boolean on) {
        onDark = on;
        applyTheme();
        return this;
    }

    private void applyBadge() {
        Tokens t = Theme.t();
        int bg = onDark ? Ui.alpha(t.accent, 0.22f) : t.accentSoft;
        int fg = onDark ? Ui.lerpColor(t.accent, 0xFFFFFFFF, 0.35f) : t.accent;
        badge.setTextColor(fg);
        badge.setBackground(new SquircleDrawable(getContext(), bg, 999));
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        int text = onDark ? 0xFFF2F3F5 : t.text;
        int sub = onDark ? 0xFF9BA1AA : t.text3;
        int iconColor = onDark ? 0xFFC6CBD2 : t.text2;
        int chevronColor = onDark ? 0xFF6F7681 : t.text3;

        icon.setTextColor(iconColor);
        title.setTextColor(text);
        subtitle.setTextColor(sub);
        chevron.setTextColor(chevronColor);
        applyBadge();
        // 深色卡片/侧边面板里同样用 content + mask 收住水波，避免无界投射到整块面板
        setBackground(new RippleDrawable(
                ColorStateList.valueOf(Ui.alpha(onDark ? 0xFFFFFFFF : t.text, 0.08f)),
                new SquircleDrawable(getContext(), 0x00000000, 18),
                new SquircleDrawable(getContext(), 0xFFFFFFFF, 18)));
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
