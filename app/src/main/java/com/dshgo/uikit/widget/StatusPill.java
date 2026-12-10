package com.dshgo.uikit.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

import com.dshgo.uikit.core.Fonts;
import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.shape.SquircleDrawable;

/** 状态胶囊：● 已连接。tone 决定点与字色。 */
public class StatusPill extends TextView implements Theme.Themed {

    public static final int NEUTRAL = 0, OK = 1, WARN = 2, BAD = 3, ACCENT = 4;

    private int tone = NEUTRAL;

    public StatusPill(Context c) {
        super(c);
        init(c);
    }

    /** XML 布局用：必须保留 AttributeSet 构造，否则 inflate 会直接崩。 */
    public StatusPill(Context c, AttributeSet attrs) {
        super(c, attrs);
        init(c);
    }

    private void init(Context c) {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 11));
        setGravity(Gravity.CENTER_VERTICAL);
        setTypeface(Fonts.mono(c));
        setPadding(Ui.dp(c, 11), Ui.dp(c, 6), Ui.dp(c, 11), Ui.dp(c, 6));
        applyTheme();
    }

    public StatusPill setTone(int t) {
        tone = t;
        applyTheme();
        return this;
    }

    public StatusPill setLabel(String text) {
        setText("● " + text);
        return this;
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        int fg = tone == OK ? t.ok : tone == WARN ? t.warn : tone == BAD ? t.danger
                : tone == ACCENT ? t.accent : t.text3;
        setTextColor(fg);
        setBackground(new SquircleDrawable(getContext(), t.surfaceAlt, 999));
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
