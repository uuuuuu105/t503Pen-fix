package com.dshgo.uikit.overlay;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.Interpolator;

import com.dshgo.uikit.core.Motion;

/** 悬浮窗宿主：权限检查、位置、逐帧移动动画。 */
public class OverlayHost {

    public static final int ERR_PERMISSION = -1;
    public static final int ERR_ATTACHED = -2;

    private final Context ctx;
    private final WindowManager wm;
    private WindowManager.LayoutParams lp;
    private View view;
    private boolean attached;

    public OverlayHost(Context c) {
        ctx = c.getApplicationContext();
        wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    public boolean canOverlay() {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(ctx);
    }

    public void openPermissionSettings() {
        Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + ctx.getPackageName()));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(i);
        } catch (Throwable ignored) {
        }
    }

    public int attach(View v, int width, int height, int x, int y) {
        if (!canOverlay()) return ERR_PERMISSION;
        if (attached) return ERR_ATTACHED;
        view = v;
        lp = new WindowManager.LayoutParams(width, height,
                Build.VERSION.SDK_INT >= 26
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = x;
        lp.y = y;
        try {
            wm.addView(view, lp);
            attached = true;
            return 0;
        } catch (Throwable e) {
            return ERR_PERMISSION;
        }
    }

    public boolean isAttached() {
        return attached;
    }

    public WindowManager.LayoutParams params() {
        return lp;
    }

    public void update(int width, int height, int x, int y) {
        if (!attached || lp == null) return;
        lp.width = width;
        lp.height = height;
        lp.x = x;
        lp.y = y;
        try {
            wm.updateViewLayout(view, lp);
        } catch (Throwable ignored) {
        }
    }

    /** 把窗口左上角动画到 (x, y)。 */
    public void animateTo(final int x, final int y) {
        if (!attached || lp == null) return;
        final int sx = lp.x, sy = lp.y;
        if (sx == x && sy == y) return;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(Motion.POS);
        a.setInterpolator(Motion.EASE);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator v) {
                float t = (Float) v.getAnimatedValue();
                update(lp.width, lp.height,
                        Math.round(sx + (x - sx) * t), Math.round(sy + (y - sy) * t));
            }
        });
        a.start();
    }

    public void detach() {
        if (!attached || view == null) return;
        try {
            wm.removeView(view);
        } catch (Throwable ignored) {
        }
        attached = false;
    }

    public int screenWidth() {
        return ctx.getResources().getDisplayMetrics().widthPixels;
    }

    public int screenHeight() {
        return ctx.getResources().getDisplayMetrics().heightPixels;
    }

    public static Interpolator ease() {
        return Motion.EASE;
    }
}
