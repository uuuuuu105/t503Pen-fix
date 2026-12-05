package com.penfix;

import android.content.Context;
import android.graphics.Color;

import java.util.ArrayList;
import java.util.List;

/** 编辑器内置模板与单个控件预设。颜色按当前主题取，切主题后重套模板即可换色。 */
public final class DesignTemplates {

    public static final String[] NAMES = {
            "悬浮窗 · 播放器", "悬浮窗 · 状态", "弹窗 · 确认", "模块列表行", "设置面板",
            "悬浮窗 · 完整运行态"};

    private DesignTemplates() {
    }

    public static List<DesignNode> byIndex(Context c, int i) {
        switch (i) {
            case 0: return player(c);
            case 1: return status(c);
            case 2: return dialog(c);
            case 3: return listRow(c);
            case 4: return settings(c);
            case 5: return floatingWindow(c);
            default: return settings(c);
        }
    }

    public static int[] sizeOf(int i) {
        switch (i) {
            case 0: return new int[]{320, 176};
            case 1: return new int[]{300, 172};
            case 2: return new int[]{300, 188};
            case 3: return new int[]{320, 96};
            case 4: return new int[]{320, 248};
            case 5: return new int[]{240, 188};
            default: return new int[]{320, 248};
        }
    }

    private static int card(Context c) {
        return Theme.dark(c) ? 0xFF12171F : 0xFFFFFFFF;
    }

    private static int track(Context c) {
        return Theme.dark(c) ? 0xFF2A323C : 0xFFE3E8EF;
    }

    private static int border(Context c) {
        return Theme.dark(c) ? 0xFF2C3540 : 0xFFDCE3EC;
    }

    private static DesignNode n(int type, float x, float y, float w, float h) {
        return new DesignNode(type, x, y, w, h);
    }

    private static DesignNode bg(Context c, int w, int h) {
        DesignNode n = n(DesignNode.RECT, 0, 0, w, h);
        n.fill = card(c);
        n.radius = 18;
        n.stroke = 1;
        n.color = border(c);
        return n;
    }

    private static DesignNode text(Context c, String s, float x, float y, float w, float h, float size) {
        DesignNode n = n(DesignNode.TEXT, x, y, w, h);
        n.text = s;
        n.textSize = size;
        n.color = Theme.text(c);
        return n;
    }

    private static DesignNode sub(Context c, String s, float x, float y, float w, float h, float size) {
        DesignNode n = text(c, s, x, y, w, h, size);
        n.color = Theme.sub(c);
        return n;
    }

    private static DesignNode button(Context c, String s, float x, float y, float w, float h, boolean primary) {
        DesignNode n = n(DesignNode.BUTTON, x, y, w, h);
        n.text = s;
        n.textSize = 12;
        n.radius = Math.min(14, h / 2f);
        if (primary) {
            n.fill = Theme.accent(c);
            n.color = Theme.contrast(n.fill);
        } else {
            n.fill = 0;
            n.stroke = 1;
            n.color = Theme.text2(c);
        }
        return n;
    }

    private static DesignNode toggle(Context c, float x, float y, boolean on) {
        DesignNode n = n(DesignNode.TOGGLE, x, y, 42, 24);
        n.on = on;
        n.fill = on ? Theme.accent(c) : track(c);
        n.color = 0xFFFFFFFF;
        return n;
    }

    private static DesignNode line(Context c, float x, float y, float w) {
        DesignNode n = n(DesignNode.LINE, x, y, w, 1);
        n.color = border(c);
        return n;
    }

    // ---------------- 悬浮窗 · 播放器 ----------------

    private static List<DesignNode> player(Context c) {
        List<DesignNode> l = new ArrayList<>();
        int w = 320, h = 176;
        l.add(bg(c, w, h));

        l.add(sub(c, "正在播放", 14, 12, 140, 16, 11));
        DesignNode close = text(c, "✕", 288, 8, 20, 20, 14);
        close.align = 1;
        close.color = Theme.sub(c);
        l.add(close);

        DesignNode cover = n(DesignNode.IMAGE, 14, 38, 64, 64);
        cover.radius = 12;
        cover.fill = track(c);
        l.add(cover);

        DesignNode title = text(c, "夜航星", 90, 40, 205, 22, 15);
        title.bold = true;
        l.add(title);
        l.add(sub(c, "不才 · 网易云音乐", 90, 63, 205, 16, 10.5f));

        DesignNode bar = n(DesignNode.PROGRESS, 90, 88, 210, 4);
        bar.fill = track(c);
        bar.color = Theme.accent(c);
        bar.progress = 0.36f;
        bar.radius = 2;
        l.add(bar);

        l.add(sub(c, "1:12", 90, 96, 40, 12, 9));
        DesignNode dur = sub(c, "3:28", 260, 96, 40, 12, 9);
        dur.align = 2;
        l.add(dur);

        DesignNode prev = text(c, "⏮", 102, 120, 30, 30, 17);
        prev.align = 1;
        prev.color = Theme.text(c);
        l.add(prev);

        DesignNode play = button(c, "▶", 143, 115, 46, 46, true);
        play.radius = 23;
        play.textSize = 15;
        l.add(play);

        DesignNode next = text(c, "⏭", 203, 120, 30, 30, 17);
        next.align = 1;
        next.color = Theme.text(c);
        l.add(next);

        DesignNode chip = n(DesignNode.CHIP, 252, 124, 52, 22);
        chip.text = "无损";
        chip.textSize = 9;
        chip.fill = (Theme.accent(c) & 0x00FFFFFF) | 0x26000000;
        chip.color = Theme.accent(c);
        chip.radius = 11;
        l.add(chip);
        return l;
    }

    // ---------------- 悬浮窗 · 状态 ----------------

    private static List<DesignNode> status(Context c) {
        List<DesignNode> l = new ArrayList<>();
        l.add(bg(c, 300, 172));

        DesignNode brand = text(c, "PENFIX", 14, 13, 100, 18, 13);
        brand.bold = true;
        brand.color = Theme.accent(c);
        l.add(brand);

        DesignNode chip = n(DesignNode.CHIP, 228, 12, 58, 20);
        chip.text = "已连接";
        chip.textSize = 9;
        chip.fill = 0xFF22C55E;
        chip.color = 0xFFFFFFFF;
        chip.radius = 10;
        l.add(chip);

        l.add(sub(c, "抬笔阈值", 14, 48, 100, 16, 11));
        DesignNode v1 = text(c, "0.2 s", 180, 48, 106, 16, 12);
        v1.align = 2;
        v1.bold = true;
        l.add(v1);
        l.add(line(c, 14, 72, 272));

        l.add(sub(c, "输入设备", 14, 81, 100, 16, 11));
        DesignNode v2 = text(c, "event17", 180, 81, 106, 16, 11);
        v2.align = 2;
        v2.color = Theme.text2(c);
        l.add(v2);
        l.add(line(c, 14, 105, 272));

        l.add(sub(c, "按键映射", 14, 114, 100, 16, 11));
        DesignNode v3 = text(c, "已启用", 180, 114, 106, 16, 11);
        v3.align = 2;
        v3.color = Theme.accent(c);
        l.add(v3);

        DesignNode hint = sub(c, "按住拖动 · 双击收起", 14, 145, 272, 14, 9);
        hint.align = 1;
        l.add(hint);
        return l;
    }

    // ---------------- 弹窗 · 确认 ----------------

    private static List<DesignNode> dialog(Context c) {
        List<DesignNode> l = new ArrayList<>();
        l.add(bg(c, 300, 188));

        DesignNode title = text(c, "删除模块？", 20, 18, 260, 24, 16);
        title.bold = true;
        l.add(title);

        DesignNode body = sub(c, "将移除 music v13 及其配置，\n此操作不可撤销。", 20, 52, 260, 48, 12);
        l.add(body);

        l.add(button(c, "取消", 20, 126, 120, 40, false));
        l.add(button(c, "确认", 160, 126, 120, 40, true));
        return l;
    }

    // ---------------- 模块列表行 ----------------

    private static List<DesignNode> listRow(Context c) {
        List<DesignNode> l = new ArrayList<>();
        l.add(bg(c, 320, 96));

        DesignNode iconBg = n(DesignNode.RECT, 14, 28, 40, 40);
        iconBg.radius = 20;
        iconBg.fill = (Theme.accent(c) & 0x00FFFFFF) | 0x33000000;
        l.add(iconBg);
        DesignNode icon = text(c, "♪", 14, 28, 40, 40, 18);
        icon.align = 1;
        icon.color = Theme.accent(c);
        l.add(icon);

        DesignNode title = text(c, "音乐", 66, 27, 170, 20, 14);
        title.bold = true;
        l.add(title);
        l.add(sub(c, "v13 · 网易云音乐", 66, 49, 180, 16, 10.5f));
        l.add(toggle(c, 262, 36, true));
        return l;
    }

    // ---------------- 设置面板 ----------------

    private static List<DesignNode> settings(Context c) {
        List<DesignNode> l = new ArrayList<>();
        l.add(bg(c, 320, 248));

        DesignNode s1 = sub(c, "播放", 16, 14, 80, 14, 10);
        s1.color = Theme.accent(c);
        s1.bold = true;
        l.add(s1);

        l.add(text(c, "自动续播", 16, 36, 160, 18, 12.5f));
        l.add(toggle(c, 262, 33, true));

        l.add(text(c, "音量跟随系统", 16, 68, 180, 18, 12.5f));
        l.add(toggle(c, 262, 65, false));
        l.add(line(c, 16, 96, 288));

        DesignNode s2 = sub(c, "外观", 16, 106, 80, 14, 10);
        s2.color = Theme.accent(c);
        s2.bold = true;
        l.add(s2);

        l.add(text(c, "悬浮窗透明度", 16, 128, 180, 18, 12.5f));
        DesignNode bar = n(DesignNode.PROGRESS, 16, 152, 288, 5);
        bar.fill = track(c);
        bar.color = Theme.accent(c);
        bar.progress = 0.62f;
        bar.radius = 3;
        l.add(bar);

        l.add(text(c, "主题色", 16, 170, 120, 18, 12.5f));
        DesignNode dot = n(DesignNode.RECT, 270, 171, 22, 22);
        dot.radius = 11;
        dot.fill = Theme.accent(c);
        l.add(dot);
        DesignNode dot2 = n(DesignNode.RECT, 296, 171, 22, 22);
        dot2.radius = 11;
        dot2.fill = Theme.text2(c);
        l.add(dot2);

        l.add(text(c, "折叠动画", 16, 202, 120, 18, 12.5f));
        DesignNode chip = n(DesignNode.CHIP, 250, 199, 54, 22);
        chip.text = "180ms";
        chip.textSize = 9.5f;
        chip.fill = (Theme.accent(c) & 0x00FFFFFF) | 0x26000000;
        chip.color = Theme.accent(c);
        chip.radius = 11;
        l.add(chip);

        DesignNode hint = sub(c, "长按标题可拖动整个悬浮窗", 16, 226, 288, 12, 8.5f);
        hint.align = 1;
        l.add(hint);
        return l;
    }


    // ---------------- 悬浮窗 · 完整运行态 ----------------

    private static DesignNode bound(DesignNode n, String key) {
        n.bind = key;
        return n;
    }

    /** 按当前 floating_window.xml 的三行折叠态搭一张可编辑的节点图。 */
    private static List<DesignNode> floatingWindow(Context c) {
        int w = 240, h = 188;
        List<DesignNode> l = new ArrayList<>();
        DesignNode bg = bg(c, w, h);
        bg.radius = 30;
        l.add(bg);

        DesignNode battery = text(c, "电量 86%", 14, 14, 74, 16, 11);
        battery.color = Theme.sub(c);
        l.add(bound(battery, "battery"));

        DesignNode time = text(c, "14:32", 168, 14, 56, 16, 11);
        time.align = 2;
        time.color = Theme.sub(c);
        l.add(bound(time, "time"));

        // 音乐模块槽位
        DesignNode disc = n(DesignNode.RECT, 14, 40, 34, 34);
        disc.radius = 17;
        disc.fill = (Theme.accent(c) & 0x00FFFFFF) | 0x33000000;
        l.add(disc);
        DesignNode note = text(c, "♪", 14, 40, 34, 34, 17);
        note.align = 1;
        note.color = Theme.accent(c);
        l.add(note);

        DesignNode title = text(c, "夜航星", 56, 38, 112, 18, 14);
        title.bold = true;
        l.add(bound(title, "music_title"));

        DesignNode artist = sub(c, "不才", 56, 58, 112, 14, 10);
        l.add(bound(artist, "music_artist"));

        DesignNode bar = n(DesignNode.PROGRESS, 56, 76, 118, 4);
        bar.fill = track(c);
        bar.color = Theme.accent(c);
        bar.radius = 2;
        l.add(bound(bar, "music_progress"));

        // 抬笔 / 映射两行
        DesignNode dot1 = n(DesignNode.RECT, 14, 102, 8, 8);
        dot1.radius = 4;
        dot1.fill = Theme.accent(c);
        l.add(dot1);
        DesignNode pen = text(c, "抬笔 已开启", 30, 96, 140, 20, 12.5f);
        l.add(bound(pen, "pen_state"));

        DesignNode dot2 = n(DesignNode.RECT, 14, 128, 8, 8);
        dot2.radius = 4;
        dot2.fill = Theme.accent(c);
        l.add(dot2);
        DesignNode kb = text(c, "映射 已关闭", 30, 122, 140, 20, 12.5f);
        l.add(bound(kb, "kb_state"));

        // 右侧展开钮：对齐 floating_window.xml 的 header 右侧 48dp 圆钮
        DesignNode dial = n(DesignNode.RECT, 184, 44, 48, 48);
        dial.radius = 24;
        dial.fill = 0; // 3.16.39 的圆钮：中心透明，只留描边
        dial.stroke = 1;
        dial.color = Theme.accent(c);
        l.add(dial);
        DesignNode chev = text(c, "⌄", 184, 44, 48, 48, 18);
        chev.align = 1;
        chev.color = Theme.accent(c);
        l.add(chev);

        l.add(line(c, 14, 158, 212));
        DesignNode event = sub(c, "已完成校准", 14, 166, 212, 14, 9);
        event.align = 1;
        l.add(bound(event, "event"));
        return l;
    }

    // ---------------- 单个控件 ----------------

    public static String[] widgetNames() {
        return new String[]{"文本", "标题", "按钮", "输入框", "开关", "进度条",
                "卡片背景", "图标", "图标按钮", "分割线", "胶囊标签", "图片"};
    }

    public static DesignNode widget(Context c, int i, float cx, float cy) {
        DesignNode n;
        switch (i) {
            case 0:
                n = text(c, "文本", cx - 50, cy - 10, 100, 20, 12);
                break;
            case 1:
                n = text(c, "标题", cx - 60, cy - 12, 120, 24, 16);
                n.bold = true;
                break;
            case 2:
                n = button(c, "按钮", cx - 48, cy - 19, 96, 38, true);
                break;
            case 3:
                n = n(DesignNode.INPUT, cx - 100, cy - 20, 200, 40);
                n.text = "/dev/input/event17";
                n.textSize = 11;
                n.fill = 0;
                n.stroke = 1;
                n.radius = 10;
                n.color = Theme.text2(c);
                break;
            case 4:
                n = toggle(c, cx - 21, cy - 12, true);
                break;
            case 5:
                n = n(DesignNode.PROGRESS, cx - 90, cy - 3, 180, 6);
                n.fill = track(c);
                n.color = Theme.accent(c);
                n.progress = 0.5f;
                n.radius = 3;
                break;
            case 6:
                n = n(DesignNode.RECT, cx - 100, cy - 40, 200, 80);
                n.fill = card(c);
                n.radius = 14;
                n.stroke = 1;
                n.color = border(c);
                break;
            case 7:
                n = n(DesignNode.ICON, cx - 16, cy - 16, 32, 32);
                n.text = "●";
                n.textSize = 20;
                n.color = Theme.accent(c);
                break;
            case 8:
                n = n(DesignNode.RECT, cx - 21, cy - 21, 42, 42);
                n.radius = 21;
                n.fill = Theme.accent(c);
                n.text = "▶";
                n.textSize = 14;
                n.color = Theme.contrast(n.fill);
                break;
            case 9:
                n = n(DesignNode.LINE, cx - 90, cy, 180, 1);
                n.color = border(c);
                break;
            case 10:
                n = n(DesignNode.CHIP, cx - 32, cy - 11, 64, 22);
                n.text = "标签";
                n.textSize = 9.5f;
                n.fill = (Theme.accent(c) & 0x00FFFFFF) | 0x26000000;
                n.color = Theme.accent(c);
                n.radius = 11;
                break;
            default:
                n = n(DesignNode.IMAGE, cx - 40, cy - 40, 80, 80);
                n.radius = 10;
                n.fill = track(c);
                n.text = "图片";
                n.textSize = 10;
                n.color = Theme.sub(c);
                break;
        }
        return n;
    }
}
