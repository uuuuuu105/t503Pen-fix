package com.dshgo.uikit.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.view.View;
import android.view.ViewGroup;

import java.lang.ref.WeakReference;
import java.util.ArrayList;

/** 全局主题：明暗 + 强调色，运行时切换后广播给所有 Themed 视图。 */
public final class Theme {

    private static final String PREF = "dshgo_uikit";
    private static final String K_DARK = "dark";
    private static final String K_MODE = "mode";
    private static final String K_ICON = "icon";
    private static final String K_ACCENT = "accent";

    /** 明暗模式：浅色 / 深色 / 跟随系统。 */
    public static final int MODE_LIGHT = 0;
    public static final int MODE_DARK = 1;
    public static final int MODE_SYSTEM = 2;

    /** 功能图标风格：扁平双色 / 极简几何 / 玻璃渐变。 */
    public static final int ICON_FLAT = 0;
    public static final int ICON_GEOMETRIC = 1;
    public static final int ICON_GLASS = 2;

    public interface Themed {
        void applyTheme();
    }

    private static final ArrayList<WeakReference<Themed>> LISTENERS = new ArrayList<WeakReference<Themed>>();
    private static Context app;
    private static boolean dark;
    private static int mode = MODE_SYSTEM;
    private static int iconStyle = ICON_FLAT;
    private static int accent = Palette.MIST;
    private static Tokens tokens = Tokens.light(Palette.MIST);

    private Theme() {
    }

    public static void init(Context c) {
        app = c.getApplicationContext();
        SharedPreferences sp = app.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        // 旧版本只存 dark；没有 mode 时按它迁移，没有旧值就跟随系统
        int legacy = sp.getBoolean(K_DARK, false) ? MODE_DARK : MODE_LIGHT;
        mode = sp.getInt(K_MODE, sp.contains(K_DARK) ? legacy : MODE_SYSTEM);
        iconStyle = sp.getInt(K_ICON, ICON_FLAT);
        dark = resolveDark(mode);
        accent = sp.getInt(K_ACCENT, Palette.MIST);
        tokens = dark ? Tokens.dark(accent) : Tokens.light(accent);
    }

    private static boolean systemDark(Context c) {
        int mode = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    private static boolean resolveDark(int m) {
        if (m == MODE_SYSTEM) return systemDark(app);
        return m == MODE_DARK;
    }

    public static Tokens t() {
        return tokens;
    }

    public static boolean isDark() {
        return dark;
    }

    public static int mode() {
        return mode;
    }

    public static int accent() {
        return accent;
    }

    public static int iconStyle() {
        return iconStyle;
    }

    /** 切换明暗模式（浅色 / 深色 / 跟随系统），持久化并刷新所有 Themed 视图。 */
    public static void setMode(Context c, int m) {
        mode = (m == MODE_LIGHT || m == MODE_DARK) ? m : MODE_SYSTEM;
        dark = resolveDark(mode);
        tokens = dark ? Tokens.dark(accent) : Tokens.light(accent);
        if (c != null) {
            c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                    .putInt(K_MODE, mode).putBoolean(K_DARK, dark).apply();
        }
        notifyChanged();
    }

    /** 系统深浅变了：只有「跟随系统」才跟着动。 */
    public static void onSystemUiMode(Context c) {
        if (mode != MODE_SYSTEM || app == null) return;
        boolean on = systemDark(app);
        if (on == dark) return;
        dark = on;
        tokens = on ? Tokens.dark(accent) : Tokens.light(accent);
        if (c != null) c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putBoolean(K_DARK, dark).apply();
        notifyChanged();
    }

    public static void setIconStyle(Context c, int style) {
        iconStyle = (style == ICON_GEOMETRIC || style == ICON_GLASS) ? style : ICON_FLAT;
        if (c != null) c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putInt(K_ICON, iconStyle).apply();
        notifyChanged();
    }

    public static void setDark(Context c, boolean on) {
        setMode(c, on ? MODE_DARK : MODE_LIGHT);
    }

    public static void toggle(Context c) {
        setDark(c, !dark);
    }

    /** 拖动取色时只改内存并广播，不写盘；抬手后再调用 setAccent 持久化。 */
    public static void previewAccent(int color) {
        if (accent == color) return;
        accent = color;
        tokens = dark ? Tokens.dark(accent) : Tokens.light(accent);
        notifyChanged();
    }

    public static void setAccent(Context c, int color) {
        previewAccent(color);
        if (c != null) c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt(K_ACCENT, color).apply();
    }

    public static void register(Themed v) {
        LISTENERS.add(new WeakReference<Themed>(v));
    }

    public static void unregister(Themed v) {
        for (int i = LISTENERS.size() - 1; i >= 0; i--) {
            Themed x = LISTENERS.get(i).get();
            if (x == null || x == v) LISTENERS.remove(i);
        }
    }

    public static void notifyChanged() {
        for (int i = LISTENERS.size() - 1; i >= 0; i--) {
            Themed v = LISTENERS.get(i).get();
            if (v == null) {
                LISTENERS.remove(i);
            } else {
                v.applyTheme();
            }
        }
    }

    /** 对整棵树补一次着色（给外部 Activity 用）。 */
    public static void applyTo(View root) {
        if (root == null) return;
        if (root instanceof Themed) ((Themed) root).applyTheme();
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) applyTo(g.getChildAt(i));
        }
    }
}
