package com.dshgo.uikit.core;

/** 一套配色的全部语义色。浅/深各一份，强调色运行时可换。 */
public final class Tokens {

    // 圆角档位（dp）
    public static final float R6 = 6, R10 = 10, R14 = 14, R18 = 18, R22 = 22, R26 = 26, R28 = 28;
    // 字号档位（sp）
    public static final float T11 = 11, T12 = 12, T13 = 13, T15 = 15, T17 = 17, T20 = 20, T23 = 23;

    public final boolean dark;
    public final int bg, surface, surfaceAlt, recess;
    public final int text, text2, text3, divider;
    public final int accent, onAccent, accentSoft;
    public final int track, thumb, shadow, glassTint, hairline;
    public final int danger, warn, ok;

    private Tokens(boolean dark, int accent, int bg, int surface, int surfaceAlt, int recess,
                   int text, int text2, int text3, int divider, int onAccent,
                   int track, int thumb, int shadow, int glassTint, int hairline,
                   int danger, int warn, int ok) {
        this.dark = dark;
        this.accent = accent;
        this.bg = bg;
        this.surface = surface;
        this.surfaceAlt = surfaceAlt;
        this.recess = recess;
        this.text = text;
        this.text2 = text2;
        this.text3 = text3;
        this.divider = divider;
        this.onAccent = onAccent;
        this.accentSoft = Ui.lerpColor(accent, dark ? 0xFF17181C : 0xFFFFFFFF, 0.82f);
        this.track = track;
        this.thumb = thumb;
        this.shadow = shadow;
        this.glassTint = glassTint;
        this.hairline = hairline;
        this.danger = danger;
        this.warn = warn;
        this.ok = ok;
    }

    public static Tokens light(int accent) {
        return new Tokens(false, accent,
                0xFFF4F5F7, 0xFFFFFFFF, 0xFFF0F1F4, 0xFFE8EAEE,
                0xFF17181C, 0xFF6B7076, 0xFF9AA0A6, 0x14000000,
                contrast(accent),
                0xFFE9E9EB, 0xFFFFFFFF, 0x1F000000,
                0x66FFFFFF, 0x1F000000,
                0xFFE5484D, 0xFFE0A02A, 0xFF2FA36B);
    }

    public static Tokens dark(int accent) {
        return new Tokens(true, accent,
                0xFF0E0F12, 0xFF17181C, 0xFF1E2025, 0xFF0A0B0D,
                0xFFF2F3F5, 0xFFA9AEB5, 0xFF7A8087, 0x1FFFFFFF,
                contrast(accent),
                0xFF2A2C31, 0xFFFFFFFF, 0x66000000,
                0x99181A1F, 0x24FFFFFF,
                0xFFFF6B6B, 0xFFF2C94C, 0xFF5AE29A);
    }

    /** 给任意强调色挑一个看得清的字色。 */
    public static int contrast(int color) {
        double l = (0.2126 * android.graphics.Color.red(color)
                + 0.7152 * android.graphics.Color.green(color)
                + 0.0722 * android.graphics.Color.blue(color)) / 255.0;
        return l > 0.6 ? 0xFF101114 : 0xFFFFFFFF;
    }
}
