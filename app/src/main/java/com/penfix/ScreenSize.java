package com.penfix;

import android.content.Context;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;

/**
 * 取「整块屏幕」的像素边界，而不是 Service/窗口所在容器的 getResources() 尺寸。
 *
 * DeX 桌面模式下 Service 的 Configuration 可能只反映应用窗口（常见是左上角一块），
 * 用它 clamp 坐标，悬浮窗就只能在左上区拖动。API 30+ 用 WindowManager 的
 * maximumWindowMetrics（始终是 display 最大值），老系统退回 Display.getRealMetrics。
 */
final class ScreenSize {

    private ScreenSize() {
    }

    static int[] get(Context c, WindowManager wm) {
        if (Build.VERSION.SDK_INT >= 30 && wm != null) {
            try {
                Rect b = wm.getMaximumWindowMetrics().getBounds();
                if (b.width() > 0 && b.height() > 0) {
                    // DeX 下 Service 偶尔仍拿到"应用窗口"的 maximum bounds（左上角一块）。
                    // 如果能找到三星的桌面 display，且两个方向都比窗口 bounds 大，就用整块桌面屏。
                    try {
                        DisplayManager dm = (DisplayManager) c.getSystemService(Context.DISPLAY_SERVICE);
                        Display[] ds = dm == null ? null
                                : dm.getDisplays("com.samsung.android.hardware.display.category.DESKTOP");
                        if (ds != null && ds.length > 0) {
                            DisplayMetrics m = new DisplayMetrics();
                            ds[0].getRealMetrics(m);
                            if (m.widthPixels > b.width() && m.heightPixels > b.height()) {
                                return new int[]{m.widthPixels, m.heightPixels};
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                    return new int[]{b.width(), b.height()};
                }
            } catch (Throwable ignored) {
            }
        }
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                Display d = c.getDisplay();
                if (d != null) {
                    DisplayMetrics m = new DisplayMetrics();
                    d.getRealMetrics(m);
                    if (m.widthPixels > 0 && m.heightPixels > 0) {
                        return new int[]{m.widthPixels, m.heightPixels};
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        try {
            DisplayManager dm = (DisplayManager) c.getSystemService(Context.DISPLAY_SERVICE);
            Display d = dm == null ? null : dm.getDisplay(Display.DEFAULT_DISPLAY);
            if (d != null) {
                DisplayMetrics m = new DisplayMetrics();
                d.getRealMetrics(m);
                if (m.widthPixels > 0 && m.heightPixels > 0) {
                    return new int[]{m.widthPixels, m.heightPixels};
                }
            }
        } catch (Throwable ignored) {
        }
        DisplayMetrics m = c.getResources().getDisplayMetrics();
        return new int[]{m.widthPixels, m.heightPixels};
    }
}
