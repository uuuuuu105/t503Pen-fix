package com.penfix.modules.music;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.penfix.DiscView;
import com.penfix.FloatingService;
import com.penfix.Music;
import com.penfix.MusicWatcher;
import com.penfix.R;
import com.penfix.module.Module;
import com.penfix.module.OverlayModule;

/**
 * 悬浮窗音乐模块 v2。
 * v2：同时实现 Module，模块页「打开」可以当预览用（v1 只有 OverlayModule，点了会报"没有实现 Module"）。
 *
 * 三套样式（长按封面切换，记在 mod.music.style）：
 *   0 唱片 —— 34dp 圆形自转封面 + 上一首/暂停/下一首
 *   1 卡片 —— 36dp 圆角方封面 + 曲名/歌手两行 + 三键
 *   2 紧凑 —— 22dp 封面 + 单行曲名 + 三键，高 32dp
 *
 * 来源单选（点右侧小标签循环）：自动 / QQ / 酷狗 / Spotify / 网易。
 * 选定的 App 没在播就清空，不拿别的 App 顶上。
 */
public class MusicModule implements Module, OverlayModule {

    private static final String P_STYLE = "mod.music.style";
    private static final String[] STYLE_NAME = {"唱片", "卡片", "紧凑"};

    private Context ctx;
    private LinearLayout root;
    private BroadcastReceiver rx;

    private DiscView disc;
    private ImageView cover;
    private TextView title, artist, chip;
    private ImageView play;

    private int style;
    private Bitmap shownArt;

    /** 模块页里打开：当预览用，宽度锁 240dp，和悬浮窗里的比例一致。 */
    @Override
    public void mount(Activity act, ViewGroup container) {
        mount((Context) act, container);
    }

    @Override
    public void mount(Context host, ViewGroup slot) {
        if (root != null) return;
        ctx = host;
        root = new LinearLayout(host);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        int w = (host instanceof Activity)
                ? dp(240) : ViewGroup.LayoutParams.MATCH_PARENT;
        slot.addView(root, new ViewGroup.LayoutParams(
                w, ViewGroup.LayoutParams.WRAP_CONTENT));

        SharedPreferences sp = prefs();
        style = sp.getInt(P_STYLE, 0);
        if (style < 0 || style >= STYLE_NAME.length) style = 0;
        build();

        rx = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                refresh();
            }
        };
        IntentFilter f = new IntentFilter(Music.ACTION_MUSIC);
        if (Build.VERSION.SDK_INT >= 33) {
            host.registerReceiver(rx, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            host.registerReceiver(rx, f);
        }
        MusicWatcher.refreshIfConnected();
        refresh();
    }

    @Override
    public void unmount() {
        try {
            if (rx != null) ctx.unregisterReceiver(rx);
        } catch (Throwable ignored) {
        }
        rx = null;
        if (disc != null) disc.setSpin(false);
        if (root != null) root.removeAllViews();
        root = null;
        disc = null;
        cover = null;
        title = artist = chip = null;
        play = null;
    }

    // ---------------- 三套样式 ----------------

    private void build() {
        root.removeAllViews();
        disc = null;
        cover = null;
        title = artist = chip = null;
        play = null;
        shownArt = null;
        if (style == 0) buildRecord();
        else if (style == 1) buildCard();
        else buildStrip();
    }

    private void buildRecord() {
        root.setMinimumHeight(dp(42));
        disc = new DiscView(ctx);
        root.addView(disc, lp(dp(34), dp(34)));
        bindCover(disc, 34);

        LinearLayout btns = new LinearLayout(ctx);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dp(30), 1f);
        blp.leftMargin = dp(4);
        root.addView(btns, blp);
        addButton(btns, R.drawable.ic_prev, 30, new Runnable() {
            @Override
            public void run() {
                Music.prev(ctx);
            }
        });
        play = addButton(btns, R.drawable.ic_play, 30, new Runnable() {
            @Override
            public void run() {
                doToggle();
            }
        });
        addButton(btns, R.drawable.ic_next, 30, new Runnable() {
            @Override
            public void run() {
                Music.next(ctx);
            }
        });
        chip = makeChip();
        root.addView(chip, wrap());
    }

    private void buildCard() {
        root.setMinimumHeight(dp(48));
        cover = new ImageView(ctx);
        cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(cover, lp(dp(36), dp(36)));
        bindCover(cover, 36);

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        clp.leftMargin = dp(6);
        clp.rightMargin = dp(4);
        root.addView(col, clp);

        title = new TextView(ctx);
        title.setTextSize(11);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setTextColor(0xFFEDF2F7);
        col.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        artist = new TextView(ctx);
        artist.setTextSize(9);
        artist.setSingleLine(true);
        artist.setEllipsize(android.text.TextUtils.TruncateAt.END);
        artist.setTextColor(0xFF8C96A4);
        col.addView(artist, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout btns = new LinearLayout(ctx);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(btns, lp(dp(66), dp(30)));
        addButton(btns, R.drawable.ic_prev, 22, new Runnable() {
            @Override
            public void run() {
                Music.prev(ctx);
            }
        });
        play = addButton(btns, R.drawable.ic_play, 22, new Runnable() {
            @Override
            public void run() {
                doToggle();
            }
        });
        addButton(btns, R.drawable.ic_next, 22, new Runnable() {
            @Override
            public void run() {
                Music.next(ctx);
            }
        });
        chip = makeChip();
        root.addView(chip, wrap());
    }

    private void buildStrip() {
        root.setMinimumHeight(dp(32));
        cover = new ImageView(ctx);
        cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(cover, lp(dp(22), dp(22)));
        bindCover(cover, 22);

        title = new TextView(ctx);
        title.setTextSize(10);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setTextColor(0xFFEDF2F7);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, dp(20), 1f);
        tlp.leftMargin = dp(5);
        root.addView(title, tlp);

        LinearLayout btns = new LinearLayout(ctx);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(btns, lp(dp(60), dp(28)));
        addButton(btns, R.drawable.ic_prev, 20, new Runnable() {
            @Override
            public void run() {
                Music.prev(ctx);
            }
        });
        play = addButton(btns, R.drawable.ic_play, 20, new Runnable() {
            @Override
            public void run() {
                doToggle();
            }
        });
        addButton(btns, R.drawable.ic_next, 20, new Runnable() {
            @Override
            public void run() {
                Music.next(ctx);
            }
        });
        chip = makeChip();
        root.addView(chip, wrap());
    }

    // ---------------- 交互 ----------------

    private void bindCover(View v, int sizeDp) {
        press(v, new Runnable() {
            @Override
            public void run() {
                if (!Music.granted(ctx)) {
                    FloatingService.bubble(ctx, "给 PenFix 通知使用权才能读封面");
                    Music.openGrant(ctx);
                    return;
                }
                doToggle();
            }
        }, new Runnable() {
            @Override
            public void run() {
                cycleStyle();
            }
        });
    }

    private void doToggle() {
        Music.toggle(ctx);
        if (!Music.granted(ctx)) Music.playing = !Music.playing;
        refresh();
    }

    private void cycleStyle() {
        style = (style + 1) % STYLE_NAME.length;
        prefs().edit().putInt(P_STYLE, style).apply();
        build();
        refresh();
        FloatingService.bubble(ctx, "音乐样式：" + STYLE_NAME[style]);
    }

    private TextView makeChip() {
        TextView t = new TextView(ctx);
        t.setTextSize(9);
        t.setTextColor(0xFFB9C4D0);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(5), dp(2), dp(5), dp(2));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x1FFFFFFF);
        g.setCornerRadius(dp(8));
        t.setBackground(g);
        t.setText(Music.srcShort(ctx));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.leftMargin = dp(4);
        t.setLayoutParams(p);
        press(t, new Runnable() {
            @Override
            public void run() {
                int i = Music.cycleSrc(ctx);
                if (chip != null) chip.setText(Music.srcShort(ctx));
                FloatingService.bubble(ctx, "来源：" + Music.SRC_FULL[i]);
                refresh();
            }
        }, new Runnable() {
            @Override
            public void run() {
                Music.openGrant(ctx);
            }
        });
        return t;
    }

    private ImageView addButton(LinearLayout parent, int icon, int sizeDp, final Runnable r) {
        ImageView iv = new ImageView(ctx);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setImageResource(icon);
        iv.setPadding(dp(5), dp(5), dp(5), dp(5));
        parent.addView(iv, new LinearLayout.LayoutParams(0, dp(sizeDp), 1f));
        press(iv, r, null);
        return iv;
    }

    /** 按下缩 0.9，抬起回弹并触发；按住 500ms 触发 onLong 且不再触发点击。 */
    private void press(final View v, final Runnable onTap, final Runnable onLong) {
        final int slop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        v.setOnTouchListener(new View.OnTouchListener() {
            float dx, dy;
            boolean longFired;
            final Runnable fire = new Runnable() {
                @Override
                public void run() {
                    longFired = true;
                    if (onLong != null) onLong.run();
                }
            };

            @Override
            public boolean onTouch(View view, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        dx = e.getX();
                        dy = e.getY();
                        longFired = false;
                        view.animate().scaleX(0.9f).scaleY(0.9f).setDuration(110).start();
                        if (onLong != null) view.postDelayed(fire, 500);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(e.getX() - dx) > slop || Math.abs(e.getY() - dy) > slop) {
                            view.removeCallbacks(fire);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        view.removeCallbacks(fire);
                        view.animate().scaleX(1f).scaleY(1f).setDuration(150).start();
                        if (!longFired && onTap != null) onTap.run();
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        view.removeCallbacks(fire);
                        view.animate().scaleX(1f).scaleY(1f).setDuration(150).start();
                        return true;
                }
                return false;
            }
        });
        v.setClickable(true);
    }

    // ---------------- 刷新 ----------------

    private void refresh() {
        if (root == null) return;
        boolean granted = Music.granted(ctx);

        if (disc != null) {
            disc.setArt(Music.art);
            disc.setSpin(Music.playing);
        }
        if (cover != null) {
            Bitmap a = Music.art;
            if (a != shownArt) {
                shownArt = a;
                cover.setImageBitmap(a == null ? placeholder(dp(36)) : rounded(a, dp(36), dp(10)));
            }
        }
        if (play != null) {
            play.setImageResource(Music.playing ? R.drawable.ic_pause : R.drawable.ic_play);
        }
        if (title != null) {
            if (!granted) title.setText("未授权 · 点封面");
            else if (!Music.has) title.setText("没有在放歌");
            else title.setText(Music.title == null || Music.title.length() == 0 ? "未知曲目" : Music.title);
        }
        if (artist != null) {
            if (!granted) artist.setText("通知使用权");
            else artist.setText(Music.artist == null ? "" : Music.artist);
        }
        if (chip != null) chip.setText(Music.srcShort(ctx));
    }

    // ---------------- 画图 ----------------

    private Bitmap rounded(Bitmap src, int size, float radius) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        BitmapShader sh = new BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        float sc = Math.max((float) size / src.getWidth(), (float) size / src.getHeight());
        m.setScale(sc, sc);
        m.postTranslate((size - src.getWidth() * sc) / 2f, (size - src.getHeight() * sc) / 2f);
        sh.setLocalMatrix(m);
        p.setShader(sh);
        c.drawRoundRect(new RectF(0, 0, size, size), radius, radius, p);
        return out;
    }

    private Bitmap placeholder(int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF1B222B);
        float r = size / 2f;
        c.drawCircle(r, r, r, p);
        p.setColor(0x88FFFFFF);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(r * 1.1f);
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText("\u266A", r, r - (fm.ascent + fm.descent) / 2f, p);
        return out;
    }

    // ---------------- 小工具 ----------------

    private SharedPreferences prefs() {
        return ctx.getSharedPreferences(FloatingService.PREFS, Context.MODE_PRIVATE);
    }

    private int dp(int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    private LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    private LinearLayout.LayoutParams wrap() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.leftMargin = dp(4);
        return p;
    }
}
