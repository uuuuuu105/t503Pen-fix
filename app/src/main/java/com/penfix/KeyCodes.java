package com.penfix;

import java.util.ArrayList;
import java.util.List;

/**
 * 键映射页的内置对照表：Linux input-event-codes 里最常用的一段。
 * 注意这些是 evdev 的 code（sendevent / EVIOCGKEY 用），不是 Android KeyEvent.KEYCODE_*。
 */
public final class KeyCodes {

    public static class K {
        public final String group;
        public final String name;
        public final String linux;
        public final int code;

        K(String group, String name, String linux, int code) {
            this.group = group;
            this.name = name;
            this.linux = linux;
            this.code = code;
        }

        public String hex() {
            return "0x" + Integer.toHexString(code).toUpperCase();
        }
    }

    private KeyCodes() {
    }

    private static final List<K> LIST = new ArrayList<>();

    private static void add(String g, String n, String l, int c) {
        LIST.add(new K(g, n, l, c));
    }

    static {
        String g = "基础";
        add(g, "Esc", "KEY_ESC", 1);
        add(g, "回车", "KEY_ENTER", 28);
        add(g, "空格", "KEY_SPACE", 57);
        add(g, "Tab", "KEY_TAB", 15);
        add(g, "退格", "KEY_BACKSPACE", 14);
        add(g, "Delete", "KEY_DELETE", 111);
        add(g, "Insert", "KEY_INSERT", 110);
        add(g, "Home", "KEY_HOME", 102);
        add(g, "End", "KEY_END", 107);
        add(g, "PageUp", "KEY_PAGEUP", 104);
        add(g, "PageDown", "KEY_PAGEDOWN", 109);
        add(g, "CapsLock", "KEY_CAPSLOCK", 58);
        add(g, "PrintScreen", "KEY_PRINT", 210);
        add(g, "Pause", "KEY_PAUSE", 119);

        g = "方向";
        add(g, "上", "KEY_UP", 103);
        add(g, "下", "KEY_DOWN", 108);
        add(g, "左", "KEY_LEFT", 105);
        add(g, "右", "KEY_RIGHT", 106);

        g = "修饰";
        add(g, "左 Ctrl", "KEY_LEFTCTRL", 29);
        add(g, "右 Ctrl", "KEY_RIGHTCTRL", 97);
        add(g, "左 Shift", "KEY_LEFTSHIFT", 42);
        add(g, "右 Shift", "KEY_RIGHTSHIFT", 54);
        add(g, "左 Alt", "KEY_LEFTALT", 56);
        add(g, "右 Alt", "KEY_RIGHTALT", 100);
        add(g, "左 Meta/Win", "KEY_LEFTMETA", 125);
        add(g, "右 Meta/Win", "KEY_RIGHTMETA", 126);

        g = "字母";
        String[] letters = {"A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L", "M",
                "N", "O", "P", "Q", "R", "S", "T", "U", "V", "W", "X", "Y", "Z"};
        int[] letterCodes = {30, 48, 46, 32, 18, 33, 34, 35, 23, 36, 37, 38, 50,
                49, 24, 25, 16, 19, 31, 20, 22, 47, 17, 45, 21, 44};
        for (int i = 0; i < letters.length; i++) {
            add(g, letters[i], "KEY_" + letters[i], letterCodes[i]);
        }

        g = "数字/符号";
        String[] digits = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"};
        int[] digitCodes = {2, 3, 4, 5, 6, 7, 8, 9, 10, 11};
        for (int i = 0; i < digits.length; i++) {
            add(g, digits[i], "KEY_" + digits[i], digitCodes[i]);
        }
        add(g, "减号 -", "KEY_MINUS", 12);
        add(g, "等号 =", "KEY_EQUAL", 13);
        add(g, "左方括号 [", "KEY_LEFTBRACE", 26);
        add(g, "右方括号 ]", "KEY_RIGHTBRACE", 27);
        add(g, "分号 ;", "KEY_SEMICOLON", 39);
        add(g, "引号 '", "KEY_APOSTROPHE", 40);
        add(g, "反引号 `", "KEY_GRAVE", 41);
        add(g, "反斜杠 \\", "KEY_BACKSLASH", 43);
        add(g, "逗号 ,", "KEY_COMMA", 51);
        add(g, "句号 .", "KEY_DOT", 52);
        add(g, "斜杠 /", "KEY_SLASH", 53);

        g = "F 键";
        for (int i = 1; i <= 10; i++) {
            add(g, "F" + i, "KEY_F" + i, 58 + i);
        }
        add(g, "F11", "KEY_F11", 87);
        add(g, "F12", "KEY_F12", 88);

        g = "编辑";
        add(g, "撤销", "KEY_UNDO", 131);
        add(g, "重做", "KEY_REDO", 182);
        add(g, "复制", "KEY_COPY", 133);
        add(g, "粘贴", "KEY_PASTE", 135);
        add(g, "剪切", "KEY_CUT", 137);
        add(g, "查找", "KEY_FIND", 136);

        g = "系统/多媒体";
        add(g, "音量 -", "KEY_VOLUMEDOWN", 114);
        add(g, "音量 +", "KEY_VOLUMEUP", 115);
        add(g, "静音", "KEY_MUTE", 113);
        add(g, "电源", "KEY_POWER", 116);
        add(g, "播放/暂停", "KEY_PLAYPAUSE", 164);
        add(g, "上一首", "KEY_PREVIOUSSONG", 165);
        add(g, "下一首", "KEY_NEXTSONG", 163);
        add(g, "停止", "KEY_STOPCD", 166);
        add(g, "录音", "KEY_RECORD", 167);
        add(g, "快退", "KEY_REWIND", 168);
        add(g, "快进", "KEY_FASTFORWARD", 208);
        add(g, "播放", "KEY_PLAY", 207);
        add(g, "返回", "KEY_BACK", 158);
        add(g, "菜单", "KEY_MENU", 139);
        add(g, "搜索", "KEY_SEARCH", 217);
        add(g, "主页", "KEY_HOMEPAGE", 172);
        add(g, "刷新", "KEY_REFRESH", 173);
        add(g, "计算器", "KEY_CALC", 140);
        add(g, "邮件", "KEY_MAIL", 155);
        add(g, "浏览器", "KEY_WWW", 150);

        g = "笔/触控";
        add(g, "笔尖接触", "BTN_TOUCH", 330);
        add(g, "笔侧键 1", "BTN_STYLUS", 331);
        add(g, "笔侧键 2", "BTN_STYLUS2", 332);
        add(g, "笔工具", "BTN_TOOL_PEN", 320);
        add(g, "橡皮擦", "BTN_TOOL_RUBBER", 321);
        add(g, "手指", "BTN_TOOL_FINGER", 325);
    }

    public static List<K> all() {
        return LIST;
    }

    /** 名称 / Linux 常量 / 十进制 / 十六进制 任一命中即可。 */
    public static boolean match(K k, String q) {
        if (q == null || q.length() == 0) return true;
        String s = q.toLowerCase();
        return k.name.toLowerCase().contains(s)
                || k.linux.toLowerCase().contains(s)
                || String.valueOf(k.code).contains(s)
                || k.hex().toLowerCase().contains(s);
    }
}
