package com.dshgo.uikit.widget;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;

import com.dshgo.uikit.core.Motion;
import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.shape.SquircleDrawable;

/** 按钮四态：primary / tonal / ghost / danger，按下回弹。 */
public class DButton extends TextView implements Theme.Themed {

    public static final int PRIMARY = 0, TONAL = 1, GHOST = 2, DANGER = 3;

    private int style = PRIMARY;
    private boolean loading;

    public DButton(Context c) {
        super(c);
        setGravity(Gravity.CENTER);
        setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 14));
        setPadding(Ui.dp(c, 20), Ui.dp(c, 13), Ui.dp(c, 20), Ui.dp(c, 13));
        setClickable(true);
        applyTheme();
    }

    public DButton setStyle(int s) {
        style = s;
        applyTheme();
        return this;
    }

    public DButton setLoading(boolean on) {
        loading = on;
        setAlpha(on ? 0.6f : 1f);
        setEnabled(!on);
        return this;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) Motion.press(this);
        return super.onTouchEvent(e);
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        int bg, fg;
        switch (style) {
            case TONAL:
                bg = t.accentSoft;
                fg = t.accent;
                break;
            case GHOST:
                bg = t.surfaceAlt;
                fg = t.text;
                break;
            case DANGER:
                bg = Ui.alpha(t.danger, 0.14f);
                fg = t.danger;
                break;
            default:
                bg = t.accent;
                fg = t.onAccent;
        }
        SquircleDrawable base = new SquircleDrawable(getContext(), bg, 16);
        setBackground(new RippleDrawable(ColorStateList.valueOf(Ui.alpha(fg, 0.16f)), base, null));
        setTextColor(fg);
        setTypeface(null, android.graphics.Typeface.BOLD);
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
