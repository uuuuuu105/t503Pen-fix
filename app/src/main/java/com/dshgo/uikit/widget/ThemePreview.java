package com.dshgo.uikit.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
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
 * 「明暗」三选一：一张迷你手机预览（浅色 / 深色 / 跟随系统左右半分）+ 下方标签。
 * 选中有强调色描边和一圈外发光，按下缩一下再弹回。
 */
public class ThemePreview extends LinearLayout implements Theme.Themed {

    public static final int LIGHT = 0;
    public static final int DARK = 1;
    public static final int SYSTEM = 2;

    private final Preview preview;
    private final TextView caption;

    public ThemePreview(Context c) {
        super(c);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setClickable(true);
        setFocusable(true);

        preview = new Preview(c);
        addView(preview, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, Ui.dp(c, 142)));

        caption = new TextView(c);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 13));
        caption.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        clp.topMargin = Ui.dp(c, 10);
        addView(caption, clp);
        applyTheme();
    }

    public ThemePreview setMode(int mode) {
        preview.mode = mode;
        caption.setText(mode == DARK ? "深色" : mode == SYSTEM ? "跟随系统" : "浅色");
        preview.invalidate();
        return this;
    }

    public ThemePreview setChecked(boolean on) {
        preview.checked = on;
        preview.invalidate();
        return this;
    }

    public boolean isChecked() {
        return preview.checked;
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        caption.setTextColor(preview.checked ? t.text : t.text2);
        caption.setTypeface(null, preview.checked ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        preview.invalidate();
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

    /** 迷你手机：圆角底板 + 状态胶囊 + 标题条 + 正文线 + 底栏。 */
    private static class Preview extends View {

        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF box = new RectF();
        private final RectF tmp = new RectF();
        int mode = LIGHT;
        boolean checked;

        Preview(Context c) {
            super(c);
            stroke.setStyle(Paint.Style.STROKE);
        }

        private float dp(float v) {
            return Ui.dp(this, v);
        }

        @Override
        protected void onDraw(Canvas c) {
            float inset = dp(2.5f);
            box.set(inset, inset, getWidth() - inset, getHeight() - inset);
            float radius = dp(16);
            path.reset();
            path.addPath(Squircle.path(box, radius));

            if (mode == SYSTEM) {
                float mid = box.centerX();
                c.save();
                c.clipRect(box.left, box.top, mid, box.bottom);
                mock(c, box, radius, false);
                c.restore();
                c.save();
                c.clipRect(mid, box.top, box.right, box.bottom);
                mock(c, box, radius, true);
                c.restore();
            } else {
                mock(c, box, radius, mode == DARK);
            }

            if (checked) {
                Tokens t = Theme.t();
                // 外发光：几圈递减透明度的粗描边，不引软渲染
                for (int i = 3; i >= 1; i--) {
                    stroke.setStrokeWidth(dp(i * 2.2f));
                    stroke.setColor(Ui.alpha(t.accent, 0.05f * i));
                    c.drawPath(path, stroke);
                }
                stroke.setStrokeWidth(Math.max(dp(1.5f), dp(1.8f)));
                stroke.setColor(t.accent);
                c.drawPath(path, stroke);
            } else {
                stroke.setStrokeWidth(Math.max(1f, dp(0.5f)));
                stroke.setColor(Theme.t().hairline);
                c.drawPath(path, stroke);
            }
        }

        /** 画一整个迷你手机；dark 决定配色。 */
        private void mock(Canvas c, RectF r, float radius, boolean dark) {
            fill.setColor(dark ? 0xFF14161B : 0xFFEDEFF3);
            c.drawPath(Squircle.path(new RectF(r), radius), fill);

            int strong = dark ? 0xFF3C414A : 0xFFDDE1E7;
            int line = dark ? 0xFF2A2E36 : 0xFFE2E5EB;
            int accentDot = Ui.lerpColor(Theme.accent(), 0xFFFFFFFF, dark ? 0.35f : 0.15f);

            float x = r.left + dp(9);
            float w = r.width() - dp(18);
            float y = r.top + dp(10);

            // 顶部胶囊
            fill.setColor(strong);
            tmp.set(x, y, x + w * 0.34f, y + dp(6));
            c.drawRoundRect(tmp, dp(3), dp(3), fill);
            // 右上头像点
            dot.setColor(strong);
            c.drawCircle(r.right - dp(13), y + dp(3), dp(3.2f), dot);

            // 标题条
            y += dp(22);
            fill.setColor(strong);
            tmp.set(x + w * 0.28f, y, x + w * 0.72f, y + dp(7));
            c.drawRoundRect(tmp, dp(3.5f), dp(3.5f), fill);

            // 正文三条
            y += dp(36);
            float[] widths = {0.62f, 0.55f, 0.42f};
            for (float fw : widths) {
                fill.setColor(line);
                tmp.set(x + w * 0.18f, y, x + w * 0.18f + w * fw, y + dp(4.5f));
                c.drawRoundRect(tmp, dp(2.5f), dp(2.5f), fill);
                y += dp(10);
            }

            // 底栏 + 圆点
            float bh = dp(20);
            fill.setColor(strong);
            tmp.set(x, r.bottom - dp(11) - bh, r.right - dp(9), r.bottom - dp(11));
            c.drawRoundRect(tmp, dp(10), dp(10), fill);
            dot.setColor(accentDot);
            c.drawCircle(r.right - dp(20), r.bottom - dp(11) - bh / 2f, dp(4), dot);
        }
    }
}
