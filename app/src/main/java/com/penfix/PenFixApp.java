package com.penfix;

import android.app.Application;
import android.content.Context;

/**
 * 进程每次冷启动都先把开发者模式关掉：正常退出会关，异常被杀也不会把 DEV 状态留到下次。
 * 用户要进开发者模式，每次都得重新在 PF 入口输密钥。
 */
public class PenFixApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        getSharedPreferences(FloatingService.PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean("dev_mode", false).apply();
    }
}
