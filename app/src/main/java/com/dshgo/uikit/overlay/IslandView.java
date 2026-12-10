package com.dshgo.uikit.overlay;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.dshgo.uikit.core.Fonts;
import com.dshgo.uikit.core.Motion;
import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.shape.Squircle;

/** 应用内灵动岛：胶囊 ⇄ 展开 ⇄ 小球，三种形变风格可切。 */
public class IslandView extends FrameLayout implements Theme.Themed {

    public static final int CAPSULE = 0, EXPANDED = 1, BALL = 2;
    public static final int STYLE_POINT_POP = 0, STYLE_CROSSFADE = 1, STYLE_COMPAT = 2;

    public interface Listener {
        void onExpand();

        void onCollapse();

        void onBall();
    }

    private final LinearLayout row;
    private final TextView dot, action, time, title, body;
    private final LinearLayout expanded;

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path path = new Path();

    private int state = CAPSULE;
    private int style = STYLE_POINT_POP;
    private float curW, curH;
    private boolean wrapH;
    private Listener listener;

    public IslandView(Context c) {
        super(c);
        setWillNotDraw(false);
        row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 14), 0);

        dot = new TextView(c);
        dot.setGravity(Gravity.CENTER);
        dot.setText("●");
        dot.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 10));
        row.addView(dot);

        action = new TextView(c);
        action.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 12));
        action.setTypeface(Fonts.monoMedium(c));
        action.setSingleLine(true);
        action.setPadding(Ui.dp(c, 8), 0, Ui.dp(c, 8), 0);
        action.setText("正在操作");
        row.addView(action, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        time = new TextView(c);
        time.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 11));
        time.setTypeface(Fonts.mono(c));
        time.setText("00:12");
        row.addView(time);
        addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        expanded = new LinearLayout(c);
        expanded.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(c, 16);
        expanded.setPadding(p, p, p, p);
        expanded.setVisibility(GONE);
        title = new TextView(c);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 14));
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setText("手机操控");
        body = new TextView(c);
        body.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 12));
        body.setPadding(0, Ui.dp(c, 8), 0, 0);
        body.setLineSpacing(Ui.dp(c, 4), 1f);
        body.setText("· 打开微信\n· 点「发送」");
        expanded.addView(title);
        expanded.addView(body);
        addView(expanded, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        curW = Ui.dp(c, 168);
        curH = Ui.dp(c, 40);
        setLayoutParams(new ViewGroup.LayoutParams(Math.round(curW), Math.round(curH)));
        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (state == CAPSULE) {
                    setState(EXPANDED, true);
                    if (listener != null) listener.onExpand();
                } else {
                    setState(CAPSULE, true);
                    if (listener != null) listener.onCollapse();
                }
            }
        });
        applyTheme();
    }

    public IslandView setListener(Listener l) {
        listener = l;
        return this;
    }

    public IslandView setStyle(int s) {
        style = s;
        return this;
    }

    public int style() {
        return style;
    }

    public void setContent(String doing, String clock, String detail) {
        action.setText(doing);
        time.setText(clock);
        body.setText(detail);
    }

    public void setState(int next, boolean animate) {
        if (state == next) return;
        state = next;
        float tw, th;
        if (next == EXPANDED) {
            tw = Ui.dp(this, 300);
            th = ViewGroup.LayoutParams.WRAP_CONTENT;
        } else if (next == BALL) {
            tw = Ui.dp(this, 44);
            th = Ui.dp(this, 44);
        } else {
            tw = Ui.dp(this, 168);
            th = Ui.dp(this, 40);
        }
        row.setVisibility(next == EXPANDED ? GONE : VISIBLE);
        expanded.setVisibility(next == EXPANDED ? VISIBLE : GONE);
        if (!animate || style == STYLE_CROSSFADE) {
            fadeSwap(tw, th);
        } else if (style == STYLE_POINT_POP) {
            pointPop(tw, th);
        } else {
            morph(tw, th);
        }
    }

    private void fadeSwap(final float tw, final float th) {
        animate().alpha(0f).setDuration(Motion.POS / 2).withEndAction(new Runnable() {
            @Override
            public void run() {
                curW = tw;
                curH = th;
                apply();
                animate().alpha(1f).setDuration(Motion.POS).start();
            }
        }).start();
    }

    private void pointPop(final float tw, final float th) {
        animate().scaleX(0.2f).scaleY(0.2f).alpha(0f)
                .setDuration(Motion.POS).withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        curW = tw;
                        curH = th;
                        apply();
                        animate().scaleX(1f).scaleY(1f).alpha(1f)
                                .setDuration(Motion.SIZE).start();
                    }
                }).start();
    }

    private void morph(float tw, float th) {
        wrapH = th < 0;
        if (wrapH) {
            ViewGroup.LayoutParams lp0 = getLayoutParams();
            if (lp0 != null) {
                lp0.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                setLayoutParams(lp0);
            }
            th = getHeight() > 0 ? getHeight() : Ui.dp(this, 40);
        }
        final float targetH = th;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(Motion.SIZE);
        a.setInterpolator(Motion.EASE);
        final float sw = curW, sh = curH;
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator v) {
                float t = (Float) v.getAnimatedValue();
                curW = sw + (tw - sw) * t;
                curH = sh + (targetH - sh) * t;
                apply();
            }
        });
        a.start();
    }

    private void apply() {
        ViewGroup.LayoutParams lp = getLayoutParams();
        if (lp != null) {
            lp.width = Math.round(curW);
            lp.height = wrapH ? ViewGroup.LayoutParams.WRAP_CONTENT : Math.round(curH);
            setLayoutParams(lp);
        }
        requestLayout();
        invalidate();
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        bg.setColor(t.dark ? 0xFF121418 : 0xFFFFFFFF);
        action.setTextColor(t.text);
        time.setTextColor(t.text3);
        dot.setTextColor(t.accent);
        title.setTextColor(t.text);
        body.setTextColor(t.text2);
        invalidate();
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

    @Override
    public void draw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        box.set(0, 0, w, h);
        path.reset();
        float r = state == EXPANDED ? Ui.dp(this, 26) : h / 2f;
        path.addPath(Squircle.path(box, r));
        canvas.drawPath(path, bg);
        super.draw(canvas);
    }
}
