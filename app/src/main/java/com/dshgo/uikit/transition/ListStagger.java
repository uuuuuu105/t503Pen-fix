package com.dshgo.uikit.transition;

import android.view.ViewGroup;

/** 列表进场（PageTransitions.stagger 的语义别名，方便单独引用）。 */
public final class ListStagger {

    private ListStagger() {
    }

    public static void run(ViewGroup group) {
        PageTransitions.stagger(group, 40);
    }
}
