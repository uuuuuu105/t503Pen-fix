package com.dshgo.uikit.widget;

import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.text.InputType;
import android.util.TypedValue;
import android.widget.EditText;

import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.shape.SquircleDrawable;

/** 超椭圆输入框：聚焦时描边换成强调色。 */
public class DInput extends EditText implements Theme.Themed {

    private SquircleDrawable bg;
    private boolean focused;

    public DInput(Context c) {
        super(c);
        init(c, true);
    }

    /** XML 布局用；保留 AttributeSet 构造，否则 inflate 会崩。 */
    public DInput(Context c, AttributeSet attrs) {
        super(c, attrs);
        init(c, false);
    }

    private void init(Context c, boolean defaultInputType) {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 14));
        setPadding(Ui.dp(c, 16), Ui.dp(c, 14), Ui.dp(c, 16), Ui.dp(c, 14));
        if (defaultInputType) {
            setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        }
        applyTheme();
    }

    public DInput hint(String s) {
        setHint(s);
        return this;
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        bg = new SquircleDrawable(getContext(), t.recess, Tokens.R14);
        bg.setStroke(1f, focused ? t.accent : t.divider);
        setBackground(bg);
        setTextColor(t.text);
        setHintTextColor(t.text3);
    }

    @Override
    protected void onFocusChanged(boolean gain, int direction, Rect previouslyFocusedRect) {
        super.onFocusChanged(gain, direction, previouslyFocusedRect);
        focused = gain;
        Tokens t = Theme.t();
        if (bg != null) bg.setStroke(1f, gain ? t.accent : t.divider);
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
