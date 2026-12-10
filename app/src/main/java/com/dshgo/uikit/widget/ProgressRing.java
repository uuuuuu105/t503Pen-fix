package com.dshgo.uikit.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import com.dshgo.uikit.core.Ui;

/** 环形进度：长按停止、加载都用它。 */
public class ProgressRing extends View {

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private float progress;
    private float strokeDp = 3f;
    private boolean showTrack = true;

    public ProgressRing(Context c) {
        super(c);
        track.setStyle(Paint.Style.STROKE);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
    }

    public ProgressRing setColors(int arcColor, int trackColor) {
        arc.setColor(arcColor);
        track.setColor(trackColor);
        invalidate();
        return this;
    }

    public ProgressRing setStrokeDp(float dp) {
        strokeDp = dp;
        invalidate();
        return this;
    }

    public ProgressRing setProgress(float p) {
        progress = Ui.clamp(p, 0f, 1f);
        invalidate();
        return this;
    }

    public ProgressRing track(boolean on) {
        showTrack = on;
        return this;
    }

    @Override
    protected void onDraw(Canvas c) {
        float pad = Ui.dp(this, strokeDp) / 2f + Ui.dp(this, 1);
        box.set(pad, pad, getWidth() - pad, getHeight() - pad);
        track.setStrokeWidth(Ui.dp(this, strokeDp));
        arc.setStrokeWidth(Ui.dp(this, strokeDp));
        if (showTrack) c.drawArc(box, 0, 360, false, track);
        if (progress > 0) c.drawArc(box, -90, 360 * progress, false, arc);
    }
}
