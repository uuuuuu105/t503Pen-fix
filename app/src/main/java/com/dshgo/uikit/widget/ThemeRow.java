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
 * 主题包那一列的行：左边一块 44dp 圆角图标 + 标题 + 副标题，
 * 右边可能是 ✓（当前）、⋯（更多）、›（进入新页面）或者什么都不放。
 */
public class ThemeRow extends LinearLayout implements Theme.Themed {

    public static final int NONE = 0;
    public static final int CHECK = 1;
    public static final int MORE = 2;
    public static final int CHEVRON = 3;

    private final LinearLayout iconBox;
    private final TextView glyph;
    private final TextView title;
    private final TextView subtitle;
    private final TextView trailing;
    private int iconBg;
    private int iconFg;
    private int trailingKind = CHEVRON;

    public ThemeRow(Context c) {
        super(c);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setClickable(true);
        setFocusable(true);
        int h = Ui.dp(c, 16);
        setPadding(h, Ui.dp(c, 13), h, Ui.dp(c, 13));

        iconBox = new LinearLayout(c);
        iconBox.setGravity(Gravity.CENTER);
        int size = Ui.dp(c, 44);
        LayoutParams ilp = new LayoutParams(size, size);
        ilp.rightMargin = Ui.dp(c, 14);
        addView(iconBox, ilp);

        glyph = new TextView(c);
        glyph.setGravity(Gravity.CENTER);
        glyph.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 17));
        iconBox.addView(glyph, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(VERTICAL);
        title = new TextView(c);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 16));
        title.setSingleLine(true);
        subtitle = new TextView(c);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 13));
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        subtitle.setPadding(0, Ui.dp(c, 5), 0, 0);
        col.addView(title);
        col.addView(subtitle);
        addView(col, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        trailing = new TextView(c);
        trailing.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 19));
        trailing.setGravity(Gravity.CENTER);
        trailing.setPadding(Ui.dp(c, 10), 0, 0, 0);
        addView(trailing, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        applyTheme();
    }

    public ThemeRow setGlyph(CharSequence s) {
        glyph.setText(s);
        return this;
    }

    /** 图标底块颜色；传 0（透明）就是纯线性图标那三行。 */
    public ThemeRow setIconTint(int bg, int fg) {
        iconBg = bg;
        iconFg = fg;
        applyTheme();
        return this;
    }

    public ThemeRow setTitle(CharSequence s) {
        title.setText(s);
        return this;
    }

    public ThemeRow setSubtitle(CharSequence s) {
        subtitle.setText(s);
        subtitle.setVisibility(s == null || s.length() == 0 ? GONE : VISIBLE);
        return this;
    }

    public ThemeRow setTrailing(int kind) {
        trailingKind = kind;
        trailing.setText(kind == CHECK ? "✓" : kind == MORE ? "⋯" : kind == CHEVRON ? "›" : "");
        trailing.setVisibility(kind == NONE ? GONE : VISIBLE);
        applyTheme();
        return this;
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        title.setTextColor(t.text);
        subtitle.setTextColor(t.text3);
        glyph.setTextColor(iconBg == 0 ? t.text3 : iconFg);
        if (iconBg == 0) {
            iconBox.setBackground(null);
        } else {
            iconBox.setBackground(new SquircleDrawable(getContext(), iconBg, 14));
        }
        trailing.setTextColor(trailingKind == CHECK ? t.accent : t.text3);
        // 水波被行圆角裁住，不会漫到整张卡片
        setBackground(new RippleDrawable(
                ColorStateList.valueOf(Ui.alpha(t.text, 0.06f)),
                new SquircleDrawable(getContext(), 0x00000000, Tokens.R18),
                new SquircleDrawable(getContext(), 0xFFFFFFFF, Tokens.R18)));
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
