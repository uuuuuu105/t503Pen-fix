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
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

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
    /** 任何"该刷新了"的事件都发这条；悬浮窗不再靠定时轮询。 */
    public static final String ACTION_STATE = "com.penfix.action.STATE";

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
    private View header, body, rowPenfix, rowKb, dial;
    private TextView tvBattery, tvTime, tvPenfix, tvKb, tvEvents;
    private android.widget.ImageView hexPenfix, hexKb, dialChev;
    private BroadcastReceiver rxBattery, rxTime;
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
    private int ballSize;
    private int gap;
    private int panelWidth;

    private boolean expanded = false;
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
        device = sp.getString(KEY_DEVICE, "/dev/input/event17");
        timeoutSec = sp.getString(KEY_TIMEOUT, ScriptRunner.DEFAULT_TIMEOUT);
        ballSize = dp(54);
        barH = dp(44);
        barW = dp(132);
        gap = dp(8);
        panelWidth = dp(300);
        DisplayMetrics dm = getResources().getDisplayMetrics();
        ballX = sp.getInt(P_BALL_X, dp(16));
        ballY = sp.getInt(P_BALL_Y, Math.min(dp(220), dm.heightPixels / 3));
        clampBall();
        startForegroundSafe();
        showOverlay();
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

    @Override
    public void onDestroy() {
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
        ui.removeCallbacksAndMessages(null);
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
        float dens = getResources().getDisplayMetrics().density;
        root = LayoutInflater.from(this).inflate(R.layout.floating_window, null);
        window = (android.widget.LinearLayout) root.findViewById(R.id.window);
        header = root.findViewById(R.id.header);
        body = root.findViewById(R.id.window_body);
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
        bubble = (TextView) root.findViewById(R.id.bubble);

        glass = new FrostedGlass(dens).setRadiusDp(24f, dens).setBaseTint(0xF20E1319);
        window.setBackground(glass);

        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        lp = new WindowManager.LayoutParams(
                dp(254),
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;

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
                updateHud();
            }
        };
        IntentFilter sf = new IntentFilter(ACTION_STATE);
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
                    tvBattery.setText("电量 " + (lvl * 100 / sc) + "%");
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
        relayout(false);
        updateHud();
    }

    /** 三行里两行是开关，点一下切换模块；圆钮只负责展开/收起。 */
    private void bindWindow() {
        bindTapToggle(rowPenfix, new Runnable() {
            @Override
            public void run() {
                if (runner.isRunning()) {
                    runner.stop(FloatingService.this);
                    addEvent("抬笔 已关闭");
                    toast("已停止抬笔");
                } else {
                    startFix();
                    addEvent("抬笔 已开启");
                }
                updateHud();
                notifyState(FloatingService.this);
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
        dial.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setExpanded(!expanded, true);
            }
        });
        dial.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(120).start();
                } else if (e.getActionMasked() == MotionEvent.ACTION_UP
                        || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
                }
                return false;
            }
        });
    }

    /**
     * 同一个手势既当点击又当拖动：超过 slop 才算拖，否则抬手算点。
     * 长按关掉悬浮窗（老习惯，别在列表里误触）。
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
                        view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(120).start();
                        downRawX = e.getRawX();
                        downRawY = e.getRawY();
                        startX = ballX;
                        startY = ballY;
                        moved = false;
                        longPressed = false;
                        longPress = new Runnable() {
                            @Override
                            public void run() {
                                longPressed = true;
                                persistPosition();
                            }
                        };
                        ui.postDelayed(longPress, 1200);
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        int dx = (int) (e.getRawX() - downRawX);
                        int dy = (int) (e.getRawY() - downRawY);
                        if (!moved && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
                            moved = true;
                            if (longPress != null) {
                                ui.removeCallbacks(longPress);
                                longPress = null;
                            }
                            if (expanded) setExpanded(false, false);
                        }
                        if (moved) {
                            ballX = startX + dx;
                            ballY = startY + dy;
                            relayout(false);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        view.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
                        if (longPress != null) {
                            ui.removeCallbacks(longPress);
                            longPress = null;
                        }
                        if (!moved && !longPressed && onTap != null) {
                            onTap.run();
                        } else if (moved) {
                            persistPosition();
                        }
                        return true;
                }
                return false;
            }
        });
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
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int sw = dm.widthPixels;
        int sh = dm.heightPixels;
        int w = Math.min(dp(254), sw);
        if (ballX < 0) ballX = dp(4);
        if (ballY < 0) ballY = dp(4);
        if (ballX + w > sw) ballX = Math.max(0, sw - w);
        if (ballY + dp(80) > sh) ballY = Math.max(0, sh - dp(80));
    }

    /**
     * 窗口就是一个竖着的整体：头部（电量/时间/两行开关/圆钮）+ 可选的事件区。
     * 尺寸直接由测量结果给，位置左对齐自己、向下生长，不做屏幕半区自适应。
     */
    private void relayout(boolean wantExpand) {
        if (root == null || wm == null) return;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int sw = dm.widthPixels;
        int sh = dm.heightPixels;

        body.setVisibility(wantExpand ? View.VISIBLE : View.GONE);
        int w = Math.min(dp(254), sw - dp(8));
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int h = root.getMeasuredHeight();
        if (h > sh - dp(16)) h = sh - dp(16);

        if (ballX + w > sw - dp(4)) ballX = Math.max(dp(4), sw - dp(4) - w);
        if (ballY + h > sh - dp(4)) ballY = Math.max(dp(4), sh - dp(4) - h);
        if (ballX < dp(2)) ballX = dp(2);
        if (ballY < dp(2)) ballY = dp(2);

        lp.width = w;
        lp.height = h;
        lp.x = ballX;
        lp.y = ballY;
        try {
            wm.updateViewLayout(root, lp);
        } catch (Exception ignored) {
        }
    }

    // ---------------- 展开 / 收起 ----------------

    private void setExpanded(final boolean on, boolean animate) {
        if (expanded == on && !animating) return;
        expanded = on;
        if (on) hideBubble();
        if (dialChev != null) {
            dialChev.animate().rotation(on ? 180f : 0f).setDuration(220)
                    .setInterpolator(new android.view.animation.PathInterpolator(0.23f, 1f, 0.32f, 1f)).start();
        }
        if (!animate) {
            animating = false;
            body.animate().cancel();
            body.setAlpha(1f);
            body.setTranslationY(0f);
            body.setVisibility(on ? View.VISIBLE : View.GONE);
            relayout(on);
            return;
        }
        animating = true;
        if (on) {
            body.setVisibility(View.VISIBLE);
            body.setAlpha(0f);
            body.setTranslationY(-dp(6));
            relayout(true);
            body.animate().alpha(1f).translationY(0f).setDuration(200)
                    .setInterpolator(new android.view.animation.PathInterpolator(0.23f, 1f, 0.32f, 1f))
                    .withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            animating = false;
                        }
                    }).start();
        } else {
            body.animate().alpha(0f).translationY(-dp(6)).setDuration(160)
                    .setInterpolator(new android.view.animation.PathInterpolator(0.23f, 1f, 0.32f, 1f))
                    .withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            body.setVisibility(View.GONE);
                            body.setAlpha(1f);
                            body.setTranslationY(0f);
                            relayout(false);
                            animating = false;
                        }
                    }).start();
        }
    }

    // ---------------- 气泡 ----------------

    private void showBubble(String text, long durationMs) {
        if (bubble == null) return;
        bubble.setText(text == null ? "" : text);
        bubble.setVisibility(View.VISIBLE);
        bubble.setAlpha(0f);
        relayout(expanded);
        bubble.animate().alpha(1f).setDuration(200).start();
        if (bubbleHide != null) ui.removeCallbacks(bubbleHide);
        bubbleHide = new Runnable() {
            @Override
            public void run() {
                bubbleHide = null;
                if (bubble == null) return;
                bubble.animate().alpha(0f).setDuration(160)
                        .withEndAction(new Runnable() {
                            @Override
                            public void run() {
                                bubble.setVisibility(View.GONE);
                                bubble.setAlpha(1f);
                                relayout(expanded);
                            }
                        }).start();
            }
        };
        ui.postDelayed(bubbleHide, durationMs > 0 ? durationMs : 2400);
    }

    private void hideBubble() {
        if (bubbleHide != null) {
            ui.removeCallbacks(bubbleHide);
            bubbleHide = null;
        }
        if (bubble != null && bubble.getVisibility() == View.VISIBLE) {
            bubble.animate().cancel();
            bubble.setAlpha(1f);
            bubble.setVisibility(View.GONE);
        }
    }

    /**
     * 30 秒兜底一次。真正的刷新由 ACTION_STATE 广播、电池/时间广播驱动，
     * 不再 1.2 秒叫醒一次主线程。
     */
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
    }

    private void setHex(android.widget.ImageView v, boolean on) {
        if (v == null) return;
        v.setColorFilter(getColor(on ? R.color.state_on : R.color.state_off));
    }

    private void addEvent(String text) {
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
