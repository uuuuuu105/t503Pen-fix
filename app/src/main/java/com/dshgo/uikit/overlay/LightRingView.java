package com.dshgo.uikit.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Ui;

/** 屏幕四周光带：只在「你正在被操作」时亮，呼吸式流动。 */
public class LightRingView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private boolean active;
    private int color;

    public LightRingView(Context c) {
        super(c);
        paint.setStyle(Paint.Style.STROKE);
        color = Theme.t().accent;
        setClickable(false);
        setFocusable(false);
    }

    public void setActive(boolean on) {
        if (active == on) return;
        active = on;
        animate().alpha(on ? 1f : 0f).setDuration(240).start();
        if (on) invalidate();
    }

    public boolean isActive() {
        return active;
    }

    public void setColor(int c) {
        color = c;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (!active) return;
        float w = getWidth(), h = getHeight();
        float stroke = Ui.dp(this, 3);
        box.set(stroke, stroke, w - stroke, h - stroke);
        paint.setStrokeWidth(stroke);
        paint.setShader(new LinearGradient(0, 0, w, h,
                new int[]{color, Ui.alpha(color, 0.15f), color},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        paint.setAlpha(190);
        c.drawRoundRect(box, Ui.dp(this, 26), Ui.dp(this, 26), paint);
        postInvalidateOnAnimation();
    }
}
