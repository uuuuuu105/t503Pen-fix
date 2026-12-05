package com.penfix;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * 模块 UI 编辑器的一个节点。坐标/尺寸都用 dp，画布原点在卡片左上角。
 * 只存最基本的图元，够把想法画清楚即可；真做模块时按这张图手写。
 */
public class DesignNode {

    public static final int RECT = 0;
    public static final int TEXT = 1;
    public static final int BUTTON = 2;
    public static final int INPUT = 3;
    public static final int TOGGLE = 4;
    public static final int PROGRESS = 5;
    public static final int LINE = 6;
    public static final int CHIP = 7;
    public static final int ICON = 8;
    public static final int IMAGE = 9;

    public int type;
    public float x, y, w, h;
    public String text = "";
    public int color = 0xFFFFFFFF;
    public int fill = 0x00000000;
    public float radius;
    public float textSize = 13f;
    public int align;          // 0 左 1 中 2 右
    public boolean bold;
    public boolean on = true;  // 开关
    public float progress = 0.5f;
    public float stroke;
    public float rotation;      // 角度，绕节点中心顺时针
    public String imageUri = "";
    /** 数据绑定 key，见 DesignBindings；空字符串=静态文本。 */
    public String bind = "";

    public DesignNode(int type, float x, float y, float w, float h) {
        this.type = type;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    public DesignNode copy() {
        DesignNode n = new DesignNode(type, x, y, w, h);
        n.text = text;
        n.color = color;
        n.fill = fill;
        n.radius = radius;
        n.textSize = textSize;
        n.align = align;
        n.bold = bold;
        n.on = on;
        n.progress = progress;
        n.stroke = stroke;
        n.rotation = rotation;
        n.imageUri = imageUri;
        n.bind = bind;
        return n;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("t", type);
        o.put("x", round(x));
        o.put("y", round(y));
        o.put("w", round(w));
        o.put("h", round(h));
        o.put("text", text == null ? "" : text);
        o.put("color", color);
        o.put("fill", fill);
        o.put("r", round(radius));
        o.put("ts", round(textSize));
        o.put("al", align);
        o.put("b", bold);
        o.put("on", on);
        o.put("p", round(progress));
        o.put("st", round(stroke));
        o.put("rot", round(rotation));
        o.put("img", imageUri == null ? "" : imageUri);
        o.put("bind", bind == null ? "" : bind);
        return o;
    }

    public static DesignNode fromJson(JSONObject o) {
        DesignNode n = new DesignNode(o.optInt("t", RECT),
                (float) o.optDouble("x", 0), (float) o.optDouble("y", 0),
                (float) o.optDouble("w", 80), (float) o.optDouble("h", 24));
        n.text = o.optString("text", "");
        n.color = o.optInt("color", 0xFFFFFFFF);
        n.fill = o.optInt("fill", 0);
        n.radius = (float) o.optDouble("r", 0);
        n.textSize = (float) o.optDouble("ts", 13);
        n.align = o.optInt("al", 0);
        n.bold = o.optBoolean("b", false);
        n.on = o.optBoolean("on", true);
        n.progress = (float) o.optDouble("p", 0.5);
        n.stroke = (float) o.optDouble("st", 0);
        n.rotation = (float) o.optDouble("rot", 0);
        n.imageUri = o.optString("img", "");
        n.bind = o.optString("bind", "");
        return n;
    }

    private static double round(float v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
