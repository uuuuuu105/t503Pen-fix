package com.penfix;

/** UI 编辑器可绑定的运行时数据。模拟运行时用这里的示例值。 */
public final class DesignBindings {

    public static final String[] KEYS = {
            "", "battery", "time", "music_title", "music_artist", "music_progress",
            "pen_state", "kb_state", "device", "event", "module", "window_state", "threshold"
    };

    public static final String[] LABELS = {
            "不绑定", "电量", "时间", "歌曲名", "歌手", "播放进度",
            "抬笔状态", "映射状态", "输入设备", "最近事件", "模块状态", "悬浮窗状态", "抬笔阈值"
    };

    private DesignBindings() {
    }

    public static boolean has(String key) {
        return key != null && key.length() > 0;
    }

    public static String label(String key) {
        for (int i = 0; i < KEYS.length; i++) {
            if (KEYS[i].equals(key)) return LABELS[i];
        }
        return "不绑定";
    }

    public static String text(String key) {
        if (key == null) return "";
        switch (key) {
            case "battery": return "电量 86%";
            case "time": return "14:32";
            case "music_title": return "夜航星";
            case "music_artist": return "不才";
            case "pen_state": return "抬笔 已开启";
            case "kb_state": return "映射 已关闭";
            case "device": return "/dev/input/event17";
            case "event": return "已完成校准";
            case "module": return "音乐 v13 已连接";
            case "window_state": return "悬浮窗 已吸顶";
            case "threshold": return "0.2 s";
            default: return "";
        }
    }

    public static float progress(String key) {
        if ("music_progress".equals(key)) return 0.42f;
        return 0.5f;
    }
}
