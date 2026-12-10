package com.dshgo.uikit.widget;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.shape.SquircleDrawable;

/** 输入框上方的快捷胶囊。 */
public class QuickChip extends TextView implements Theme.Themed {

    public QuickChip(Context c) {
        super(c);
        setGravity(Gravity.CENTER);
        setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 12));
        setPadding(Ui.dp(c, 13), Ui.dp(c, 8), Ui.dp(c, 13), Ui.dp(c, 8));
        setClickable(true);
        applyTheme();
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        setTextColor(t.text2);
        setBackground(new RippleDrawable(ColorStateList.valueOf(Ui.alpha(t.text, 0.08f)),
                new SquircleDrawable(getContext(), t.surface, 999), null));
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
