package com.penfix;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.usb.UsbDevice;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 投射（有效区域）配置的持久化与后台下发。
 *
 * 记住上次的 模式/比率/设备指纹/结果，插上同一台板子时后台静默重发，
 * 结果写进 prefs，供悬浮窗与面板显示。
 */
public final class AreaConfig {

    public static final String P_MODE = "area_mode";
    public static final String P_RATIO = "area_ratio";
    public static final String P_AUTO = "area_auto";        // 插入相同设备时自动重发
    public static final String P_OPEN_UI = "area_open_ui";  // 插入时打开主界面
    public static final String P_SHOW = "area_show_ball";   // 悬浮窗显示校准状态
    public static final String P_ON = "area_on";            // 投射总开关
    public static final String P_DEVICE = "area_device";    // VID:PID:型号
    public static final String P_STATUS = "area_status";    // ✓/✗ 一行
    public static final String P_DETAIL = "area_detail";
    public static final String P_TIME = "area_time";

    private AreaConfig() {
    }

    public static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FloatingService.PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context c) {
        return sp(c).getBoolean(P_ON, false);
    }

    public static void setEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean(P_ON, v).apply();
    }

    public static boolean isAuto(Context c) {
        return sp(c).getBoolean(P_AUTO, true);
    }

    public static boolean openUi(Context c) {
        return sp(c).getBoolean(P_OPEN_UI, false);
    }

    public static boolean showInBall(Context c) {
        return sp(c).getBoolean(P_SHOW, false);
    }

    public static int mode(Context c) {
        return sp(c).getInt(P_MODE, TabletConfig.MODE_AUTO);
    }

    public static String ratio(Context c) {
        return sp(c).getString(P_RATIO, "16:9");
    }

    public static String statusLine(Context c) {
        String s = sp(c).getString(P_STATUS, "");
        if (s.length() == 0) return "校准：尚未执行";
        long t = sp(c).getLong(P_TIME, 0);
        String time = new SimpleDateFormat("HH:mm", Locale.US).format(new Date(t));
        return "校准 " + s + " · " + time;
    }

    public static String detail(Context c) {
        return sp(c).getString(P_DETAIL, "");
    }

    public static String keyOf(UsbDevice d) {
        if (d == null) return "";
        return d.getVendorId() + ":" + d.getProductId() + ":" + TabletConfig.modelOf(d);
    }

    /** 记住当前模式下发一次，并记录设备指纹与结果 */
    public static TabletConfig.Result applyAndRemember(Context c) {
        UsbDevice dev = TabletConfig.findTablet(c);
        TabletConfig.Result r = TabletConfig.apply(c, mode(c), ratio(c));
        String key = dev == null ? "" : keyOf(dev);
        sp(c).edit()
                .putString(P_STATUS, r.ok ? "已完成" : "失败")
                .putString(P_DETAIL, r.msg)
                .putLong(P_TIME, System.currentTimeMillis())
                .putString(P_DEVICE, key)
                .apply();
        return r;
    }

    /**
     * 插入设备时调用：仅当开关开启、自动下发开启、且设备指纹与上次一致才重发。
     * 第一次（没有记录）也允许记录并下发。
     *
     * @return 下发了就返回结果，跳过返回 null
     */
    public static TabletConfig.Result applyIfSameDevice(Context c) {
        if (!isEnabled(c) || !isAuto(c)) return null;
        UsbDevice dev = TabletConfig.findTablet(c);
        if (dev == null) return null;

        String saved = sp(c).getString(P_DEVICE, "");
        String now = keyOf(dev);
        if (saved != null && saved.length() > 0 && !saved.equals(now)) {
            return null;
        }
        TabletConfig.Result r = TabletConfig.apply(c, mode(c), ratio(c));
        sp(c).edit()
                .putString(P_STATUS, r.ok ? "已完成" : "失败")
                .putString(P_DETAIL, r.msg)
                .putLong(P_TIME, System.currentTimeMillis())
                .putString(P_DEVICE, now)
                .apply();
        return r;
    }
}
