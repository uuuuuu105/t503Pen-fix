package com.dshgo.uikit.widget;

import android.content.Context;
import android.util.TypedValue;
import android.widget.TextView;

import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;

/** 分组小标题：11sp、字距放宽、三级文字色。 */
public class SectionHeader extends TextView implements Theme.Themed {

    public SectionHeader(Context c) {
        super(c);
        setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 11));
        setLetterSpacing(0.12f);
        setPadding(Ui.dp(c, 4), Ui.dp(c, 18), 0, Ui.dp(c, 6));
        applyTheme();
    }

    public SectionHeader withText(String s) {
        setText(s);
        return this;
    }

    @Override
    public void applyTheme() {
        setTextColor(Theme.t().text3);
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
