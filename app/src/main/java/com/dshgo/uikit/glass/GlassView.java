package com.dshgo.uikit.glass;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.widget.FrameLayout;

import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.shape.Squircle;

/**
 * 玻璃容器：真实的背景模糊（有 GlassHost 时）+ 超椭圆裁剪 + 着色 + 发丝边。
 * 没有宿主或截不到背景时自动降级成半透明磨砂，不会塌。
 */
public class GlassView extends FrameLayout implements Theme.Themed {

    public enum Mode { AUTO, REAL, FAKE, OFF }

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF box = new RectF();

    private GlassHost host;
    private float blurDp = 18f;
    private float cornerDp = 22f;
    private int tint;
    private Mode mode = Mode.AUTO;

    public GlassView(Context c) {
        this(c, null);
    }

    public GlassView(Context c, AttributeSet attrs) {
        super(c, attrs);
        setWillNotDraw(false);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(1f, Ui.density(c)));
        if (attrs != null) {
            for (int i = 0; i < attrs.getAttributeCount(); i++) {
                String n = attrs.getAttributeName(i);
                if ("glassBlurDp".equals(n)) blurDp = attrs.getAttributeFloatValue(i, blurDp);
                else if ("glassCornerDp".equals(n)) cornerDp = attrs.getAttributeFloatValue(i, cornerDp);
            }
        }
        applyTheme();
    }

    public GlassView setGlassHost(GlassHost h) {
        if (host != null) host.unregister(this);
        host = h;
        if (host != null) host.register(this);
        invalidate();
        return this;
    }

    public GlassHost glassHost() {
        return host;
    }

    public GlassView setBlurDp(float dp) {
        blurDp = dp;
        if (host != null) host.request();
        return this;
    }

    public GlassView setCornerDp(float dp) {
        cornerDp = dp;
        invalidate();
        return this;
    }

    public GlassView setTint(int color) {
        tint = color;
        invalidate();
        return this;
    }

    public GlassView setMode(Mode m) {
        mode = m;
        invalidate();
        return this;
    }

    public float cornerDp() {
        return cornerDp;
    }

    /** 当前能否真模糊（给调用方判断，不保证每帧都在抓新帧）。 */
    public boolean canBlurReal() {
        if (mode == Mode.FAKE || mode == Mode.OFF) return false;
        return host != null && host.capability() == GlassHost.CAP_REAL && host.hasShot();
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        if (tint == 0) {
            fill.setColor(t.glassTint);
            edge.setColor(t.hairline);
        }
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Theme.register(this);
        if (host == null) {
            host = GlassLookup.find(this);
            if (host != null) host.register(this);
        }
        if (host != null) host.request();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        Theme.unregister(this);
        if (host != null) host.unregister(this);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (host != null) host.request();
    }

    @Override
    public void draw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w > 0 && h > 0) {
            box.set(0, 0, w, h);
            path.reset();
            path.addPath(Squircle.path(box, Ui.dp(this, cornerDp)));
            boolean real = false;
            if (mode != Mode.FAKE && mode != Mode.OFF && host != null) {
                real = host.drawBackdrop(canvas, this, Ui.dp(this, cornerDp), blurDp, tint);
            }
            if (!real) {
                canvas.save();
                canvas.clipPath(path);
                canvas.drawRect(box, fill);
                canvas.restore();
            }
            if (mode != Mode.OFF) canvas.drawPath(path, edge);
        }
        super.draw(canvas);
    }
}
