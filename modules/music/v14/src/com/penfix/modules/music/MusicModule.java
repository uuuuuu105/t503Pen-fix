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
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.penfix.DiscView;
import com.penfix.Theme;

import org.json.JSONArray;
import org.json.JSONObject;
import com.penfix.FloatingService;
import com.penfix.Music;
import com.penfix.NetEase;
import com.penfix.Player;
import com.penfix.MusicWatcher;
import com.penfix.R;
import com.penfix.module.Module;
import com.penfix.module.OverlayModule;

/**
 * 悬浮窗音乐模块 v14。
 * v6：胶囊收起时整条折成 26dp 细条（封面 + 曲名 + 播放键），窗口展开再还原成完整样式。
 * 悬浮窗里是控制条；模块页里是「网易云歌单」面板：粘歌单链接、存 cookie、点歌用 PenFix 自己播。
 * v4：悬浮窗状态不再只看通知栏——PenFix 自己播时用 Player 的封面 / 播放态，按钮图标才会跟着变。
 *
 * v14：新增播放顺序（乱序/顺序/循环），并把悬浮窗三键放大。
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

    /** 跟宿主走日夜：宿主设置页用的是这套色，模块不能写死白字。 */
    /** 只有模块页（Activity）跟日夜；悬浮窗底色是用户自己配的深色，字必须保持浅色，
     *  否则日间主题下就成了深底深字。 */
    private int cText() {
        return page && !Theme.dark(ctx) ? 0xFF131A22 : 0xFFEDF2F7;
    }

    private int cSub() {
        return page && !Theme.dark(ctx) ? 0xFF6C7887 : 0xFF8C96A4;
    }

    /** 模块页的按钮跟宿主 GhostAction 一个样式，别用系统默认灰块。 */
    private void action(Button b) {
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTextColor(cText());
        b.setBackground(Theme.ghost(ctx, 12));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(36));
        b.setMinimumHeight(dp(36));
        b.setPadding(dp(14), 0, dp(14), 0);
        b.setStateListAnimator(null);
    }

    private void tintIcon(ImageView iv) {
        if (iv != null) iv.setColorFilter(page && !Theme.dark(ctx) ? 0xFF39424D : 0xFFE6EDF4);
    }

    /** 曲名过长就在固定宽度里跑马灯，不省略成 "…"。 */
    private void kickMarquee(TextView t) {
        if (t == null) return;
        t.setSelected(false);
        t.setSelected(true);
    }

    private void marquee(TextView t) {
        t.setSingleLine(true);
        t.setHorizontallyScrolling(true);
        t.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        t.setMarqueeRepeatLimit(-1);
        t.setSelected(true);
    }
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

    /** 折叠态由宿主驱动：窗口收起 → true。不是用户设置，所以不落盘。 */
    private boolean folded;
    private TextView chipTitle;
    private ImageView chipPlay;
    private DiscView chipDisc;

    private boolean page;
    private Button orderBtn;
    private TextView pageStatus;
    private ListView libList;
    private TextView libTitle, libCount, volLabel;
    private final java.util.List<NetEase.Song> lib = new java.util.ArrayList<NetEase.Song>();
    private ImageView pageArt;
    private TextView pageTitle, pageArtist;
    private EditText etLink, etCookie;

    /** 模块页里打开：当预览用，宽度锁 240dp，和悬浮窗里的比例一致。 */
    @Override
    public void mount(Activity act, ViewGroup container) {
        mount((Context) act, container);
    }

    @Override
    public void mount(Context host, ViewGroup slot) {
        if (root != null) return;
        ctx = host;
        if (!hostAtLeast(host, 3, 16, 51)) {
            TextView tv = new TextView(host);
            tv.setText("音乐模块 v14 需要 PenFix 3.16.51 以上（播放顺序接口），先升级宿主再挂载");
            tv.setTextSize(12);
            tv.setTextColor(0xFFFFB4A9);
            tv.setPadding(dp(6), dp(8), dp(6), dp(8));
            slot.addView(tv);
            return;
        }
        page = host instanceof Activity;
        root = new LinearLayout(host);
        root.setGravity(Gravity.CENTER_VERTICAL);
        slot.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (page) {
            buildPage();
        } else {
            root.setOrientation(LinearLayout.HORIZONTAL);
            SharedPreferences sp = prefs();
            style = sp.getInt(P_STYLE, 0);
            if (style < 0 || style >= STYLE_NAME.length) style = 0;
            build();
        }

        rx = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                refresh();
            }
        };
        IntentFilter f = new IntentFilter(Music.ACTION_MUSIC);
        f.addAction(Player.ACTION_STATE);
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
        if (chipDisc != null) chipDisc.setSpin(false);
        chipTitle = null;
        chipPlay = null;
        chipDisc = null;
        folded = false;
        if (root != null) root.removeAllViews();
        root = null;
        disc = null;
        cover = null;
        title = artist = chip = null;
        play = null;
    }

    // ---------------- 折叠 ----------------

    /** 宿主反射调用：窗口收起时折成一条，展开时还原完整样式。 */
    public void setFolded(boolean f) {
        if (page || root == null || folded == f) return;
        folded = f;
        rebuild(true);
    }

    private void rebuild(boolean animate) {
        if (root == null) return;
        int from = root.getHeight();
        root.removeAllViews();
        disc = null;
        cover = null;
        title = artist = chip = null;
        play = null;
        chipTitle = null;
        chipPlay = null;
        chipDisc = null;
        shownArt = null;

        if (folded) buildChip();
        else build();
        refresh();
        if (animate) {
            root.setAlpha(0f);
            root.setScaleX(0.985f);
            root.setScaleY(folded ? 0.92f : 0.96f);
            root.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180)
                    .setInterpolator(new PathInterpolator(0.23f, 1f, 0.32f, 1f)).start();
        }

        final ViewGroup.LayoutParams lp = root.getLayoutParams();
        if (lp == null) {
            FloatingService.relayoutNow();
            return;
        }
        if (!animate || from <= 0) {
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            root.setLayoutParams(lp);
            FloatingService.relayoutNow();
            return;
        }
        int w = root.getWidth();
        if (w <= 0) w = dp(200);
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        final int to = root.getMeasuredHeight();
        lp.height = from;
        root.setLayoutParams(lp);
        ValueAnimator va = ValueAnimator.ofInt(from, to);
        va.setDuration(200);
        va.setInterpolator(new PathInterpolator(0.23f, 1f, 0.32f, 1f));
        va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                int v = (Integer) a.getAnimatedValue();
                lp.height = v;
                root.setLayoutParams(lp);
                FloatingService.relayoutNow();
            }
        });
        va.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator a) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                root.setLayoutParams(lp);
                FloatingService.relayoutNow();
            }
        });
        va.start();
    }

    /** 折叠态：26dp 一条，点封面或播放键都算播放/暂停。 */
    private void buildChip() {
        root.setMinimumHeight(dp(30));
        root.setGravity(Gravity.CENTER_VERTICAL);

        chipDisc = new DiscView(ctx);
        root.addView(chipDisc, lp(dp(22), dp(22)));
        chipDisc.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                doPlayPause();
            }
        });

        chipTitle = new TextView(ctx);
        chipTitle.setTextSize(11);
        marquee(chipTitle);
        chipTitle.setTextColor(cText());
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(6);
        tlp.rightMargin = dp(2);
        root.addView(chipTitle, tlp);

        chipPlay = new ImageView(ctx);
        chipPlay.setImageResource(R.drawable.ic_play);
        tintIcon(chipPlay);
        chipPlay.setPadding(dp(4), dp(4), dp(4), dp(4));
        root.addView(chipPlay, lp(dp(32), dp(32)));
        chipPlay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                doPlayPause();
            }
        });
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
        root.setMinimumHeight(dp(48));
        disc = new DiscView(ctx);
        root.addView(disc, lp(dp(36), dp(36)));
        bindCover(disc, 36);

        LinearLayout btns = new LinearLayout(ctx);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        blp.leftMargin = dp(4);
        root.addView(btns, blp);
        addButton(btns, R.drawable.ic_prev, 36, new Runnable() {
            @Override
            public void run() {
                doPrev();
            }
        });
        play = addButton(btns, R.drawable.ic_play, 36, new Runnable() {
            @Override
            public void run() {
                doPlayPause();
            }
        });
        addButton(btns, R.drawable.ic_next, 36, new Runnable() {
            @Override
            public void run() {
                doNext();
            }
        });
        chip = makeChip();
        root.addView(chip, wrap());
    }

    private void buildCard() {
        root.setMinimumHeight(dp(52));
        cover = new ImageView(ctx);
        cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(cover, lp(dp(38), dp(38)));
        bindCover(cover, 38);

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        clp.leftMargin = dp(6);
        clp.rightMargin = dp(4);
        root.addView(col, clp);

        title = new TextView(ctx);
        title.setTextSize(11);
        marquee(title);
        title.setTextColor(cText());
        col.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        artist = new TextView(ctx);
        artist.setTextSize(9);
        artist.setSingleLine(true);
        artist.setEllipsize(TextUtils.TruncateAt.END);
        artist.setTextColor(cSub());
        col.addView(artist, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout btns = new LinearLayout(ctx);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(btns, lp(dp(90), dp(30)));
        addButton(btns, R.drawable.ic_prev, 30, new Runnable() {
            @Override
            public void run() {
                doPrev();
            }
        });
        play = addButton(btns, R.drawable.ic_play, 30, new Runnable() {
            @Override
            public void run() {
                doPlayPause();
            }
        });
        addButton(btns, R.drawable.ic_next, 30, new Runnable() {
            @Override
            public void run() {
                doNext();
            }
        });
        chip = makeChip();
        root.addView(chip, wrap());
    }

    private void buildStrip() {
        root.setMinimumHeight(dp(38));
        cover = new ImageView(ctx);
        cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(cover, lp(dp(24), dp(24)));
        bindCover(cover, 24);

        title = new TextView(ctx);
        title.setTextSize(10);
        marquee(title);
        title.setTextColor(cText());
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, dp(24), 1f);
        tlp.leftMargin = dp(5);
        root.addView(title, tlp);

        LinearLayout btns = new LinearLayout(ctx);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(btns, lp(dp(84), dp(34)));
        addButton(btns, R.drawable.ic_prev, 28, new Runnable() {
            @Override
            public void run() {
                doPrev();
            }
        });
        play = addButton(btns, R.drawable.ic_play, 28, new Runnable() {
            @Override
            public void run() {
                doPlayPause();
            }
        });
        addButton(btns, R.drawable.ic_next, 28, new Runnable() {
            @Override
            public void run() {
                doNext();
            }
        });
        chip = makeChip();
        root.addView(chip, wrap());
    }

    /** 模块会被旧宿主拉到，碰到没有 Player.art 的版本就明说，别抛 NoSuchFieldError 装死。 */
    private boolean hostAtLeast(Context c, int a, int b, int d) {
        try {
            String v = c.getPackageManager().getPackageInfo("com.penfix", 0).versionName;
            String[] p = v.split("\\.");
            int[] n = new int[]{0, 0, 0};
            for (int i = 0; i < 3 && i < p.length; i++) {
                StringBuilder sb = new StringBuilder();
                for (int k = 0; k < p[i].length(); k++) {
                    char ch = p[i].charAt(k);
                    if (ch < '0' || ch > '9') break;
                    sb.append(ch);
                }
                n[i] = sb.length() == 0 ? 0 : Integer.parseInt(sb.toString());
            }
            if (n[0] != a) return n[0] > a;
            if (n[1] != b) return n[1] > b;
            return n[2] >= d;
        } catch (Throwable t) {
            return true;
        }
    }

    // ---------------- 模块页：网易云歌单 ----------------

    private void buildPage() {
        root.setOrientation(LinearLayout.VERTICAL);

        LinearLayout hRow = new LinearLayout(ctx);
        hRow.setOrientation(LinearLayout.HORIZONTAL);
        hRow.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(hRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView h = new TextView(ctx);
        h.setText("网易云歌单");
        h.setTextSize(14);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setTextColor(cText());
        hRow.addView(h, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        orderBtn = new Button(ctx);
        action(orderBtn);
        orderBtn.setText(Player.orderLabel(ctx));
        orderBtn.setContentDescription("播放顺序");
        orderBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int o = Player.cycleOrder(ctx);
                orderBtn.setText(Player.ORDER_NAME[o]);
                FloatingService.bubble(ctx, "播放顺序：" + Player.ORDER_NAME[o]);
            }
        });
        hRow.addView(orderBtn);

        LinearLayout panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.HORIZONTAL);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        panel.setBackground(Theme.ghost(ctx, 10));
        int pad = dp(8);
        panel.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(8);
        plp.bottomMargin = dp(2);
        root.addView(panel, plp);

        pageArt = new ImageView(ctx);
        pageArt.setScaleType(ImageView.ScaleType.FIT_CENTER);
        panel.addView(pageArt, lp(dp(44), dp(44)));

        LinearLayout pcol = new LinearLayout(ctx);
        pcol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams pclp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        pclp.leftMargin = dp(8);
        panel.addView(pcol, pclp);

        pageTitle = new TextView(ctx);
        pageTitle.setTextSize(13);
        pageTitle.setTypeface(Typeface.DEFAULT_BOLD);
        pageTitle.setTextColor(cText());
        marquee(pageTitle);
        pcol.addView(pageTitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        pageArtist = new TextView(ctx);
        pageArtist.setTextSize(10);
        pageArtist.setTextColor(cSub());
        pageArtist.setSingleLine(true);
        pageArtist.setEllipsize(TextUtils.TruncateAt.END);
        pcol.addView(pageArtist, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout r1 = new LinearLayout(ctx);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        r1.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams r1lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r1lp.topMargin = dp(8);
        root.addView(r1, r1lp);

        etLink = new EditText(ctx);
        etLink.setHint("歌单链接或 ID");
        etLink.setTextColor(cText());
        etLink.setHintTextColor(cSub());
        etLink.setText(prefs().getString("mod.music.link", ""));
        etLink.setTextSize(12);
        etLink.setTextColor(cText());
        etLink.setHintTextColor(cSub());
        etLink.setSingleLine(true);
        r1.addView(etLink, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button load = new Button(ctx);
        load.setText("载入");
        action(load);
        r1.addView(load);

        LinearLayout r2 = new LinearLayout(ctx);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        r2.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2lp.topMargin = dp(4);
        root.addView(r2, r2lp);

        etCookie = new EditText(ctx);
        etCookie.setHint("MUSIC_U=…（留空只放免费曲目）");
        etCookie.setTextColor(cText());
        etCookie.setHintTextColor(cSub());
        etCookie.setTextSize(11);
        etCookie.setTextColor(cText());
        etCookie.setHintTextColor(cSub());
        etCookie.setSingleLine(true);
        r2.addView(etCookie, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button save = new Button(ctx);
        save.setText("存 cookie");
        action(save);
        r2.addView(save);

        pageStatus = new TextView(ctx);
        pageStatus.setTextSize(11);
        pageStatus.setTextColor(cSub());
        pageStatus.setPadding(0, dp(6), 0, dp(6));
        root.addView(pageStatus, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 独立音量：只改 Player 的 MediaPlayer 增益，不动系统媒体音量
        LinearLayout volRow = new LinearLayout(ctx);
        volRow.setOrientation(LinearLayout.HORIZONTAL);
        volRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams vrlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vrlp.topMargin = dp(2);
        root.addView(volRow, vrlp);

        volLabel = new TextView(ctx);
        volLabel.setTextSize(11);
        volLabel.setTextColor(cSub());
        final int v0 = Math.round(Player.volume(ctx) * 100);
        volLabel.setText("音量 " + v0 + "%");
        volRow.addView(volLabel, wrap());

        SeekBar vol = new SeekBar(ctx);
        int accent = Theme.accent(ctx);
        vol.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));
        vol.setThumbTintList(android.content.res.ColorStateList.valueOf(accent));
        vol.setMax(100);
        vol.setProgress(v0);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(0, dp(32), 1f);
        vlp.leftMargin = dp(8);
        volRow.addView(vol, vlp);
        vol.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                volLabel.setText("音量 " + p + "%");
                if (fromUser) Player.setVolume(ctx, p / 100f);
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {
                Player.setVolume(ctx, sb.getProgress() / 100f);
            }
        });

        // 圆角卡：标题 + 自带滚动条的列表
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Theme.ghost(ctx, 12));
        card.setPadding(dp(10), dp(8), dp(6), dp(8));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = dp(10);
        root.addView(card, cardLp);

        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(head, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        libTitle = new TextView(ctx);
        libTitle.setTextSize(13);
        libTitle.setTypeface(Typeface.DEFAULT_BOLD);
        libTitle.setTextColor(cText());
        libTitle.setSingleLine(true);
        libTitle.setEllipsize(TextUtils.TruncateAt.END);
        head.addView(libTitle, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        libCount = new TextView(ctx);
        libCount.setTextSize(11);
        libCount.setTextColor(cSub());
        LinearLayout.LayoutParams cntLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cntLp.leftMargin = dp(6);
        head.addView(libCount, cntLp);
        head.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                lib.clear();
                saveLib();
                renderLib("全部歌单");
                Toast.makeText(ctx, "已清空曲库", Toast.LENGTH_SHORT).show();
                return true;
            }
        });

        libList = new InnerList(ctx);
        libList.setDivider(null);
        libList.setDividerHeight(0);
        libList.setVerticalScrollBarEnabled(true);
        libList.setScrollbarFadingEnabled(false);
        libList.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        LinearLayout.LayoutParams listLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(300));
        listLp.topMargin = dp(4);
        card.addView(libList, listLp);

        final Handler hs = new Handler(Looper.getMainLooper());
        etLink.addTextChangedListener(new android.text.TextWatcher() {
            Runnable save = new Runnable() {
                @Override
                public void run() {
                    prefs().edit().putString("mod.music.link",
                            etLink.getText().toString().trim()).apply();
                }
            };

            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable e) {
                hs.removeCallbacks(save);
                hs.postDelayed(save, 400);
            }
        });

        String ck = NetEase.cookie(ctx);
        pageStatus.setText(ck.length() == 0
                ? "未存 cookie：只能播免费曲目" : "已存 cookie（" + ck.length() + " 字符）");

        load.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                loadPlaylist(etLink.getText().toString());
            }
        });
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String v2 = etCookie.getText().toString().trim();
                NetEase.setCookie(ctx, v2);
                etCookie.setText("");
                pageStatus.setText(v2.length() == 0
                        ? "已清空 cookie" : "cookie 已保存（" + v2.length() + " 字符）");
            }
        });

        loadLib();
        renderLib(prefs().getString("mod.music.libname", "全部歌单"));
    }

    private void loadPlaylist(final String q) {
        if (q == null || q.trim().length() == 0) {
            pageStatus.setText("先贴歌单链接或 id");
            return;
        }
        pageStatus.setText("拉取中…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final NetEase.Playlist pl = NetEase.playlist(ctx, q);
                    ((Activity) ctx).runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            mergePlaylist(pl);
                        }
                    });
                } catch (final Throwable t) {
                    ((Activity) ctx).runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            String m = t.getMessage();
                            pageStatus.setText("失败：" + (m == null ? t.getClass().getSimpleName() : m));
                        }
                    });
                }
            }
        }, "penfix-playlist").start();
    }

    /** 外部 ScrollView 会抢竖向手势；DOWN 时禁掉父级拦截，列表才能自己滚。 */
    private static class InnerList extends ListView {
        InnerList(Context c) { super(c); }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                ViewParent p = getParent();
                if (p != null) p.requestDisallowInterceptTouchEvent(true);
            }
            return super.onTouchEvent(e);
        }
    }

    // ---------------- 曲库：所有载入过的歌单并成一份 ----------------

    private void mergePlaylist(NetEase.Playlist pl) {
        if (libList == null) return;
        java.util.Set<Long> have = new java.util.HashSet<Long>();
        for (NetEase.Song s : lib) have.add(s.id);
        int add = 0;
        for (NetEase.Song s : pl.songs) {
            if (s.id > 0 && have.add(s.id)) {
                lib.add(s);
                add++;
            }
        }
        saveLib();
        prefs().edit().putString("mod.music.libname", pl.name).apply();
        renderLib(pl.name);
        pageStatus.setText("并入「" + pl.name + "」+ " + add + " 首，曲库共 " + lib.size() + " 首"
                + (pl.songs.size() < pl.total ? "（接口只给了 " + pl.songs.size() + "/" + pl.total + "）" : ""));
    }

    private void loadLib() {
        lib.clear();
        try {
            JSONArray a = new JSONArray(prefs().getString("mod.music.lib", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                NetEase.Song s = new NetEase.Song();
                s.id = o.optLong("id", 0);
                s.name = o.optString("name", "");
                s.artist = o.optString("artist", "");
                s.durMs = o.optLong("dur", 0);
                s.cover = o.optString("cover", "");
                if (s.id > 0) lib.add(s);
            }
        } catch (Throwable ignored) {
        }
    }

    private void saveLib() {
        JSONArray a = new JSONArray();
        int n = Math.min(lib.size(), 3000);
        for (int i = 0; i < n; i++) {
            NetEase.Song s = lib.get(i);
            JSONObject o = new JSONObject();
            try {
                o.put("id", s.id);
                o.put("name", s.name);
                o.put("artist", s.artist);
                o.put("dur", s.durMs);
                if (s.cover != null && s.cover.length() > 0) o.put("cover", s.cover);
            } catch (Throwable ignored) {
            }
            a.put(o);
        }
        prefs().edit().putString("mod.music.lib", a.toString()).apply();
    }

    private void renderLib(String title) {
        if (libList == null) return;
        libTitle.setText(title == null || title.length() == 0 ? "全部歌单" : title);
        libCount.setText(lib.size() + " 首");
        libList.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return lib.size(); }
            @Override public Object getItem(int i) { return lib.get(i); }
            @Override public long getItemId(int i) { return i; }

            @Override public View getView(int i, View cv, ViewGroup parent) {
                TextView row;
                if (cv instanceof TextView) {
                    row = (TextView) cv;
                } else {
                    row = new TextView(ctx);
                    row.setTextSize(12);
                    row.setTextColor(cText());
                    row.setSingleLine(true);
                    row.setEllipsize(TextUtils.TruncateAt.END);
                    row.setPadding(dp(2), dp(7), dp(4), dp(7));
                }
                NetEase.Song s = lib.get(i);
                row.setText((i + 1) + ". " + s.label());
                return row;
            }
        });
        libList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> a, View v, int i, long id) {
                Player.play(ctx, lib, i);
                pageStatus.setText("播放：" + lib.get(i).label());
            }
        });
    }

    // ---------------- 播放器 / 媒体键 分流 ----------------

    private void doPrev() {
        if (Player.active()) Player.prev(ctx);
        else Music.prev(ctx);
    }

    private void doNext() {
        if (Player.active()) Player.next(ctx);
        else Music.next(ctx);
    }

    private void doPlayPause() {
        if (Player.active()) {
            Player.toggle(ctx);
            refresh();
        } else {
            doToggle();
        }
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
                doPlayPause();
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
        rebuild(true);
        FloatingService.bubble(ctx, "音乐样式：" + STYLE_NAME[style]);
    }

    private TextView makeChip() {
        TextView t = new TextView(ctx);
        t.setTextSize(9);
        t.setTextColor(cSub());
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
        tintIcon(iv);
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
        if (orderBtn != null) orderBtn.setText(Player.orderLabel(ctx));
        boolean granted = Music.granted(ctx);
        boolean self = Player.active();
        boolean playing = self ? Player.playing : Music.playing;
        Bitmap art = self ? Player.art : Music.art;

        if (disc != null) {
            disc.setArt(art);
            disc.setSpin(playing);
        }
        if (cover != null) {
            Bitmap a = art;
            if (a != shownArt) {
                shownArt = a;
                cover.setImageBitmap(a == null ? placeholder(dp(36)) : rounded(a, dp(36), dp(10)));
            }
        }
        if (play != null) {
            play.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        }
        if (title != null) {
            if (self) {
                title.setText(Player.preparing ? "取流中…"
                        : (Player.title.length() == 0 ? "…" : Player.title));
            } else if (!granted) title.setText("未授权 · 点封面");
            else if (!Music.has) title.setText("没有在放歌");
            else title.setText(Music.title == null || Music.title.length() == 0 ? "未知曲目" : Music.title);
            kickMarquee(title);
        }
        if (artist != null) {
            if (self) artist.setText(Player.error.length() > 0 ? Player.error
                    : (Player.artist == null ? "" : Player.artist));
            else if (!granted) artist.setText("通知使用权");
            else artist.setText(Music.artist == null ? "" : Music.artist);
        }
        if (chip != null) chip.setText(self ? "内置" : Music.srcShort(ctx));

        if (pageTitle != null) {
            String pt, pa;
            if (self) {
                pt = Player.preparing ? "取流中…" : (Player.title.length() == 0 ? "…" : Player.title);
                pa = Player.artist == null ? "" : Player.artist;
            } else if (granted && Music.has) {
                pt = (Music.title == null || Music.title.length() == 0) ? "未知曲目" : Music.title;
                pa = Music.artist == null ? "" : Music.artist;
            } else {
                pt = "没有在放歌";
                pa = "";
            }
            pageTitle.setText(pt);
            pageArtist.setText(pa);
            kickMarquee(pageTitle);
            pageArt.setImageBitmap(art == null ? placeholder(dp(44)) : rounded(art, dp(44), dp(8)));
        }

        if (chipTitle != null) {
            String t;
            if (self) t = Player.title.length() == 0 ? "…" : Player.title;
            else if (Music.has) t = (Music.title == null || Music.title.length() == 0) ? "未知曲目" : Music.title;
            else t = "没有在放歌";
            chipTitle.setText(t);
            kickMarquee(chipTitle);
        }
        if (chipPlay != null) {
            chipPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
            tintIcon(chipPlay);
        }
        if (chipDisc != null) {
            chipDisc.setArt(art);
            chipDisc.setSpin(playing);
        }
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
