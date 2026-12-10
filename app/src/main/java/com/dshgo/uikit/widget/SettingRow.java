package com.dshgo.uikit.widget;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.shape.SquircleDrawable;

/**
 * 设置行：左侧圆角图标块（「Aa」那种淡紫底）+ 标题 + 副标题 + 右侧控件。
 * 右侧默认是状态文字，也可以塞分段控件 / 开关 / 滑块。
 */
public class SettingRow extends LinearLayout implements Theme.Themed {

    private final TextView glyph;
    private final TextView title;
    private final TextView subtitle;
    private final TextView status;
    private final TextView chevron;
    private final LinearLayout textCol;
    private View trailing;
    private boolean flush;

    public SettingRow(Context c) {
        super(c);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(c, 14);
        setPadding(p, Ui.dp(c, 12), p, Ui.dp(c, 12));
        setClickable(true);
        setFocusable(true);

        glyph = new TextView(c);
        glyph.setGravity(Gravity.CENTER);
        glyph.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 15));
        glyph.setTypeface(null, android.graphics.Typeface.BOLD);
        int tile = Ui.dp(c, 34);
        LayoutParams glp = new LayoutParams(tile, tile);
        glp.rightMargin = Ui.dp(c, 12);
        addView(glyph, glp);

        textCol = new LinearLayout(c);
        textCol.setOrientation(VERTICAL);
        title = new TextView(c);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 15));
        subtitle = new TextView(c);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 12));
        subtitle.setPadding(0, Ui.dp(c, 3), 0, 0);
        subtitle.setVisibility(GONE);
        textCol.addView(title);
        textCol.addView(subtitle);
        addView(textCol, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        status = new TextView(c);
        status.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 12));
        addView(status);

        chevron = new TextView(c);
        chevron.setText("›");
        chevron.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 18));
        chevron.setPadding(Ui.dp(c, 6), 0, 0, 0);
        chevron.setVisibility(GONE);
        addView(chevron);
        applyTheme();
    }

    public SettingRow setGlyph(String text) {
        glyph.setText(text);
        glyph.setVisibility(text == null || text.length() == 0 ? GONE : VISIBLE);
        return this;
    }

    public SettingRow setGlyphDrawable(int resId) {
        ImageView iv = new ImageView(getContext());
        iv.setImageResource(resId);
        glyph.setText("");
        return this;
    }

    public SettingRow setTitle(CharSequence s) {
        title.setText(s);
        return this;
    }

    public SettingRow setSubtitle(CharSequence s) {
        subtitle.setText(s);
        subtitle.setVisibility(s == null || s.length() == 0 ? GONE : VISIBLE);
        return this;
    }

    public SettingRow setStatus(CharSequence s) {
        status.setText(s);
        status.setVisibility(s == null ? GONE : VISIBLE);
        return this;
    }

    /** 右侧塞任意控件（会自动替换状态文字）。 */
    public SettingRow setTrailing(View v) {
        if (trailing != null) removeView(trailing);
        trailing = v;
        status.setVisibility(GONE);
        if (v != null) addView(v);
        return this;
    }

    public SettingRow setChevron(boolean on) {
        chevron.setVisibility(on ? VISIBLE : GONE);
        return this;
    }

    /** 放进 CardGroup 时用：去掉自身底色，只留水波。 */
    public SettingRow setFlush(boolean on) {
        flush = on;
        applyTheme();
        return this;
    }

    public CharSequence getStatusText() {
        return status.getText();
    }

    public LinearLayout textColumn() {
        return textCol;
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        int ripple = Ui.alpha(t.text, 0.07f);
        if (flush) {
            // 卡片自己已经有底色，这里只补一层被裁住的按压水波
            setBackground(new RippleDrawable(ColorStateList.valueOf(ripple),
                    new SquircleDrawable(getContext(), 0x00000000, Tokens.R18),
                    new SquircleDrawable(getContext(), 0xFFFFFFFF, Tokens.R18)));
        } else {
            setBackground(new RippleDrawable(ColorStateList.valueOf(ripple),
                    new SquircleDrawable(getContext(), t.surface, Tokens.R18), null));
        }
        glyph.setTextColor(t.accent);
        glyph.setBackground(new SquircleDrawable(getContext(), t.accentSoft, 11));
        title.setTextColor(t.text);
        subtitle.setTextColor(t.text3);
        status.setTextColor(t.text3);
        chevron.setTextColor(t.text3);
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
