package com.penfix.hsjcolor;

import android.util.Log;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XposedBridge;

/** 全局状态：目标色、开关、探测根对象、命中计数、统一日志。 */
public final class Ctl {

    public static final String TAG = "PF-HSJ";
    public static final String PKG = "net.huanci.hsjpro";
    public static final String ACTION_CMD = "com.penfix.hsjcolor.CMD";
    public static final String ACTION_RESULT = "com.penfix.hsjcolor.RESULT";

    /** 0 表示不覆盖。 */
    public static volatile int overrideColor = 0;
    /** 是否在 Canvas 层覆盖画笔颜色（像素级，不改 App 状态）。 */
    public static volatile boolean drawOverride = false;
    /** 是否追踪 Paint.setColor 的调用来源。 */
    public static volatile boolean tracePaint = true;
    /** 是否每次绘制都打日志。 */
    public static volatile boolean traceDraw = true;

    /** 各层 hook 命中计数，诊断用。 */
    public static volatile long onDrawHits = 0;
    public static volatile long drawHits = 0;
    public static volatile long setColorHits = 0;

    private static final List<WeakReference<Object>> ROOTS = new ArrayList<WeakReference<Object>>();
    private static final List<String> LABELS = new ArrayList<String>();

    private Ctl() { }

    public static void addRoot(Object o, String why) {
        if (o == null) return;
        synchronized (ROOTS) {
            for (int i = 0; i < ROOTS.size(); i++) {
                Object x = ROOTS.get(i).get();
                if (x == o) return;
            }
            if (ROOTS.size() > 16) {
                ROOTS.remove(0);
                LABELS.remove(0);
            }
            ROOTS.add(new WeakReference<Object>(o));
            LABELS.add(why);
        }
        log("root+ " + why + " -> " + o.getClass().getName());
    }

    /** 返回 [对象, 标签] 对。 */
    public static List<Object[]> roots() {
        List<Object[]> out = new ArrayList<Object[]>();
        synchronized (ROOTS) {
            for (int i = 0; i < ROOTS.size(); i++) {
                Object x = ROOTS.get(i).get();
                if (x != null) out.add(new Object[]{x, LABELS.get(i)});
            }
        }
        return out;
    }

    public static String hex(int v) {
        return "#" + String.format("%08X", v);
    }

    public static String hex6(int v) {
        return "#" + String.format("%06X", v & 0xFFFFFF);
    }

    public static void log(String s) {
        Log.i(TAG, s);
        try {
            XposedBridge.log(TAG + " " + s);
        } catch (Throwable ignored) {
        }
    }
}
