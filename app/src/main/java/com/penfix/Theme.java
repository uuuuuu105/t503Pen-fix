package com.penfix;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * 运行时主题：8 套底色（4 渐变 + 4 纯色）× 日间/夜间。
 * 布局里写的还是夜间色值，apply() 把窗前这棵树按 token 逐个换成目标色；
 * 所以新增界面只要继续用 @color/text、@color/tone_0 这些 token，主题就自动跟着走。
 */
public final class Theme {

    public static final String P_ID = "theme_id";
    public static final String P_DARK = "theme_dark";
    /** 0=跟随系统 1=浅色 2=深色；老数据没这项时回落到 P_DARK */
    public static final String P_MODE = "theme_mode";

    public static final String[] NAMES = {
            "极夜蓝", "暮色", "深海", "樱花", "墨黑", "纯黑", "石板", "暖褐"};

    /** {顶部色, 底部色, 强调色}，0–3 渐变，4–7 纯色。 */
    private static final int[][] NIGHT = {
            {0xFF0B1220, 0xFF101C33, 0xFF6EA8FE},
            {0xFF1A1020, 0xFF241229, 0xFFC792EA},
            {0xFF061A1C, 0xFF0B2A25, 0xFF4FD1C5},
            {0xFF241018, 0xFF2E1420, 0xFFFF8FB1},
            {0xFF0A0C10, 0xFF0A0C10, 0xFF7BF7C4},
            {0xFF000000, 0xFF000000, 0xFFFFFFFF},
            {0xFF14181D, 0xFF14181D, 0xFF9AB0C4},
            {0xFF17100B, 0xFF17100B, 0xFFE8A87C},
    };

    private static final int[][] DAY = {
            {0xFFE8F0FB, 0xFFD6E4F7, 0xFF2C5FA8},
            {0xFFF3E9F9, 0xFFE9DAF3, 0xFF7A3FA8},
            {0xFFE3F6F4, 0xFFD2EFEA, 0xFF0F7F72},
            {0xFFFDEBF1, 0xFFF8DCE6, 0xFFB03A5B},
            {0xFFF2F5F9, 0xFFE9EEF5, 0xFF0E9F6E},
            {0xFFFFFFFF, 0xFFF4F6F9, 0xFF111111},
            {0xFFEEF1F5, 0xFFE3E8EF, 0xFF46617A},
            {0xFFFBF2EC, 0xFFF3E4D7, 0xFF9C5B2E},
    };

    private Theme() {
    }

    public static int id(Context c) {
        int i = c.getSharedPreferences(FloatingService.PREFS, Context.MODE_PRIVATE).getInt(P_ID, 0);
        return (i < 0 || i >= NAMES.length) ? 0 : i;
    }

    /** 0=跟随系统 1=浅色 2=深色 */
    public static int mode(Context c) {
        android.content.SharedPreferences p =
                c.getSharedPreferences(FloatingService.PREFS, Context.MODE_PRIVATE);
        if (p.contains(P_MODE)) return p.getInt(P_MODE, 0);
        return p.getBoolean(P_DARK, true) ? 2 : 1;
    }

    public static void setMode(Context c, int m) {
        c.getSharedPreferences(FloatingService.PREFS, Context.MODE_PRIVATE)
                .edit().putInt(P_MODE, m).putBoolean(P_DARK, m != 1).apply();
    }

    public static boolean dark(Context c) {
        int m = mode(c);
        if (m == 1) return false;
        if (m == 2) return true;
        int ui = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return ui == Configuration.UI_MODE_NIGHT_YES;
    }

    /** 动态创建的视图用这三个，别直接 getColor(R.color.text)——那是夜间色。 */
    public static int text(Context c) {
        return dark(c) ? 0xFFEDF2F7 : 0xFF131A22;
    }

    public static int text2(Context c) {
        return dark(c) ? 0xFFA6B1BD : 0xFF4C5866;
    }

    public static int sub(Context c) {
        return dark(c) ? 0xFF8C96A4 : 0xFF6C7887;
    }

    /** 给任意底色挑一个能看清的字色。 */
    public static int contrast(int c) {
        double l = (0.2126 * Color.red(c) + 0.7152 * Color.green(c) + 0.0722 * Color.blue(c)) / 255.0;
        return l > 0.55 ? 0xFF0A0C10 : 0xFFFFFFFF;
    }

    public static int[] swatch(int i, boolean dark) {
        int[] s = (dark ? NIGHT : DAY)[Math.max(0, Math.min(NAMES.length - 1, i))];
        return new int[]{s[0], s[1]};
    }

    public static int accent(Context c) {
        return (dark(c) ? NIGHT : DAY)[id(c)][2];
    }

    /** 给运行期新建的视图（动态槽位、按钮）补一次着色。 */
    public static void applyTo(View v) {
        if (v == null) return;
        tint(v, dark(v.getContext()), accent(v.getContext()));
        squircleize(v);
    }

    /** 幽灵按钮底：夜/日两套实色，避免 setBackgroundResource 把着色结果盖回去。 */
    /** 双页容器的底色：跟当前主题的窗口渐变同一组颜色，避免动态容器露出黑底。 */
    public static GradientDrawable pageBackground(Context c) {
        int i = id(c);
        int[] set = (dark(c) ? NIGHT : DAY)[i];
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[]{set[0], set[1]});
        return g;
    }

    public static GradientDrawable ghost(Context c, int radiusDp) {
        boolean dark = dark(c);
        GradientDrawable g = new GradientDrawable();
        g.setColor(dark ? 0xFF171C23 : 0xFFEDF1F6);
        g.setStroke(Math.max(1, Math.round(c.getResources().getDisplayMetrics().density)),
                dark ? 0xFF343F4A : 0xFFD6DEE8);
        g.setCornerRadius(radiusDp * c.getResources().getDisplayMetrics().density);
        return g;
    }

    public static void apply(Activity a) {
        if (a == null) return;
        boolean dark = dark(a);
        int i = id(a);
        int[] set = (dark ? NIGHT : DAY)[i];
        View root = ((ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        if (root == null) return;

        GradientDrawable bg = new GradientDrawable(
                set[0] == set[1] ? GradientDrawable.Orientation.LEFT_RIGHT : GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{set[0], set[1]});
        root.setBackground(bg);

        a.getWindow().setStatusBarColor(set[0]);
        a.getWindow().setNavigationBarColor(set[0]);

        tint(root, dark, set[2]);
        squircleize(root);
        navColors(a, dark);
    }

    /** 切完主题重设导航文字，选中态用强调色，未选中用次级文字色；选中药丸底按位置换圆角。 */
    public static void navColors(Activity a, boolean dark) {
        int on = accent(a);
        int off = dark ? 0xFF8C96A4 : 0xFF6C7887;
        int[] ids = {R.id.btn_nav_penfix, R.id.btn_nav_keyboard, R.id.btn_nav_area,
                R.id.btn_nav_module, R.id.btn_nav_settings};
        for (int i = 0; i < ids.length; i++) {
            View item = a.findViewById(ids[i]);
            if (item == null) continue;
            if (NAV_PILL_TAG.equals(item.getTag())) {
                item.setBackground(item.isSelected() ? navPill(a, dark, on, i, ids.length) : null);
            }
            colorize(item, on, off);
        }
    }

    private static final String NAV_PILL_TAG = "navpill";

    /**
     * 选中药丸底。
     * 导航条圆角 26dp、内边距 6dp，所以最左/最右项的「外侧」两角要取 26-6=20dp，
     * 和导航条圆角同心：药丸的外弧正好留在条内 6dp，不会像 18dp 方角那样切出条外
     * （3.16.69 修的底栏左右贴边/外露）。中间项四角仍是 18dp。
     */
    private static Drawable navPill(Activity a, boolean dark, int accent, int index, int count) {
        float d = a.getResources().getDisplayMetrics().density;
        float inner = 18f * d;
        float outer = Math.max(inner, 20f * d);
        float tl = inner, tr = inner, br = inner, bl = inner;
        if (index == 0) {
            tl = outer;
            bl = outer;
        }
        if (index == count - 1) {
            tr = outer;
            br = outer;
        }
        GradientDrawable g = new GradientDrawable();
        g.setColor(blend(accent, dark ? 0xFF12161C : 0xFFFFFFFF, 0.8f));
        g.setCornerRadii(new float[]{tl, tl, tr, tr, br, br, bl, bl});
        return g;
    }

    public static void refreshNav(Activity a) {
        navColors(a, dark(a));
    }

    private static void colorize(View v, int on, int off) {
        // dshgo-kit 组件自己带 Theme.applyTheme，不要被 PenFix 的旧主题递归染色覆盖
        if (v instanceof com.dshgo.uikit.core.Theme.Themed) return;
        if ("dsh".equals(v.getTag())) return;
        int[][] st = {{android.R.attr.state_selected}, {}};
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            if (t.getId() == R.id.tv_nav_root) return;
            t.setTextColor(new ColorStateList(st, new int[]{on, off}));
        } else if (v instanceof ImageView) {
            // 图标是 android:tint="@color/nav_tint" 的静态 selector，
            // 选中态写死薄荷绿，日间主题下和深青强调色对不上——这里换成主题色。
            ((ImageView) v).setImageTintList(new ColorStateList(st, new int[]{on, off}));
        } else if (v.getClass() == View.class) {
            // 底部指示条：2dp 的小 View，只认 selected
            float d = v.getResources().getDisplayMetrics().density;
            StateListDrawable sd = new StateListDrawable();
            GradientDrawable a = new GradientDrawable();
            a.setColor(on);
            a.setCornerRadius(2 * d);
            GradientDrawable b = new GradientDrawable();
            b.setColor(Color.TRANSPARENT);
            b.setCornerRadius(2 * d);
            sd.addState(new int[]{android.R.attr.state_selected}, a);
            sd.addState(new int[]{}, b);
            v.setBackground(sd);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) colorize(g.getChildAt(i), on, off);
        }
    }

    /** 全局把实色圆角背景换成超椭圆；渐变、圆形、非均匀圆角保持原样。 */
    public static void squircleize(View root) {
        if (root == null) return;
        // dshgo-kit 组件自带超椭圆背景，不能再套一层
        if (root instanceof com.dshgo.uikit.core.Theme.Themed) return;
        // 底栏选中药丸自带「外 20dp / 内 18dp」的非均匀圆角，再套一层超椭圆会把两端圆角抹掉
        if (!NAV_PILL_TAG.equals(root.getTag())) {
            Drawable bg = root.getBackground();
            Drawable sq = squircleWrap(bg);
            if (sq != null) root.setBackground(sq);
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) squircleize(g.getChildAt(i));
        }
    }

    private static Drawable squircleWrap(Drawable d) {
        if (d == null || d instanceof SquircleDrawable || d instanceof SquircleClipDrawable) {
            return null;
        }
        float radius = cornerRadius(d);
        if (Float.isNaN(radius) || radius <= 0.01f) return null;
        return new SquircleClipDrawable(d, radius);
    }

    /**
     * 读圆角半径；遇到椭圆/单边圆角返回 NaN，表示不要套超椭圆裁剪，
     * 避免把圆形拨盘、圆钮或 bg_pill_l/r 这种只圆一边的图形改坏。
     */
    private static float cornerRadius(Drawable d) {
        if (d instanceof GradientDrawable) {
            GradientDrawable g = (GradientDrawable) d;
            if (g.getShape() != GradientDrawable.RECTANGLE) return Float.NaN;
            float radius;
            float[] radii = g.getCornerRadii();
            if (radii != null) {
                radius = radii[0];
                for (float r : radii) {
                    if (Math.abs(r - radius) > 0.01f) return Float.NaN;
                }
            } else {
                radius = g.getCornerRadius();
            }
            return Math.max(0f, radius);
        }
        if (d instanceof StateListDrawable) {
            StateListDrawable sl = (StateListDrawable) d;
            float best = 0f;
            for (int i = 0; i < sl.getStateCount(); i++) {
                float r = cornerRadius(sl.getStateDrawable(i));
                if (Float.isNaN(r)) return Float.NaN;
                best = Math.max(best, r);
            }
            return best;
        }
        if (d instanceof android.graphics.drawable.LayerDrawable) {
            android.graphics.drawable.LayerDrawable ld =
                    (android.graphics.drawable.LayerDrawable) d;
            float best = 0f;
            for (int i = 0; i < ld.getNumberOfLayers(); i++) {
                float r = cornerRadius(ld.getDrawable(i));
                if (Float.isNaN(r)) return Float.NaN;
                best = Math.max(best, r);
            }
            return best;
        }
        return 0f;
    }

    private static void tint(View v, boolean dark, int accent) {
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            ColorStateList csl = t.getTextColors();
            if (csl != null) {
                int c = csl.getDefaultColor();
                int m = map(c, dark, accent);
                // EditText 的 textColor 有时是 state list，也必须换，否则日间是白字白底
                if (m != c && (!csl.isStateful() || t instanceof android.widget.EditText)) {
                    t.setTextColor(m);
                }
            }
            ColorStateList hint = t.getHintTextColors();
            if (hint != null) {
                int hc = hint.getDefaultColor();
                int hm = map(hc, dark, accent);
                if (hm != hc) t.setHintTextColor(hm);
            }
        }
        if (v instanceof android.widget.Switch) {
            android.widget.Switch sw = (android.widget.Switch) v;
            int on = accent;
            int offThumb = dark ? 0xFF4A5563 : 0xFFB9C2CD;
            sw.setThumbTintList(new ColorStateList(
                    new int[][]{{android.R.attr.state_checked}, {}},
                    new int[]{on, offThumb}));
            sw.setTrackTintList(new ColorStateList(
                    new int[][]{{android.R.attr.state_checked}, {}},
                    new int[]{blend(on, 0xFF000000, 0.45f), dark ? 0xFF2A3340 : 0xFFD6DEE8}));
        }
        if (v instanceof android.widget.ProgressBar) {
            // SeekBar 的 progressTint/thumbTint 写死 @color/mint，日间也是薄荷绿
            ((android.widget.ProgressBar) v).setProgressTintList(ColorStateList.valueOf(accent));
            if (v instanceof android.widget.SeekBar) {
                ((android.widget.SeekBar) v).setThumbTintList(ColorStateList.valueOf(accent));
            }
        }
        Drawable d = v.getBackground();
        if (d instanceof GradientDrawable) {
            int c = 0;
            try {
                ColorStateList sc = ((GradientDrawable) d).getColor();
                c = sc != null ? sc.getDefaultColor() : 0;
            } catch (Throwable ignored) {
            }
            if (c != 0) {
                int m = map(c, dark, accent);
                if (m != c) {
                    // 同一张 shape 资源被多个 view 共用 ConstantState，
                    // 直接 setColor 会把缓存里的原色一起改掉 —— 白天切回夜间就白一片。
                    Drawable copy = d.mutate();
                    ((GradientDrawable) copy).setColor(m);
                    v.setBackground(copy);
                }
            }
        } else if (d instanceof android.graphics.drawable.StateListDrawable) {
            // 导航条的选中底是 <selector>，不处理的话日间仍是深绿块 + 深色字
            android.graphics.drawable.StateListDrawable sl =
                    (android.graphics.drawable.StateListDrawable) d.mutate();
            boolean changed = false;
            // RadioButton/CheckBox 才有 state_checked；不去碰 Switch 的文字
            boolean checked = v instanceof android.widget.RadioButton
                    || v instanceof android.widget.CheckBox;
            for (int i = 0; i < sl.getStateCount(); i++) {
                Drawable c = sl.getStateDrawable(i);
                if (c instanceof GradientDrawable) {
                    int cc = 0;
                    try {
                        ColorStateList sc = ((GradientDrawable) c).getColor();
                        cc = sc != null ? sc.getDefaultColor() : 0;
                    } catch (Throwable ignored) {
                    }
                    if (cc != 0) {
                        int mm = map(cc, dark, accent);
                        if (mm != cc) {
                            ((GradientDrawable) c).setColor(mm);
                            changed = true;
                        }
                    }
                }
            }
            if (changed) v.setBackground(sl);
            if (checked && v instanceof TextView) {
                ((TextView) v).setTextColor(new ColorStateList(
                        new int[][]{{android.R.attr.state_checked}, {}},
                        new int[]{contrast(accent), dark ? 0xFF9AA5B1 : 0xFF6C7887}));
            }
        } else if (d instanceof android.graphics.drawable.LayerDrawable) {
            // bg_ghost / bg_button 都是 <ripple>，外面这层是 LayerDrawable，
            // 只改 GradientDrawable 会把它们整片漏掉（日间大面积黑按钮就是这个）。
            android.graphics.drawable.LayerDrawable ld =
                    (android.graphics.drawable.LayerDrawable) d.mutate();
            boolean changed = false;
            for (int i = 0; i < ld.getNumberOfLayers(); i++) {
                Drawable c = ld.getDrawable(i);
                if (c instanceof GradientDrawable) {
                    int cc = 0;
                    try {
                        ColorStateList sc = ((GradientDrawable) c).getColor();
                        cc = sc != null ? sc.getDefaultColor() : 0;
                    } catch (Throwable ignored) {
                    }
                    if (cc != 0) {
                        int mm = map(cc, dark, accent);
                        if (mm != cc) {
                            ((GradientDrawable) c).setColor(mm);
                            changed = true;
                        }
                    }
                }
            }
            if (changed) v.setBackground(ld);
        } else if (d instanceof ColorDrawable) {
            int c = ((ColorDrawable) d).getColor();
            int m = map(c, dark, accent);
            if (m != c) v.setBackgroundColor(m);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) tint(g.getChildAt(i), dark, accent);
        }
    }

    private static int map(int c, boolean dark, int accent) {
        if (c == 0xFF7BF7C4) return accent;          // mint → 强调色
        if (c == 0xFF07120E || c == 0xFF08120F) return contrast(accent); // 绿底上的黑字
        if (dark) return c;
        switch (c) {
            case 0xFF0A0C10: return 0xFFF2F5F9;      // ink
            case 0xFF0F1318: return 0xFFFFFFFF;      // tone_0
            case 0xFF12161C: return 0xFFF7F9FC;      // tone_1
            case 0xFF171C23: return 0xFFEDF1F6;      // tone_2
            case 0xFF0B0E12: return 0xFFE8EDF3;      // recess
            case 0xFF343F4A: return 0xFFD6DEE8;      // border
            case 0xFF232C35: return 0xFFE3E9F0;      // border_soft
            case 0xFFEDF2F7: return 0xFF131A22;      // text
            case 0xFFA6B1BD: return 0xFF4C5866;      // text_2
            case 0xFF8C96A4: return 0xFF6C7887;      // text_3
            case 0xFF17322A: return blend(accent, 0xFFFFFFFF, 0.88f); // mint_tint
            case 0xFF3DDC97: return blend(accent, 0xFF000000, 0.15f);
            default: return c;
        }
    }

    private static int blend(int a, int b, float t) {
        int ar = Color.red(a), ag = Color.green(a), ab = Color.blue(a);
        int br = Color.red(b), bg = Color.green(b), bb = Color.blue(b);
        return Color.rgb(
                Math.round(ar + (br - ar) * t),
                Math.round(ag + (bg - ag) * t),
                Math.round(ab + (bb - ab) * t));
    }
}
