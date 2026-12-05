package com.penfix;

import java.util.ArrayList;
import java.util.List;

/**
 * 解析几条常见命令的设备输出，纯字符串处理，方便在 JVM 上单测。
 * 统一返回 {{path, name}, ...}。
 */
final class InputDeviceParser {

    private InputDeviceParser() {
    }

    /** 解析 `getevent -pl`：add device N: /dev/input/eventX 后面跟 name: "..." */
    static List<String[]> parseGetevent(String out) {
        List<String[]> ret = new ArrayList<String[]>();
        if (out == null) return ret;
        String cur = null;
        String[] lines = out.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            int dev = line.indexOf("/dev/input/");
            if (line.startsWith("add device") && dev >= 0) {
                if (cur != null) add(ret, cur, "");
                cur = line.substring(dev).trim();
                continue;
            }
            if (cur != null && line.startsWith("name:")) {
                String name = line.substring(5).trim();
                if (name.length() >= 2 && name.startsWith("\"") && name.endsWith("\"")) {
                    name = name.substring(1, name.length() - 1);
                }
                add(ret, cur, name);
                cur = null;
            }
        }
        if (cur != null) add(ret, cur, "");
        return ret;
    }

    /** 解析自定义的 `DEV /dev/input/eventX 设备名` 行。 */
    static List<String[]> parseDevLines(String out) {
        List<String[]> ret = new ArrayList<String[]>();
        if (out == null) return ret;
        String[] lines = out.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (!line.startsWith("DEV /dev/input/")) continue;
            String rest = line.substring(4).trim();
            int sp = rest.indexOf(' ');
            String path = sp > 0 ? rest.substring(0, sp) : rest;
            String name = sp > 0 ? rest.substring(sp + 1).trim() : "";
            add(ret, path, name);
        }
        return ret;
    }

    private static void add(List<String[]> ret, String path, String name) {
        for (int i = 0; i < ret.size(); i++) {
            if (ret.get(i)[0].equals(path)) {
                if (name.length() > 0) ret.get(i)[1] = name;
                return;
            }
        }
        ret.add(new String[]{path, name});
    }
}
