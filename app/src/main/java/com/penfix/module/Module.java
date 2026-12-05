package com.penfix.module;

import android.app.Activity;
import android.view.ViewGroup;

/**
 * 模块接口。模块本身是一个只含 classes.dex + module.json 的 jar，
 * 宿主用 DexClassLoader 加载，parent 是宿主的 ClassLoader，所以能直接引用这个接口。
 *
 * 约定：
 *   - mount() 里自己建 View 塞进 container，不要碰宿主的布局 id
 *   - 不要起常驻线程；要起就在 unmount() 里停掉
 *   - unmount() 之后 container 会被整个移除
 */
public interface Module {

    void mount(Activity host, ViewGroup container);

    void unmount();
}
