package com.dshgo.uikit.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.SweepGradient;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.dshgo.uikit.core.Palette;
import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;

/**
 * 配色选择：一排色点 + 下方名称，最后一项是「自定义」彩环。
 * 选中的点外面套一圈强调色细环。
 */
public class PaletteRow extends LinearLayout implements Theme.Themed {

    public interface OnPick {
        void onPick(int index, int color, boolean custom);
    }

    private int[] colors = Palette.ALL;
    private String[] labels = Palette.NAMES;
    private boolean customItem = true;
    private int selected = -1;
    private OnPick listener;

    public PaletteRow(Context c) {
        super(c);
        setOrientation(HORIZONTAL);
        rebuild();
    }

    public PaletteRow setItems(int[] colors, String[] labels) {
        this.colors = colors == null ? new int[0] : colors;
        this.labels = labels;
        rebuild();
        return this;
    }

    public PaletteRow setCustomItem(boolean on) {
        customItem = on;
        rebuild();
        return this;
    }

    /** 选中项：0..colors.length-1 是色板，colors.length 表示「自定义」。 */
    public PaletteRow setSelected(int index) {
        selected = index;
        refresh();
        return this;
    }

    public void setOnPick(OnPick l) {
        listener = l;
    }

    private void rebuild() {
        removeAllViews();
        int total = colors.length + (customItem ? 1 : 0);
        if (total == 0) return;
        for (int i = 0; i < total; i++) {
            final boolean custom = i >= colors.length;
            final int index = i;
            final int color = custom ? 0 : colors[i];

            LinearLayout item = new LinearLayout(getContext());
            item.setOrientation(VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setClickable(true);
            item.setFocusable(true);

            DotView dot = new DotView(getContext());
            dot.color = color;
            dot.custom = custom;
            dot.selected = selected == i;
            item.addView(dot, new LinearLayout.LayoutParams(
                    Ui.dp(getContext(), 40), Ui.dp(getContext(), 40)));

            TextView label = new TextView(getContext());
            label.setText(custom ? "自定义" : (labels == null || i >= labels.length ? "" : labels[i]));
            label.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(getContext(), 12));
            label.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            llp.topMargin = Ui.dp(getContext(), 7);
            item.addView(label, llp);

            item.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    selected = index;
                    refresh();
                    if (listener != null) listener.onPick(index, color, custom);
                }
            });

            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    0, LayoutParams.WRAP_CONTENT, 1f);
            addView(item, ilp);
        }
        applyTheme();
    }

    private void refresh() {
        for (int i = 0; i < getChildCount(); i++) {
            LinearLayout item = (LinearLayout) getChildAt(i);
            DotView dot = (DotView) item.getChildAt(0);
            dot.selected = i == selected;
            dot.invalidate();
        }
        applyTheme();
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        for (int i = 0; i < getChildCount(); i++) {
            LinearLayout item = (LinearLayout) getChildAt(i);
            TextView label = (TextView) item.getChildAt(1);
            DotView dot = (DotView) item.getChildAt(0);
            boolean on = i == selected;
            label.setTextColor(on ? t.text : t.text2);
            label.setTypeface(null, on ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            dot.holeColor = t.surface;
            dot.ringColor = t.accent;
            dot.invalidate();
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

    /** 一个色点；自定义时画成彩虹环，中间留卡片底色的孔。 */
    private static class DotView extends View {

        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        int color;
        boolean custom;
        boolean selected;
        int holeColor = 0xFFFFFFFF;
        int ringColor = 0xFF5B7CFA;

        DotView(Context c) {
            super(c);
            ring.setStyle(Paint.Style.STROKE);
        }

        @Override
        protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float r = Math.min(getWidth(), getHeight()) / 2f - Ui.dp(this, 4);

            if (custom) {
                int[] hues = new int[8];
                for (int i = 0; i < hues.length; i++) hues[i] = Palette.byHue(i / (float) hues.length);
                fill.setShader(new SweepGradient(cx, cy, hues, null));
                c.drawCircle(cx, cy, r, fill);
                fill.setShader(null);
                fill.setColor(holeColor);
                c.drawCircle(cx, cy, r * 0.62f, fill);
                fill.setColor(ringColor);
                c.drawCircle(cx, cy, r * 0.28f, fill);
            } else {
                fill.setColor(color);
                c.drawCircle(cx, cy, r, fill);
            }

            if (selected) {
                ring.setStrokeWidth(Ui.dp(this, 2f));
                ring.setColor(ringColor);
                c.drawCircle(cx, cy, r + Ui.dp(this, 2.5f), ring);
            }
        }
    }
}
