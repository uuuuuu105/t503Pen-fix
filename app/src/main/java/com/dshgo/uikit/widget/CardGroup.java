package com.dshgo.uikit.widget;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.shape.SquircleDrawable;

/**
 * 一张圆角卡片装一组行：行与行之间画一条很淡的内缩分隔线。
 * 行自己不要再带底色（SettingRow 用 setFlush(true)）。
 */
public class CardGroup extends LinearLayout implements Theme.Themed {

    private static final String TAG_ROW = "row";

    private boolean dividers = true;

    public CardGroup(Context c) {
        super(c);
        setOrientation(VERTICAL);
        setClipToOutline(true);
        setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 4));
        applyTheme();
    }

    public CardGroup setDividers(boolean on) {
        dividers = on;
        return this;
    }

    /** 加一行，非首行前自动补分隔线。 */
    public CardGroup addRow(View v) {
        if (dividers && getChildCount() > 0) addView(divider(), dividerParams());
        v.setTag(TAG_ROW);
        addView(v, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return this;
    }

    /** 加一行但不画分隔线（比如卡片里嵌一整块内容）。 */
    public CardGroup addPlain(View v) {
        v.setTag(TAG_ROW);
        addView(v, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return this;
    }

    private View divider() {
        View d = new View(getContext());
        d.setTag("divider");
        d.setBackgroundColor(Theme.t().divider);
        return d;
    }

    private LinearLayout.LayoutParams dividerParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(getContext(), 0.5f)));
        lp.leftMargin = Ui.dp(getContext(), 16);
        lp.rightMargin = Ui.dp(getContext(), 16);
        return lp;
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        setBackground(new SquircleDrawable(getContext(), t.surface, Tokens.R22));
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if ("divider".equals(c.getTag())) c.setBackgroundColor(t.divider);
        }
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
