package com.penfix.hsjcolor;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 对象图扫描 + 字段差分。
 *
 *   scan()      猜：按名字/位置给候选打分（v2.0 的老套路）
 *   snapshot()  快照：把能读的标量字段全记一遍
 *   diff()      差分：再扫一遍，只报值变了的 —— 你改一次颜色，谁在动自己就露出来了
 *   lock()      锁定：把差分里"变过且像颜色"的 类#字段 记下来
 *   applyColor()写入：优先写锁定的目标，没锁定才退回打分猜
 *
 * 字段值的表示全部转成字符串，float 用原始位（避免 %.6f 抹掉末位）。
 */
public final class Probe {

    public static final int KIND_INT = 0;
    public static final int KIND_HEX = 1;
    public static final int KIND_FLOAT = 2;

    private static final String[] ACTIVE_HOLDERS = {
            "PaintView", "PAINT_PARAMS", "ColorSpaceManager", "BrushPkgManager",
            "HistoryBrushManager", "PaintActivity"
    };

    private static final int MAX_SNAPSHOT = 30000;

    /** 基线快照：path -> 值字符串 */
    private static HashMap<String, String> base = null;
    /** 上一次差分结果 */
    private static List<Entry> lastDiff = new ArrayList<Entry>();
    /** 锁定的目标：类名#字段名 */
    private static final Set<String> LOCK = new LinkedHashSet<String>();

    public static final class Cand {
        public Object obj; public Field field; public String path; public String holder;
        public int depth; public boolean active; public int kind; public int score; public Object value;

        public String describe() {
            return path + " = " + fmt(kind, value)
                    + "  holder=" + holder + " depth=" + depth
                    + "  [" + obj.getClass().getName() + "#" + field.getName() + "]";
        }
    }

    public static final class Entry {
        public String path, holder, cls, fname, oldV, newV;
        public Object owner; public Field f; public int kind; public int score; public Object newValue;

        public String describe() {
            String s = path + " : " + oldV + " -> " + newV
                    + "   " + holder + " depth? [" + cls + "#" + fname + "]";
            return s;
        }
    }

    // ---------------------------------------------------------------- 遍历

    interface Visitor {
        void onField(Object owner, Field f, String path, String holder, int depth, Object value);
    }

    private static void walk(Visitor v, int maxDepth, boolean verbose) {
        List<Object[]> roots = Ctl.roots();
        if (roots.isEmpty()) {
            Ctl.log("walk: 没有根对象（还没进画布？）");
            return;
        }
        Map<Object, Boolean> seen = new IdentityHashMap<Object, Boolean>();
        List<Object> objs = new ArrayList<Object>();
        List<String> paths = new ArrayList<String>();
        List<Integer> depths = new ArrayList<Integer>();
        List<String> holders = new ArrayList<String>();

        for (int i = 0; i < roots.size(); i++) {
            Object r = roots.get(i)[0];
            if (r == null || seen.containsKey(r)) continue;
            seen.put(r, Boolean.TRUE);
            objs.add(r);
            paths.add((String) roots.get(i)[1]);
            depths.add(Integer.valueOf(0));
            holders.add((String) roots.get(i)[1]);
        }

        int head = 0, guard = 0;
        while (head < objs.size() && guard++ < 6000) {
            Object o = objs.get(head);
            String path = paths.get(head);
            int depth = depths.get(head).intValue();
            String holder = holders.get(head);
            head++;
            if (o == null) continue;

            Class<?> c = o.getClass();
            int level = 0;
            while (c != null && level < 4) {
                Field[] fs;
                try { fs = c.getDeclaredFields(); } catch (Throwable t) { fs = new Field[0]; }
                for (int i = 0; i < fs.length; i++) {
                    Field f = fs[i];
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    Class<?> t = f.getType();
                    Object val;
                    try {
                        f.setAccessible(true);
                        val = f.get(o);
                    } catch (Throwable t1) {
                        continue;
                    }
                    if (val == null) continue;
                    String fp = path + "." + f.getName();
                    v.onField(o, f, fp, holder, depth, val);

                    // 下降
                    if (t.isArray()) {
                        if (depth < maxDepth && !t.getComponentType().isPrimitive()
                                && Array.getLength(val) <= 48) {
                            for (int k = 0; k < Array.getLength(val); k++) {
                                Object e = Array.get(val, k);
                                if (e == null) continue;
                                if (!isOur(e.getClass().getName())) continue;
                                if (seen.containsKey(e)) continue;
                                seen.put(e, Boolean.TRUE);
                                objs.add(e);
                                paths.add(fp + "[" + k + "]");
                                depths.add(Integer.valueOf(depth + 1));
                                holders.add(holder);
                            }
                        }
                    } else if (isOur(t.getName())) {
                        if (verbose) Ctl.log("  walk " + fp + " : " + t.getName());
                        if (depth < maxDepth && !seen.containsKey(val)) {
                            seen.put(val, Boolean.TRUE);
                            objs.add(val);
                            paths.add(fp);
                            depths.add(Integer.valueOf(depth + 1));
                            holders.add(holder);
                        }
                    }
                }
                c = c.getSuperclass();
                level++;
            }
        }
    }

    // ---------------------------------------------------------------- 候选（老逻辑）

    public static List<Cand> scan(final boolean verbose) {
        final List<Cand> out = new ArrayList<Cand>();
        walk(new Visitor() {
            public void onField(Object owner, Field f, String path, String holder, int depth, Object v) {
                String tn = f.getType().getName();
                if ("int".equals(tn)) {
                    int iv = ((Integer) v).intValue();
                    if ((iv >>> 24) == 0xFF && iv != 0xFFFFFFFF) {
                        out.add(cand(owner, f, path, holder, depth, KIND_INT,
                                score(path, f.getName(), holder, depth), v));
                    }
                } else if ("java.lang.String".equals(tn)) {
                    if (isHex((String) v)) {
                        out.add(cand(owner, f, path, holder, depth, KIND_HEX,
                                score(path, f.getName(), holder, depth), v));
                    }
                } else if (f.getType().isArray()) {
                    Class<?> comp = f.getType().getComponentType();
                    if ("float".equals(comp.getName())) {
                        int len = Array.getLength(v);
                        if (len == 3 || len == 4) {
                            boolean ok = true;
                            for (int i = 0; i < len; i++) {
                                float x = Array.getFloat(v, i);
                                if (x < 0f || x > 1f) { ok = false; break; }
                            }
                            if (ok) {
                                out.add(cand(owner, f, path, holder, depth, KIND_FLOAT,
                                        score(path, f.getName(), holder, depth) - 2, v));
                            }
                        }
                    }
                }
            }
        }, 3, verbose);
        Collections.sort(out, new Comparator<Cand>() {
            public int compare(Cand a, Cand b) { return b.score - a.score; }
        });
        return out;
    }

    private static Cand cand(Object owner, Field f, String path, String holder, int depth,
                             int kind, int score, Object v) {
        Cand c = new Cand();
        c.obj = owner; c.field = f; c.path = path; c.holder = holder; c.depth = depth;
        c.active = isActiveHolder(holder) && depth <= 1;
        c.kind = kind; c.score = score; c.value = v;
        return c;
    }

    // ---------------------------------------------------------------- 快照 / 差分

    /** 拍基线。返回记录的字段数。 */
    public static int snapshot() {
        final HashMap<String, String> snap = new HashMap<String, String>();
        walk(new Visitor() {
            public void onField(Object owner, Field f, String path, String holder, int depth, Object v) {
                if (snap.size() >= MAX_SNAPSHOT) return;
                String s = repr(f.getType(), v);
                if (s != null) snap.put(path, s);
            }
        }, 3, false);
        base = snap;
        lastDiff = new ArrayList<Entry>();
        Ctl.log("SNAP 基线 " + snap.size() + " 个字段 -> 现在去 App 里改一次颜色");
        return snap.size();
    }

    /** 和基线比，返回变了的字段（按像颜色的程度排序）。 */
    public static List<Entry> diff() {
        final List<Entry> out = new ArrayList<Entry>();
        if (base == null) {
            Ctl.log("DIFF 还没有基线，先 snap");
            return out;
        }
        walk(new Visitor() {
            public void onField(Object owner, Field f, final String path, final String holder,
                                final int depth, Object v) {
                String now = repr(f.getType(), v);
                if (now == null) return;
                String old = base.get(path);
                if (old == null || old.equals(now)) return;
                Entry e = new Entry();
                e.path = path; e.holder = holder; e.cls = owner.getClass().getName();
                e.fname = f.getName(); e.owner = owner; e.f = f;
                e.oldV = old; e.newV = now; e.newValue = v;
                e.kind = kindOf(f.getType(), v);
                e.score = score(path, f.getName(), holder, depth);
                if (e.kind >= 0) e.score += 25;   // 变了 + 像颜色
                out.add(e);
            }
        }, 3, false);
        Collections.sort(out, new Comparator<Entry>() {
            public int compare(Entry a, Entry b) { return b.score - a.score; }
        });
        lastDiff = out;
        return out;
    }

    public static String reportDiff() {
        List<Entry> d = diff();
        if (d.isEmpty()) return "没有字段变化（基线之后 App 里改过颜色吗？）";
        StringBuilder sb = new StringBuilder();
        sb.append("变化 ").append(d.size()).append(" 个：\n");
        int n = Math.min(20, d.size());
        for (int i = 0; i < n; i++) {
            Entry e = d.get(i);
            sb.append("  ").append(i).append(". ")
                    .append(e.path).append(" : ").append(e.oldV).append(" -> ").append(e.newV)
                    .append(e.kind >= 0 ? "  <-- 像颜色" : "")
                    .append("  [").append(e.cls).append('#').append(e.fname).append("]\n");
        }
        if (d.size() > n) sb.append("  ...\n");
        Ctl.log(sb.toString());
        return sb.toString();
    }

    /** 把变化里像颜色的字段锁成写入目标；返回锁定数量。 */
    public static int lock() {
        if (lastDiff.isEmpty()) diff();
        LOCK.clear();
        for (int i = 0; i < lastDiff.size(); i++) {
            Entry e = lastDiff.get(i);
            if (e.kind < 0) continue;
            LOCK.add(e.cls + "#" + e.fname);
        }
        Ctl.log("LOCK " + LOCK.size() + " 个目标: " + LOCK);
        return LOCK.size();
    }

    public static int unlock() {
        int n = LOCK.size();
        LOCK.clear();
        return n;
    }

    public static String lockInfo() {
        return LOCK.isEmpty() ? "未锁定（按打分猜）" : LOCK.toString();
    }

    /** 写颜色：有锁写锁，没锁按打分。返回写入条数。 */
    public static int applyColor(final int color, boolean activeOnly) {
        final int[] hit = new int[]{0};
        final boolean useLock = !LOCK.isEmpty();
        walk(new Visitor() {
            public void onField(Object owner, Field f, String path, String holder, int depth, Object v) {
                int kind = kindOf(f.getType(), v);
                if (kind < 0) return;
                String key = owner.getClass().getName() + "#" + f.getName();
                if (useLock) {
                    if (!LOCK.contains(key)) return;
                } else {
                    if (!activeOnly) { /* 全量 */ }
                    int sc = score(path, f.getName(), holder, depth);
                    if (sc < 15) return;
                    if (activeOnly && !(isActiveHolder(holder) && depth <= 1)) return;
                }
                try {
                    f.setAccessible(true);
                    if (kind == KIND_INT) {
                        f.setInt(owner, color);
                        int now = f.getInt(owner);
                        hit[0]++;
                        Ctl.log("SET " + path + " -> " + Ctl.hex6(color)
                                + "  回读=" + Ctl.hex(now) + (now == color ? "" : "  !! 不一致"));
                    } else if (kind == KIND_HEX) {
                        f.set(owner, Ctl.hex6(color));
                        hit[0]++;
                        Ctl.log("SET " + path + " -> " + Ctl.hex6(color));
                    }
                } catch (Throwable t) {
                    Ctl.log("SET fail " + path + " : " + t);
                }
            }
        }, 3, false);
        return hit[0];
    }

    // ---------------------------------------------------------------- 值表示

    private static String repr(Class<?> t, Object v) {
        String tn = t.getName();
        try {
            if ("int".equals(tn)) return "i:" + ((Integer) v).intValue();
            if ("float".equals(tn)) return "f:" + Float.floatToRawIntBits(((Float) v).floatValue());
            if ("long".equals(tn)) return "l:" + ((Long) v).longValue();
            if ("boolean".equals(tn)) return "b:" + ((Boolean) v).booleanValue();
            if ("short".equals(tn)) return "s:" + ((Short) v).shortValue();
            if ("byte".equals(tn)) return "y:" + ((Byte) v).byteValue();
            if ("double".equals(tn)) return "d:" + Double.doubleToRawLongBits(((Double) v).doubleValue());
            if ("java.lang.String".equals(tn)) return "S:" + v;
            if (t.isArray()) {
                Class<?> comp = t.getComponentType();
                if (comp.isPrimitive()) {
                    String cn = comp.getName();
                    if (!("float".equals(cn) || "int".equals(cn) || "byte".equals(cn))) return null;
                    int len = Array.getLength(v);
                    if (len > 64) return null;
                    StringBuilder sb = new StringBuilder("A:");
                    for (int i = 0; i < len; i++) {
                        if ("float".equals(cn)) sb.append(Float.floatToRawIntBits(Array.getFloat(v, i)));
                        else if ("int".equals(cn)) sb.append(Array.getInt(v, i));
                        else sb.append(Array.getByte(v, i));
                        sb.append(',');
                    }
                    return sb.toString();
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** -1 表示不像颜色。 */
    private static int kindOf(Class<?> t, Object v) {
        String tn = t.getName();
        if ("int".equals(tn)) {
            int iv = ((Integer) v).intValue();
            return ((iv >>> 24) == 0xFF && iv != 0xFFFFFFFF) ? KIND_INT : -1;
        }
        if ("java.lang.String".equals(tn)) {
            return isHex((String) v) ? KIND_HEX : -1;
        }
        if (t.isArray() && "float".equals(t.getComponentType().getName())) {
            int len = Array.getLength(v);
            if (len != 3 && len != 4) return -1;
            for (int i = 0; i < len; i++) {
                float x = Array.getFloat(v, i);
                if (x < 0f || x > 1f) return -1;
            }
            return KIND_FLOAT;
        }
        return -1;
    }

    private static String fmt(int kind, Object v) {
        if (kind == KIND_INT) return Ctl.hex(((Integer) v).intValue());
        if (kind == KIND_FLOAT) {
            float[] f = (float[]) v;
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < f.length; i++) {
                sb.append(String.format("%.3f", f[i]));
                if (i < f.length - 1) sb.append(", ");
            }
            return sb.append(']').toString();
        }
        return String.valueOf(v);
    }

    // ---------------------------------------------------------------- 打分

    private static boolean isActiveHolder(String holder) {
        if (holder == null) return false;
        String h = holder.toLowerCase();
        for (int i = 0; i < ACTIVE_HOLDERS.length; i++) {
            if (h.indexOf(ACTIVE_HOLDERS[i].toLowerCase()) >= 0) return true;
        }
        return false;
    }

    private static int score(String path, String field, String holder, int depth) {
        int s = 10;
        String p = path.toLowerCase();
        if (p.indexOf("brush") >= 0) s += 30;
        if (p.indexOf("paint") >= 0) s += 12;
        if (p.indexOf("param") >= 0) s += 8;
        if (p.indexOf("colorspace") >= 0) s += 20;
        String n = field.toLowerCase();
        if (n.indexOf("color") >= 0 || n.indexOf("colour") >= 0) s += 25;
        if (n.indexOf("brush") >= 0) s += 15;
        if (n.indexOf("argb") >= 0 || n.indexOf("rgb") >= 0) s += 20;
        if (n.indexOf("hsv") >= 0) s += 10;
        if (n.indexOf("bg") >= 0 || n.indexOf("background") >= 0) s -= 12;
        if (isActiveHolder(holder)) {
            if (depth <= 1) s += 35; else s -= 5;
        } else if (depth >= 2) {
            s -= 15;
        }
        return s;
    }

    private static boolean isHex(String s) {
        if (s.length() != 7 && s.length() != 9) return false;
        if (s.charAt(0) != '#') return false;
        for (int i = 1; i < s.length(); i++) {
            char ch = s.charAt(i);
            boolean h = (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f') || (ch >= 'A' && ch <= 'F');
            if (!h) return false;
        }
        return true;
    }

    private static boolean isOur(String name) {
        return name.startsWith("net.huanci.");
    }

    /** 候选列表文本。 */
    public static String report(boolean verbose, boolean activeOnly) {
        List<Cand> list = scan(verbose);
        if (list.isEmpty()) return "没有候选";
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        sb.append("候选 ").append(list.size()).append(" 个：\n");
        for (int i = 0; i < list.size() && shown < 12; i++) {
            Cand c = list.get(i);
            if (activeOnly && !c.active) continue;
            shown++;
            sb.append("  ").append(c.active ? "* " : "  ").append(c.describe()).append('\n');
        }
        if (activeOnly && shown == 0) sb.append("  （活跃根附近没找到，先看全量 dump）\n");
        Ctl.log(sb.toString());
        return sb.toString();
    }
}
