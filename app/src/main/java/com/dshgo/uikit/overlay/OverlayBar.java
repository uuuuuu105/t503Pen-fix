package com.dshgo.uikit.overlay;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.dshgo.uikit.core.Fonts;
import com.dshgo.uikit.core.Haptics;
import com.dshgo.uikit.core.Motion;
import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.shape.Squircle;
import com.dshgo.uikit.widget.HoldButton;

/**
 * 悬浮条三态：胶囊（进行中）/ 卡片（步骤）/ 小球（收起）。
 * 只负责长什么样、怎么变；窗口位置与吸附交给 OverlayHost。
 */
public class OverlayBar extends FrameLayout implements Theme.Themed {

    public static final int CAPSULE = 0, CARD = 1, BALL = 2;

    public interface Listener {
        void onPause();

        void onResume();

        void onStop();

        void onReturn();

        void onExpandCard();

        void onCollapseCard();

        void onDragBy(float dx, float dy);

        void onRelease();

        void onResized(int w, int h);
    }

    public interface OnResize {
        void onResized(int w, int h);
    }

    private static final float CAPSULE_W = 300f, CAPSULE_H = 56f;
    private static final float CARD_W = 340f, BALL_SIZE = 56f;

    private final LinearLayout capsuleRow;
    private final LinearLayout cardBody;
    private final TextView icon, action, meta, ballGlyph, pause, back, cardTitle, steps, collapse;
    private final HoldButton stop;

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hairline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path path = new Path();

    private int state = CAPSULE;
    private float curW, curH, curR = 26f;
    private boolean wrapH;
    private boolean paused, dragging;
    private float downX, downY;
    private Listener listener;
    private OnResize onResize;

    public OverlayBar(Context c) {
        super(c);
        setWillNotDraw(false);
        hairline.setStyle(Paint.Style.STROKE);
        hairline.setStrokeWidth(Math.max(1f, Ui.density(c)));

        // 胶囊
        capsuleRow = new LinearLayout(c);
        capsuleRow.setOrientation(LinearLayout.HORIZONTAL);
        capsuleRow.setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(c, 10);
        capsuleRow.setPadding(p, 0, Ui.dp(c, 8), 0);

        icon = new TextView(c);
        icon.setGravity(Gravity.CENTER);
        icon.setText("DSH");
        icon.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 9));
        icon.setTypeface(Fonts.monoBold(c));
        icon.setPadding(0, 0, 0, 0);
        int idp = Ui.dp(c, 30);
        capsuleRow.addView(icon, new LinearLayout.LayoutParams(idp, idp));

        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.dp(c, 10), 0, Ui.dp(c, 8), 0);
        action = new TextView(c);
        action.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 13));
        action.setSingleLine(true);
        action.setText("点「发送」");
        meta = new TextView(c);
        meta.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 11));
        meta.setSingleLine(true);
        meta.setText("微信 · 第 3 步 · 00:12");
        texts.addView(action);
        texts.addView(meta);
        capsuleRow.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        pause = new TextView(c);
        pause.setText("Ⅱ");
        pause.setGravity(Gravity.CENTER);
        pause.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 13));
        pause.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8));
        pause.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (paused) {
                    paused = false;
                    pause.setText("Ⅱ");
                    if (listener != null) listener.onResume();
                } else {
                    paused = true;
                    pause.setText("▶");
                    if (listener != null) listener.onPause();
                }
            }
        });
        capsuleRow.addView(pause);

        back = new TextView(c);
        back.setText("↗");
        back.setGravity(Gravity.CENTER);
        back.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 14));
        back.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8));
        back.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listener != null) listener.onReturn();
            }
        });
        capsuleRow.addView(back);
        addView(capsuleRow, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // 卡片
        cardBody = new LinearLayout(c);
        cardBody.setOrientation(LinearLayout.VERTICAL);
        int cp = Ui.dp(c, 16);
        cardBody.setPadding(cp, cp, cp, Ui.dp(c, 10));
        cardBody.setVisibility(GONE);
        cardTitle = new TextView(c);
        cardTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 14));
        cardTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        cardTitle.setText("正在操作手机");
        steps = new TextView(c);
        steps.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 12));
        steps.setLineSpacing(Ui.dp(c, 4), 1f);
        steps.setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 10));
        steps.setText("· 打开微信\n· 点「发送」\n· 等待结果");
        collapse = new TextView(c);
        collapse.setText("收成小球");
        collapse.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 12));
        collapse.setGravity(Gravity.CENTER);
        collapse.setPadding(0, Ui.dp(c, 10), 0, Ui.dp(c, 10));
        collapse.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listener != null) listener.onCollapseCard();
                setState(BALL, true);
            }
        });
        stop = new HoldButton(c);
        stop.setText("按住停止");
        stop.setTone(0);
        stop.setOnHoldListener(new HoldButton.OnHoldListener() {
            @Override
            public void onHold() {
                if (listener != null) listener.onStop();
            }
        });
        cardBody.addView(cardTitle);
        cardBody.addView(steps);
        cardBody.addView(collapse);
        cardBody.addView(stop, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 44)));
        addView(cardBody, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // 小球
        ballGlyph = new TextView(c);
        ballGlyph.setText("DSH");
        ballGlyph.setGravity(Gravity.CENTER);
        ballGlyph.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 11));
        ballGlyph.setTypeface(Fonts.monoBold(c));
        ballGlyph.setVisibility(GONE);
        ballGlyph.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                setState(CAPSULE, true);
                if (listener != null) listener.onCollapseCard();
            }
        });
        addView(ballGlyph, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        int w = Math.round(Ui.dp(c, CAPSULE_W)), h = Math.round(Ui.dp(c, CAPSULE_H));
        curW = w;
        curH = h;
        setLayoutParams(new ViewGroup.LayoutParams(w, h));
        applyTheme();
        installDrag();
    }

    public OverlayBar setListener(Listener l) {
        listener = l;
        return this;
    }

    public OverlayBar setOnResize(OnResize r) {
        onResize = r;
        return this;
    }

    public int state() {
        return state;
    }

    public void setContent(String app, String doing, String metaLine) {
        icon.setText(app == null || app.isEmpty() ? "DSH" : app.substring(0, Math.min(3, app.length())));
        action.setText(doing);
        meta.setText(metaLine);
    }

    public void setSteps(String text) {
        steps.setText(text);
    }

    public void setState(final int next, boolean animate) {
        if (state == next) return;
        state = next;
        float tw, th;
        if (next == CARD) {
            tw = Ui.dp(this, CARD_W);
            th = ViewGroup.LayoutParams.WRAP_CONTENT;
        } else if (next == BALL) {
            tw = Ui.dp(this, BALL_SIZE);
            th = Ui.dp(this, BALL_SIZE);
        } else {
            tw = Ui.dp(this, CAPSULE_W);
            th = Ui.dp(this, CAPSULE_H);
        }
        capsuleRow.setVisibility(next == CAPSULE ? VISIBLE : GONE);
        cardBody.setVisibility(next == CARD ? VISIBLE : GONE);
        ballGlyph.setVisibility(next == BALL ? VISIBLE : GONE);

        if (next == CARD) {
            float fromW = curW;
            animateSize(fromW, tw, curH, Ui.dp(this, 120));
        } else if (animate) {
            animateSize(curW, tw, curH, th);
        } else {
            curW = tw;
            curH = th;
            apply();
        }
        if (next != BALL && listener != null && next == CARD) listener.onExpandCard();
    }

    private void animateSize(float fw, final float tw, float fh, final float th) {
        wrapH = th < 0;
        if (wrapH) {
            ViewGroup.LayoutParams lp0 = getLayoutParams();
            if (lp0 != null) {
                lp0.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                setLayoutParams(lp0);
            }
            fh = getHeight() > 0 ? getHeight() : Ui.dp(this, CAPSULE_H);
        }
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(Motion.SIZE);
        a.setInterpolator(Motion.EASE);
        final float startW = fw, startH = fh;
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator v) {
                float t = (Float) v.getAnimatedValue();
                curW = startW + (tw - startW) * t;
                curH = startH + (th - startH) * t;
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
        if (onResize != null) onResize.onResized(Math.round(curW), Math.round(curH));
        invalidate();
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        bg.setColor(t.dark ? 0xF214161B : 0xF7FFFFFF);
        hairline.setColor(t.hairline);
        action.setTextColor(t.text);
        meta.setTextColor(t.text3);
        pause.setTextColor(t.text);
        back.setTextColor(t.text);
        cardTitle.setTextColor(t.text);
        steps.setTextColor(t.text2);
        collapse.setTextColor(t.accent);
        ballGlyph.setTextColor(t.text);
        icon.setTextColor(t.onAccent);
        icon.setBackground(new com.dshgo.uikit.shape.SquircleDrawable(getContext(), t.accent, 15));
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
        float r = state == CAPSULE || state == BALL ? h / 2f : Ui.dp(this, 26);
        path.addPath(Squircle.path(box, r));
        canvas.drawPath(path, bg);
        canvas.drawPath(path, hairline);
        super.draw(canvas);
    }

    private void installDrag() {
        capsuleRow.setOnTouchListener(new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                return handleDrag(e);
            }
        });
        ballGlyph.setOnTouchListener(new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                return handleDrag(e);
            }
        });
    }

    private boolean handleDrag(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getRawX();
                downY = e.getRawY();
                dragging = false;
                return false;
            case MotionEvent.ACTION_MOVE:
                float dx = e.getRawX() - downX;
                float dy = e.getRawY() - downY;
                if (!dragging && (Math.abs(dx) > Ui.dp(this, 6) || Math.abs(dy) > Ui.dp(this, 6))) {
                    dragging = true;
                    Haptics.press(this);
                    if (listener != null) listener.onExpandCard();
                }
                if (dragging && listener != null) {
                    listener.onDragBy(e.getRawX() - downX, e.getRawY() - downY);
                    downX = e.getRawX();
                    downY = e.getRawY();
                }
                return dragging;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging && listener != null) listener.onRelease();
                dragging = false;
                return false;
            default:
                return false;
        }
    }
}
