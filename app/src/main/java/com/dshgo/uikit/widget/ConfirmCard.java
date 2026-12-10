package com.dshgo.uikit.widget;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.shape.SquircleDrawable;

/** 等你确认的卡片：允许一次 / 本轮允许 / 取消，30 秒不选按取消处理。 */
public class ConfirmCard extends LinearLayout implements Theme.Themed {

    public static final int ALLOW_ONCE = 0, ALLOW_ROUND = 1, CANCEL = 2;

    public interface Listener {
        void onChoice(ConfirmCard v, int choice);
    }

    private final TextView message;
    private final LinearLayout buttons;
    private final Countdown countdown;
    private Listener listener;

    public ConfirmCard(Context c) {
        super(c);
        setOrientation(VERTICAL);
        int p = Ui.dp(c, 16);
        setPadding(p, p, p, p);
        message = new TextView(c);
        message.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(c, 14));
        addView(message);
        countdown = new Countdown(c);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, Ui.dp(c, 2));
        clp.topMargin = Ui.dp(c, 12);
        addView(countdown, clp);
        buttons = new LinearLayout(c);
        buttons.setOrientation(HORIZONTAL);
        buttons.setGravity(Gravity.END);
        buttons.setPadding(0, Ui.dp(c, 14), 0, 0);
        addView(buttons);
        applyTheme();
    }

    public ConfirmCard setMessage(CharSequence s) {
        message.setText(s);
        return this;
    }

    public ConfirmCard setListener(Listener l) {
        listener = l;
        return this;
    }

    public ConfirmCard button(String text, final int choice, int style) {
        DButton b = new DButton(getContext());
        b.setText(text);
        b.setStyle(style);
        b.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                choose(choice);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.dp(getContext(), 8);
        buttons.addView(b, lp);
        return this;
    }

    public void choose(int choice) {
        countdown.stop();
        if (listener != null) listener.onChoice(this, choice);
    }

    public ConfirmCard startCountdown(int seconds) {
        countdown.start(seconds * 1000L);
        return this;
    }

    @Override
    public void applyTheme() {
        Tokens t = Theme.t();
        setBackground(new SquircleDrawable(getContext(), t.surface, Tokens.R22));
        message.setTextColor(t.text);
        countdown.color(t.accent, t.track);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Theme.register(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        countdown.stop();
        Theme.unregister(this);
    }

    /** 细倒计时条。 */
    static final class Countdown extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private float progress = 1f;
        private ValueAnimator anim;

        Countdown(Context c) {
            super(c);
        }

        void color(int on, int off) {
            fill.setColor(on);
            setBackgroundColor(off);
            invalidate();
        }

        void start(long ms) {
            stop();
            anim = ValueAnimator.ofFloat(1f, 0f);
            anim.setDuration(ms);
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    progress = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            anim.start();
        }

        void stop() {
            if (anim != null) {
                anim.cancel();
                anim = null;
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            box.set(0, 0, getWidth() * progress, getHeight());
            c.drawRect(box, fill);
        }
    }
}
