package com.penfix;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;

/**
 * 贴顶形态：严格按用户给的 300×188 设计稿绘制。
 * 画布节点：
 *   0 背景 300×188，白底 #FFFFFF，1dp 描边 #DCE3EC，r18
 *   1 胶囊 113.96×13.01 @ (93.19,1.57)，填充 #26B03A5B，r11
 *   2 文本「当前歌曲」6.18sp，#F472B6，左对齐
 *   3 按钮「~」16.85×11.69 @ (188.88,2.31)，填充 #B03A5B，r14，白字 12sp
 *
 * 所有尺寸按设计稿 dp 原样落，不重新发明比例。morph 0→1 时圆角从原窗口半径
 * 缓动到 18dp，描边和内容一起淡入。
 */
public class DockCardView extends View {

    private static final int CARD = 0xFFFFFFFF;
    private static final int BORDER = 0xFFDCE3EC;
    private static final int CHIP_FILL = 0x26B03A5B;
    private static final int CHIP_TEXT = 0xFFF472B6;
    private static final int BTN_FILL = 0xFFB03A5B;
    private static final int WHITE = 0xFFFFFFFF;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF box = new RectF();
    private final RectF chip = new RectF();
    private final RectF btn = new RectF();

    private final float density;
    private float startRadiusPx = -1f;
    private float morph = 1f;

    public DockCardView(Context c) {
        this(c, null);
    }

    public DockCardView(Context c, AttributeSet a) {
        super(c, a);
        density = c.getResources().getDisplayMetrics().density;
        setClickable(true);
        setFocusable(true);
        fill.setStyle(Paint.Style.FILL);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(dp(1f));
        line.setColor(BORDER);
        text.setTypeface(android.graphics.Typeface.DEFAULT);
    }

    /** 从当前窗口圆角开始，而不是从 0 开始，边框形变才连续。 */
    public void setStartRadiusPx(float px) {
        startRadiusPx = Math.max(0f, px);
        invalidate();
    }

    /** 0=原窗口圆角/内容未出现，1=设计稿完全体。 */
    public void setMorph(float t) {
        morph = Math.max(0f, Math.min(1f, t));
        invalidate();
    }

    public float getMorph() {
        return morph;
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        box.set(0, 0, w, h);
        float end = dp(18f);
        float from = startRadiusPx >= 0f ? startRadiusPx : end;
        float radius = from + (end - from) * morph;
        path.reset();
        path.addPath(Squircle.path(box, radius));

        fill.setColor(CARD);
        c.drawPath(path, fill);

        line.setColor(BORDER);
        line.setAlpha(Math.round(255f * morph));
        c.drawPath(path, line);

        float a = morph;
        if (a <= 0.01f) return;

        // 节点 1：胶囊
        chip.set(dp(93.19f), dp(1.57f), dp(93.19f + 113.96f), dp(1.57f + 13.01f));
        Path cp = Squircle.path(chip, dp(11f));
        fill.setColor(withAlpha(CHIP_FILL, a));
        c.drawPath(cp, fill);

        // 节点 2：当前歌曲
        text.setTextAlign(Paint.Align.LEFT);
        text.setTypeface(android.graphics.Typeface.DEFAULT);
        text.setTextSize(sp(6.18f));
        text.setColor(withAlpha(CHIP_TEXT, a));
        drawCenterY(c, "当前歌曲", dp(92.92f), dp(0.89f + 14.04f / 2f));

        // 节点 3：~ 按钮
        btn.set(dp(188.88f), dp(2.31f), dp(188.88f + 16.85f), dp(2.31f + 11.69f));
        Path bp = Squircle.path(btn, dp(14f));
        fill.setColor(withAlpha(BTN_FILL, a));
        c.drawPath(bp, fill);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        text.setTextSize(sp(12f));
        text.setColor(withAlpha(WHITE, a));
        drawCenterY(c, "~", btn.centerX(), btn.centerY());
    }

    private void drawCenterY(Canvas c, String s, float x, float centerY) {
        Paint.FontMetrics fm = text.getFontMetrics();
        float baseline = centerY - (fm.ascent + fm.descent) / 2f;
        c.drawText(s, x, baseline, text);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            performClick();
            return true;
        }
        return true;
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    private float dp(float v) {
        return v * density;
    }

    private float sp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v,
                getResources().getDisplayMetrics());
    }

    private static int withAlpha(int color, float a) {
        int alpha = Math.round(Color.alpha(color) * a);
        return (alpha << 24) | (color & 0x00FFFFFF);
    }
}
