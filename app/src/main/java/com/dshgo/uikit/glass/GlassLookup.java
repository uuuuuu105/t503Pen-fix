package com.dshgo.uikit.glass;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.view.View;

/** 从任意 View 往上找 Activity，再取它的 GlassHost（由 Activity 自己注册）。 */
final class GlassLookup {

    private static final java.util.WeakHashMap<Activity, GlassHost> HOSTS = new java.util.WeakHashMap<Activity, GlassHost>();

    private GlassLookup() {
    }

    static void put(Activity a, GlassHost h) {
        HOSTS.put(a, h);
    }

    static GlassHost find(View v) {
        Activity a = activityOf(v.getContext());
        if (a == null) {
            android.view.ViewParent p = v.getParent();
            while (p instanceof View) {
                a = activityOf(((View) p).getContext());
                if (a != null) break;
                p = p.getParent();
            }
        }
        return a == null ? null : HOSTS.get(a);
    }

    static Activity activityOf(Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }
}
