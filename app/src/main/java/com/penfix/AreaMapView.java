package com.penfix;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * 感应区标尺图：按板子真实长宽比画出整块感应面，把当前下发取用的那一段涂亮。
 * 这是本应用的「签名视觉」——一眼看出到底用了板子的多少、裁在哪。
 *
 * 坐标系：内部一律用固件的 0..4095 方格，只是等比缩放到控件里。
 */
public final class AreaMapView extends View {

    private static final int UNITS = 4095;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF();

    private float mmW = 155f;
    private float mmH = 85f;
    private int[] region;          // {x,y,w,h}，null = 全区域
    private String model = "";
    private String caption = "";

    public AreaMapView(Context c) {
        super(c);
        init();
    }

    public AreaMapView(Context c, AttributeSet a) {
        super(c, a);
        init();
    }

    public AreaMapView(Context c, AttributeSet a, int def) {
        super(c, a, def);
        init();
    }

    private void init() {
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(dp(1.4f));
        text.setColor(0xFF8C96A4);
        text.setTextSize(sp(11));
    }

    /** 板子物理尺寸（mm）与型号，用来定外框比例。 */
    public void setTablet(String model, float mmW, float mmH) {
        this.model = model == null ? "" : model;
        if (mmW > 0 && mmH > 0) {
            this.mmW = Math.max(mmW, mmH);
            this.mmH = Math.min(mmW, mmH);
        }
        invalidate();
    }

    /** region = {x,y,w,h}（0..4095）；传 null 表示整块都在用。 */
    public void setRegion(int[] region, String caption) {
        this.region = region;
        this.caption = caption == null ? "" : caption;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        float padL = dp(14), padR = dp(14), padT = dp(26), padB = dp(24);
        float aw = w - padL - padR;
        float ah = h - padT - padB;

        // 外框按板子真实比例塞进可用矩形
        float ratio = mmW / mmH;
        float bw = aw, bh = aw / ratio;
        if (bh > ah) {
            bh = ah;
            bw = ah * ratio;
        }
        float left = padL + (aw - bw) / 2f;
        float top = padT + (ah - bh) / 2f;
        RectF board = tmp;
        board.set(left, top, left + bw, top + bh);

        // 板面
        fill.setColor(0xFF1A2028);
        cv.drawRoundRect(board, dp(6), dp(6), fill);

        // 刻度：上下左右各 10 格，模仿尺子
        tick.setColor(0xFF2E3843);
        tick.setStrokeWidth(dp(1));
        for (int i = 1; i < 10; i++) {
            float x = board.left + board.width() * i / 10f;
            float len = (i == 5) ? dp(7) : dp(4);
            cv.drawLine(x, board.top, x, board.top + len, tick);
            cv.drawLine(x, board.bottom - len, x, board.bottom, tick);
            float y = board.top + board.height() * i / 10f;
            cv.drawLine(board.left, y, board.left + len, y, tick);
            cv.drawLine(board.right - len, y, board.right, y, tick);
        }

        // 取用区域
        if (region == null) {
            fill.setColor(0x337BF7C4);
            cv.drawRoundRect(board, dp(6), dp(6), fill);
            stroke.setColor(0xFF7BF7C4);
            cv.drawRoundRect(board, dp(6), dp(6), stroke);
        } else {
            float sx = board.width() / UNITS;
            float sy = board.height() / UNITS;
            RectF r = new RectF(
                    board.left + region[0] * sx,
                    board.top + region[1] * sy,
                    board.left + (region[0] + region[2]) * sx,
                    board.top + (region[1] + region[3]) * sy);
            fill.setColor(0x2E7BF7C4);
            cv.drawRect(r, fill);
            stroke.setColor(0xFF7BF7C4);
            cv.drawRect(r, stroke);
            // 被裁掉的部分压暗
            fill.setColor(0x66000000);
            Path cut = new Path();
            cut.addRect(board, Path.Direction.CW);
            cut.addRect(r, Path.Direction.CCW);
            cv.drawPath(cut, fill);
        }

        // 外框描边压在最上
        stroke.setColor(0xFF3A4550);
        cv.drawRoundRect(board, dp(6), dp(6), stroke);

        // 文案
        text.setColor(0xFF8C96A4);
        text.setTextSize(sp(11));
        text.setTextAlign(Paint.Align.LEFT);
        String title = model.length() > 0
                ? model + "  " + (int) mmW + "×" + (int) mmH + " mm"
                : (int) mmW + "×" + (int) mmH + " mm";
        cv.drawText(title, padL, dp(15), text);

        if (caption.length() > 0) {
            text.setColor(0xFF7BF7C4);
            text.setTextAlign(Paint.Align.RIGHT);
            text.setTextSize(sp(11));
            cv.drawText(caption, w - padR, h - dp(8), text);
        }
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    private float sp(float v) {
        return v * getResources().getDisplayMetrics().scaledDensity;
    }
}
