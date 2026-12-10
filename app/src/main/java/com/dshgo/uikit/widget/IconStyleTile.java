package com.dshgo.uikit.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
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
import com.dshgo.uikit.shape.Squircle;

/**
 * 「功能图标」三选一：2×2 四枚小图标，三种画法（扁平双色 / 极简几何 / 玻璃渐变）。
 * 图标全部用 Canvas 画，不带任何图片资源。
 */
public class IconStyleTile extends LinearLayout implements Theme.Themed {

    private final Icons icons;
    private final TextView caption;

    public IconStyleTile(Context c) {
        super(c);
        setOrientation(VERTICAL);
        setClickable(true);
        setFocusable(true);

        icons = new Icons(c);
        addView(icons, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, Ui.dp(c, 108)));

        caption = new TextView(c);
        caption.setGravity(Gravity.CENTER);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 13));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        clp.topMargin = Ui.dp(c, 9);
        addView(caption, clp);
        applyTheme();
    }

    public IconStyleTile setStyle(int style) {
        icons.style = style;
        icons.invalidate();
        return this;
    }

    public IconStyleTile setLabel(CharSequence s) {
        caption.setText(s);
        return this;
    }

    public IconStyleTile setChecked(boolean on) {
        icons.checked = on;
        icons.invalidate();
        applyTheme();
        return this;
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        caption.setTextColor(icons.checked ? t.text : t.text2);
        caption.setTypeface(null, icons.checked ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        icons.invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                Motion.pressDown(this);
                return true;
            case MotionEvent.ACTION_UP:
                Motion.pressUp(this);
                performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
                Motion.pressUp(this);
                return true;
            default:
                return true;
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

    private static class Icons extends View {

        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private final RectF cell = new RectF();
        private final Path path = new Path();
        int style = Theme.ICON_FLAT;
        boolean checked;

        Icons(Context c) {
            super(c);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
        }

        private float dp(float v) {
            return Ui.dp(this, v);
        }

        @Override
        protected void onDraw(Canvas c) {
            Tokens t = Theme.t();
            float pad = dp(2);
            box.set(pad, pad, getWidth() - pad, getHeight() - pad);
            float radius = dp(16);
            path.reset();
            path.addPath(Squircle.path(box, radius));
            fill.setColor(t.surfaceAlt);
            c.drawPath(path, fill);

            float inner = dp(13);
            float gap = dp(10);
            float cellW = (box.width() - inner * 2 - gap) / 2f;
            float cellH = (box.height() - inner * 2 - gap) / 2f;
            float cellSize = Math.min(cellW, cellH);
            float startX = box.left + (box.width() - cellSize * 2 - gap) / 2f;
            float startY = box.top + (box.height() - cellSize * 2 - gap) / 2f;
            int[] kinds = {0, 1, 2, 3};
            for (int i = 0; i < 4; i++) {
                float x = startX + (i % 2) * (cellSize + gap);
                float y = startY + (i / 2) * (cellSize + gap);
                cell.set(x, y, x + cellSize, y + cellSize);
                drawCell(c, cell, kinds[i]);
            }

            if (checked) {
                line.setStrokeWidth(dp(2));
                line.setColor(t.accent);
                c.drawPath(path, line);
            } else {
                line.setStrokeWidth(Math.max(1f, dp(0.5f)));
                line.setColor(t.hairline);
                c.drawPath(path, line);
            }
        }

        private void drawCell(Canvas c, RectF r, int kind) {
            float cr = dp(9);
            int glyph;
            if (style == Theme.ICON_GEOMETRIC) {
                line.setStrokeWidth(dp(1.4f));
                line.setColor(0xFF7F8996);
                c.drawRoundRect(r, cr, cr, line);
                glyph = 0xFFDDE4EB;
            } else if (style == Theme.ICON_GLASS) {
                fill.setShader(new LinearGradient(r.left, r.top, r.left, r.bottom,
                        new int[]{0xCC6FA3BC, 0x882B4557}, null, Shader.TileMode.CLAMP));
                c.drawRoundRect(r, cr, cr, fill);
                fill.setShader(null);
                // 顶部一道高光，玻璃卡片才有「浮起来」的感觉
                line.setStrokeWidth(dp(1));
                line.setColor(0x66FFFFFF);
                c.drawLine(r.left + cr, r.top + dp(2.5f), r.right - cr, r.top + dp(2.5f), line);
                glyph = 0xFFFFFFFF;
            } else {
                fill.setColor(0xFF174B5E);
                c.drawRoundRect(r, cr, cr, fill);
                glyph = kind == 2 ? 0xFF7FCBE8 : 0xFFA9E6F7;
            }
            drawGlyph(c, r, kind, glyph);
        }

        private void drawGlyph(Canvas c, RectF r, int kind, int color) {
            float w = r.width(), h = r.height();
            float l = r.left, t = r.top;
            float sw = dp(style == Theme.ICON_GEOMETRIC ? 1.6f : 1.9f);
            line.setStrokeWidth(sw);
            line.setColor(color);
            switch (kind) {
                case 0: // 终端 >_
                    path.reset();
                    path.moveTo(l + w * 0.26f, t + h * 0.32f);
                    path.lineTo(l + w * 0.44f, t + h * 0.5f);
                    path.lineTo(l + w * 0.26f, t + h * 0.68f);
                    c.drawPath(path, line);
                    c.drawLine(l + w * 0.54f, t + h * 0.68f, l + w * 0.76f, t + h * 0.68f, line);
                    break;
                case 1: // 时钟
                    c.drawCircle(l + w * 0.5f, t + h * 0.5f, h * 0.24f, line);
                    path.reset();
                    path.moveTo(l + w * 0.5f, t + h * 0.5f);
                    path.lineTo(l + w * 0.5f, t + h * 0.33f);
                    path.moveTo(l + w * 0.5f, t + h * 0.5f);
                    path.lineTo(l + w * 0.64f, t + h * 0.56f);
                    c.drawPath(path, line);
                    break;
                case 2: // 对话气泡
                    path.reset();
                    path.addRoundRect(new RectF(l + w * 0.22f, t + h * 0.26f,
                            l + w * 0.78f, t + h * 0.62f), dp(3.5f), dp(3.5f), Path.Direction.CW);
                    c.drawPath(path, line);
                    path.reset();
                    path.moveTo(l + w * 0.3f, t + h * 0.62f);
                    path.lineTo(l + w * 0.26f, t + h * 0.77f);
                    path.lineTo(l + w * 0.46f, t + h * 0.62f);
                    c.drawPath(path, line);
                    break;
                default: // 星芒
                    path.reset();
                    path.moveTo(l + w * 0.46f, t + h * 0.22f);
                    path.lineTo(l + w * 0.54f, t + h * 0.46f);
                    path.lineTo(l + w * 0.78f, t + h * 0.5f);
                    path.lineTo(l + w * 0.54f, t + h * 0.56f);
                    path.lineTo(l + w * 0.46f, t + h * 0.78f);
                    path.lineTo(l + w * 0.4f, t + h * 0.56f);
                    path.lineTo(l + w * 0.18f, t + h * 0.5f);
                    path.lineTo(l + w * 0.4f, t + h * 0.44f);
                    path.close();
                    c.drawPath(path, line);
                    break;
            }
        }
    }
}
