package com.dshgo.uikit.widget;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.dshgo.uikit.core.Motion;
import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.shape.SquircleDrawable;

/**
 * 「玩法」卡片：圆形图标 + 标题 + 说明，点按会回缩一下再弹回。
 * 明暗两套：深色页走半透明白底，浅色页走 surface + hairline。
 */
public class PlayCard extends LinearLayout implements Theme.Themed {

    private final TextView icon, title, subtitle;

    public PlayCard(Context c) {
        super(c);
        setOrientation(VERTICAL);
        setClickable(true);
        int p = Ui.dp(c, 14);
        setPadding(p, Ui.dp(c, 14), p, Ui.dp(c, 16));

        icon = new TextView(c);
        icon.setGravity(Gravity.CENTER);
        icon.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 18));
        int size = Ui.dp(c, 40);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(size, size);
        ilp.bottomMargin = Ui.dp(c, 12);
        addView(icon, ilp);

        title = new TextView(c);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 16));
        title.setSingleLine(true);
        addView(title);

        subtitle = new TextView(c);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 12));
        subtitle.setPadding(0, Ui.dp(c, 4), 0, 0);
        subtitle.setMaxLines(2);
        addView(subtitle);
        applyTheme();
    }

    public PlayCard setGlyph(String s) {
        icon.setText(s);
        return this;
    }

    public PlayCard setTitle(String s) {
        title.setText(s);
        return this;
    }

    public PlayCard setSubtitle(String s) {
        subtitle.setText(s);
        return this;
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        SquircleDrawable bg = new SquircleDrawable(getContext(),
                t.dark ? 0x14FFFFFF : t.surface, 18);
        if (!t.dark) bg.setStroke(1f, t.hairline);
        setBackground(bg);

        int circle = t.dark ? 0xFF24406B : t.accentSoft;
        icon.setBackground(new SquircleDrawable(getContext(), circle, 999));
        icon.setTextColor(Tokens.contrast(circle));

        title.setTextColor(t.text);
        subtitle.setTextColor(t.dark ? t.text2 : t.text3);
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
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            animate().cancel();
            animate().scaleX(0.96f).scaleY(0.96f).alpha(0.92f)
                    .setDuration(90).setInterpolator(Motion.EASE).start();
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            animate().cancel();
            animate().scaleX(1f).scaleY(1f).alpha(1f)
                    .setDuration(Motion.SIZE).setInterpolator(Motion.rebound()).start();
        }
        return super.onTouchEvent(e);
    }
}
