package com.penfix;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

/**
 * 悬浮窗 = 软件第二核心：一个可拖动的圆钮 + 展开式控制台。
 *
 * 定位模型：圆钮的屏幕坐标 ballX/ballY 是唯一事实来源，面板与气泡都用绝对坐标排布，
 * 展开/收起只改变窗口原点与子 view 的 margin，圆钮屏幕位置始终不变。
 * 水平方向按屏幕中线翻转（靠左向右长、靠右向左长），垂直方向超屏时贴边并对齐球底。
 */
public class FloatingService extends Service {

    public static final String ACTION_STOP = "com.penfix.action.STOP";
    public static final String ACTION_BUBBLE = "com.penfix.action.BUBBLE";
    /** 模块装/卸之后发这条，悬浮窗把槽位拆了重挂，不用重启悬浮窗。 */
    public static final String ACTION_MODULE = "com.penfix.action.MODULE";
    /** 模块窗/其它入口请求切换抬笔，和点主窗「抬笔」行同一套逻辑。 */
    public static final String ACTION_PEN_TOGGLE = "com.penfix.action.PEN_TOGGLE";

    /** 任何"该刷新了"的事件都发这条；悬浮窗不再靠定时轮询。 */
    public static final String ACTION_STATE = "com.penfix.action.STATE";
    public static final String ACTION_STYLE = "com.penfix.action.STYLE";

    public static final String P_WIN_PRESET = "win_preset";
    public static final String P_ON_COLOR = "win_on";
    public static final String P_OFF_COLOR = "win_off";
    public static final String P_WIN_BG = "win_bg";
    public static final String P_WIN_W = "win_w";
    public static final String P_WIN_R = "win_r";
    /** 3.16.43 首次启动把悬浮窗圆角迁移到 120dp；之后用户改过就尊重设置。 */
    public static final String P_WIN_R_120 = "win_r_120";
    public static final String P_RGB_ON = "rgb_on";
    public static final String P_RGB_W = "rgb_w";
    public static final String P_RGB_SPEED = "rgb_speed";

    public static final String P_WIN_ALPHA = "win_alpha";
    /** 浮岛分离（测试）：收起 / 展开 / 灵动岛各自保存宽度、圆角、不透明度。 */
    public static final String P_SPLIT = "win_split";
    public static final String P_EXP_W = "win_exp_w";
    public static final String P_EXP_R = "win_exp_r";
    public static final String P_EXP_A = "win_exp_a";
    public static final String P_ISL_W = "win_isl_w";
    public static final String P_ISL_R = "win_isl_r";
    public static final String P_ISL_A = "win_isl_a";
    /** 拖到顶部中间后静默多久收进灵动岛；默认 800ms。 */
    public static final String P_SNAP_DELAY = "snap_delay_ms";
    public static final int DEFAULT_SNAP_DELAY_MS = 800;
    /** 只点击、位置没变时，在移动等待上追加的时间；默认 1800ms。 */
    public static final String P_SNAP_CLICK_EXTRA = "snap_click_extra_ms";
    public static final int DEFAULT_SNAP_CLICK_EXTRA_MS = 1800;
    public static final String P_LAST_VERSION = "last_version";
    public static final String P_WIN_BASE = "win_base";

    /** 旧版默认 95% 几乎把背景图全盖住，迁移成 60%；用户明确改过的不动。 */
    public static int winAlpha(Context c) {
        int a = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(P_WIN_ALPHA, 55);
        if (a == 95) return 55;
        return Math.max(20, Math.min(100, a));
    }

    /** 3.16.43 起悬浮窗圆角默认 120dp；迁移只做一次，之后保留用户设置。 */
    public static int winRadius(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!sp.getBoolean(P_WIN_R_120, false)) {
            sp.edit().putInt(P_WIN_R, 120).putBoolean(P_WIN_R_120, true).apply();
        }
        return Math.max(0, Math.min(150, sp.getInt(P_WIN_R, 120)));
    }

    public static boolean splitOn(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(P_SPLIT, false);
    }

    /** 顶部中间静默吸附等待时间：0 表示立即；上限 2s，避免设置后像卡住。 */
    public static int snapDelayMs(Context c) {
        int v = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(P_SNAP_DELAY, DEFAULT_SNAP_DELAY_MS);
        return Math.max(0, Math.min(2000, v));
    }

    /** 只点击不移动时额外追加的等待：默认 1.8s，上限 3s。 */
    public static int snapClickExtraMs(Context c) {
        int v = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(P_SNAP_CLICK_EXTRA, DEFAULT_SNAP_CLICK_EXTRA_MS);
        return Math.max(0, Math.min(3000, v));
    }

    static int clampInt(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    static final int[] PRESETS = {0xFF2B4A78, 0xFF4A2C6B, 0xFF1F5A49, 0xFF6B3226};
    static final String[] PRESET_NAMES = {"靛蓝", "暮紫", "松绿", "砖褐"};

    public static void notifyStyle(Context c) {
        if (c == null) return;
        try {
            c.sendBroadcast(new Intent(ACTION_STYLE).setPackage(c.getPackageName()));
        } catch (Throwable ignored) {
        }
    }

    public static void notifyState(Context c) {
        if (c == null) return;
        try {
            c.sendBroadcast(new Intent(ACTION_STATE).setPackage(c.getPackageName()));
        } catch (Throwable ignored) {
        }
    }
    public static final String EXTRA_TEXT = "extra_text";

    public static final String EXTRA_DEVICE = "extra_device";
    public static final String EXTRA_TIMEOUT = "extra_timeout";

    public static final String PREFS = "penfix";
    public static final String KEY_DEVICE = "device";
    public static final String KEY_TIMEOUT = "timeout";

    public static final String P_ENABLED = "float_enabled";

    /** 悬浮窗总开关：插设备时用它决定要不要把主界面拉到前台。 */
    public static boolean enabled(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(P_ENABLED, false);
    }

    /** 岛动画模式：0 点弹出（双向收点/弹点）、1 交叉淡化（双向）、2 兼容（收起点 + 展开淡化）。 */
    public static final int ANIM_POINT = 0;
    public static final int ANIM_FADE = 1;
    public static final int ANIM_MIXED = 2;

    public static int islandAnimMode(Context c) {
        android.content.SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (sp.contains(P_ISLAND_ANIM_MODE)) {
            int v = sp.getInt(P_ISLAND_ANIM_MODE, ANIM_POINT);
            return (v >= ANIM_POINT && v <= ANIM_MIXED) ? v : ANIM_POINT;
        }
        // 老版本只有布尔开关，true 等价于「交叉淡化」
        if (sp.getBoolean(P_ISLAND_ANIM_LEGACY_65, false)) {
            sp.edit().putInt(P_ISLAND_ANIM_MODE, ANIM_FADE).apply();
            return ANIM_FADE;
        }
        return ANIM_POINT;
    }

    public static void setIslandAnimMode(Context c, int mode) {
        if (mode < ANIM_POINT || mode > ANIM_MIXED) mode = ANIM_POINT;
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putInt(P_ISLAND_ANIM_MODE, mode).apply();
    }

    /** 进岛（悬浮窗收起成岛）是否走交叉淡化。兼容模式这里是收成点。 */
    private boolean fadeOnEnter() {
        return islandAnimMode(this) == ANIM_FADE;
    }

    /** 出岛（岛展开成悬浮窗）是否走交叉淡化。兼容模式这里是交叉淡化。 */
    private boolean fadeOnExit() {
        int m = islandAnimMode(this);
        return m == ANIM_FADE || m == ANIM_MIXED;
    }

    /** 旧接口：等价于「当前的进出岛都走交叉淡化」，仅供老代码引用。 */
    public static boolean legacyIslandAnim(Context c) {
        return islandAnimMode(c) == ANIM_FADE;
    }

    public static final String P_ISLAND_ANIM_MODE = "island_anim_mode";
    public static final String P_ISLAND_ANIM_LEGACY_65 = "island_anim_legacy_65";
    public static final String P_SHOW_PENFIX = "float_show_penfix";
    public static final String P_SHOW_KB = "float_show_kb";
    public static final String P_SHOW_AREA = "float_show_area";
    public static final String P_BALL_X = "float_x";
    public static final String P_BALL_Y = "float_y";

    private WindowManager wm;
    private View root;
    private View btn;                    // 长条胶囊
    private TextView bubble;
    private TextView barLabel;
    private android.widget.ImageView avatar;
    private android.widget.ImageView chev;
    private int barH;
    private int barW;
    private android.widget.LinearLayout window;
    private RgbBorderView rgbBorder;
    private View header, body, rowPenfix, rowKb, dial;
    /** 贴顶吸附后的灵动岛胶囊；和 header/body 互斥显示。 */
    private View islandBox, islandDot;
    private TextView islandLabel, islandTime;
    /** 回收动画期间单独承载时间，避免 header 与 island 两份时间叠在一起。 */
    private TextView dockTime;
    private android.animation.ValueAnimator dockTimeAnim;
    private View islandRest;
    private TextView islandTicker;
    private final java.util.ArrayDeque<String> islandNotices =
            new java.util.ArrayDeque<String>();
    private boolean islandNoticeShowing;
    private Runnable islandNoticeHide;
    private String islandTickerText = "";
    private boolean islandTickerRolling;
    private boolean islandRestHiding;
    private Runnable islandLyricTick;
    private boolean islandMode = false;
    private int winWidthDp = 240;
    private android.animation.ValueAnimator islandAnim;
    /** 点弹出/收成点两阶段动画。 */
    private android.animation.ValueAnimator pointAnim;
    /** 普通窗/灵动岛各自使用同一套底板，避免灵岛阶段只剩矩形裁剪。 */
    private android.graphics.drawable.Drawable windowBgDrawable, islandBgDrawable;
    /** window 的圆角裁剪半径（px），保证气泡不会被画到圆角外面。 */
    private float windowClipRadiusPx;
    private View rowMusic;
    private FrameLayout musicSlot;
    private com.penfix.module.OverlayModule overlayMod;

    /** 模块独立悬浮窗：id -> 壳 / 实例，宿主统一增删。 */
    private final java.util.HashMap<String, ModuleWindowView> modWins =
            new java.util.HashMap<String, ModuleWindowView>();
    private final java.util.HashMap<String, com.penfix.module.WindowModule> modWinMods =
            new java.util.HashMap<String, com.penfix.module.WindowModule>();
    private DiscView musicDisc;
    private android.widget.ImageView musicPrev, musicPlay, musicNext;
    private Boolean musicPlayingShown;
    private TextView tvBattery, tvTime, tvPenfix, tvKb, tvEvents;
    private android.widget.ImageView hexPenfix, hexKb, dialChev;
    private BroadcastReceiver rxBattery, rxTime;
    private View topRest;
    private TextView tvMsg;
    private final java.util.ArrayDeque<String> msgQueue = new java.util.ArrayDeque<String>();
    private boolean msgShowing = false;
    private int winWidthPx = 0;
    private int onHex = 0x3DDC97, offHex = 0xF08A5D;
    private String batteryText = "电量 —";
    private final Runnable msgStep = new Runnable() {
        @Override
        public void run() {
            stepMessage();
        }
    };
    private final java.util.ArrayDeque<String> events = new java.util.ArrayDeque<String>();
    private View panel;
    private TextView stPenfix;
    private TextView stKb;
    private TextView stArea;
    private android.widget.Button btnPenfix;
    private android.widget.Button btnKb;

    private WindowManager.LayoutParams lp;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ScriptRunner runner = new ScriptRunner();

    private String device = "/dev/input/event17";
    private String timeoutSec = ScriptRunner.DEFAULT_TIMEOUT;

    // 圆的屏幕坐标（左上角，px）—— 唯一事实来源
    private int ballX = 0;
    private int ballY = 0;
    /** 窗口为了让出屏幕被临时上移的量（气泡/面板撑高时），不写回 ballY。 */
    private int winShiftY = 0;
    private static final int SNAP_TOP_DP = 24;
    public static final int ISLAND_W_DP = 168;
    private static final int ISLAND_H_DP = 40;
    /** 顶部中间触发带：以屏幕中线为中心的 32% 宽度。 */
    private static final float ISLAND_TRIGGER_FRAC = 0.16f;
    private android.animation.ValueAnimator snapAnim;
    /** 松手后等待吸附的挂起任务；新触摸/离开顶部会取消。 */
    private Runnable pendingSnap;
    private int ballSize;
    private int gap;
    private int panelWidth;

    private boolean expanded = false;
    /** 运行中的实例，模块要改自己的高度时用它请求窗口重排。 */
    private static FloatingService inst;
    private FrostedGlass glass;
    private BallDrawable ball;
    private View grpPenfix, grpKb, grpArea;
    private View railPenfix, railKb, railArea;
    private int railSel = 0;
    private boolean animating = false;
    private boolean grewRight = true;       // 面板朝哪边长
    private int panelTopScreen = 0;
    private int panelLeftScreen = 0;
    private int panelHeight = 0;

    private Runnable bubbleHide;
    private android.animation.ValueAnimator bubbleAnim;
    /** 灵动岛模式下气泡单独开一层 overlay，避免被 40dp 的岛高裁掉。 */
    private TextView islandBubble;
    private WindowManager.LayoutParams islandBubbleLp;
    private Runnable islandBubbleHide;
    private boolean islandBubbleWanted;
    private BroadcastReceiver stateRx;
    private boolean ticking = false;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        // 用户点过「完全退出」后 P_ENABLED 已置 false。若系统仍按粘性服务拉起，
        // 这里直接收尾，绝不再 showOverlay。先 startForeground 满足 O+ 的时限要求。
        if (!sp.getBoolean(P_ENABLED, false)) {
            startForegroundSafe();
            stopSelf();
            return;
        }
        inst = this;
        device = sp.getString(KEY_DEVICE, "/dev/input/event17");
        timeoutSec = sp.getString(KEY_TIMEOUT, ScriptRunner.DEFAULT_TIMEOUT);
        ballSize = dp(54);
        barH = dp(44);
        barW = dp(132);
        gap = dp(8);
        panelWidth = dp(300);
        int[] ss = ScreenSize.get(this, null);
        ballX = sp.getInt(P_BALL_X, dp(16));
        ballY = sp.getInt(P_BALL_Y, Math.min(dp(220), ss[1] / 3));
        startForegroundSafe();
        showOverlay();
        clampBall();
        relayout(false);
        startTicker();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(P_ENABLED, false)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null) {
            String action = intent.getAction();
            if (ACTION_STOP.equals(action)) {
                stopSelf();
                return START_NOT_STICKY;
            }
            if (ACTION_BUBBLE.equals(action)) {
                if (!getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(P_ENABLED, false)) {
                    stopSelf();
                    return START_NOT_STICKY;
                }
                showBubble(intent.getStringExtra(EXTRA_TEXT), 2600);
                refreshPanel();
                return START_STICKY;
            }
            String d = intent.getStringExtra(EXTRA_DEVICE);
            if (d != null && d.length() > 0) device = d;
            String t = intent.getStringExtra(EXTRA_TIMEOUT);
            if (t != null && t.length() > 0) timeoutSec = t;
        }
        refreshPanel();
        return START_STICKY;
    }

    /** 模块内部改了高度（折叠/展开）后调用，让 WindowManager 一帧内跟上。 */
    public static void relayoutNow() {
        final FloatingService s = inst;
        if (s == null) return;
        s.ui.post(new Runnable() {
            @Override
            public void run() {
                if (s.root != null) s.relayout(s.expanded);
            }
        });
    }

    @Override
    public void onDestroy() {
        if (inst == this) inst = null;
        try {
            stopForeground(true);
        } catch (Throwable ignored) {
        }
        try {
            if (stateRx != null) unregisterReceiver(stateRx);
        } catch (Throwable ignored) {
        }
        try {
            if (rxBattery != null) unregisterReceiver(rxBattery);
        } catch (Throwable ignored) {
        }
        try {
            if (rxTime != null) unregisterReceiver(rxTime);
        } catch (Throwable ignored) {
        }
        if (bubbleHide != null) {
            ui.removeCallbacks(bubbleHide);
            bubbleHide = null;
        }
        if (bubbleAnim != null) {
            bubbleAnim.cancel();
            bubbleAnim = null;
        }
        stopIslandLyricTicker();
        if (islandNoticeHide != null) {
            ui.removeCallbacks(islandNoticeHide);
            islandNoticeHide = null;
        }
        if (islandBubbleHide != null) {
            ui.removeCallbacks(islandBubbleHide);
            islandBubbleHide = null;
        }
        if (islandBubble != null && wm != null) {
            try {
                islandBubble.animate().cancel();
                wm.removeView(islandBubble);
            } catch (Throwable ignored) {
            }
        }
        islandBubble = null;
        islandBubbleLp = null;
        ui.removeCallbacksAndMessages(null);
        closeAllModuleWindows();
        if (overlayMod != null) {
            try {
                overlayMod.unmount();
            } catch (Throwable ignored) {
            }
            overlayMod = null;
        }
        runner.stop(this);
        if (root != null && wm != null) {
            try {
                wm.removeView(root);
            } catch (Exception ignored) {
            }
            root = null;
        }
        super.onDestroy();
    }

    // ---------------- 静态入口 ----------------

    /** 在圆钮右侧弹一条提示；悬浮窗未启用时忽略。 */
    public static void bubble(Context c, String text) {
        try {
            SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            if (!sp.getBoolean(P_ENABLED, false)) return;
            Intent i = new Intent(c, FloatingService.class);
            i.setAction(ACTION_BUBBLE);
            i.putExtra(EXTRA_TEXT, text);
            if (Build.VERSION.SDK_INT >= 26) {
                c.startForegroundService(i);
            } else {
                c.startService(i);
            }
        } catch (Exception ignored) {
        }
    }

    // ---------------- 悬浮窗 ----------------

    private void showOverlay() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        root = LayoutInflater.from(this).inflate(R.layout.floating_window, null);
        rgbBorder = (RgbBorderView) root.findViewById(R.id.rgb_border);
        window = (android.widget.LinearLayout) root.findViewById(R.id.window);
        header = root.findViewById(R.id.header);
        body = root.findViewById(R.id.window_body);
        topRest = root.findViewById(R.id.top_rest);
        tvMsg = (TextView) root.findViewById(R.id.tv_msg);
        tvBattery = (TextView) root.findViewById(R.id.tv_battery);
        tvTime = (TextView) root.findViewById(R.id.tv_time);
        tvPenfix = (TextView) root.findViewById(R.id.tv_penfix);
        tvKb = (TextView) root.findViewById(R.id.tv_kb);
        tvEvents = (TextView) root.findViewById(R.id.tv_events);
        hexPenfix = (android.widget.ImageView) root.findViewById(R.id.hex_penfix);
        hexKb = (android.widget.ImageView) root.findViewById(R.id.hex_kb);
        dial = root.findViewById(R.id.dial);
        dialChev = (android.widget.ImageView) root.findViewById(R.id.dial_chev);
        islandBox = root.findViewById(R.id.island);
        islandDot = root.findViewById(R.id.island_dot);
        islandLabel = (TextView) root.findViewById(R.id.island_label);
        islandTime = (TextView) root.findViewById(R.id.island_time);
        dockTime = (TextView) root.findViewById(R.id.dock_time);
        islandRest = root.findViewById(R.id.island_rest);
        islandTicker = (TextView) root.findViewById(R.id.island_ticker);
        rowPenfix = root.findViewById(R.id.row_penfix);
        rowKb = root.findViewById(R.id.row_kb);
        rowMusic = root.findViewById(R.id.row_music);
        musicSlot = (FrameLayout) root.findViewById(R.id.music_slot);
        musicDisc = (DiscView) root.findViewById(R.id.music_disc);
        musicPrev = (android.widget.ImageView) root.findViewById(R.id.music_prev);
        musicPlay = (android.widget.ImageView) root.findViewById(R.id.music_play);
        musicNext = (android.widget.ImageView) root.findViewById(R.id.music_next);
        bubble = (TextView) root.findViewById(R.id.bubble);

        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;

        applyStyle();

        try {
            wm.addView(root, lp);
        } catch (Exception e) {
            toast("悬浮窗添加失败：" + e.getMessage());
            stopSelf();
            return;
        }
        stateRx = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                if (ACTION_STYLE.equals(i.getAction())) {
                    applyStyle();
                    relayout(expanded);
                    updateHud();
                } else if (ACTION_MODULE.equals(i.getAction())) {
                    remountOverlayModule();
                    syncModuleWindows();
                    relayout(expanded);
                } else if (ACTION_PEN_TOGGLE.equals(i.getAction())) {
                    togglePen();
                } else if (Music.ACTION_MUSIC.equals(i.getAction())) {
                    updateMusic();
                } else if (Player.ACTION_STATE.equals(i.getAction())) {
                    updateHud();
                    syncIslandContent();
                } else {
                    updateHud();
                }
            }
        };
        IntentFilter sf = new IntentFilter(ACTION_STATE);
        sf.addAction(ACTION_STYLE);
        sf.addAction(Music.ACTION_MUSIC);
        sf.addAction(Player.ACTION_STATE);
        sf.addAction(ACTION_MODULE);
        sf.addAction(ACTION_PEN_TOGGLE);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(stateRx, sf, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(stateRx, sf);
        }

        rxBattery = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                int lvl = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
                int sc = i.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
                if (lvl >= 0 && sc > 0 && tvBattery != null) {
                    batteryText = "电量 " + (lvl * 100 / sc) + "%";
                    tvBattery.setText(batteryText);
                }
            }
        };
        registerReceiver(rxBattery, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));

        rxTime = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                updateClock();
            }
        };
        registerReceiver(rxTime, new IntentFilter(Intent.ACTION_TIME_TICK));

        bindWindow();
        syncModuleWindows();
        ViewGroup.LayoutParams bl0 = body.getLayoutParams();
        bl0.height = 0;
        body.setLayoutParams(bl0);
        body.setVisibility(View.GONE);
        relayout(false);
        updateHud();
        MusicWatcher.refreshIfConnected();
        mountOverlayModule();
    }

    /** 模块装/卸后重挂槽位：先拆旧的，再按当前已装模块重新决定。 */
    private void remountOverlayModule() {
        if (overlayMod != null) {
            try {
                overlayMod.unmount();
            } catch (Throwable ignored) {
            }
            overlayMod = null;
        }
        if (musicSlot != null) musicSlot.removeAllViews();
        mountOverlayModule();
        MusicWatcher.refreshIfConnected();
    }

    public static void reloadModules(android.content.Context c) {
        try {
            c.sendBroadcast(new Intent(ACTION_MODULE));
        } catch (Throwable ignored) {
        }
    }

    /** 有 OverlayModule 就让位给它；没有/加载失败就退回内置那行。 */
    private void mountOverlayModule() {
        if (musicSlot == null) return;
        try {
            overlayMod = com.penfix.module.ModuleManager.loadOverlay(this);
        } catch (Throwable t) {
            overlayMod = null;
        }
        if (overlayMod == null) {
            // 没有（或没启用）音乐模块就什么都不显示：3.14.1 起不再回退内置行
            musicSlot.setVisibility(View.GONE);
            return;
        }
        try {
            if (rowMusic != null) rowMusic.setVisibility(View.GONE);
            musicSlot.setVisibility(View.VISIBLE);
            overlayMod.mount(this, musicSlot);
            applyMusicFold(!expanded);
        } catch (Throwable t) {
            overlayMod = null;
            musicSlot.removeAllViews();
            musicSlot.setVisibility(View.GONE);
            addEvent("音乐模块没挂上");
        }
    }

    /** 配色/圆角/宽度/透明度/背景图，全部来自设置页，改完发 ACTION_STYLE 立即生效。 */
    private static int blendRgb(int from, int to, float k) {
        int r = Math.round(((from >> 16) & 255) * (1 - k) + ((to >> 16) & 255) * k);
        int g = Math.round(((from >> 8) & 255) * (1 - k) + ((to >> 8) & 255) * k);
        int b = Math.round((from & 255) * (1 - k) + (to & 255) * k);
        return (r << 16) | (g << 8) | b;
    }

    /** 收起态（也是分离开启时的主体）宽度。 */
    private int normalWidthDp() {
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        int master = clampInt(sp.getInt(P_WIN_W, 240), 180, 340);
        if (!expanded || !splitOn(this)) return master;
        return clampInt(sp.getInt(P_EXP_W, master), 180, 340);
    }

    private int normalRadiusDp() {
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        int master = winRadius(this);
        if (!expanded || !splitOn(this)) return master;
        return clampInt(sp.getInt(P_EXP_R, master), 0, 150);
    }

    private int normalAlphaPct() {
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        int master = winAlpha(this);
        if (!expanded || !splitOn(this)) return master;
        return clampInt(sp.getInt(P_EXP_A, master), 20, 100);
    }

    /** 不分离时灵动岛仍是固定 168dp，圆角/不透明度跟随悬浮窗；分离后才独立。 */
    private int islandWidthDp() {
        if (!splitOn(this)) return ISLAND_W_DP;
        return clampInt(getSharedPreferences(PREFS, MODE_PRIVATE)
                .getInt(P_ISL_W, ISLAND_W_DP), 120, 340);
    }

    private int islandRadiusDp() {
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        int master = winRadius(this);
        if (!splitOn(this)) return master;
        return clampInt(sp.getInt(P_ISL_R, master), 0, 150);
    }

    private int islandAlphaPct() {
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        int master = winAlpha(this);
        if (!splitOn(this)) return master;
        return clampInt(sp.getInt(P_ISL_A, master), 20, 100);
    }

    private android.graphics.drawable.Drawable makeBg(android.graphics.Bitmap bg, int tint,
                                                       int rDp, int alphaPct) {
        int alpha = Math.round(255f * clampInt(alphaPct, 20, 100) / 100f);
        if (bg != null) {
            return new SkinDrawable(bg, dp(rDp), Math.min(alpha, 170) << 24);
        }
        return new FrostedGlass(getResources().getDisplayMetrics().density)
                .setRadiusDp(rDp, getResources().getDisplayMetrics().density)
                .setBaseTint((alpha << 24) | (tint & 0x00FFFFFF));
    }

    /** 让圆角真正裁剪子 view，气泡/提示条不会在大圆角时露到卡片外面。 */
    private void installWindowClip() {
        if (window == null) return;
        window.setClipToOutline(true);
        window.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline outline) {
                int w = v.getWidth(), h = v.getHeight();
                if (w <= 0 || h <= 0) return;
                android.graphics.RectF rf =
                        new android.graphics.RectF(0, 0, w, h);
                try {
                    outline.setConvexPath(Squircle.path(rf, windowClipRadiusPx));
                } catch (IllegalArgumentException e) {
                    // 个别 ROM 的 Path.isConvex 对采样曲线误判；退回普通圆角，绝不能崩。
                    outline.setRoundRect(0, 0, w, h,
                            Math.min(windowClipRadiusPx, Math.min(w, h) / 2f));
                }
            }
        });
        window.invalidateOutline();
    }

    private void applyStyle() {
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        int w = normalWidthDp();
        int r = normalRadiusDp();
        int a = normalAlphaPct();
        int preset = Math.max(0, Math.min(PRESETS.length - 1, sp.getInt(P_WIN_PRESET, 0)));
        int customBase = sp.getInt(P_WIN_BASE, 0);
        int tint = customBase != 0 ? customBase : PRESETS[preset];
        onHex = sp.getInt(P_ON_COLOR, 0x3DDC97);
        offHex = sp.getInt(P_OFF_COLOR, 0xF08A5D);

        int alpha = Math.round(255f * a / 100f);
        int base = (alpha << 24) | (tint & 0x00FFFFFF);

        if (rgbBorder != null) {
            boolean on = sp.getBoolean(P_RGB_ON, true);
            int bw = Math.max(1, Math.min(6, sp.getInt(P_RGB_W, 3)));
            int bs = Math.max(10, Math.min(200, sp.getInt(P_RGB_SPEED, 60)));
            rgbBorder.configure(r, bw, bs / 60f, on);
        }

        winWidthDp = w;
        ViewGroup.LayoutParams wlp = window.getLayoutParams();
        if (wlp != null) {
            wlp.width = dp(islandMode ? islandWidthDp() : w);
            wlp.height = islandMode ? dp(ISLAND_H_DP) : ViewGroup.LayoutParams.WRAP_CONTENT;
            window.setLayoutParams(wlp);
        }
        if (lp != null) lp.width = WindowManager.LayoutParams.WRAP_CONTENT;
        winWidthPx = dp(w);

        File f = new File(getFilesDir(), "win_bg.png");
        Bitmap bg = null;
        boolean wantBg = sp.getBoolean(P_WIN_BG, false) && f.exists();
        if (wantBg) {
            try {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath(), o);
                int sample = 1;
                while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= dp(w)) sample *= 2;
                android.graphics.BitmapFactory.Options o2 = new android.graphics.BitmapFactory.Options();
                o2.inSampleSize = sample;
                o2.inPreferredConfig = Bitmap.Config.ARGB_8888;
                bg = android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath(), o2);
            } catch (Throwable ignored) {
            }
        }
        windowBgDrawable = makeBg(bg, tint, r, a);
        islandBgDrawable = makeBg(bg, tint, islandRadiusDp(), islandAlphaPct());
        if (islandBgDrawable instanceof FrostedGlass) {
            ((FrostedGlass) islandBgDrawable).setHairlineColor(0x00000000);
        }
        if (bg == null && wantBg) addEvent("背景图读取失败，已回退纯色");
        applyModeBackgrounds();
        // 悬浮窗按钮：透明底但保留描边，只留图标；按压反馈仍走 scale 动画。
        if (dial != null) {
            int edge = blendRgb(tint, 0x000000, 0.42f);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            g.setColor(0x00000000);
            g.setStroke(dp(1), (Math.max(alpha, 150) << 24) | (edge & 0x00FFFFFF));
            dial.setBackground(g);
            if (dialChev != null) dialChev.setColorFilter(Theme.contrast(tint));
        }
        // 灵动岛文字跟随底板明暗，圆点跟随主题强调色。
        int ink = Theme.contrast(tint);
        if (islandLabel != null) islandLabel.setTextColor(ink);
        if (islandTime != null) islandTime.setTextColor(ink);
        if (islandTicker != null) islandTicker.setTextColor(ink);
        if (islandDot != null) {
            android.graphics.drawable.GradientDrawable dot = new android.graphics.drawable.GradientDrawable();
            dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            dot.setColor(Theme.accent(this));
            islandDot.setBackground(dot);
        }
        updateHud();
        Theme.squircleize(root);
    }

    /** 灵动岛阶段用 islandBox 自己的底板承接同一圆角，普通阶段交还给 window。 */
    private void applyModeBackgrounds() {
        if (window == null) return;
        if (islandMode) {
            // 过渡期间也由 window 独自承接底板，避免 window + islandBox 两层半透明叠加发黑。
            window.setBackground(islandBgDrawable);
            if (islandBox != null) islandBox.setBackground(null);
        } else {
            window.setBackground(windowBgDrawable);
            if (islandBox != null) islandBox.setBackground(null);
        }
        windowClipRadiusPx = dp(islandMode ? islandRadiusDp() : normalRadiusDp());
        installWindowClip();
        applyBubbleSafeInset();
        configureRgbForState();
        window.invalidate();
    }

    /** 圆角越大，底部气泡越容易被轮廓切到；把气泡往内收一点，至少保证文字可读。 */
    private void applyBubbleSafeInset() {
        if (bubble == null) return;
        ViewGroup.LayoutParams raw = bubble.getLayoutParams();
        if (!(raw instanceof ViewGroup.MarginLayoutParams)) return;
        ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) raw;
        int extra = Math.max(0, Math.min(dp(26), Math.round(windowClipRadiusPx / 4f)));
        int side = dp(14) + extra / 2;
        m.leftMargin = side;
        m.rightMargin = side;
        m.bottomMargin = dp(10) + extra;
        bubble.setLayoutParams(m);
    }

    private void configureRgbForState() {
        if (rgbBorder == null) return;
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        boolean on = sp.getBoolean(P_RGB_ON, true);
        int bw = Math.max(1, Math.min(6, sp.getInt(P_RGB_W, 3)));
        int bs = Math.max(10, Math.min(200, sp.getInt(P_RGB_SPEED, 60)));
        rgbBorder.configure(islandMode ? islandRadiusDp() : normalRadiusDp(),
                bw, bs / 60f, on);
        rgbBorder.setGlowEnabled(!islandMode);
    }

    private void bindWindow() {
        bindTapToggle(rowPenfix, new Runnable() {
            @Override
            public void run() {
                togglePen();
            }
        });
        bindTapToggle(rowKb, new Runnable() {
            @Override
            public void run() {
                Intent i = new Intent(FloatingService.this, KbService.class);
                if (KbService.isRunning() || KbConfig.wantRun(FloatingService.this)) {
                    i.setAction(KbService.ACTION_STOP);
                    startService(i);
                    addEvent("映射 已关闭");
                } else {
                    i.setAction(KbService.ACTION_START);
                    if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
                    else startService(i);
                    addEvent("映射 已开启");
                }
                ui.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        updateHud();
                        notifyState(FloatingService.this);
                    }
                }, 500);
            }
        });
        bindTapToggle(header, new Runnable() {
            @Override
            public void run() {
                setExpanded(!expanded, true);
            }
        });
        bindPress(musicDisc, new Runnable() {
            @Override
            public void run() {
                if (!Music.granted(FloatingService.this)) {
                    addEvent("打开通知使用权，授权后显示封面");
                    toast("给 PenFix 通知使用权才能读封面");
                    Music.openGrant(FloatingService.this);
                    return;
                }
                Music.toggle(FloatingService.this);
                ui.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        updateMusic();
                    }
                }, 260);
            }
        });
        bindPress(musicPlay, new Runnable() {
            @Override
            public void run() {
                Music.toggle(FloatingService.this);
                if (!Music.granted(FloatingService.this)) {
                    Music.playing = !Music.playing;
                }
                ui.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        updateMusic();
                    }
                }, 260);
            }
        });
        bindPress(musicPrev, new Runnable() {
            @Override
            public void run() {
                Music.prev(FloatingService.this);
            }
        });
        bindPress(musicNext, new Runnable() {
            @Override
            public void run() {
                Music.next(FloatingService.this);
            }
        });
        dial.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (islandAnim != null) return;
                cancelPendingSnap();
                setExpanded(!expanded, true);
                scheduleClickSnap(null);
            }
        });
        dial.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    cancelPendingSnap();
                    v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(120).start();
                } else if (e.getActionMasked() == MotionEvent.ACTION_UP
                        || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
                }
                return false;
            }
        });
        // 灵动岛整块点一下只回到普通收起态；展开 body 要再点一次 header/dial。
        if (islandBox != null) {
            islandBox.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (islandAnim == null) exitIslandToWindow();
                }
            });
            islandBox.setOnTouchListener(new View.OnTouchListener() {
                @Override
                public boolean onTouch(View v, MotionEvent e) {
                    if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                        v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(110).start();
                    } else if (e.getActionMasked() == MotionEvent.ACTION_UP
                            || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                        v.animate().scaleX(1f).scaleY(1f).setDuration(150).start();
                    }
                    return false;
                }
            });
        }
    }

    /** 小按钮的按压反馈：按下缩 0.9，抬起回弹并触发。 */
    private void bindPress(View v, final Runnable onTap) {
        if (v == null) return;
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    cancelPendingSnap();
                    view.animate().scaleX(0.9f).scaleY(0.9f).setDuration(110).start();
                } else if (a == MotionEvent.ACTION_UP) {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(150).start();
                    if (onTap != null) onTap.run();
                    scheduleClickSnap(view);
                } else if (a == MotionEvent.ACTION_CANCEL) {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(150).start();
                }
                return true;
            }
        });
    }

    /**
     * 同一个手势既当点击又当拖动。拖动时窗口保持当前展开状态，
     * 不再"一拖就缩回去"——那一下会让人以为窗口被重置了。
     */
    private void bindTapToggle(View v, final Runnable onTap) {
        if (v == null) return;
        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        v.setOnTouchListener(new View.OnTouchListener() {
            float downRawX, downRawY;
            int startX, startY;
            boolean moved, longPressed;
            Runnable longPress;

            @Override
            public boolean onTouch(View view, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        if (islandAnim != null) return true;
                        cancelPendingSnap();
                        if (snapAnim != null) snapAnim.cancel();
                        view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(120).start();
                        downRawX = e.getRawX();
                        downRawY = e.getRawY();
                        startX = ballX;
                        startY = ballY + winShiftY;
                        moved = false;
                        longPressed = false;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        int dx = (int) (e.getRawX() - downRawX);
                        int dy = (int) (e.getRawY() - downRawY);
                        if (!moved && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
                            moved = true;
                        }
                        if (moved) {
                            ballX = startX + dx;
                            ballY = startY + dy;
                            relayout(expanded);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        boolean up = e.getActionMasked() == MotionEvent.ACTION_UP;
                        view.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
                        if (!moved && up && onTap != null) {
                            onTap.run();
                            // 点击没改变位置也要能把顶部状态收成岛，但给它更长的静默时间。
                            persistPosition();
                            scheduleClickSnap(view);
                        } else if (moved) {
                            persistPosition();
                            boolean nearTop = ballY + winShiftY <= dp(SNAP_TOP_DP);
                            if (up && nearTop && isTopCenter()) {
                                // 不要立刻收岛：先让按压缩放回到 1，再等用户设定的时间。
                                scheduleSnap(view);
                            } else if (up && nearTop) {
                                snapToTop(view);
                            }
                        }
                        return true;
                }
                return false;
            }
        });
    }

    /** 单次点击后：只有窗口已经在顶部中间才起“点击追加”计时。 */
    private void scheduleClickSnap(View view) {
        if (islandMode) return;
        if (ballY + winShiftY > dp(SNAP_TOP_DP) || !isTopCenter()) return;
        scheduleSnap(view, snapClickExtraMs(this));
    }

    /** 顶部中间延迟吸附；期间再次触摸或拖走会取消。 */
    private void scheduleSnap(final View view) {
        scheduleSnap(view, 0);
    }

    private void scheduleSnap(final View view, int extraMs) {
        cancelPendingSnap();
        final int fromX = ballX;
        final int fromY = ballY;
        int delay = snapDelayMs(this) + Math.max(0, extraMs);
        if (delay <= 0) {
            snapToTop(view);
            return;
        }
        pendingSnap = new Runnable() {
            @Override
            public void run() {
                pendingSnap = null;
                if (islandMode || islandAnim != null || root == null) return;
                // 等待期间位置被改过（再次拖动、布局重新贴边）就不抢吸附。
                if (ballX != fromX || ballY != fromY) return;
                if (ballY + winShiftY > dp(SNAP_TOP_DP) || !isTopCenter()) return;
                snapToTop(view);
            }
        };
        ui.postDelayed(pendingSnap, delay);
    }

    private void cancelPendingSnap() {
        if (pendingSnap != null) {
            ui.removeCallbacks(pendingSnap);
            pendingSnap = null;
        }
    }

    /** 收岛会把 header 隐藏，若按压缩放动画没跑完，会停在 0.97；统一复位。 */
    private void resetPressedScale() {
        resetScale(header);
        resetScale(rowPenfix);
        resetScale(rowKb);
        resetScale(dial);
        resetScale(islandBox);
    }

    private void resetScale(View v) {
        if (v == null) return;
        v.animate().cancel();
        v.setPressed(false);
        v.setScaleX(1f);
        v.setScaleY(1f);
    }

    /** 靠近屏幕上沿松手：只有落在顶部中间才进灵动岛，两侧只贴边。 */
    private void snapToTop(View view) {
        if (islandMode) return;
        if (!isTopCenter()) {
            snapTopEdge(view);
            return;
        }
        if (view != null) view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
        enterIsland();
    }

    /** 顶部中央触发带：以屏幕中线为准，不要求窗口左边缘居中。 */
    private boolean isTopCenter() {
        int[] ss = ScreenSize.get(this, wm);
        int w = winWidthPx > 0 ? winWidthPx : dp(240);
        float center = ballX + w / 2f;
        float limit = Math.max(dp(72), ss[0] * ISLAND_TRIGGER_FRAC);
        return Math.abs(center - ss[0] / 2f) <= limit;
    }

    /** 顶部两侧：仍贴到 y=2，但保持普通悬浮窗，不缩成岛。 */
    private void snapTopEdge(View view) {
        int from = ballY;
        int to = dp(2);
        if (from == to) {
            persistPosition();
            return;
        }
        if (snapAnim != null) snapAnim.cancel();
        if (view != null) view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
        final android.animation.ValueAnimator va = android.animation.ValueAnimator.ofInt(from, to);
        va.setDuration(160);
        va.setInterpolator(new PathInterpolator(0.23f, 1f, 0.32f, 1f));
        va.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(android.animation.ValueAnimator a) {
                ballY = (Integer) a.getAnimatedValue();
                relayout(expanded);
            }
        });
        va.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                persistPosition();
            }
        });
        snapAnim = va;
        va.start();
    }

    /** 动画分发：点弹出 / 交叉淡化 / 兼容（收起点、展开淡化）。 */
    private void enterIsland() {
        if (fadeOnEnter()) {
            enterIslandLegacy();
        } else {
            enterIslandPoint();
        }
    }

    /** 3.16.65 保留方案：header 与岛交叉淡化，时间走 dock_time 覆盖层。 */
    private void enterIslandLegacy() {
        if (root == null || wm == null || islandMode) return;
        cancelPendingSnap();
        resetPressedScale();
        if (snapAnim != null) {
            snapAnim.cancel();
            snapAnim = null;
        }
        if (islandAnim != null) {
            islandAnim.cancel();
            islandAnim = null;
        }
        // 先把展开态收回，再按当前尺寸把窗口强制摆到屏幕水平中心，之后才允许收缩。
        if (expanded) setExpanded(false, false);
        hideBubble();
        expanded = false;
        int[] ss = ScreenSize.get(this, wm);
        int fromW = window.getWidth() > 0 ? window.getWidth() : dp(winWidthDp);
        int fromH = root.getHeight() > 0 ? root.getHeight() : dp(ISLAND_H_DP);
        int centerX = Math.max(dp(2), (ss[0] - fromW) / 2);
        if (ballX != centerX) {
            ballX = centerX;
            relayout(false);
        }
        int fromY = ballY;
        int fromX = ballX;
        islandMode = true;
        // 进岛一开始就切到岛底板 + 岛圆角，避免过渡期间露出普通窗口的整块底板。
        applyModeBackgrounds();
        resetIslandTicker();

        int toW = dp(islandWidthDp());
        int toH = dp(ISLAND_H_DP);
        int toY = dp(2);
        int toX = Math.max(dp(2), (ss[0] - toW) / 2);

        // header 先保持可见，和岛做交叉淡化；最后才切掉，避免“先清空再重载”的感觉。
        if (header != null) {
            header.animate().cancel();
            header.setVisibility(View.VISIBLE);
            header.setAlpha(1f);
        }
        if (body != null) body.setVisibility(View.GONE);
        if (bubble != null) bubble.setVisibility(View.GONE);
        if (islandBox != null) {
            islandBox.animate().cancel();
            islandBox.setVisibility(View.VISIBLE);
            islandBox.setAlpha(0f);
            ViewGroup.LayoutParams ilp = islandBox.getLayoutParams();
            if (ilp != null) {
                ilp.height = toH;
                islandBox.setLayoutParams(ilp);
            }
        }
        syncIslandContent();
        // 时间单独走覆盖层：从 header 时间的位置滑到岛内时间的位置，并灰→白。
        animateDockTime(true);
        if (islandBox != null) islandBox.animate().alpha(1f).setDuration(240).start();
        if (header != null) header.animate().alpha(0f).setDuration(240).start();
        animateWindowMode(fromW, fromH, fromY, fromX, toW, toH, toY, toX, true);
    }

    /** 退出动画分发。 */
    private void exitIslandToWindow() {
        if (fadeOnExit()) {
            exitIslandLegacy();
        } else {
            exitIslandPoint();
        }
    }

    /** 3.16.65 保留方案：岛与普通 header 反向交叉淡化。 */
    private void exitIslandLegacy() {
        if (root == null || wm == null || !islandMode) return;
        cancelPendingSnap();
        resetPressedScale();
        if (islandAnim != null) {
            islandAnim.cancel();
            islandAnim = null;
        }
        hideIslandBubble(false);
        islandMode = false;
        resetIslandTicker();
        expanded = false;
        // 退出时先保留岛底板/岛圆角，等窗口长大、header 接管后再换回普通底板。
        int[] ss = ScreenSize.get(this, wm);
        int fromW = window.getWidth() > 0 ? window.getWidth() : dp(ISLAND_W_DP);
        int fromH = root.getHeight() > 0 ? root.getHeight() : dp(ISLAND_H_DP);
        int fromY = ballY;
        int fromX = ballX;
        int toW = dp(winWidthDp);
        int toY = dp(2);

        if (islandBox != null) {
            islandBox.animate().cancel();
            islandBox.setVisibility(View.VISIBLE);
            islandBox.setAlpha(1f);
        }
        if (header != null) {
            header.animate().cancel();
            header.setVisibility(View.VISIBLE);
            header.setAlpha(0f);
        }
        if (body != null) body.setVisibility(View.GONE);
        if (tvTime != null) tvTime.setAlpha(0f);
        if (islandTime != null) islandTime.setAlpha(0f);
        animateDockTime(false);
        if (islandBox != null) islandBox.animate().alpha(0f).setDuration(240).start();
        if (header != null) header.animate().alpha(1f).setDuration(240).start();

        int targetH = measureNormalHeight(toW);
        int toX = Math.max(dp(2), (ss[0] - toW) / 2);
        animateWindowMode(fromW, fromH, fromY, fromX, toW, targetH, toY, toX, false);
    }

    /** 取消旧的形态过渡动画，避免两批 ValueAnimator 互相抢窗口位置。 */
    private void cancelIslandTransitions() {
        if (snapAnim != null) {
            snapAnim.cancel();
            snapAnim = null;
        }
        if (islandAnim != null) {
            islandAnim.cancel();
            islandAnim = null;
        }
        if (pointAnim != null) {
            pointAnim.cancel();
            pointAnim = null;
        }
        if (dockTimeAnim != null) {
            dockTimeAnim.cancel();
            dockTimeAnim = null;
        }
        if (header != null) header.animate().cancel();
        if (islandBox != null) islandBox.animate().cancel();
        if (dockTime != null) dockTime.animate().cancel();
    }

    /** 通用点形态动画：尺寸、位置、缩放、整体透明度一起走；结束后交给回调收尾。 */
    private void animatePoint(
            final int fromW, final int fromH, final int fromX, final int fromY,
            final int toW, final int toH, final int toX, final int toY,
            final float fromScale, final float toScale,
            final float fromAlpha, final float toAlpha,
            long duration, android.view.animation.Interpolator interp,
            final Runnable done) {
        if (root == null || window == null || wm == null) return;
        if (pointAnim != null) {
            pointAnim.cancel();
            pointAnim = null;
        }
        final ViewGroup.LayoutParams wlp = window.getLayoutParams();
        if (root.getWidth() > 0) root.setPivotX(root.getWidth() / 2f);
        root.setPivotY(0f);
        root.setTranslationX(0f);
        root.setTranslationY(0f);

        pointAnim = android.animation.ValueAnimator.ofFloat(0f, 1f);
        pointAnim.setDuration(duration);
        pointAnim.setInterpolator(interp);
        pointAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(android.animation.ValueAnimator a) {
                float k = a.getAnimatedFraction();
                int w = Math.round(fromW + (toW - fromW) * k);
                int h = Math.round(fromH + (toH - fromH) * k);
                wlp.width = w;
                root.setPivotX(w / 2f);
                root.setPivotY(0f);
                wlp.height = h;
                window.setLayoutParams(wlp);
                ballX = Math.round(fromX + (toX - fromX) * k);
                ballY = Math.round(fromY + (toY - fromY) * k);
                float sc = fromScale + (toScale - fromScale) * k;
                root.setScaleX(sc);
                root.setScaleY(sc);
                root.setAlpha(fromAlpha + (toAlpha - fromAlpha) * k);
                relayout(false);
            }
        });
        pointAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            boolean cancelled = false;
            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                cancelled = true;
            }
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (cancelled) return;
                wlp.width = toW;
                wlp.height = toH;
                window.setLayoutParams(wlp);
                ballX = toX;
                ballY = toY;
                root.setScaleX(toScale);
                root.setScaleY(toScale);
                root.setAlpha(toAlpha);
                pointAnim = null;
                if (done != null) done.run();
            }
        });
        pointAnim.start();
    }

    /** 新动画：普通面板先收成顶部一个点，消失后岛胶囊从该点弹出。 */
    private void enterIslandPoint() {
        if (root == null || wm == null) return;
        cancelPendingSnap();
        resetPressedScale();
        cancelIslandTransitions();
        if (expanded) setExpanded(false, false);
        hideBubble();
        expanded = false;

        int[] ss = ScreenSize.get(this, wm);
        final int fromW = window.getWidth() > 0 ? window.getWidth() : dp(winWidthDp);
        final int fromH = root.getHeight() > 0 ? root.getHeight() : dp(ISLAND_H_DP);
        final int fromX = ballX;
        final int fromY = ballY;
        final int toW = dp(islandWidthDp());
        final int toH = dp(ISLAND_H_DP);
        final int toX = Math.max(dp(2), (ss[0] - toW) / 2);
        final int toY = dp(2);
        final int dotW = dp(20);
        final int dotH = dp(8);
        final int dotX = Math.max(dp(2), (ss[0] - dotW) / 2);
        final int dotY = dp(4);

        islandMode = true;
        resetIslandTicker();
        if (body != null) body.setVisibility(View.GONE);
        if (bubble != null) bubble.setVisibility(View.GONE);
        if (header != null) {
            header.setVisibility(View.VISIBLE);
            header.setAlpha(1f);
        }
        if (islandBox != null) islandBox.setVisibility(View.GONE);
        if (dockTime != null) dockTime.setVisibility(View.GONE);
        if (tvTime != null) tvTime.setAlpha(1f);
        if (islandTime != null) islandTime.setAlpha(0f);
        syncIslandContent();

        root.setAlpha(1f);
        root.setScaleX(1f);
        root.setScaleY(1f);
        root.setTranslationX(0f);
        root.setTranslationY(0f);

        animatePoint(fromW, fromH, fromX, fromY, dotW, dotH, dotX, dotY,
                1f, 0.22f, 1f, 0f, 180,
                new PathInterpolator(0.32f, 0f, 0.66f, 0f),
                new Runnable() {
                    @Override
                    public void run() {
                        if (!islandMode) return;
                        if (header != null) header.setVisibility(View.GONE);
                        if (body != null) body.setVisibility(View.GONE);
                        if (bubble != null) bubble.setVisibility(View.GONE);
                        if (islandBox != null) {
                            islandBox.setVisibility(View.VISIBLE);
                            islandBox.setAlpha(0f);
                        }
                        if (tvTime != null) tvTime.setAlpha(0f);
                        if (islandTime != null) islandTime.setAlpha(1f);
                        if (dockTime != null) dockTime.setVisibility(View.GONE);
                        applyModeBackgrounds();
                        root.setAlpha(0f);
                        root.setScaleX(0.22f);
                        root.setScaleY(0.22f);
                        animatePoint(dotW, dotH, dotX, dotY, toW, toH, toX, toY,
                                0.22f, 1f, 0f, 1f, 220,
                                new OvershootInterpolator(1.18f),
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        if (root != null) {
                                            root.setAlpha(1f);
                                            root.setScaleX(1f);
                                            root.setScaleY(1f);
                                            root.setTranslationX(0f);
                                            root.setTranslationY(0f);
                                        }
                                        if (header != null) {
                                            header.setVisibility(View.GONE);
                                            header.setAlpha(1f);
                                        }
                                        if (islandBox != null) {
                                            islandBox.setVisibility(View.VISIBLE);
                                            islandBox.setAlpha(1f);
                                        }
                                        if (islandTime != null) islandTime.setAlpha(1f);
                                        relayout(false);
                                        persistPosition();
                                    }
                                });
                    }
                });
    }

    /** 新动画：岛先收成顶部一个点，普通面板再从点弹出。 */
    private void exitIslandPoint() {
        if (root == null || wm == null || !islandMode) return;
        cancelPendingSnap();
        resetPressedScale();
        cancelIslandTransitions();
        hideIslandBubble(false);
        islandMode = false;
        resetIslandTicker();
        expanded = false;

        int[] ss = ScreenSize.get(this, wm);
        final int fromW = window.getWidth() > 0 ? window.getWidth() : dp(ISLAND_W_DP);
        final int fromH = root.getHeight() > 0 ? root.getHeight() : dp(ISLAND_H_DP);
        final int fromX = ballX;
        final int fromY = ballY;
        final int toW = dp(winWidthDp);

        // 先让 header 以 alpha 0 参与布局，再测量普通收起态目标高度；
        // 否则此时 header 还是 GONE，测出来的只有岛高度，第二阶段结束后高度会突变。
        if (islandBox != null) {
            islandBox.setVisibility(View.VISIBLE);
            islandBox.setAlpha(1f);
        }
        if (header != null) {
            header.setVisibility(View.VISIBLE);
            header.setAlpha(0f);
        }
        if (body != null) body.setVisibility(View.GONE);
        if (tvTime != null) tvTime.setAlpha(0f);
        if (islandTime != null) islandTime.setAlpha(1f);
        if (dockTime != null) dockTime.setVisibility(View.GONE);
        final int toH = measureNormalHeight(toW);
        final int toX = Math.max(dp(2), (ss[0] - toW) / 2);
        final int toY = dp(2);
        final int dotW = dp(20);
        final int dotH = dp(8);
        final int dotX = Math.max(dp(2), (ss[0] - dotW) / 2);
        final int dotY = dp(4);

        root.setAlpha(1f);
        root.setScaleX(1f);
        root.setScaleY(1f);

        animatePoint(fromW, fromH, fromX, fromY, dotW, dotH, dotX, dotY,
                1f, 0.22f, 1f, 0f, 180,
                new PathInterpolator(0.32f, 0f, 0.66f, 0f),
                new Runnable() {
                    @Override
                    public void run() {
                        if (islandBox != null) {
                            islandBox.setVisibility(View.GONE);
                            islandBox.setAlpha(1f);
                        }
                        if (header != null) {
                            header.setVisibility(View.VISIBLE);
                            header.setAlpha(0f);
                            header.animate().cancel();
                            header.animate().alpha(1f).setDuration(220).start();
                        }
                        if (tvTime != null) tvTime.setAlpha(0f);
                        applyModeBackgrounds();
                        root.setAlpha(0f);
                        root.setScaleX(0.22f);
                        root.setScaleY(0.22f);
                        animatePoint(dotW, dotH, dotX, dotY, toW, toH, toX, toY,
                                0.22f, 1f, 0f, 1f, 220,
                                new OvershootInterpolator(1.18f),
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        if (root != null) {
                                            root.setAlpha(1f);
                                            root.setScaleX(1f);
                                            root.setScaleY(1f);
                                            root.setTranslationX(0f);
                                            root.setTranslationY(0f);
                                        }
                                        if (islandBox != null) {
                                            islandBox.setVisibility(View.GONE);
                                            islandBox.setAlpha(1f);
                                        }
                                        if (header != null) {
                                            header.setVisibility(View.VISIBLE);
                                            header.setAlpha(1f);
                                        }
                                        if (tvTime != null) tvTime.setAlpha(1f);
                                        if (body != null) body.setVisibility(View.GONE);
                                        // 点弹出阶段结束时高度被 animatePoint 写成了固定像素；
                                        // 这里恢复 WRAP_CONTENT，否则后续展开 body 无法把窗口撑大。
                                        ViewGroup.LayoutParams wlp = window.getLayoutParams();
                                        if (wlp != null) {
                                            wlp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                                            window.setLayoutParams(wlp);
                                        }
                                        relayout(false);
                                        persistPosition();
                                    }
                                });
                    }
                });
    }

    /**
     * 过渡期间只显示一份时间：从 header 的时间位滑到岛内时间位，
     * 同时做 gray/ink 的颜色渐变；两端再交还给原来的 tvTime/islandTime。
     */
    private void animateDockTime(final boolean toIsland) {
        if (dockTime == null) return;
        if (dockTimeAnim != null) {
            dockTimeAnim.cancel();
            dockTimeAnim = null;
        }
        dockTime.animate().cancel();
        int headerColor = tvTime != null ? tvTime.getCurrentTextColor() : 0xFF9AA4B2;
        int islandColor = islandTime != null ? islandTime.getCurrentTextColor() : 0xFFFFFFFF;
        String text = toIsland
                ? (tvTime != null ? tvTime.getText().toString() : "--:--")
                : (islandTime != null ? islandTime.getText().toString() : "--:--");
        boolean visible = dockTime.getVisibility() == View.VISIBLE;
        float startX = visible ? dockTime.getTranslationX()
                : (toIsland ? 0f : (float) dp(50));
        int startColor = visible ? dockTime.getCurrentTextColor()
                : (toIsland ? headerColor : islandColor);
        final float endX = toIsland ? (float) dp(50) : 0f;
        final int endColor = toIsland ? islandColor : headerColor;

        dockTime.setText(text);
        dockTime.setTextColor(startColor);
        dockTime.setVisibility(View.VISIBLE);
        dockTime.setAlpha(1f);
        dockTime.setTranslationX(startX);
        if (tvTime != null) tvTime.setAlpha(0f);
        if (islandTime != null) islandTime.setAlpha(0f);

        dockTimeAnim = android.animation.ValueAnimator.ofFloat(0f, 1f);
        dockTimeAnim.setDuration(240);
        dockTimeAnim.setInterpolator(new PathInterpolator(0.23f, 1f, 0.32f, 1f));
        dockTimeAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(android.animation.ValueAnimator a) {
                float k = a.getAnimatedFraction();
                dockTime.setTranslationX(startX + (endX - startX) * k);
                dockTime.setTextColor((Integer) new android.animation.ArgbEvaluator().evaluate(
                        k, Integer.valueOf(startColor), Integer.valueOf(endColor)));
            }
        });
        dockTimeAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            boolean cancelled = false;
            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                cancelled = true;
            }
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (cancelled) return;
                if (dockTime != null) {
                    dockTime.setVisibility(View.GONE);
                    dockTime.setTranslationX(0f);
                }
                if (toIsland) {
                    if (islandTime != null) {
                        islandTime.setAlpha(1f);
                        islandTime.setTextColor(endColor);
                    }
                } else if (tvTime != null) {
                    tvTime.setAlpha(1f);
                    tvTime.setTextColor(endColor);
                }
                dockTimeAnim = null;
            }
        });
        dockTimeAnim.start();
    }

    /** 测量普通收起态的 header 高度，避免点开前先跳一下。 */
    private int measureNormalHeight(int widthPx) {
        if (window == null || root == null) return dp(64);
        ViewGroup.LayoutParams wlp = window.getLayoutParams();
        if (wlp != null) {
            wlp.width = widthPx;
            wlp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            window.setLayoutParams(wlp);
        }
        root.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return Math.max(dp(40), root.getMeasuredHeight());
    }

    private void animateWindowMode(int fromW, int fromH, int fromY, int fromX,
                                   final int toW, final int toH, final int toY, final int toX,
                                   final boolean toIsland) {
        if (islandAnim != null) islandAnim.cancel();
        final ViewGroup.LayoutParams wlp = window.getLayoutParams();
        islandAnim = android.animation.ValueAnimator.ofFloat(0f, 1f);
        islandAnim.setDuration(240);
        islandAnim.setInterpolator(new PathInterpolator(0.23f, 1f, 0.32f, 1f));
        islandAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(android.animation.ValueAnimator a) {
                float k = (Float) a.getAnimatedValue();
                int w = Math.round(fromW + (toW - fromW) * k);
                int h = Math.round(fromH + (toH - fromH) * k);
                wlp.width = w;
                wlp.height = h;
                window.setLayoutParams(wlp);
                ballX = Math.round(fromX + (toX - fromX) * k);
                ballY = Math.round(fromY + (toY - fromY) * k);
                relayout(false);
            }
        });
        islandAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            boolean cancelled = false;
            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                cancelled = true;
            }
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (cancelled) return;
                if (toIsland) {
                    if (header != null) header.setVisibility(View.GONE);
                    if (body != null) body.setVisibility(View.GONE);
                    if (bubble != null) bubble.setVisibility(View.GONE);
                    if (islandBox != null) {
                        ViewGroup.LayoutParams ip = islandBox.getLayoutParams();
                        if (ip != null) {
                            ip.height = toH;
                            islandBox.setLayoutParams(ip);
                        }
                        islandBox.setAlpha(1f);
                        islandBox.setVisibility(View.VISIBLE);
                    }
                    if (header != null) {
                        header.setVisibility(View.GONE);
                        header.setAlpha(1f);
                    }
                    if (islandTime != null) islandTime.setAlpha(1f);
                    wlp.width = toW;
                    wlp.height = toH;
                } else {
                    if (islandBox != null) {
                        islandBox.setVisibility(View.GONE);
                        islandBox.setAlpha(1f);
                    }
                    if (header != null) {
                        header.setVisibility(View.VISIBLE);
                        header.setAlpha(1f);
                    }
                    if (tvTime != null) tvTime.setAlpha(1f);
                    if (islandTime != null) islandTime.setAlpha(1f);
                    if (body != null) body.setVisibility(View.GONE);
                    wlp.width = toW;
                    wlp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                }
                window.setLayoutParams(wlp);
                ballX = toX;
                ballY = toY;
                islandAnim = null;
                if (!toIsland) {
                    // header 已接管，最后一步才换回普通底板，避免两层底板同时可见。
                    applyModeBackgrounds();
                }
                relayout(false);
                persistPosition();
            }
        });
        islandAnim.start();
    }

    private void persistPosition() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putInt(P_BALL_X, ballX).putInt(P_BALL_Y, ballY).apply();
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration cfg) {
        super.onConfigurationChanged(cfg);
        clampBall();
        relayout(expanded);
    }

    private void clampBall() {
        int[] ss = ScreenSize.get(this, wm);
        int sw = ss[0];
        int sh = ss[1];
        int w = winWidthPx > 0 ? winWidthPx : dp(240);
        if (ballX < dp(2)) ballX = dp(2);
        if (ballY < dp(2)) ballY = dp(2);
        if (ballX + w > sw - dp(2)) ballX = Math.max(0, sw - dp(2) - w);
        if (ballY + dp(80) > sh) ballY = Math.max(0, sh - dp(80));
    }

    /** 只负责位置；尺寸交给 WRAP_CONTENT + 子视图高度动画，这样收起才是"内卷"。 */
    private void relayout(boolean wantExpand) {
        if (root == null || wm == null) return;
        int[] ss = ScreenSize.get(this, wm);
        int sw = ss[0];
        int sh = ss[1];

        root.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int w = root.getMeasuredWidth();
        int h = root.getMeasuredHeight();
        if (w <= 0) w = winWidthPx > 0 ? winWidthPx : dp(240);

        if (islandMode) {
            ballX = Math.max(dp(2), (sw - w) / 2);
        } else {
            if (ballX + w > sw - dp(2)) ballX = Math.max(dp(2), sw - dp(2) - w);
            if (ballX < dp(2)) ballX = dp(2);
        }

        // 纵向只让窗口上移，不改 ballY：气泡每弹一次就把球永久顶高一截是很难受的
        int y = ballY;
        int maxY = Math.max(dp(2), sh - dp(2) - h);
        if (y > maxY) y = maxY;
        if (y < dp(2)) y = dp(2);
        winShiftY = y - ballY;

        lp.width = WindowManager.LayoutParams.WRAP_CONTENT;
        lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
        lp.x = ballX;
        lp.y = y;
        try {
            wm.updateViewLayout(root, lp);
        } catch (Exception ignored) {
        }
        if (islandMode && islandBubble != null) positionIslandBubble();
        if (window != null) window.invalidateOutline();
    }

    // ---------------- 展开 / 收起：高度内卷 ----------------

    private void setExpanded(final boolean on, boolean animate) {
        if (islandMode) return;
        if (on) cancelPendingSnap();
        if (expanded == on && !animating) return;
        expanded = on;
        applyMusicFold(!on);
        // 分离开启时，展开态有自己的宽度/圆角/不透明度；先换底再量 body。
        if (splitOn(this)) applyStyle();
        if (on) hideBubble();
        if (dialChev != null) {
            dialChev.animate().rotation(on ? 180f : 0f).setDuration(220)
                    .setInterpolator(new android.view.animation.PathInterpolator(0.23f, 1f, 0.32f, 1f))
                    .start();
        }

        final ViewGroup.LayoutParams blp = body.getLayoutParams();
        body.setVisibility(View.VISIBLE);
        body.measure(View.MeasureSpec.makeMeasureSpec(
                        Math.max(dp(120), winWidthPx), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        final int target = body.getMeasuredHeight();

        if (!animate) {
            animating = false;
            body.animate().cancel();
            blp.height = on ? ViewGroup.LayoutParams.WRAP_CONTENT : 0;
            body.setLayoutParams(blp);
            body.setVisibility(on ? View.VISIBLE : View.GONE);
            relayout(on);
            return;
        }

        animating = true;
        final int from = on ? 0 : body.getHeight();
        if (on) {
            blp.height = 0;
            body.setLayoutParams(blp);
        }
        body.setAlpha(on ? 0f : 1f);
        android.animation.ValueAnimator va = android.animation.ValueAnimator.ofInt(from, on ? target : 0);
        va.setDuration(on ? 220 : 200);
        va.setInterpolator(new android.view.animation.PathInterpolator(0.23f, 1f, 0.32f, 1f));
        va.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(android.animation.ValueAnimator a) {
                blp.height = (Integer) a.getAnimatedValue();
                body.setLayoutParams(blp);
                // overlay 窗口不会自己跟着内容缩放，必须每帧把新高度交给 WindowManager
                if (root != null && wm != null) {
                    try {
                        wm.updateViewLayout(root, lp);
                    } catch (Exception ignored) {
                    }
                }
            }
        });
        va.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator a) {
                if (on) {
                    blp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                    body.setLayoutParams(blp);
                } else {
                    body.setVisibility(View.GONE);
                    blp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                    body.setLayoutParams(blp);
                }
                body.setAlpha(1f);
                animating = false;
                relayout(expanded);
            }
        });
        va.start();
        body.animate().alpha(1f).setDuration(on ? 220 : 140).start();
    }

    // ---------------- 顶部滚动信息位 ----------------

    private void pushMessage(String text) {
        if (text == null || text.length() == 0) return;
        // 灵动岛没有普通窗的顶部滚动信息位，事件改走岛内单行滚动，避免被 40dp 岛高裁掉。
        if (islandMode) {
            showIslandNotice(text);
            return;
        }
        msgQueue.addLast(text);
        if (!msgShowing) {
            msgShowing = true;
            stepMessage();
        }
    }

    private void stepMessage() {
        if (tvMsg == null) {
            msgShowing = false;
            return;
        }
        if (msgQueue.isEmpty()) {
            rollBackToRest();
            msgShowing = false;
            return;
        }
        rollTo(msgQueue.pollFirst());
        ui.postDelayed(msgStep, 700);
    }

    private void rollTo(final String text) {
        final int h = dp(18);
        if (tvMsg.getVisibility() == View.VISIBLE) {
            tvMsg.animate().translationY(-h).alpha(0f).setDuration(140)
                    .withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            msgIn(text, h);
                        }
                    }).start();
        } else {
            topRest.animate().translationY(-h).alpha(0f).setDuration(140).start();
            msgIn(text, h);
        }
    }

    private void msgIn(String text, int h) {
        tvMsg.setText(text);
        tvMsg.setVisibility(View.VISIBLE);
        tvMsg.setTranslationY(h);
        tvMsg.setAlpha(0f);
        tvMsg.animate().translationY(0f).alpha(1f).setDuration(190)
                .setInterpolator(new android.view.animation.PathInterpolator(0.23f, 1f, 0.32f, 1f))
                .start();
    }

    private void rollBackToRest() {
        if (tvMsg == null || tvMsg.getVisibility() != View.VISIBLE) return;
        final int h = dp(18);
        tvMsg.animate().translationY(-h).alpha(0f).setDuration(150)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        tvMsg.setVisibility(View.INVISIBLE);
                        tvMsg.setTranslationY(0f);
                        topRest.setTranslationY(h);
                        topRest.setAlpha(0f);
                        topRest.animate().translationY(0f).alpha(1f).setDuration(190).start();
                    }
                }).start();
    }

    // ---------------- 灵动岛内滚动位 ----------------

    /**
     * 通知不再挂到岛下方：岛内只有一行，超长直接省略；显示完当前条后
     * 整条向上滚出，下一条从下方进入。歌词也复用这条滚动位。
     */
    private void showIslandNotice(String text) {
        if (!islandMode || text == null) return;
        String t = text.trim().replace('\n', ' ').replace('\r', ' ');
        if (t.length() == 0) return;
        stopIslandLyricTicker();
        if (!islandNoticeShowing && islandTicker != null) {
            // 通知优先级高于歌词：打断正在滚动的歌词行，避免定时器被动画挡住。
            islandTicker.animate().cancel();
            islandTickerRolling = false;
        }
        islandNotices.addLast(t);
        if (!islandNoticeShowing) {
            islandNoticeShowing = true;
            nextIslandNotice();
        }
    }

    private void nextIslandNotice() {
        if (!islandMode) {
            islandNoticeShowing = false;
            islandNotices.clear();
            return;
        }
        final String t = islandNotices.pollFirst();
        if (t == null) {
            islandNoticeShowing = false;
            syncIslandContent();
            return;
        }
        showIslandTickerText(t, true);
        if (islandNoticeHide != null) ui.removeCallbacks(islandNoticeHide);
        islandNoticeHide = new Runnable() {
            @Override
            public void run() {
                islandNoticeHide = null;
                rollIslandNoticeUp();
            }
        };
        // 长通知多停一会儿；即使被省略，也给用户足够时间看开头。
        long ms = 2400L + Math.min(2200L, t.length() * 60L);
        ui.postDelayed(islandNoticeHide, ms);
    }

    private void rollIslandNoticeUp() {
        if (!islandNoticeShowing) return;
        if (islandTicker == null) {
            islandNoticeShowing = false;
            syncIslandContent();
            return;
        }
        islandTicker.animate().cancel();
        islandTicker.animate().translationY(-dp(14)).alpha(0f).setDuration(150)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        if (!islandMode) {
                            islandNoticeShowing = false;
                            return;
                        }
                        if (!islandNotices.isEmpty()) {
                            nextIslandNotice();
                        } else {
                            islandNoticeShowing = false;
                            syncIslandContent();
                        }
                    }
                }).start();
    }

    /** 把一条通知/歌词放进岛内；roll=true 时旧内容向上滚出，新内容从下方进入。 */
    private void showIslandTickerText(final String text, boolean roll) {
        if (islandTicker == null || islandTickerRolling) return;
        final String t = text == null ? "" : text;
        if (islandRest != null && islandRest.getVisibility() == View.VISIBLE) {
            islandRest.animate().cancel();
            islandRestHiding = true;
            islandRest.animate().alpha(0f).translationY(-dp(10)).setDuration(110)
                    .withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            if (islandRestHiding && islandRest != null) {
                                islandRest.setVisibility(View.GONE);
                                islandRest.setTranslationY(0f);
                            }
                        }
                    }).start();
        }

        boolean showing = islandTicker.getVisibility() == View.VISIBLE;
        if (!roll && showing && t.equals(islandTickerText)) return;

        if (showing && roll && !t.equals(islandTickerText)) {
            // 先记新文本，避免 250ms ticker 在动画中途重复触发同一次滚动。
            islandTickerText = t;
            islandTickerRolling = true;
            islandTicker.animate().cancel();
            islandTicker.animate().translationY(-dp(14)).alpha(0f).setDuration(110)
                    .withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            islandTickerText = t;
                            islandTicker.setText(t);
                            islandTicker.setTranslationY(dp(14));
                            islandTicker.setAlpha(0f);
                            islandTicker.animate().translationY(0f).alpha(1f)
                                    .setDuration(150)
                                    .withEndAction(new Runnable() {
                                        @Override
                                        public void run() {
                                            islandTickerRolling = false;
                                        }
                                    }).start();
                        }
                    }).start();
        } else {
            islandTickerText = t;
            islandTicker.setText(t);
            if (!showing) {
                islandTicker.setVisibility(View.VISIBLE);
                islandTicker.setAlpha(0f);
                islandTicker.setTranslationY(dp(14));
                islandTicker.animate().translationY(0f).alpha(1f)
                        .setDuration(160).start();
            } else {
                islandTicker.setAlpha(1f);
                islandTicker.setTranslationY(0f);
            }
        }
    }

    private void showIslandRest() {
        if (islandRest == null || islandTicker == null) return;
        islandRestHiding = false;
        islandRest.animate().cancel();
        islandTickerRolling = false;
        islandTicker.animate().cancel();
        islandTicker.setVisibility(View.GONE);
        islandTicker.setText("");
        islandTickerText = "";
        if (islandRest.getVisibility() != View.VISIBLE) {
            islandRest.setVisibility(View.VISIBLE);
            islandRest.setAlpha(0f);
            islandRest.setTranslationY(-dp(8));
            islandRest.animate().alpha(1f).translationY(0f).setDuration(160).start();
        } else {
            islandRest.setAlpha(1f);
            islandRest.setTranslationY(0f);
        }
    }

    private void syncIslandContent() {
        if (!islandMode || islandBox == null || islandTicker == null) return;
        if (islandNoticeShowing) return;

        // 只接管 PenFix 内置播放器；外部 App 的通知拿不到可靠歌词。
        if (!PlayerService.isAlive()
                || (!Player.playing && !Player.preparing)) {
            stopIslandLyricTicker();
            showIslandRest();
            return;
        }

        NetEase.Lyric lyric = Player.lyric;
        if (lyric == null) {
            showIslandTickerText("歌词加载中…", false);
            startIslandLyricTicker();
            return;
        }
        if (lyric.instrumental || lyric.lines.isEmpty()) {
            showIslandTickerText("纯音乐", false);
            startIslandLyricTicker();
            return;
        }

        int pos = PlayerService.positionMs();
        int idx = 0;
        for (int i = 0; i < lyric.lines.size(); i++) {
            if (lyric.lines.get(i).timeMs <= pos) idx = i;
            else break;
        }
        showIslandTickerText(lyric.lines.get(idx).text, true);
        startIslandLyricTicker();
    }

    private void startIslandLyricTicker() {
        if (islandLyricTick != null) return;
        islandLyricTick = new Runnable() {
            @Override
            public void run() {
                if (!islandMode) {
                    islandLyricTick = null;
                    return;
                }
                syncIslandContent();
                if (islandLyricTick != null) ui.postDelayed(this, 250);
            }
        };
        ui.postDelayed(islandLyricTick, 250);
    }

    private void stopIslandLyricTicker() {
        if (islandLyricTick != null) {
            ui.removeCallbacks(islandLyricTick);
            islandLyricTick = null;
        }
    }

    private void resetIslandTicker() {
        stopIslandLyricTicker();
        islandNoticeShowing = false;
        islandNotices.clear();
        if (islandNoticeHide != null) {
            ui.removeCallbacks(islandNoticeHide);
            islandNoticeHide = null;
        }
        showIslandRest();
    }

    // ---------------- 气泡 ----------------

    /**
     * 灵动岛只有 40dp 高，气泡塞在 window 里会被裁掉。这里单独加一层
     * 不可触摸的 overlay，挂在岛正下方，宽度跟普通悬浮窗一致。
     */
    private void ensureIslandBubble() {
        if (islandBubble != null || wm == null) return;
        int[] ss = ScreenSize.get(this, wm);
        int width = Math.min(dp(winWidthDp), Math.max(dp(160), ss[0] - dp(16)));
        TextView tv = new TextView(this);
        tv.setTextSize(11);
        tv.setTextColor(0xFFB9F5D8);
        tv.setGravity(Gravity.CENTER);
        tv.setBackgroundResource(R.drawable.bg_toast);
        tv.setPadding(dp(14), dp(8), dp(14), dp(8));
        tv.setMaxLines(2);
        tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tv.setAlpha(0f);
        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        islandBubbleLp = new WindowManager.LayoutParams(
                width,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        islandBubbleLp.gravity = Gravity.TOP | Gravity.START;
        try {
            wm.addView(tv, islandBubbleLp);
            islandBubble = tv;
        } catch (Throwable ignored) {
            islandBubble = null;
            islandBubbleLp = null;
        }
    }

    private void positionIslandBubble() {
        if (islandBubble == null || islandBubbleLp == null || wm == null) return;
        int[] ss = ScreenSize.get(this, wm);
        int x = Math.max(dp(2), (ss[0] - islandBubbleLp.width) / 2);
        int y = Math.max(dp(2), ballY + dp(ISLAND_H_DP) + dp(8));
        islandBubbleLp.x = x;
        islandBubbleLp.y = y;
        try {
            wm.updateViewLayout(islandBubble, islandBubbleLp);
        } catch (Throwable ignored) {
        }
    }

    private void showIslandBubble(String text, long durationMs) {
        if (!islandMode || wm == null) return;
        ensureIslandBubble();
        if (islandBubble == null) {
            toast(text == null ? "" : text);
            return;
        }
        if (islandBubbleHide != null) {
            ui.removeCallbacks(islandBubbleHide);
            islandBubbleHide = null;
        }
        boolean wasShowing = islandBubbleWanted
                && islandBubble.getVisibility() == View.VISIBLE
                && islandBubble.getAlpha() > 0.5f;
        islandBubbleWanted = true;
        islandBubble.animate().cancel();
        islandBubble.setText(text == null ? "" : text);
        islandBubble.setVisibility(View.VISIBLE);
        positionIslandBubble();
        if (wasShowing) {
            islandBubble.setAlpha(1f);
            islandBubble.setTranslationY(0f);
        } else {
            islandBubble.setAlpha(0f);
            islandBubble.setTranslationY(-dp(4));
            islandBubble.animate().alpha(1f).translationY(0f).setDuration(160).start();
        }
        scheduleIslandBubbleHide(durationMs);
    }

    private void scheduleIslandBubbleHide(long durationMs) {
        if (islandBubbleHide != null) ui.removeCallbacks(islandBubbleHide);
        islandBubbleHide = new Runnable() {
            @Override
            public void run() {
                islandBubbleHide = null;
                hideIslandBubble(true);
            }
        };
        ui.postDelayed(islandBubbleHide, durationMs > 0 ? durationMs : 2600);
    }

    private void hideIslandBubble(boolean animate) {
        islandBubbleWanted = false;
        if (islandBubbleHide != null) {
            ui.removeCallbacks(islandBubbleHide);
            islandBubbleHide = null;
        }
        if (islandBubble == null) return;
        final TextView tv = islandBubble;
        tv.animate().cancel();
        if (!animate) {
            removeIslandBubble(tv);
            return;
        }
        tv.animate().alpha(0f).translationY(-dp(4)).setDuration(140)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        if (islandBubble == tv && !islandBubbleWanted) removeIslandBubble(tv);
                    }
                }).start();
    }

    private void removeIslandBubble(TextView tv) {
        if (tv == null) return;
        tv.animate().cancel();
        if (wm != null) {
            try {
                wm.removeView(tv);
            } catch (Throwable ignored) {
            }
        }
        if (islandBubble == tv) {
            islandBubble = null;
            islandBubbleLp = null;
        }
    }

    /** 气泡条的设计高度：只在动画里临时改 lp.height，结束时一定还原到它。 */
    private int bubbleTargetH() {
        return bubble == null ? 0 : dp(30);
    }

    /**
     * 气泡的高度动画。overlay 窗口是 WRAP_CONTENT，子 view 高度变了不会自己缩放，
     * 所以每帧都要把新高度交给 WindowManager，否则会看到窗口边缘滞后一帧的割裂感。
     *
     * @param collapse true=回收（收到 0），false=释放（从 0 长到 30dp）
     */
    private void animateBubble(final boolean collapse, long ms, float overshoot, final Runnable end) {
        if (bubble == null) return;
        if (bubbleAnim != null) {
            bubbleAnim.cancel();
            bubbleAnim = null;
        }
        final ViewGroup.LayoutParams blp = bubble.getLayoutParams();
        final int target = bubbleTargetH();
        final int from = collapse ? bubble.getHeight() : 0;
        final int to = collapse ? 0 : target;
        android.animation.ValueAnimator va =
                android.animation.ValueAnimator.ofInt(from, to);
        va.setDuration(ms);
        va.setInterpolator(collapse
                ? new PathInterpolator(0.4f, 0f, 1f, 1f)
                : new OvershootInterpolator(overshoot));
        va.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(android.animation.ValueAnimator a) {
                int v = (Integer) a.getAnimatedValue();
                if (v < 0) v = 0;
                blp.height = v;
                bubble.setLayoutParams(blp);
                // 高度越小越透明，视觉上像被吸回胶囊，而不是单纯淡出
                bubble.setAlpha(target <= 0 ? 0f : Math.min(1f, v / (float) target));
                relayout(expanded);
            }
        });
        va.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator a) {
                bubbleAnim = null;
                if (blp.height != (collapse ? 0 : target)) {
                    blp.height = collapse ? 0 : target;
                    bubble.setLayoutParams(blp);
                }
                if (collapse) {
                    bubble.setVisibility(View.GONE);
                    bubble.setAlpha(1f);
                } else {
                    bubble.setAlpha(1f);
                }
                if (end != null) end.run();
                relayout(expanded);
            }
        });
        bubbleAnim = va;
        va.start();
    }

    private void scheduleBubbleHide(long durationMs) {
        if (bubbleHide != null) ui.removeCallbacks(bubbleHide);
        bubbleHide = new Runnable() {
            @Override
            public void run() {
                bubbleHide = null;
                if (bubble == null) return;
                animateBubble(true, 170, 0f, null);
            }
        };
        ui.postDelayed(bubbleHide, durationMs > 0 ? durationMs : 2400);
    }

    private void showBubble(String text, long durationMs) {
        if (islandMode) {
            showIslandNotice(text);
            return;
        }
        if (bubble == null) return;
        final String t = text == null ? "" : text;
        if (bubbleHide != null) {
            ui.removeCallbacks(bubbleHide);
            bubbleHide = null;
        }

        boolean showing = bubble.getVisibility() == View.VISIBLE;
        if (showing && t.contentEquals(String.valueOf(bubble.getText()))) {
            // 同一句话只是续命，不重播动画
            scheduleBubbleHide(durationMs);
            return;
        }
        if (showing) {
            // 状态更新：先回收，落地再释放新文案，避免文字硬切
            animateBubble(true, 110, 0f, new Runnable() {
                @Override
                public void run() {
                    bubble.setText(t);
                    bubble.setVisibility(View.VISIBLE);
                    bubble.setAlpha(0f);
                    animateBubble(false, 220, 0.35f, null);
                }
            });
        } else {
            bubble.setText(t);
            bubble.setVisibility(View.VISIBLE);
            bubble.setAlpha(0f);
            final ViewGroup.LayoutParams blp = bubble.getLayoutParams();
            blp.height = 0;
            bubble.setLayoutParams(blp);
            animateBubble(false, 220, 0.35f, null);
        }
        scheduleBubbleHide(durationMs);
    }

    private void hideBubble() {
        if (islandBubble != null) hideIslandBubble(false);
        if (bubbleHide != null) {
            ui.removeCallbacks(bubbleHide);
            bubbleHide = null;
        }
        if (bubble == null) return;
        if (bubbleAnim != null) {
            bubbleAnim.cancel();
            bubbleAnim = null;
        }
        bubble.animate().cancel();
        bubble.setVisibility(View.GONE);
        bubble.setAlpha(1f);
        ViewGroup.LayoutParams blp = bubble.getLayoutParams();
        blp.height = bubbleTargetH();
        bubble.setLayoutParams(blp);
        relayout(expanded);
    }

    /** 音乐模块可选实现 setFolded(boolean)；胶囊收起时让它折成细条，展开时还原。 */
    private void applyMusicFold(boolean folded) {
        if (overlayMod == null) return;
        try {
            overlayMod.getClass().getMethod("setFolded", boolean.class)
                    .invoke(overlayMod, folded);
        } catch (Throwable ignored) {
        }
    }

    private void startTicker() {
        if (ticking) return;
        ticking = true;
        updateHud();
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (root == null) return;
                updateHud();
                ui.postDelayed(this, 30000);
            }
        }, 30000);
    }

    private void updateClock() {
        String hm = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                .format(new java.util.Date());
        if (tvTime != null) tvTime.setText(hm);
        if (islandTime != null) islandTime.setText(hm);
        if (dockTime != null) dockTime.setText(hm);
    }

    private void updateHud() {
        if (root == null) return;
        updateClock();
        boolean penfixOn = runner.isRunning();
        boolean kbOn = KbService.isRunning() || KbConfig.wantRun(this);
        if (tvPenfix != null) tvPenfix.setText(penfixOn ? "抬笔 已开启" : "抬笔 已关闭");
        if (tvKb != null) tvKb.setText(kbOn ? "映射 已开启" : "映射 已关闭");
        setHex(hexPenfix, penfixOn);
        setHex(hexKb, kbOn);
        updateMusic();
        syncIslandContent();
    }

    private void updateMusic() {
        if (musicDisc == null) return;
        musicDisc.setArt(Music.art);
        musicDisc.setSpin(Music.playing);
        if (musicPlay != null) {
            boolean showPause = Music.playing;
            if (musicPlayingShown == null || musicPlayingShown != showPause) {
                musicPlayingShown = showPause;
                musicPlay.setImageResource(showPause ? R.drawable.ic_pause : R.drawable.ic_play);
            }
        }
        // 没授权只把圆盘压暗，三个按钮一直是可用的
        musicDisc.setAlpha(Music.granted(this) ? 1f : 0.55f);
    }

    private void setHex(android.widget.ImageView v, boolean on) {
        if (v == null) return;
        v.setColorFilter(on ? onHex : offHex);
    }

    private void addEvent(String text) {
        pushMessage(text);
        if (tvEvents == null) return;
        String t = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                .format(new java.util.Date());
        events.addFirst(t + "  " + text);
        while (events.size() > 6) events.removeLast();
        StringBuilder sb = new StringBuilder();
        for (String e : events) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(e);
        }
        tvEvents.setText(sb.length() == 0 ? "— 暂无事件" : sb.toString());
    }

    private void refreshPanel() {
        updateHud();
    }

    // ---------------- penfix 逻辑 ----------------

    /** 抬笔开关：主窗行、模块独立窗都走这里。 */
    private void togglePen() {
        if (runner.isRunning()) {
            runner.stop(this);
            addEvent("抬笔 已关闭");
            toast("已停止抬笔");
        } else {
            startFix();
            addEvent("抬笔 已开启");
        }
        updateHud();
        notifyState(this);
    }

    // ---------------- 模块独立悬浮窗 ----------------

    /** 按各模块的 window_on 开关，补齐缺的、拆掉多余的。 */
    private void syncModuleWindows() {
        java.util.List<com.penfix.module.ModuleManager.WindowEntry> all;
        try {
            all = com.penfix.module.ModuleManager.windowEntries(this);
        } catch (Throwable t) {
            all = new java.util.ArrayList<com.penfix.module.ModuleManager.WindowEntry>();
        }
        java.util.HashSet<String> keep = new java.util.HashSet<String>();
        boolean masterOn = enabled(this);
        for (com.penfix.module.ModuleManager.WindowEntry e : all) {
            if (!masterOn || !com.penfix.module.ModuleManager.windowEnabled(this, e.id)) continue;
            keep.add(e.id);
            if (modWins.containsKey(e.id)) continue;
            try {
                View v = e.module.createWindow(this);
                if (v == null || !addModuleWindow(e.id, v)) {
                    keep.remove(e.id);
                    try {
                        e.module.destroyWindow();
                    } catch (Throwable ignored) {
                    }
                    continue;
                }
                modWinMods.put(e.id, e.module);
            } catch (Throwable t) {
                keep.remove(e.id);
                addEvent("模块窗没拉起：" + e.id);
            }
        }
        for (String id : new java.util.ArrayList<String>(modWins.keySet())) {
            if (!keep.contains(id)) removeModuleWindow(id);
        }
    }

    private boolean addModuleWindow(final String id, View content) {
        final ModuleWindowView wrap = new ModuleWindowView(this, id);
        wrap.setListener(new ModuleWindowView.Listener() {
            @Override
            public void onMoved(String mid, int x, int y) {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putInt("mod." + mid + ".winx", x)
                        .putInt("mod." + mid + ".winy", y).apply();
            }
        });
        wrap.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams wlp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        wlp.gravity = Gravity.TOP | Gravity.START;
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        wlp.x = sp.getInt("mod." + id + ".winx", dp(16));
        wlp.y = sp.getInt("mod." + id + ".winy", dp(180));
        try {
            wm.addView(wrap, wlp);
            modWins.put(id, wrap);
            return true;
        } catch (Throwable t) {
            addEvent("模块窗添加失败：" + id);
            return false;
        }
    }

    private void removeModuleWindow(String id) {
        ModuleWindowView v = modWins.remove(id);
        if (v != null && wm != null) {
            try {
                wm.removeView(v);
            } catch (Throwable ignored) {
            }
        }
        com.penfix.module.WindowModule m = modWinMods.remove(id);
        if (m != null) {
            try {
                m.destroyWindow();
            } catch (Throwable ignored) {
            }
        }
    }

    private void closeAllModuleWindows() {
        for (String id : new java.util.ArrayList<String>(modWins.keySet())) removeModuleWindow(id);
    }

    private void startFix() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
                device = p.getString(KEY_DEVICE, device);
                timeoutSec = p.getString(KEY_TIMEOUT, timeoutSec);
                if (!RootShell.hasRoot()) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            toast("su 不可用，无法发送事件");
                        }
                    });
                    return;
                }
                if (!RootShell.pathExists(device)) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            toast(device + " 不存在");
                        }
                    });
                    return;
                }
                try {
                    runner.start(FloatingService.this, device, timeoutSec, new ScriptRunner.LogListener() {
                        @Override
                        public void onLine(String line) {
                        }
                    });
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            toast("监听中：" + device + " @ " + timeoutSec + "s");
                            refreshPanel();
                        }
                    });
                } catch (final Exception ex) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            toast("启动失败：" + ex.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    // ---------------- 前台通知 ----------------

    private void startForegroundSafe() {
        String ch = "penfix_float";
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                NotificationChannel c = new NotificationChannel(ch, "悬浮按钮", NotificationManager.IMPORTANCE_MIN);
                c.setShowBadge(false);
                c.setSound(null, null);
                c.enableVibration(false);
                c.setLockscreenVisibility(Notification.VISIBILITY_SECRET);
                nm.createNotificationChannel(c);
            }
        }
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, ch)
                : new Notification.Builder(this);
        Notification n = b.setContentTitle("数位板修复")
                .setContentText("悬浮控制台运行中")
                .setSmallIcon(android.R.drawable.ic_menu_manage)
                .setContentIntent(pi)
                .setOngoing(true)

                .setShowWhen(false)
                .setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_SECRET)
                .build();
        startForeground(1001, n);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
