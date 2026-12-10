package com.dshgo.uikit.panel;

import android.app.Activity;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.dshgo.uikit.core.Motion;
import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.shape.SquircleDrawable;
import com.dshgo.uikit.transition.Stagger;

/**
 * 侧边面板：从左边或右边滑出来，圆角、半透明遮罩，底色跟随明暗。
 * 面板里的列表建议用 Stagger 依次浮现。
 */
public final class SidePanel implements Theme.Themed {

    public static final int LEFT = 0, RIGHT = 1;

    private final Activity activity;
    private final FrameLayout overlay;
    private final View scrim;
    private final FrameLayout panel;

    private boolean open;
    private int side = LEFT;
    private float widthFraction = 0.80f;
    private Runnable onClosed;
    private int panelWidth;

    private SidePanel(Activity a, ViewGroup content) {
        activity = a;
        Context c = a;
        overlay = new FrameLayout(c);
        overlay.setVisibility(View.GONE);
        overlay.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        scrim = new View(c);
        scrim.setBackgroundColor(0x8A000000);
        scrim.setAlpha(0f);
        scrim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                close();
            }
        });
        overlay.addView(scrim, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        panel = new FrameLayout(c);
        panel.setBackground(panelBackground());
        panel.setClipToOutline(true);
        panel.setElevation(Ui.dp(c, 12));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                Ui.dp(c, 320), FrameLayout.LayoutParams.MATCH_PARENT);
        plp.gravity = Gravity.START;
        plp.topMargin = Ui.dp(c, 10);
        plp.bottomMargin = Ui.dp(c, 10);
        plp.leftMargin = Ui.dp(c, 10);
        plp.rightMargin = Ui.dp(c, 10);
        overlay.addView(panel, plp);

        content.addView(overlay);
        Theme.register(this);
    }

    @Override
    public void applyTheme() {
        panel.setBackground(panelBackground());
    }

    private SquircleDrawable panelBackground() {
        Tokens t = Theme.t();
        SquircleDrawable bg = new SquircleDrawable(activity,
                t.dark ? 0xFF14161B : t.surface, 26);
        if (!t.dark) bg.setStroke(1f, t.hairline);
        return bg;
    }

    public static SidePanel create(Activity a) {
        ViewGroup content = (ViewGroup) a.findViewById(android.R.id.content);
        return new SidePanel(a, content);
    }

    public SidePanel setOnClosed(Runnable r) {
        onClosed = r;
        return this;
    }

    public boolean isOpen() {
        return open;
    }

    public int side() {
        return side;
    }

    /** 从左侧或右侧滑出，内容放进面板。 */
    public void open(int which, View body) {
        side = which;
        open = true;
        int screenW = activity.getResources().getDisplayMetrics().widthPixels;
        panelWidth = Math.min(Ui.dp(activity, 340), Math.round(screenW * widthFraction));
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) panel.getLayoutParams();
        lp.width = panelWidth;
        lp.gravity = which == LEFT ? Gravity.START : Gravity.END;
        panel.setLayoutParams(lp);

        panel.removeAllViews();
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        int pad = Ui.dp(activity, 6);
        blp.setMargins(0, pad, 0, pad);
        panel.addView(body, blp);

        overlay.setVisibility(View.VISIBLE);
        float from = which == LEFT ? -panelWidth : panelWidth;
        panel.setTranslationX(from);
        panel.setAlpha(0f);
        scrim.setAlpha(0f);
        panel.animate().translationX(0f).alpha(1f)
                .setDuration(Motion.SIZE).setInterpolator(Motion.DOCK).start();
        scrim.animate().alpha(1f).setDuration(Motion.SIZE).setInterpolator(Motion.DOCK).start();

        if (body instanceof ViewGroup) {
            final ViewGroup g = (ViewGroup) body;
            g.post(new Runnable() {
                @Override
                public void run() {
                    Stagger.play(g, 40);
                }
            });
        }
    }

    public void close() {
        if (!open) return;
        open = false;
        float to = side == LEFT ? -panelWidth : panelWidth;
        panel.animate().translationX(to).alpha(0f)
                .setDuration(Motion.POS).setInterpolator(Motion.DOCK).start();
        scrim.animate().alpha(0f).setDuration(Motion.POS).withEndAction(new Runnable() {
            @Override
            public void run() {
                overlay.setVisibility(View.GONE);
                if (onClosed != null) onClosed.run();
            }
        }).start();
    }

}
