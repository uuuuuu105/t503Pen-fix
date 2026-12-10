package com.dshgo.uikit.sheet;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.glass.GlassHost;
import com.dshgo.uikit.glass.GlassView;
import com.dshgo.uikit.shape.SquircleDrawable;

/** 底部抽屉：玻璃面板 + 超椭圆 + 拖拽关闭。 */
public class DSheet extends Dialog {

    private final GlassView panel;
    private final LinearLayout content;
    private final View handle;
    private float downY;
    private boolean dragging;

    public DSheet(Context c, GlassHost host) {
        super(c);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        FrameLayout root = new FrameLayout(c);
        root.setPadding(Ui.dp(c, 10), 0, Ui.dp(c, 10), Ui.dp(c, 12));

        panel = new GlassView(c);
        panel.setCornerDp(28);
        panel.setBlurDp(22);
        if (host != null) panel.setGlassHost(host);
        panel.setPadding(0, 0, 0, Ui.dp(c, 8));

        content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(c, 18), Ui.dp(c, 4), Ui.dp(c, 18), Ui.dp(c, 18));

        handle = new View(c);
        handle.setBackground(new SquircleDrawable(c, 0xFF9AA0A6, 999));
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(Ui.dp(c, 36), Ui.dp(c, 4));
        hlp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        hlp.topMargin = Ui.dp(c, 10);
        panel.addView(handle, hlp);
        panel.addView(content, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        root.addView(panel, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        setContentView(root);
        Window w = getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.42f;
            w.setAttributes(lp);
        }
        panel.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downY = e.getRawY();
                        dragging = true;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (!dragging) return true;
                        float dy = Math.max(0, e.getRawY() - downY);
                        panel.setTranslationY(dy);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        dragging = false;
                        float d = panel.getTranslationY();
                        if (d > Ui.dp(panel, 80)) {
                            dismiss();
                        } else {
                            panel.animate().translationY(0f).setDuration(160).start();
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    public LinearLayout content() {
        return content;
    }

    public DSheet setTitle(String text) {
        android.widget.TextView tv = new android.widget.TextView(getContext());
        tv.setText(text);
        tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                Ui.sp(getContext(), 17));
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        tv.setTextColor(Theme.t().text);
        tv.setPadding(0, Ui.dp(getContext(), 16), 0, Ui.dp(getContext(), 12));
        content.addView(tv, 0);
        return this;
    }

    public static DSheet show(Context c, GlassHost host, View body) {
        DSheet s = new DSheet(c, host);
        s.content().addView(body);
        s.show();
        return s;
    }
}
