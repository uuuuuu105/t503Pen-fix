package com.penfix.module;

import android.content.Context;
import android.view.ViewGroup;

/**
 * 悬浮窗模块接口。
 *
 * 和 {@link Module} 的区别：那个挂在 Activity 的页面里，这个挂在悬浮窗
 * （FloatingService 的 overlay 窗口）里，所以宿主没有 Activity 可给，只能给 Context。
 *
 * 约定：
 *   - mount() 里自己建 View 塞进 slot，别去碰宿主布局里的 id
 *   - slot 高度是 wrap_content，模块自己决定多高
 *   - 状态变化靠广播 {@code com.penfix.action.MUSIC}，unmount() 里注销
 */
public interface OverlayModule {

    void mount(Context host, ViewGroup slot);

    void unmount();
}
