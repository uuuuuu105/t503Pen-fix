package com.penfix.module;

import android.content.Context;
import android.view.View;

/**
 * 独立悬浮窗模块接口（3.16.9 起）。
 *
 * 和 {@link OverlayModule} 的区别：那个是往主悬浮窗里塞一行，
 * 这个是自己开一个独立的 WindowManager 窗口，位置由用户拖动、宿主记住。
 *
 * 约定：
 *   - createWindow() 每次被调用都要返回一个全新的 View；宿主负责加窗、拖动、移除
 *   - 窗口里的按钮自己处理点击；宿主只在用户拖动时拦截手势
 *   - destroyWindow() 里注销广播/停线程，宿主关窗时会调用
 *   - 用户关掉窗口 = 宿主把 mod.&lt;id&gt;.window_on 置 false，模块不用自己记
 */
public interface WindowModule {

    View createWindow(Context host);

    void destroyWindow();
}
