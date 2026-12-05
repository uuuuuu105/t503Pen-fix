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
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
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
    public static final String P_RGB_ON = "rgb_on";
    public static final String P_RGB_W = "rgb_w";
    public static final String P_RGB_SPEED = "rgb_speed";

    public static final String P_WIN_ALPHA = "win_alpha";
    public static final String P_LAST_VERSION = "last_version";
    public static final String P_WIN_BASE = "win_base";

    /** 旧版默认 95% 几乎把背景图全盖住，迁移成 60%；用户明确改过的不动。 */
    public static int winAlpha(Context c) {
        int a = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(P_WIN_ALPHA, 55);
        if (a == 95) return 55;
        return Math.max(20, Math.min(100, a));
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
    public static final String P_BALL_IMG = "ball_img";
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
    private final Runnable dockTicker = new Runnable() {
        @Override
        public void run() {
            if (!compact) return;
            updateDockInfo();
            ui.postDelayed(this, 500);
        }
    };
    private final ScriptRunner runner = new ScriptRunner();

    private String device = "/dev/input/event17";
    private String timeoutSec = ScriptRunner.DEFAULT_TIMEOUT;

    // 圆的屏幕坐标（左上角，px）—— 唯一事实来源
    private int ballX = 0;
    private int ballY = 0;
    /** 窗口为了让出屏幕被临时上移的量（气泡/面板撑高时），不写回 ballY。 */
    private int winShiftY = 0;
    private static final int SNAP_TOP_DP = 24;
    /** 贴边后多久没操作才收胶囊。 */
    private static final int EDGE_IDLE_MS = 1800;
    private android.animation.ValueAnimator snapAnim;
    private android.animation.ValueAnimator compactAnim;
    private boolean touching;
    private int dialFillColor, dialEdgeColor;
    private int normalDialW, normalDialH;
    private final Runnable dockRunnable = new Runnable() {
        @Override
        public void run() {
            if (compact || touching) return;
            if (!nearTop()) return;
            snapToTop(root);
        }
    };
    private int ballSize;
    private int gap;
    private int panelWidth;

    private boolean expanded = false;
    /** 顶部吸附后的紧凑胶囊：只留原版圆钮，点一下恢复主窗。 */
    private boolean compact = false;
    private boolean compactWasExpanded = false;
    private int normalW, normalH;
    private int normalPadL, normalPadT, normalPadR, normalPadB;
    private int normalDialGravity = Gravity.END | Gravity.CENTER_VERTICAL;
    private int normalHeaderLeftGravity = Gravity.TOP;
    private int normalVisMusic = -1, normalVisMusicSlot = -1;
    private int normalVisPenfix = -1, normalVisKb = -1;
    private View headerLeft;
    private int compactW, compactH;
    private View dockPill;
    private RgbBorderView dockRgb;
    private TextView dockTitle, dockTilde, dockBadge, dockTime;
    private ProgressBar dockProgress;
    private android.animation.ValueAnimator dockAnim;
    private android.animation.ValueAnimator dockXAnim;
    private android.animation.ValueAnimator expandAnim;
    private int preCompactX = Integer.MIN_VALUE;
    private long dockSuppressUntil = 0;
    private int normalRadiusPx;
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
    private BroadcastReceiver stateRx;
    private boolean ticking = false;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        inst = this;
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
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
        scheduleDock();
        startTicker();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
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
        rowPenfix = root.findViewById(R.id.row_penfix);
        rowKb = root.findViewById(R.id.row_kb);
        rowMusic = root.findViewById(R.id.row_music);
        musicSlot = (FrameLayout) root.findViewById(R.id.music_slot);
        musicDisc = (DiscView) root.findViewById(R.id.music_disc);
        musicPrev = (android.widget.ImageView) root.findViewById(R.id.music_prev);
        musicPlay = (android.widget.ImageView) root.findViewById(R.id.music_play);
        musicNext = (android.widget.ImageView) root.findViewById(R.id.music_next);
        bubble = (TextView) root.findViewById(R.id.bubble);
        dockPill = root.findViewById(R.id.dock_pill);
        dockRgb = (RgbBorderView) root.findViewById(R.id.dock_rgb);
        dockTitle = (TextView) root.findViewById(R.id.dock_title);
        dockTilde = (TextView) root.findViewById(R.id.dock_tilde);
        dockBadge = (TextView) root.findViewById(R.id.dock_badge);
        dockTime = (TextView) root.findViewById(R.id.dock_time);
        dockProgress = (ProgressBar) root.findViewById(R.id.dock_progress);
        View.OnClickListener dockTap = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exitCompact(true);
            }
        };
        if (dockPill != null) dockPill.setOnClickListener(dockTap);
        if (dockTilde != null) dockTilde.setOnClickListener(dockTap);

        if (root instanceof OverlayFrame) {
            ((OverlayFrame) root).setTouchWatcher(new OverlayFrame.TouchWatcher() {
                @Override
                public void onTouchEvent(MotionEvent e) {
                    int a = e.getActionMasked();
                    if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
                        touching = true;
                        ui.removeCallbacks(dockRunnable);
                    } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                        touching = false;
                        persistPosition();
                        scheduleDock();
                    }
                }
            });
        }

        compactW = dp(114);
        compactH = dp(14);
        if (header instanceof ViewGroup && ((ViewGroup) header).getChildCount() > 0) {
            headerLeft = ((ViewGroup) header).getChildAt(0);
        }
        if (header != null) {
            normalPadL = header.getPaddingLeft();
            normalPadT = header.getPaddingTop();
            normalPadR = header.getPaddingRight();
            normalPadB = header.getPaddingBottom();
        }
        if (dial != null && dial.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            normalDialGravity = ((FrameLayout.LayoutParams) dial.getLayoutParams()).gravity;
            normalDialW = dial.getLayoutParams().width;
            normalDialH = dial.getLayoutParams().height;
        }
        if (headerLeft != null && headerLeft.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            normalHeaderLeftGravity = ((FrameLayout.LayoutParams) headerLeft.getLayoutParams()).gravity;
        }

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
                } else {
                    updateHud();
                }
            }
        };
        IntentFilter sf = new IntentFilter(ACTION_STATE);
        sf.addAction(ACTION_STYLE);
        sf.addAction(Music.ACTION_MUSIC);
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

    private void applyStyle() {
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        int w = Math.max(180, Math.min(340, sp.getInt(P_WIN_W, 240)));
        int r = Math.max(0, Math.min(96, sp.getInt(P_WIN_R, 24)));
        normalRadiusPx = dp(r);
        int a = Math.max(20, Math.min(100, winAlpha(this)));
        int preset = Math.max(0, Math.min(PRESETS.length - 1, sp.getInt(P_WIN_PRESET, 0)));
        int customBase = sp.getInt(P_WIN_BASE, 0);
        int tint = customBase != 0 ? customBase : PRESETS[preset];
        onHex = sp.getInt(P_ON_COLOR, 0x3DDC97);
        offHex = sp.getInt(P_OFF_COLOR, 0xF08A5D);

        int alpha = Math.round(255f * a / 100f);
        int base = (alpha << 24) | (tint & 0x00FFFFFF);

        boolean rgbOn = sp.getBoolean(P_RGB_ON, true);
        int rgbW = Math.max(1, Math.min(6, sp.getInt(P_RGB_W, 3)));
        float rgbSpeed = Math.max(10, Math.min(200, sp.getInt(P_RGB_SPEED, 60))) / 60f;
        if (rgbBorder != null) rgbBorder.configure(r, rgbW, rgbSpeed, rgbOn);

        normalW = dp(w);
        // 贴顶大胶囊：用主窗宽度（上限 320dp），能放下歌曲/进度/时长/展开钮。
        compactW = Math.max(dp(180), Math.min(dp(320), normalW));
        compactH = dp(46);
        ViewGroup.LayoutParams wlp = window.getLayoutParams();
        if (wlp != null) {
            if (!compact) normalH = wlp.height;
            wlp.width = compact ? compactW : normalW;
            if (compact) wlp.height = compactH;
            window.setLayoutParams(wlp);
        }
        if (lp != null) lp.width = compact ? compactW : normalW;
        winWidthPx = compact ? compactW : normalW;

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
        if (compact) {
            // 贴顶形态是透明 RGB 胶囊，不要毛玻璃底板。
            window.setBackgroundColor(Color.TRANSPARENT);
            if (rgbBorder != null) rgbBorder.setAlpha(0f);
        } else if (bg != null) {
            // 有背景图时压暗层封顶 67%：100% 会把图整块涂黑
            window.setBackground(new SkinDrawable(bg, dp(r), Math.min(alpha, 170) << 24));
            window.invalidate();
        } else {
            glass = new FrostedGlass(getResources().getDisplayMetrics().density)
                    .setRadiusDp(r, getResources().getDisplayMetrics().density)
                    .setBaseTint(base);
            window.setBackground(glass);
            window.invalidate();
            if (wantBg) addEvent("背景图读取失败，已回退纯色");
        }
        // 圆钮：描边比窗体深一档（不然和半透明底糊在一起），中心混 30% 主题强调色
        if (dial != null) {
            int accent = Theme.accent(this);
            int fill = blendRgb(tint, accent, 0.30f);
            int edge = blendRgb(tint, 0x000000, 0.42f);
            dialFillColor = (alpha << 24) | (fill & 0x00FFFFFF);
            dialEdgeColor = (Math.max(alpha, 150) << 24) | (edge & 0x00FFFFFF);
            applyNormalDial();
            if (dialChev != null) dialChev.setColorFilter(Theme.text(this));
        }
        applyDockStyle(tint, alpha, rgbOn, rgbW, rgbSpeed);
        updateHud();
        Theme.squircleize(root);
    }

    /** 贴顶大胶囊：外圈左右全圆角，徽标/展开钮各自也是左右圆角。 */
    private void applyDockStyle(int tint, int alpha, boolean rgbOn, int rgbW, float rgbSpeed) {
        if (dockPill == null) return;
        int accent = Theme.accent(this);
        int edge = (Math.max(alpha, 170) << 24) | (blendRgb(tint, 0xFFFFFF, 0.55f) & 0x00FFFFFF);
        int fill = (0xFF << 24) | (blendRgb(tint, accent, 0.55f) & 0x00FFFFFF);
        int badgeFill = (0xFF << 24) | (blendRgb(tint, accent, 0.68f) & 0x00FFFFFF);
        int dockRadius = compactH > 0 ? compactH / 2 : dp(23);
        ViewGroup.LayoutParams dlp = dockPill.getLayoutParams();
        if (dlp != null) {
            dlp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            dlp.height = compactH > 0 ? compactH : dp(46);
            dockPill.setLayoutParams(dlp);
        }
        dockPill.setBackground(new SquircleDrawable(0x00000000, edge, dp(1), dockRadius));
        if (dockBadge != null) {
            dockBadge.setBackground(new SquircleDrawable(badgeFill, edge, dp(1), dp(14)));
            dockBadge.setTextColor(Theme.contrast(badgeFill));
            dockBadge.setText("音乐");
        }
        if (dockTitle != null) {
            dockTitle.setTextColor(0xFFF472B6);
            dockTitle.setSelected(true);
        }
        if (dockTime != null) dockTime.setTextColor(0xCCFFFFFF);
        if (dockProgress != null) {
            dockProgress.setProgressTintList(ColorStateList.valueOf(accent));
            dockProgress.setProgressBackgroundTintList(ColorStateList.valueOf(0x33FFFFFF));
        }
        if (dockTilde != null) {
            dockTilde.setBackground(new SquircleDrawable(fill, edge, dp(1), Math.max(dp(14), dp(16))));
            dockTilde.setTextColor(Theme.contrast(fill));
        }
        if (dockRgb != null) {
            int radiusDp = Math.max(1, Math.round(compactH / 2f
                    / getResources().getDisplayMetrics().density));
            dockRgb.configure(radiusDp, Math.max(1, Math.min(2, rgbW)), rgbSpeed, rgbOn);
        }
        updateDockInfo();
    }

    /** 恢复原版 48dp 圆钮：只留环，中心透明。 */
    private void applyNormalDial() {
        if (dial == null || !(dial.getLayoutParams() instanceof FrameLayout.LayoutParams)) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) dial.getLayoutParams();
        lp.width = normalDialW > 0 ? normalDialW : dp(48);
        lp.height = normalDialH > 0 ? normalDialH : dp(48);
        lp.gravity = normalDialGravity;
        dial.setLayoutParams(lp);
        int edge = dialEdgeColor != 0 ? dialEdgeColor : 0xCC48D8B0;
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setColor(Color.TRANSPARENT);
        g.setStroke(dp(2), edge);
        dial.setBackground(g);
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
                if (compact) {
                    exitCompact(true);
                    return;
                }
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
        // 圆钮以前只绑点击，拖它只会触发“展开全屏”；这里和标题栏一样绑定拖动+点击，
        // 手指从圆钮上拖到屏幕顶部也能吸附。
        bindTapToggle(dial, new Runnable() {
            @Override
            public void run() {
                if (compact) {
                    exitCompact(true);
                    return;
                }
                setExpanded(!expanded, true);
            }
        });
    }

    /** 小按钮的按压反馈：按下缩 0.9，抬起回弹并触发。 */
    private void bindPress(View v, final Runnable onTap) {
        if (v == null) return;
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    view.animate().scaleX(0.9f).scaleY(0.9f).setDuration(110).setInterpolator(Anim.EASE).start();
                } else if (a == MotionEvent.ACTION_UP) {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(150).setInterpolator(Anim.EASE).start();
                    if (onTap != null) onTap.run();
                } else if (a == MotionEvent.ACTION_CANCEL) {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(150).setInterpolator(Anim.EASE).start();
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
                        if (snapAnim != null) snapAnim.cancel();
                        view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(120).setInterpolator(Anim.EASE).start();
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
                        view.animate().scaleX(1f).scaleY(1f).setDuration(160).setInterpolator(Anim.EASE).start();
                        if (!moved && onTap != null) {
                            onTap.run();
                        } else if (moved) {
                            if (compact && !nearTop()) exitCompact(false);
                            persistPosition();
                            scheduleDock();
                        }
                        return true;
                }
                return false;
            }
        });
    }

    /** 状态栏/刘海/DeX 顶栏占掉的高度；全屏隐藏时为 0，吸附到真正的屏幕顶。 */
    private int topInset() {
        if (root != null) {
            try {
                android.view.WindowInsets insets = root.getRootWindowInsets();
                if (insets != null) {
                    if (Build.VERSION.SDK_INT >= 30) {
                        return insets.getInsets(android.view.WindowInsets.Type.statusBars()).top;
                    }
                    return insets.getSystemWindowInsetTop();
                }
            } catch (Throwable ignored) {
            }
        }
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 0;
    }

    private boolean nearTop() {
        int y = lp != null ? lp.y : ballY + winShiftY;
        return y <= topInset() + dp(SNAP_TOP_DP);
    }

    /** 贴边后开始计时；手指还在屏幕上、或已经收成胶囊时不排。 */
    private void scheduleDock() {
        ui.removeCallbacks(dockRunnable);
        if (compact || touching || !nearTop()) return;
        if (SystemClock.uptimeMillis() < dockSuppressUntil) return;
        ui.postDelayed(dockRunnable, EDGE_IDLE_MS);
    }

    /** 靠近屏幕上沿松手：吸附到 edge，而不是停在离顶部几像素的尴尬位置。 */
    private void snapToTop(View view) {
        int from = ballY;
        int to = topInset() + dp(2);
        if (from == to) {
            persistPosition();
            enterCompact();
            return;
        }
        if (snapAnim != null) snapAnim.cancel();
        if (view != null) view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
        final android.animation.ValueAnimator va = android.animation.ValueAnimator.ofInt(from, to);
        va.setDuration(160);
        va.setInterpolator(Anim.EASE);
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
                enterCompact();
            }
        });
        snapAnim = va;
        va.start();
    }

    /** 吸顶后收成大胶囊：音乐徽标 + 滚动歌名 + 进度/时长 + 展开钮，水平居中。 */
    private void enterCompact() {
        if (compact || window == null || header == null || dockPill == null) return;
        compact = true;
        compactWasExpanded = expanded;
        preCompactX = ballX;
        if (normalW <= 0) normalW = window.getWidth() > 0 ? window.getWidth() : dp(240);
        if (normalH == 0) normalH = window.getHeight();
        if (animating) {
            animating = false;
            if (body != null) body.animate().cancel();
        }
        if (body != null) {
            body.animate().cancel();
            body.setVisibility(View.GONE);
        }
        if (header != null) header.setVisibility(View.GONE);
        if (bubble != null) {
            bubble.animate().cancel();
            bubble.setVisibility(View.GONE);
        }
        window.setBackgroundColor(Color.TRANSPARENT);
        if (rgbBorder != null) {
            rgbBorder.animate().cancel();
            rgbBorder.animate().alpha(0f).setDuration(220).setInterpolator(Anim.EASE).start();
        }

        int fromW = window.getWidth();
        int fromH = window.getHeight();
        if (fromW <= 0) fromW = normalW > 0 ? normalW : dp(240);
        if (fromH <= 0) fromH = normalH > 0 ? normalH : dp(188);
        ViewGroup.LayoutParams wlp = window.getLayoutParams();
        wlp.width = fromW;
        wlp.height = fromH;
        window.setLayoutParams(wlp);
        winWidthPx = compactW;

        ViewGroup.LayoutParams dlp = dockPill.getLayoutParams();
        if (dlp != null) {
            dlp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            dlp.height = compactH;
            dockPill.setLayoutParams(dlp);
        }
        updateDockInfo();
        ui.removeCallbacks(dockTicker);
        ui.postDelayed(dockTicker, 400);
        dockPill.setVisibility(View.VISIBLE);
        dockPill.setAlpha(0f);
        dockPill.setScaleX(0.92f);
        dockPill.setScaleY(0.92f);
        dockPill.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(240).setInterpolator(Anim.EASE).start();

        int[] ss = ScreenSize.get(this, wm);
        int targetX = Math.max(dp(2), (ss[0] - compactW) / 2);
        animateBallX(targetX, 240);
        animateCompactSize(fromW, fromH, compactW, compactH);
    }

    private void animateBallX(final int targetX, long duration) {
        if (dockXAnim != null) dockXAnim.cancel();
        if (ballX == targetX) {
            relayout(expanded);
            return;
        }
        final int fromX = ballX;
        dockXAnim = android.animation.ValueAnimator.ofInt(fromX, targetX);
        dockXAnim.setDuration(duration);
        dockXAnim.setInterpolator(Anim.EASE);
        dockXAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(android.animation.ValueAnimator a) {
                ballX = (Integer) a.getAnimatedValue();
                relayout(expanded);
            }
        });
        dockXAnim.start();
    }

    private void animateCompactSize(final int fromW, final int fromH,
                                    final int toW, final int toH) {
        if (compactAnim != null) compactAnim.cancel();
        if (fromW == toW && fromH == toH) {
            setWindowSize(toW, toH);
            return;
        }
        compactAnim = android.animation.ValueAnimator.ofFloat(0f, 1f);
        compactAnim.setDuration(240);
        compactAnim.setInterpolator(Anim.EASE);
        compactAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(android.animation.ValueAnimator a) {
                float t = (Float) a.getAnimatedValue();
                setWindowSize(Math.round(fromW + (toW - fromW) * t),
                        Math.round(fromH + (toH - fromH) * t));
            }
        });
        compactAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                setWindowSize(toW, toH);
            }
        });
        compactAnim.start();
    }

    /** 退出胶囊；open=true 从屏幕中间向两侧展开，不再跳回吸附前的 x。 */
    private void exitCompact(boolean open) {
        if (!compact) return;
        compact = false;
        boolean want = open || compactWasExpanded;
        int restoreX = preCompactX != Integer.MIN_VALUE ? preCompactX : ballX;
        preCompactX = Integer.MIN_VALUE;
        ui.removeCallbacks(dockTicker);
        // 展开后别立刻又被 1.8s 空闲计时吸回去。
        dockSuppressUntil = SystemClock.uptimeMillis() + EDGE_IDLE_MS + 1500;
        if (dockXAnim != null) dockXAnim.cancel();
        if (expandAnim != null) expandAnim.cancel();
        if (dockPill != null) {
            dockPill.animate().cancel();
            dockPill.setVisibility(View.GONE);
        }
        if (header != null) header.setVisibility(View.VISIBLE);
        if (rgbBorder != null) {
            rgbBorder.animate().cancel();
            rgbBorder.animate().alpha(1f).setDuration(200).setInterpolator(Anim.EASE).start();
        }
        if (compactAnim != null) compactAnim.cancel();
        applyNormalDial();
        if (body != null) body.animate().cancel();
        animating = false;
        expanded = false;
        int fromW = window != null ? window.getWidth() : compactW;
        int fromH = window != null ? window.getHeight() : compactH;
        if (fromW <= 0) fromW = compactW > 0 ? compactW : dp(200);
        if (fromH <= 0) fromH = compactH > 0 ? compactH : dp(46);
        int targetW = normalW > 0 ? normalW : dp(240);
        int targetH = normalH > 0 ? normalH : dp(100);
        applyStyle();
        if (window != null) {
            setWindowSize(fromW, fromH);
            winWidthPx = fromW;
        }
        if (open) {
            int[] ss = ScreenSize.get(this, wm);
            animateCenterExpand(fromW, fromH, targetW, targetH, ss[0], want);
        } else {
            setWindowSize(targetW, targetH);
            animateBallX(restoreX, 220);
            if (want) setExpanded(true, true);
            else relayout(false);
        }
    }

    /**
     * 从中心向左右展开：每帧保持窗口中心在屏幕中线，宽高从胶囊尺寸长到主窗尺寸。
     */
    private void animateCenterExpand(final int fromW, final int fromH,
                                     final int toW, final int toH,
                                     final int screenW, final boolean wantOpen) {
        if (expandAnim != null) expandAnim.cancel();
        expandAnim = android.animation.ValueAnimator.ofFloat(0f, 1f);
        expandAnim.setDuration(260);
        expandAnim.setInterpolator(Anim.EASE);
        expandAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(android.animation.ValueAnimator a) {
                float t = (Float) a.getAnimatedValue();
                int w = Math.round(fromW + (toW - fromW) * t);
                int h = Math.round(fromH + (toH - fromH) * t);
                setWindowSize(w, h);
                ballX = Math.max(dp(2), (screenW - w) / 2);
                relayout(false);
            }
        });
        expandAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator a) {
                setWindowSize(toW, toH);
                ballX = Math.max(dp(2), (screenW - toW) / 2);
                relayout(false);
                expandAnim = null;
                if (wantOpen) setExpanded(true, true);
            }
        });
        expandAnim.start();
    }

    private void setWindowSize(int w, int h) {
        if (window == null) return;
        ViewGroup.LayoutParams wlp = window.getLayoutParams();
        wlp.width = w;
        wlp.height = h;
        window.setLayoutParams(wlp);
        window.requestLayout();
        winWidthPx = w;
        relayout(expanded);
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
        int minY = topInset() + dp(2);
        if (ballX < dp(2)) ballX = dp(2);
        if (ballY + winShiftY < minY) ballY = minY - winShiftY;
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

        if (ballX + w > sw - dp(2)) ballX = Math.max(dp(2), sw - dp(2) - w);
        if (ballX < dp(2)) ballX = dp(2);

        // 纵向只让窗口上移，不改 ballY：气泡每弹一次就把球永久顶高一截是很难受的
        int minY = topInset() + dp(2);
        int y = ballY;
        int maxY = Math.max(minY, sh - dp(2) - h);
        if (y > maxY) y = maxY;
        if (y < minY) y = minY;
        winShiftY = y - ballY;

        lp.width = WindowManager.LayoutParams.WRAP_CONTENT;
        lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
        lp.x = ballX;
        lp.y = y;
        try {
            wm.updateViewLayout(root, lp);
        } catch (Exception ignored) {
        }
        scheduleDock();
    }

    // ---------------- 展开 / 收起：高度内卷 ----------------

    private void setExpanded(final boolean on, boolean animate) {
        if (expanded == on && !animating) return;
        expanded = on;
        applyMusicFold(!on);
        if (on) hideBubble();
        if (dialChev != null) {
            dialChev.animate().rotation(on ? 180f : 0f).setDuration(220)
                    .setInterpolator(Anim.EASE)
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
        va.setInterpolator(Anim.EASE);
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
        body.animate().alpha(1f).setDuration(on ? 220 : 140).setInterpolator(Anim.EASE).start();
    }

    // ---------------- 顶部滚动信息位 ----------------

    private void pushMessage(String text) {
        if (text == null || text.length() == 0) return;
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
            tvMsg.animate().translationY(-h).alpha(0f).setDuration(140).setInterpolator(Anim.EASE_IN)
                    .withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            msgIn(text, h);
                        }
                    }).start();
        } else {
            topRest.animate().translationY(-h).alpha(0f).setDuration(140).setInterpolator(Anim.EASE_IN).start();
            msgIn(text, h);
        }
    }

    private void msgIn(String text, int h) {
        tvMsg.setText(text);
        tvMsg.setVisibility(View.VISIBLE);
        tvMsg.setTranslationY(h);
        tvMsg.setAlpha(0f);
        tvMsg.animate().translationY(0f).alpha(1f).setDuration(190)
                .setInterpolator(Anim.EASE)
                .start();
    }

    private void rollBackToRest() {
        if (tvMsg == null || tvMsg.getVisibility() != View.VISIBLE) return;
        final int h = dp(18);
        tvMsg.animate().translationY(-h).alpha(0f).setDuration(150).setInterpolator(Anim.EASE_IN)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        tvMsg.setVisibility(View.INVISIBLE);
                        tvMsg.setTranslationY(0f);
                        topRest.setTranslationY(h);
                        topRest.setAlpha(0f);
                        topRest.animate().translationY(0f).alpha(1f).setDuration(190).setInterpolator(Anim.EASE).start();
                    }
                }).start();
    }

    // ---------------- 气泡 ----------------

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
                ? Anim.EASE_IN
                : Anim.EASE_OUT);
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
        if (tvTime == null) return;
        tvTime.setText(new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                .format(new java.util.Date()));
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
        updateDockInfo();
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

    /** 贴顶胶囊的滚动歌名、进度、时长；数据来自 MusicWatcher。 */
    private void updateDockInfo() {
        if (dockTitle == null) return;
        String title = Music.title == null ? "" : Music.title.trim();
        if (title.length() == 0) title = "当前歌曲";
        if (!title.contentEquals(dockTitle.getText())) dockTitle.setText(title);
        dockTitle.setSelected(true);
        long duration = Math.max(0, Music.durationMs);
        long position = Math.max(0, Music.currentPosition());
        if (duration > 0 && position > duration) position = duration;
        if (dockTime != null) {
            dockTime.setText(fmtDuration(position) + " / "
                    + (duration > 0 ? fmtDuration(duration) : "--:--"));
        }
        if (dockProgress != null) {
            int p = duration > 0 ? Math.round(position * 1000f / duration) : 0;
            dockProgress.setProgress(Math.max(0, Math.min(1000, p)));
        }
    }

    private String fmtDuration(long ms) {
        long sec = Math.max(0, ms / 1000L);
        long m = sec / 60;
        long s = sec % 60;
        if (m > 99) m = 99;
        return String.format(java.util.Locale.ROOT, "%02d:%02d", m, s);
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
