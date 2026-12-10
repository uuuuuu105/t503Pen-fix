package com.dshgo.uikit.widget;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.shape.SquircleDrawable;

/** 「全部功能」磁贴网格：扁平双色 / 极简几何 / 玻璃渐变三种图标风格。 */
public class TileGrid extends GridLayout implements Theme.Themed {

    public static final int FLAT = 0, GEOMETRIC = 1, GLASS = 2;

    private int style = FLAT;

    public TileGrid(Context c) {
        super(c);
        setColumnCount(4);
        setAlignmentMode(ALIGN_MARGINS);
        applyTheme();
    }

    public TileGrid setStyle(int s) {
        style = s;
        applyTheme();
        return this;
    }

    public TileGrid add(String glyph, String label, View.OnClickListener l) {
        LinearLayout tile = new LinearLayout(getContext());
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(0, Ui.dp(getContext(), 8), 0, Ui.dp(getContext(), 8));
        tile.setOnClickListener(l);
        tile.setTag(glyph);

        TextView icon = new TextView(getContext());
        icon.setGravity(Gravity.CENTER);
        icon.setText(glyph);
        icon.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(getContext(), 16));
        icon.setTypeface(null, android.graphics.Typeface.BOLD);
        int s = Ui.dp(getContext(), 44);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(s, s);
        tile.addView(icon, ilp);

        TextView text = new TextView(getContext());
        text.setText(label);
        text.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(getContext(), 11));
        text.setPadding(0, Ui.dp(getContext(), 7), 0, 0);
        tile.addView(text);

        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = 0;
        lp.height = LayoutParams.WRAP_CONTENT;
        lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
        lp.setMargins(Ui.dp(getContext(), 2), Ui.dp(getContext(), 2),
                Ui.dp(getContext(), 2), Ui.dp(getContext(), 2));
        addView(tile, lp);
        applyTile(tile, icon, text);
        return this;
    }

    private void applyTile(LinearLayout tile, TextView icon, TextView text) {
        Tokens t = Theme.t();
        int bg;
        int fg;
        switch (style) {
            case GEOMETRIC:
                bg = t.surfaceAlt;
                fg = t.accent;
                break;
            case GLASS:
                bg = Ui.alpha(t.accent, 0.16f);
                fg = t.accent;
                break;
            default:
                bg = t.accentSoft;
                fg = t.accent;
        }
        icon.setTextColor(fg);
        SquircleDrawable d = new SquircleDrawable(getContext(), bg, 14);
        if (style == GLASS) d.setStroke(1f, Ui.alpha(t.accent, 0.35f));
        icon.setBackground(d);
        text.setTextColor(t.text2);
    }

    @Override
    public void applyTheme() {
        for (int i = 0; i < getChildCount(); i++) {
            LinearLayout tile = (LinearLayout) getChildAt(i);
            if (tile.getChildCount() >= 2) {
                applyTile(tile, (TextView) tile.getChildAt(0), (TextView) tile.getChildAt(1));
            }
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
