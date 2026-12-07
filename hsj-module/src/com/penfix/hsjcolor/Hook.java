package com.penfix.hsjcolor;

import android.app.Application;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * 画世界Pro (net.huanci.hsjpro) 画笔颜色 读 / 写。
 *
 * 两条路：
 *   1) 绘制层：PaintView.onDraw 期间看 Canvas.drawPath 用的 Paint 是什么色 —— 直接读到
 *      当前真正落笔的颜色；开着覆盖时把 Paint 颜色换掉，笔画立刻变色（不改 App 状态）。
 *   2) 状态层：从 PaintView / Activity / Brush 出发反射走对象图，捞"像颜色"的字段，
 *      set 命令直接改字段（真状态，UI 会跟着变）。
 *
 * 日志 tag = PF-HSJ，同时进 logcat 和 LSPosed 日志。
 */
public class Hook implements IXposedHookLoadPackage {

    private static final String CLS_ACT = "net.huanci.hsjpro.activities.PaintActivity";
    private static final String CLS_PV = "net.huanci.paintlib.views.PaintView";
    private static final String CLS_HSV = "net.huanci.hsjpro.paint.views.HSVSeekbarView";
    private static final String CLS_PARAMS = "net.huanci.paintlib.views.PAINT_PARAMS";
    private static final String CLS_BRUSH = "net.huanci.paintlib.model.BrushModel$Brush";

    /** 3.4.6(313) 补丁集里核对过的单例类名。 */
    private static final String[][] MANAGERS = {
            {"net.huanci.paintlib.manager.o000oOoO", "ColorSpaceManager"},
            {"net.huanci.paintlib.manager.OooOOOO", "BrushPkgManager"},
            {"net.huanci.hsjpro.utils.o00OO00O", "HistoryBrushManager"},
    };

    private static ClassLoader lastCl = null;

    /** 是否正处于 PaintView.onDraw 里。 */
    private static final ThreadLocal<Boolean> IN_PAINTVIEW = new ThreadLocal<Boolean>();

    private static final Set<String> PAINT_CALLERS = new HashSet<String>();
    private static final Set<String> DRAW_CALLERS = new HashSet<String>();

    private static long lastDrawLog = 0L;
    private static long lastPaintTrace = 0L;
    private static long lastHsv = 0L;
    private static boolean tablesDone = false;

    interface Task { void run(); }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
        if (lp == null || !Ctl.PKG.equals(lp.packageName)) return;
        Ctl.log("attached pid=" + android.os.Process.myPid()
                + " proc=" + lp.processName + " api=" + android.os.Build.VERSION.SDK_INT);

        ClassLoader cl = lp.classLoader;
        lastCl = cl;
        safe("dumpTables", new Task() { public void run() { dumpTables(cl); } });
        safe("Application", new Task() { public void run() { hookApplication(cl, lp.processName); } });
        safe("PaintActivity", new Task() { public void run() { hookPaintActivity(cl); } });
        safe("Managers", new Task() { public void run() { rootManagers(cl); } });
        safe("HSV", new Task() { public void run() { hookHsv(cl); } });
        safe("Canvas", new Task() { public void run() { hookCanvas(cl); } });
        safe("Paint.setColor", new Task() { public void run() { hookPaintSetter(); } });
        safe("Brush", new Task() { public void run() { hookBrush(cl); } });
    }

    private static void safe(String name, Task t) {
        try {
            t.run();
        } catch (Throwable e) {
            Ctl.log(name + " 挂载失败: " + e);
        }
    }

    // ---------------- 控制通道 ----------------

    private void hookApplication(ClassLoader cl, String proc) {
        // 只在主进程装控制通道，避免多进程收到同一条广播重复执行
        if (proc != null && !proc.equals(Ctl.PKG)) {
            Ctl.log("分进程 " + proc + "，不装控制通道");
            return;
        }
        try {
            XposedHelpers.findAndHookMethod(Application.class, "onCreate", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        Control.install((Context) param.thisObject);
                    } catch (Throwable t) {
                        Ctl.log("Control.install fail " + t);
                    }
                }
            });
            Ctl.log("hook Application.onCreate ok (proc=" + proc + ")");
        } catch (Throwable t) {
            Ctl.log("Application hook fail " + t);
        }
    }

    // ---------------- 字段表 ----------------

    private void dumpTables(ClassLoader cl) {
        if (tablesDone) return;
        tablesDone = true;
        String[] names = {CLS_ACT, CLS_PV, CLS_PARAMS, CLS_HSV, CLS_BRUSH};
        for (int i = 0; i < names.length; i++) {
            Class<?> c = load(cl, names[i]);
            if (c == null) {
                Ctl.log("=== " + names[i] + " === (未加载)");
                continue;
            }
            Ctl.log("=== " + names[i] + " ===");
            Class<?> k = c;
            int d = 0;
            while (k != null && d < 3) {
                Field[] fs = k.getDeclaredFields();
                for (int j = 0; j < fs.length; j++) {
                    Ctl.log("  " + k.getSimpleName() + "." + fs[j].getName()
                            + " : " + fs[j].getType().getName());
                }
                k = k.getSuperclass();
                d++;
            }
        }
    }

    // ---------------- PaintActivity.initView 后：拿到 PaintView ----------------

    private void hookPaintActivity(ClassLoader cl) {
        Class<?> act = load(cl, CLS_ACT);
        if (act == null) {
            Ctl.log("PaintActivity 未加载（可能这个进程用不到）");
            return;
        }
        XC_MethodHook cb = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    Ctl.addRoot(param.thisObject, "PaintActivity");
                    Object pv = findPaintView(param.thisObject);
                    if (pv != null) {
                        Ctl.addRoot(pv, "PaintView");
                        Ctl.log("PaintView 命中: " + pv.getClass().getName());
                    } else {
                        Ctl.log("initView 后没找到 PaintView 字段");
                    }
                    rootPaintParams();
                    rootManagers(cl);
                    Ctl.log(Probe.report(false, true));
                } catch (Throwable t) {
                    Ctl.log("post-init 失败: " + t);
                }
            }
        };
        try {
            XposedHelpers.findAndHookMethod(act, "initView", new Object[]{cb});
            Ctl.log("hook PaintActivity.initView()V ok");
        } catch (Throwable t) {
            try {
                XposedBridge.hookAllMethods(act, "initView", cb);
                Ctl.log("hook PaintActivity.initView(*) ok");
            } catch (Throwable t2) {
                Ctl.log("initView hook 失败: " + t2);
            }
        }
    }

    private static Object findPaintView(Object activity) {
        if (activity == null) return null;
        Class<?> c = activity.getClass();
        int d = 0;
        while (c != null && d < 5) {
            Field[] fs = c.getDeclaredFields();
            for (int i = 0; i < fs.length; i++) {
                if (!CLS_PV.equals(fs[i].getType().getName())) continue;
                try {
                    fs[i].setAccessible(true);
                    Object v = fs[i].get(activity);
                    if (v != null) return v;
                } catch (Throwable ignored) {
                }
            }
            c = c.getSuperclass();
            d++;
        }
        return null;
    }

    private static void rootPaintParams() {
        Class<?> p = load(Hook.class.getClassLoader(), CLS_PARAMS);
        if (p == null) return;
        Field[] fs = p.getDeclaredFields();
        for (int i = 0; i < fs.length; i++) {
            try {
                if (!java.lang.reflect.Modifier.isStatic(fs[i].getModifiers())) continue;
                fs[i].setAccessible(true);
                Object v = fs[i].get(null);
                if (v != null) Ctl.addRoot(v, "PAINT_PARAMS." + fs[i].getName());
            } catch (Throwable ignored) {
            }
        }
    }

    // ---------------- Manager 单例根 ----------------

    private static void rootManagers(ClassLoader cl) {
        for (int i = 0; i < MANAGERS.length; i++) {
            String name = MANAGERS[i][0];
            String label = MANAGERS[i][1];
            Class<?> c = load(cl, name);
            if (c == null) {
                Ctl.log("manager 未加载: " + label);
                continue;
            }
            try {
                Method[] ms = c.getDeclaredMethods();
                for (int k = 0; k < ms.length; k++) {
                    Method m = ms[k];
                    if (!Modifier.isStatic(m.getModifiers())) continue;
                    if (m.getParameterTypes().length != 0) continue;
                    if (!c.isAssignableFrom(m.getReturnType())) continue;
                    m.setAccessible(true);
                    Object inst = m.invoke(null);
                    if (inst != null) Ctl.addRoot(inst, label);
                }
            } catch (Throwable t) {
                Ctl.log(label + " 单例取失败: " + t);
            }
            try {
                Field[] fs = c.getDeclaredFields();
                for (int k = 0; k < fs.length; k++) {
                    Field f = fs[k];
                    if (!Modifier.isStatic(f.getModifiers())) continue;
                    f.setAccessible(true);
                    Object v = f.get(null);
                    if (v != null && isOur(v)) Ctl.addRoot(v, label + "." + f.getName());
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static boolean isOur(Object v) {
        try {
            return v.getClass().getName().startsWith("net.huanci.");
        } catch (Throwable t) {
            return false;
        }
    }

    // ---------------- 诊断 ----------------

    public static String diagnose() {
        StringBuilder sb = new StringBuilder();
        sb.append("onDraw=").append(Ctl.onDrawHits)
                .append("  drawHits=").append(Ctl.drawHits)
                .append("  setColorHits=").append(Ctl.setColorHits)
                .append("  override=").append(Ctl.drawOverride ? Ctl.hex6(Ctl.overrideColor) : "off")
                .append('\n');
        List<Object[]> roots = Ctl.roots();
        sb.append("roots=").append(roots.size()).append('\n');
        for (int i = 0; i < roots.size(); i++) {
            Object[] row = roots.get(i);
            sb.append("  - ").append(row[1]).append(" : ")
                    .append(((Object) row[0]).getClass().getName()).append('\n');
        }
        Class<?> pv = load(lastCl, CLS_PV);
        if (pv != null) {
            sb.append("PaintView 字段：\n");
            Class<?> k = pv;
            int d = 0;
            while (k != null && d < 3) {
                Field[] fs = k.getDeclaredFields();
                for (int j = 0; j < fs.length; j++) {
                    sb.append("    ").append(k.getSimpleName()).append('.').append(fs[j].getName())
                            .append(" : ").append(fs[j].getType().getName()).append('\n');
                }
                k = k.getSuperclass();
                d++;
            }
        }
        if (Ctl.drawHits == 0 && Ctl.setColorHits == 0) {
            sb.append("提示：Java 绘制层零命中，笔画很可能走 native Skia，只能靠状态层写字段。\n");
        } else if (Ctl.drawHits == 0) {
            sb.append("提示：onDraw 没进 Canvas 钩子，绘制面可能是 SurfaceView/TextureView。\n");
        }
        return sb.toString();
    }

    // ---------------- HSV 色条实例 ----------------

    private void hookHsv(ClassLoader cl) {
        Class<?> hsv = load(cl, CLS_HSV);
        if (hsv == null) return;
        try {
            XposedHelpers.findAndHookMethod(hsv, "drawName",
                    new Object[]{Canvas.class, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            long now = System.currentTimeMillis();
                            if (now - lastHsv < 3000L) return;
                            lastHsv = now;
                            Ctl.addRoot(param.thisObject, "HSVSeekbarView");
                        }
                    }});
            Ctl.log("hook HSVSeekbarView.drawName ok");
        } catch (Throwable t) {
            Ctl.log("drawName hook 失败: " + t);
        }
    }

    // ---------------- 绘制层：读 / 写 ----------------

    private void hookCanvas(final ClassLoader cl) {
        final Class<?> pv = load(cl, CLS_PV);
        if (pv == null) {
            Ctl.log("PaintView 类不存在，跳过绘制层");
            return;
        }
        Class<?> decl = pv;
        int d = 0;
        while (decl != null && d < 6) {
            boolean has = false;
            try {
                decl.getDeclaredMethod("onDraw", Canvas.class);
                has = true;
            } catch (Throwable ignored) {
            }
            if (has) break;
            decl = decl.getSuperclass();
            d++;
        }
        if (decl != null && decl != Object.class) {
            try {
                XposedHelpers.findAndHookMethod(decl, "onDraw", Canvas.class, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (pv.isInstance(param.thisObject)) {
                            IN_PAINTVIEW.set(Boolean.TRUE);
                            Ctl.onDrawHits++;
                        }
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        IN_PAINTVIEW.remove();
                    }
                });
                Ctl.log("hook " + decl.getName() + ".onDraw 标记 ok");
            } catch (Throwable t) {
                Ctl.log("onDraw hook 失败: " + t);
            }
        } else {
            Ctl.log("找不到 onDraw(Canvas)，绘制层走不了");
        }

        try {
            XposedHelpers.findAndHookMethod(Canvas.class, "drawPath",
                    Path.class, Paint.class, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam p) {
                            onPaint((Paint) p.args[1], "drawPath", p);
                        }
                    });
            Ctl.log("hook Canvas.drawPath ok");
        } catch (Throwable t) {
            Ctl.log("drawPath hook 失败: " + t);
        }
        try {
            XposedHelpers.findAndHookMethod(Canvas.class, "drawLines",
                    float[].class, int.class, int.class, Paint.class, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam p) {
                            onPaint((Paint) p.args[3], "drawLines", p);
                        }
                    });
        } catch (Throwable ignored) {
        }
        try {
            XposedHelpers.findAndHookMethod(Canvas.class, "drawLine",
                    float.class, float.class, float.class, float.class, Paint.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam p) {
                            onPaint((Paint) p.args[4], "drawLine", p);
                        }
                    });
        } catch (Throwable ignored) {
        }
    }

    private static void onPaint(Paint paint, String via, XC_MethodHook.MethodHookParam p) {
        if (paint == null || IN_PAINTVIEW.get() == null) return;
        Ctl.drawHits++;
        try {
            if (Ctl.drawOverride && Ctl.overrideColor != 0) {
                paint.setColor(Ctl.overrideColor);
            }
            if (!Ctl.traceDraw) return;
            long now = System.currentTimeMillis();
            if (now - lastDrawLog < 600L) return;
            lastDrawLog = now;
            String key = via + "|" + Ctl.hex(paint.getColor());
            if (DRAW_CALLERS.size() < 40 && !DRAW_CALLERS.contains(key)) {
                DRAW_CALLERS.add(key);
                Ctl.log("DRAW " + via + " color=" + Ctl.hex(paint.getColor())
                        + " w=" + paint.getStrokeWidth()
                        + " alpha=" + paint.getAlpha()
                        + " style=" + paint.getStyle()
                        + " shader=" + (paint.getShader() != null)
                        + " mode=" + paint.getXfermode());
            }
        } catch (Throwable ignored) {
        }
    }

    // ---------------- Paint.setColor 调用来源追踪 ----------------

    private void hookPaintSetter() {
        try {
            XposedHelpers.findAndHookMethod(Paint.class, "setColor", int.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    Ctl.setColorHits++;
                    if (!Ctl.tracePaint) return;
                    long now = System.currentTimeMillis();
                    if (now - lastPaintTrace < 250L) return;
                    lastPaintTrace = now;
                    try {
                        StackTraceElement[] st = new Throwable().getStackTrace();
                        for (int i = 1; i < st.length && i < 24; i++) {
                            String cn = st[i].getClassName();
                            if (!cn.startsWith("net.huanci.")) continue;
                            String key = cn + "#" + st[i].getMethodName();
                            if (PAINT_CALLERS.size() < 60 && !PAINT_CALLERS.contains(key)) {
                                PAINT_CALLERS.add(key);
                                Ctl.log("SETCOLOR " + key + " -> "
                                        + Ctl.hex(((Integer) p.args[0]).intValue()));
                            }
                            break;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
            Ctl.log("hook Paint.setColor ok");
        } catch (Throwable t) {
            Ctl.log("Paint.setColor hook 失败: " + t);
        }
    }

    // ---------------- Brush 实例 ----------------

    private void hookBrush(ClassLoader cl) {
        Class<?> b = load(cl, CLS_BRUSH);
        if (b == null) {
            Ctl.log("Brush 类未加载");
            return;
        }
        try {
            XposedBridge.hookAllConstructors(b, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Ctl.addRoot(param.thisObject, "Brush");
                }
            });
            Ctl.log("hook Brush 构造 ok");
        } catch (Throwable t) {
            Ctl.log("Brush hook 失败: " + t);
        }
    }

    // ---------------- 工具 ----------------

    private static Class<?> load(ClassLoader cl, String name) {
        try {
            return cl != null ? cl.loadClass(name) : Class.forName(name);
        } catch (Throwable t) {
            try {
                return Class.forName(name);
            } catch (Throwable t2) {
                return null;
            }
        }
    }
}
