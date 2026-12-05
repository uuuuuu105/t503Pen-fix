package com.penfix;

import android.app.Application;
import android.content.Context;

/**
 * 开发者解锁状态跨进程保留：首次输入密钥后，后续点 PF 直接进入开发者模式，
 * 直到用户清除应用数据或重装。
 */
public class PenFixApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
    }
}
