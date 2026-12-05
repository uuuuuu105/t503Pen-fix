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
                    try {
                        wm.updateViewLayout(this, lp);
                    } catch (Throwable ignored) {
                    }
                    if (listener != null) listener.onMoved(id, lp.x, lp.y);
                }
                dragging = false;
                return true;
            default:
                return true;
        }
    }

    private void clamp(WindowManager.LayoutParams lp) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int w = getWidth() > 0 ? getWidth() : dp(160);
        int h = getHeight() > 0 ? getHeight() : dp(48);
        lp.x = Math.max(0, Math.min(lp.x, dm.widthPixels - w));
        lp.y = Math.max(0, Math.min(lp.y, dm.heightPixels - h));
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
