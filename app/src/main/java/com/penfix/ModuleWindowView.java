package com.penfix;

import android.content.Context;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;

/**
 * 模块独立悬浮窗的外壳：内容照常接收点击，手指移动超过 slop 才转成拖窗。
 * 松手后把坐标夹回屏幕内并回调宿主存 prefs。
 */
public class ModuleWindowView extends FrameLayout {

    public interface Listener {
        void onMoved(String id, int x, int y);
    }

    private final String id;
    private final WindowManager wm;
    private final int slop;
    private Listener listener;
    private static final int SNAP_TOP_DP = 24;
    private android.animation.ValueAnimator snapAnim;

    private float downRawX, downRawY;
    private int startX, startY;
    private boolean dragging;

    public ModuleWindowView(Context c, String id) {
        super(c);
        this.id = id;
        this.wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        this.slop = ViewConfiguration.get(c).getScaledTouchSlop();
    }

    public void setListener(Listener l) {
        listener = l;
    }

    private WindowManager.LayoutParams wlp() {
        ViewGroup.LayoutParams p = getLayoutParams();
        return p instanceof WindowManager.LayoutParams ? (WindowManager.LayoutParams) p : null;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (snapAnim != null) snapAnim.cancel();
                downRawX = ev.getRawX();
                downRawY = ev.getRawY();
                WindowManager.LayoutParams lp = wlp();
                startX = lp == null ? 0 : lp.x;
                startY = lp == null ? 0 : lp.y;
                dragging = false;
                break;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && (Math.abs(ev.getRawX() - downRawX) > slop
                        || Math.abs(ev.getRawY() - downRawY) > slop)) {
                    dragging = true;
                    return true;
                }
                break;
            default:
                break;
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        WindowManager.LayoutParams lp = wlp();
        if (lp == null) return false;
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                lp.x = startX + Math.round(ev.getRawX() - downRawX);
                lp.y = startY + Math.round(ev.getRawY() - downRawY);
                try {
                    wm.updateViewLayout(this, lp);
                } catch (Throwable ignored) {
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    clamp(lp);
                    if (lp.y <= topInset() + dp(SNAP_TOP_DP)) {
                        snapToTop(lp);
                    } else {
                        try {
                            wm.updateViewLayout(this, lp);
                        } catch (Throwable ignored) {
                        }
                        if (listener != null) listener.onMoved(id, lp.x, lp.y);
                    }
                }
                dragging = false;
                return true;
            default:
                return true;
        }
    }

    /** 模块独立窗同样做顶部吸附，避免每个模块各写一套。 */
    private void snapToTop(final WindowManager.LayoutParams lp) {
        int from = lp.y;
        int to = topInset() + dp(2);
        if (from == to) {
            if (listener != null) listener.onMoved(id, lp.x, lp.y);
            return;
        }
        if (snapAnim != null) snapAnim.cancel();
        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
        final android.animation.ValueAnimator va =
                android.animation.ValueAnimator.ofInt(from, to);
        va.setDuration(160);
        va.setInterpolator(new android.view.animation.PathInterpolator(0.23f, 1f, 0.32f, 1f));
        va.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(android.animation.ValueAnimator a) {
                lp.y = (Integer) a.getAnimatedValue();
                try {
                    wm.updateViewLayout(ModuleWindowView.this, lp);
                } catch (Throwable ignored) {
                }
            }
        });
        va.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (listener != null) listener.onMoved(id, lp.x, lp.y);
            }
        });
        snapAnim = va;
        va.start();
    }

    private void clamp(WindowManager.LayoutParams lp) {
        int[] ss = ScreenSize.get(getContext(), wm);
        int w = getWidth() > 0 ? getWidth() : dp(160);
        int h = getHeight() > 0 ? getHeight() : dp(48);
        lp.x = Math.max(0, Math.min(lp.x, ss[0] - w));
        lp.y = Math.max(topInset() + dp(2), Math.min(lp.y, ss[1] - h));
    }

    /** 状态栏/DeX 顶栏高度；全屏隐藏时为 0。 */
    private int topInset() {
        try {
            android.view.WindowInsets insets = getRootWindowInsets();
            if (insets != null) {
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    return insets.getInsets(android.view.WindowInsets.Type.statusBars()).top;
                }
                return insets.getSystemWindowInsetTop();
            }
        } catch (Throwable ignored) {
        }
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 0;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
