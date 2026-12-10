package com.dshgo.uikit.sheet;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.glass.GlassHost;
import com.dshgo.uikit.glass.GlassView;
import com.dshgo.uikit.widget.DButton;

/** 超椭圆弹窗：标题 + 正文 + 一两个按钮，进出场淡入缩放。 */
public class DDialog extends Dialog {

    private final LinearLayout body;

    public DDialog(Context c, GlassHost host) {
        super(c);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        GlassView panel = new GlassView(c);
        panel.setCornerDp(26);
        panel.setBlurDp(20);
        if (host != null) panel.setGlassHost(host);
        body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(c, 20);
        body.setPadding(p, p, p, p);
        panel.addView(body, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        setContentView(panel);
        Window w = getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int width = Math.min(Ui.dp(c, 340),
                    c.getResources().getDisplayMetrics().widthPixels - Ui.dp(c, 48));
            w.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.45f;
            w.setAttributes(lp);
        }
    }

    public DDialog title(String s) {
        TextView tv = new TextView(getContext());
        tv.setText(s);
        tv.setTextColor(Theme.t().text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(getContext(), 17));
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        body.addView(tv);
        return this;
    }

    public DDialog message(String s) {
        TextView tv = new TextView(getContext());
        tv.setText(s);
        Tokens t = Theme.t();
        tv.setTextColor(t.text2);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(getContext(), 13));
        tv.setLineSpacing(Ui.dp(getContext(), 4), 1f);
        tv.setPadding(0, Ui.dp(getContext(), 10), 0, Ui.dp(getContext(), 6));
        body.addView(tv);
        return this;
    }

    public DDialog action(String text, int style, final OnDismiss listener) {
        DButton b = new DButton(getContext());
        b.setText(text);
        b.setStyle(style);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss();
                if (listener != null) listener.run();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(getContext(), 10);
        body.addView(b, lp);
        return this;
    }

    public interface OnDismiss {
        void run();
    }
}
