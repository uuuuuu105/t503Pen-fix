package com.dshgo.uikit.core;

import android.graphics.Color;

/** dsh-go 的六套配色；自定义时按色相生成。 */
public final class Palette {

    public static final int MIST = 0xFF5B7CFA;      // 雾蓝
    public static final int DAIQING = 0xFF2F7D74;   // 黛青
    public static final int DUSK = 0xFF7A6BC4;      // 暮紫
    public static final int TURQUOISE = 0xFF2E9E93; // 松石
    public static final int AMBER = 0xFFC98838;     // 琥珀
    public static final int GRAPHITE = 0xFF5B6570;  // 石墨

    public static final String[] NAMES = {"雾蓝", "黛青", "暮紫", "松石", "琥珀", "石墨"};
    public static final int[] ALL = {MIST, DAIQING, DUSK, TURQUOISE, AMBER, GRAPHITE};
    /** 自定义配色的推荐色（柔和档），取自主题页下方一排小色点。 */
    public static final int[] PASTELS = {
            0xFFCF7E6E, // 鲑红
            0xFFD081AE, // 藕粉
            0xFFC4926A, // 赭石
            0xFF8AA375, // 苔绿
            0xFF6E9FC4, // 湖蓝
            0xFF7C7BC9, // 长春
    };
    /** 自定义色相条上的推荐点（0–1）。 */
    public static final float[] HUE_STOPS = {0.02f, 0.11f, 0.33f, 0.5f, 0.58f, 0.75f, 0.9f};

    private Palette() {
    }

    public static int byHue(float hue) {
        float h = ((hue % 1f) + 1f) % 1f;
        return Color.HSVToColor(new float[]{h * 360f, 0.55f, 0.82f});
    }

    public static int indexOf(int color) {
        for (int i = 0; i < ALL.length; i++) {
            if (ALL[i] == color) return i;
        }
        return -1;
    }
}
