package com.penfix.colordock.hook;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Locale;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * ReveriePaint (GPL-3.0) / ProCraft (Apache-2.0) 画笔颜色 读 / 写。
 *
 * 两个都是开源的，锚点直接从源码取，不是猜的：
 *
 * ReveriePaint  com.reverie.paint
 *   com.reverie.paint.core.PaintViewModel           var brushColor = mutableStateOf("#000000")
 *                                                   -> getBrushColor() / setBrushColor(String)
 *   com.reverie.paint.core.PaintViewModelBrushKt    internal fun PaintViewModel.updateBrushColor(String, Boolean)
 *                                                   -> 静态方法，Kotlin internal 顶层函数不改名
 *   com.reverie.paint.core.ReverieCoreBridge        object，external fun setBrushColor(String)
 *
 * ProCraft      io.github.artcraftandroid.procraft
 *   release 开了 minify，canvas 包的 CanvasViewModel 会被混淆；
 *   但 proguard 有 -keep class io.github.artcraftandroid.procraft.core.** { *; }，
 *   所以改接 UniFFI 生成的 core.CanvasSession：
 *     fun setColor(r: Float, g: Float, b: Float)   /   fun color(): FloatArray
 */
public class Hook implements IXposedHookLoadPackage {

    static final String PKG_REVERIE = "com.reverie.paint";
    static final String PKG_PROCRAFT = "io.github.artcraftandroid.procraft";

    static final int PORT_REVERIE = 47311;
    static final int PORT_PROCRAFT = 47312;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
        if (lp == null) return;
        if (PKG_REVERIE.equals(lp.packageName)) {
            try {
                new Reverie(lp.classLoader).install();
            } catch (Throwable t) {
                ColorServer.log("Reverie 挂载失败: " + t);
            }
        } else if (PKG_PROCRAFT.equals(lp.packageName)) {
            try {
                new ProCraft(lp.classLoader).install();
            } catch (Throwable t) {
                ColorServer.log("ProCraft 挂载失败: " + t);
            }
        }
    }

    // ================================================================ ReveriePaint

    static final class Reverie implements ColorServer.Handler {
        private final ClassLoader cl;
        private volatile Object vm;
        private volatile String fallbackHex = "#000000";

        Reverie(ClassLoader cl) { this.cl = cl; }

        void install() {
            final Class<?> vmCls = load("com.reverie.paint.core.PaintViewModel");
            if (vmCls == null) {
                ColorServer.log("PaintViewModel 未找到");
                return;
            }
            try {
                XposedBridge.hookAllConstructors(vmCls, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        vm = p.thisObject;
                        ColorServer.log("PaintViewModel 实例已捕获");
                    }
                });
                ColorServer.log("hook PaintViewModel.<init> ok");
            } catch (Throwable t) {
                ColorServer.log("hook 构造失败: " + t);
            }
            // 颜色一变就记下来，GET 时即使拿不到实例也有值
            try {
                XposedHelpers.findAndHookMethod(vmCls, "setBrushColor", String.class,
                        new XC_MethodHook() {
                            @Override
                            protected void afterHookedMethod(MethodHookParam p) {
                                if (p.args[0] != null) fallbackHex = String.valueOf(p.args[0]);
                            }
                        });
            } catch (Throwable ignored) {
            }
            ColorServer.start(PORT_REVERIE, this);
            ColorServer.log("Reverie ready");
        }

        private Class<?> load(String n) {
            try {
                return cl != null ? cl.loadClass(n) : Class.forName(n);
            } catch (Throwable t) {
                return null;
            }
        }

        @Override
        public String handle(String cmd) {
            if (cmd.equals("PING")) return "OK alive reverie";
            if (cmd.equals("GET")) return "OK " + read();
            if (cmd.startsWith("SET ")) {
                String hex = norm(cmd.substring(4).trim());
                if (hex == null) return "ERR 颜色格式";
                return write(hex) ? "OK " + hex : "ERR 写入失败（实例未就绪）";
            }
            return "ERR 未知命令 " + cmd;
        }

        private String read() {
            Object o = vm;
            if (o == null) return fallbackHex;
            try {
                Object v = XposedHelpers.callMethod(o, "getBrushColor");
                if (v != null) return String.valueOf(v);
            } catch (Throwable ignored) {
            }
            return fallbackHex;
        }

        private boolean write(String hex) {
            Object o = vm;
            if (o == null) return false;

            // 1) 正规入口：PaintViewModelBrushKt.updateBrushColor(vm, hex, true)
            Class<?> kt = load("com.reverie.paint.core.PaintViewModelBrushKt");
            if (kt != null) {
                Method[] ms = kt.getDeclaredMethods();
                for (int i = 0; i < ms.length; i++) {
                    Method m = ms[i];
                    if (!Modifier.isStatic(m.getModifiers())) continue;
                    if (!m.getName().startsWith("updateBrushColor")) continue;
                    Class<?>[] ps = m.getParameterTypes();
                    if (ps.length != 3 || !ps[0].isInstance(o)) continue;
                    try {
                        m.setAccessible(true);
                        m.invoke(null, o, hex, Boolean.TRUE);
                        ColorServer.log("写入口 updateBrushColor: " + m.getName());
                        fallbackHex = hex;
                        return true;
                    } catch (Throwable t) {
                        ColorServer.log("updateBrushColor 调失败: " + t);
                    }
                }
            }

            // 2) 退回：状态 + 引擎各打一次
            boolean ok = false;
            try {
                XposedHelpers.callMethod(o, "setBrushColor", hex);
                ok = true;
            } catch (Throwable t) {
                ColorServer.log("setBrushColor 失败: " + t);
            }
            try {
                Class<?> bridge = load("com.reverie.paint.core.ReverieCoreBridge");
                if (bridge != null) {
                    Object inst = XposedHelpers.getStaticObjectField(bridge, "INSTANCE");
                    XposedHelpers.callMethod(inst, "setBrushColor", hex);
                    ok = true;
                }
            } catch (Throwable t) {
                ColorServer.log("ReverieCoreBridge.setBrushColor 失败: " + t);
            }
            if (ok) fallbackHex = hex;
            return ok;
        }
    }

    // ================================================================ ProCraft

    static final class ProCraft implements ColorServer.Handler {
        private final ClassLoader cl;
        private volatile Object session;
        private volatile String lastHex = "#000000";
        private volatile String lastRaw = "";

        ProCraft(ClassLoader cl) { this.cl = cl; }

        void install() {
            final Class<?> cs = load("io.github.artcraftandroid.procraft.core.CanvasSession");
            if (cs == null) {
                ColorServer.log("CanvasSession 未找到（core 包没被 -keep？）");
                return;
            }
            int n = 0;
            Method[] ms = cs.getDeclaredMethods();
            for (int i = 0; i < ms.length; i++) {
                final Method m = ms[i];
                if (!"setColor".equals(m.getName())) continue;
                Class<?>[] ps = m.getParameterTypes();
                if (ps.length != 3) continue;
                if (ps[0] != float.class || ps[1] != float.class || ps[2] != float.class) continue;
                try {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam p) {
                            session = p.thisObject;
                            try {
                                float r = ((Float) p.args[0]).floatValue();
                                float g = ((Float) p.args[1]).floatValue();
                                float b = ((Float) p.args[2]).floatValue();
                                lastRaw = String.format(Locale.US, "%.3f,%.3f,%.3f", r, g, b);
                                lastHex = toHex(r, g, b);
                            } catch (Throwable ignored) { }
                        }
                    });
                    n++;
                } catch (Throwable t) {
                    ColorServer.log("hook setColor 失败: " + t);
                }
            }
            ColorServer.log("hook CanvasSession.setColor x" + n);
            ColorServer.start(PORT_PROCRAFT, this);
            ColorServer.log("ProCraft ready");
        }

        private Class<?> load(String n) {
            try {
                return cl != null ? cl.loadClass(n) : Class.forName(n);
            } catch (Throwable t) {
                return null;
            }
        }

        @Override
        public String handle(String cmd) {
            if (cmd.equals("PING")) return "OK alive procraft";
            if (cmd.equals("GET")) return "OK " + read();
            if (cmd.startsWith("SET ")) {
                String hex = norm(cmd.substring(4).trim());
                if (hex == null) return "ERR 颜色格式";
                return write(hex) ? "OK " + hex : "ERR 写入失败（先在 App 里动一下颜色，让 session 出现）";
            }
            return "ERR 未知命令 " + cmd;
        }

        private String read() {
            Object o = session;
            if (o == null) return lastHex;
            try {
                Object arr = XposedHelpers.callMethod(o, "color");
                if (arr instanceof float[]) {
                    float[] f = (float[]) arr;
                    if (f.length >= 3) {
                        lastHex = toHex(f[0], f[1], f[2]);
                        lastRaw = String.format(Locale.US, "%.3f,%.3f,%.3f", f[0], f[1], f[2]);
                    }
                }
            } catch (Throwable ignored) {
            }
            return lastHex;
        }

        private boolean write(String hex) {
            Object o = session;
            if (o == null) return false;
            try {
                XposedHelpers.callMethod(o, "setColor",
                        new Object[]{
                                Float.valueOf(((Integer) Integer.decode("0x" + hex.substring(1, 3))).floatValue() / 255f),
                                Float.valueOf(((Integer) Integer.decode("0x" + hex.substring(3, 5))).floatValue() / 255f),
                                Float.valueOf(((Integer) Integer.decode("0x" + hex.substring(5, 7))).floatValue() / 255f)
                        });
                lastHex = hex;
                return true;
            } catch (Throwable t) {
                ColorServer.log("setColor 调用失败: " + t);
                return false;
            }
        }

        private static String toHex(float r, float g, float b) {
            int ri = clamp(r), gi = clamp(g), bi = clamp(b);
            return String.format("#%02X%02X%02X", ri, gi, bi);
        }

        private static int clamp(float v) {
            int i = Math.round(v * 255f);
            if (i < 0) i = 0;
            if (i > 255) i = 255;
            return i;
        }
    }

    // ================================================================ 工具

    static String norm(String s) {
        if (s == null) return null;
        s = s.trim().replace("#", "");
        if (s.length() == 6) return "#" + s.toUpperCase(Locale.US);
        if (s.length() == 8) return "#" + s.substring(2).toUpperCase(Locale.US);
        return null;
    }
}
