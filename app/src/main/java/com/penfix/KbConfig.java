package com.penfix;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/** keyboardfix 的配置读写：槽位 → fixkey 映射表，设备列表，悬浮窗显示开关。 */
public final class KbConfig {

    public static final String PREF_SLOTS = "kb_slots";
    public static final String PREF_DEVICES = "kb_devices";
    public static final String PREF_DEVICE_OLD = "kb_device";
    public static final String PREF_WANT = "kb_want_run";     // 期望常驻（用于重连后自动恢复）
    public static final String PREF_SHOW_BALL = "kb_show_ball";
    public static final String PREF_GRAB_POWER = "kb_grab_power";  // 是否连含电源键的设备也独占

    private KbConfig() {
    }

    public static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FloatingService.PREFS, Context.MODE_PRIVATE);
    }

    public static List<String> devices(Context c) {
        List<String> out = new ArrayList<String>();
        String raw = sp(c).getString(PREF_DEVICES, null);
        if (raw == null) raw = sp(c).getString(PREF_DEVICE_OLD, "/dev/input/event16");
        for (String s : raw.split("[,，\\s]+")) {
            s = s.trim();
            if (s.length() == 0) continue;
            if (!out.contains(s)) out.add(s);
        }
        return out;
    }

    public static boolean wantRun(Context c) {
        return sp(c).getBoolean(PREF_WANT, false);
    }

    public static void setWantRun(Context c, boolean v) {
        sp(c).edit().putBoolean(PREF_WANT, v).apply();
    }

    public static boolean showInBall(Context c) {
        return sp(c).getBoolean(PREF_SHOW_BALL, false);
    }

    /**
     * 是否连「带电源键的设备」也强行独占。
     * 默认 false：这类设备走旁路（不独占），电源短按/长按都保持系统原生行为。
     */
    public static boolean grabPower(Context c) {
        return sp(c).getBoolean(PREF_GRAB_POWER, false);
    }

    public static void setGrabPower(Context c, boolean v) {
        sp(c).edit().putBoolean(PREF_GRAB_POWER, v).apply();
    }

    public static final class MapResult {
        public final String map;
        public final String error;
        public final int pairs;
        public final int maxTargets;

        MapResult(String map, String error, int pairs, int maxTargets) {
            this.map = map;
            this.error = error;
            this.pairs = pairs;
            this.maxTargets = maxTargets;
        }
    }

    /** 把槽位配置编译成 fixkey 映射表，校验失败时 error 非空 */
    public static MapResult buildMap(Context c) {
        String saved = sp(c).getString(PREF_SLOTS, null);
        if (saved == null) return new MapResult(null, "还没有配置槽位", 0, 0);

        StringBuilder map = new StringBuilder();
        map.append("# 由 keyboardfix 生成：源键码 目标键码 [目标键码2 ...]\n");
        int pairs = 0;
        int maxTargets = 0;
        String[] parts = saved.split("\\|", -1);
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i];
            if (p.length() == 0) continue;
            int idx = p.indexOf(':');
            String a = idx >= 0 ? p.substring(0, idx).trim() : "";
            String b = idx >= 0 ? p.substring(idx + 1).trim() : "";
            if (a.length() == 0 && b.length() == 0) continue;
            if (a.length() == 0 || b.length() == 0) {
                return new MapResult(null, "第 " + (i + 1) + " 个槽位只填了一半", 0, 0);
            }
            int src;
            try {
                src = Integer.parseInt(a);
            } catch (Exception e) {
                return new MapResult(null, "第 " + (i + 1) + " 个槽位源键码不是数字", 0, 0);
            }
            if (src <= 0 || src > 0x2ff) {
                return new MapResult(null, "源键码应在 1 ~ 767：" + src, 0, 0);
            }
            List<Integer> dsts = new ArrayList<Integer>();
            for (String t : b.split("[,，\\s]+")) {
                if (t.length() == 0) continue;
                int d;
                try {
                    d = Integer.parseInt(t);
                } catch (Exception e) {
                    return new MapResult(null, "第 " + (i + 1) + " 个槽位目标含非法内容：" + t, 0, 0);
                }
                if (d <= 0 || d > 0x2ff) {
                    return new MapResult(null, "目标键码应在 1 ~ 767：" + d, 0, 0);
                }
                if (!dsts.contains(d)) dsts.add(d);
            }
            if (dsts.isEmpty()) {
                return new MapResult(null, "第 " + (i + 1) + " 个槽位没有有效目标", 0, 0);
            }
            if (dsts.size() > 8) {
                return new MapResult(null, "第 " + (i + 1) + " 个槽位目标超过 8 个", 0, 0);
            }
            map.append(src);
            for (int d : dsts) map.append(' ').append(d);
            map.append('\n');
            pairs++;
            if (dsts.size() > maxTargets) maxTargets = dsts.size();
        }
        if (pairs == 0) return new MapResult(null, "至少配一条映射", 0, 0);
        return new MapResult(map.toString(), null, pairs, maxTargets);
    }
}
