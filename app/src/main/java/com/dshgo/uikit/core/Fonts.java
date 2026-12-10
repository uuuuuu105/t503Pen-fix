package com.dshgo.uikit.core;

import android.content.Context;
import android.graphics.Typeface;
import android.widget.TextView;

/** 内嵌 JetBrains Mono（OFL）；取不到时退回系统等宽，不崩。 */
public final class Fonts {

    private static Typeface mono, monoMedium, monoBold;

    private Fonts() {
    }

    public static Typeface mono(Context c) {
        if (mono == null) mono = load(c, "font/JetBrainsMono-Regular.ttf", Typeface.MONOSPACE);
        return mono;
    }

    public static Typeface monoMedium(Context c) {
        if (monoMedium == null) monoMedium = load(c, "font/JetBrainsMono-Medium.ttf", mono(c));
        return monoMedium;
    }

    public static Typeface monoBold(Context c) {
        if (monoBold == null) monoBold = load(c, "font/JetBrainsMono-Bold.ttf", Typeface.DEFAULT_BOLD);
        return monoBold;
    }

    private static Typeface load(Context c, String path, Typeface fallback) {
        try {
            return Typeface.createFromAsset(c.getAssets(), path);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    public static void mono(TextView tv) {
        if (tv != null) tv.setTypeface(mono(tv.getContext()));
    }
}
