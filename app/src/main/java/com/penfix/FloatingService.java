package com.penfix;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 悬浮窗 = 软件第二核心：一个可拖动的圆钮 + 展开式控制台。
 *
 * 单击圆钮展开/收起面板；面板展开时长按收起，未展开时长按关闭悬浮窗。
 * 面板里能直接启停 penfix / keyboardfix、重新校准；显示哪些条目由软件内开关决定。
 * 面板收起时，圆钮右侧可弹气泡（例如「已完成校准」）。
 */
public class FloatingService extends Service {

    public static final String ACTION_STOP = "com.penfix.action.STOP";
    public static final String ACTION_BUBBLE = "com.penfix.action.BUBBLE";
    public static final String EXTRA_TEXT = "extra_text";

    public static final String EXTRA_DEVICE = "extra_device";
    public static final String EXTRA_TIMEOUT = "extra_timeout";

    public static final String PREFS = "penfix";
    public static final String KEY_DEVICE = "device";
    public static final String KEY_TIMEOUT = "timeout";

    public static final String P_ENABLED = "float_enabled";
    public static final String P_SHOW_PENFIX = "float_show_penfix";
    public static final String P_SHOW_KB = "float_show_kb";
    public static final String P_SHOW_AREA = "float_show_area";

    private WindowManager wm;
    private View root;
    private TextView btn;
    private TextView bubble;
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
    private boolean expanded = false;
    private Runnable bubbleHide;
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
        root = LayoutInflater.from(this).inflate(R.layout.floating_window, null);
        btn = (TextView) root.findViewById(R.id.btn);
        bubble = (TextView) root.findViewById(R.id.bubble);
        panel = root.findViewById(R.id.panel);
        stPenfix = (TextView) root.findViewById(R.id.st_penfix);
        stKb = (TextView) root.findViewById(R.id.st_kb);
        stArea = (TextView) root.findViewById(R.id.st_area);
        btnPenfix = (android.widget.Button) root.findViewById(R.id.btn_penfix);
        btnKb = (android.widget.Button) root.findViewById(R.id.btn_kb);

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
        lp.x = 60;
        lp.y = 260;

        try {
            wm.addView(root, lp);
        } catch (Exception e) {
            toast("悬浮窗添加失败：" + e.getMessage());
            stopSelf();
            return;
        }
        bindTouch();
        bindPanel();
        refreshPanel();
    }

    private void bindPanel() {
        btnPenfix.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (runner.isRunning()) {
                    runner.stop(FloatingService.this);
                    toast("已停止抬笔");
                } else {
                    startFix();
                }
                refreshPanel();
            }
        });
        btnKb.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(FloatingService.this, KbService.class);
                if (KbService.isRunning() || KbConfig.wantRun(FloatingService.this)) {
                    i.setAction(KbService.ACTION_STOP);
                    startService(i);
                } else {
                    i.setAction(KbService.ACTION_START);
                    if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
                    else startService(i);
                }
                ui.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        refreshPanel();
                    }
                }, 400);
            }
        });
        root.findViewById(R.id.btn_area).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stArea.setText("校准中…");
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final TabletConfig.Result r = AreaConfig.applyAndRemember(FloatingService.this);
                        ui.post(new Runnable() {
                            @Override
                            public void run() {
                                stArea.setText(r.ok ? "校准 已完成" : "校准 失败");
                                if (r.ok) showBubble("已完成校准", 2200);
                                else toast(r.msg.split("\n")[0]);
                            }
                        });
                    }
                }).start();
            }
        });
        root.findViewById(R.id.btn_collapse).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setExpanded(false);
            }
        });
    }

    private void bindTouch() {
        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        btn.setOnTouchListener(new View.OnTouchListener() {
            float downRawX, downRawY;
            int startX, startY;
            boolean moved;
            boolean longPressed;
            Runnable longPress;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = e.getRawX();
                        downRawY = e.getRawY();
                        startX = lp.x;
                        startY = lp.y;
                        moved = false;
                        longPressed = false;
                        longPress = new Runnable() {
                            @Override
                            public void run() {
                                longPressed = true;
                                if (expanded) {
                                    setExpanded(false);
                                } else {
                                    getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                                            .putBoolean(P_ENABLED, false).apply();
                                    stopSelf();
                                }
                            }
                        };
                        ui.postDelayed(longPress, 900);
                        return true;

                    case MotionEvent.ACTION_MOVE: {
                        int dx = (int) (e.getRawX() - downRawX);
                        int dy = (int) (e.getRawY() - downRawY);
                        if (Math.abs(dx) > slop || Math.abs(dy) > slop) {
                            moved = true;
                            if (longPress != null) {
                                ui.removeCallbacks(longPress);
                                longPress = null;
                            }
                        }
                        if (moved) {
                            lp.x = startX + dx;
                            lp.y = startY + dy;
                            clamp();
                            try {
                                wm.updateViewLayout(root, lp);
                            } catch (Exception ignored) {
                            }
                        }
                        return true;
                    }

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (longPress != null) {
                            ui.removeCallbacks(longPress);
                            longPress = null;
                        }
                        if (!moved && !longPressed) {
                            setExpanded(!expanded);
                        }
                        return true;
                }
                return false;
            }
        });
    }

    private void setExpanded(boolean on) {
        expanded = on;
        panel.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) {
            hideBubble();
            refreshPanel();
        }
        clamp();
        try {
            wm.updateViewLayout(root, lp);
        } catch (Exception ignored) {
        }
    }

    /** 面板展开后别飘出屏幕 */
    private void clamp() {
        try {
            int sw = getResources().getDisplayMetrics().widthPixels;
            root.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
            int w = root.getMeasuredWidth();
            if (lp.x + w > sw) lp.x = Math.max(0, sw - w - 8);
            if (lp.x < 0) lp.x = 0;
            if (lp.y < 0) lp.y = 0;
        } catch (Exception ignored) {
        }
    }

    // ---------------- 气泡 ----------------

    private void showBubble(String text, long durationMs) {
        if (bubble == null) return;
        if (expanded) return;
        bubble.setText(text == null ? "" : text);
        bubble.setVisibility(View.VISIBLE);
        if (bubbleHide != null) ui.removeCallbacks(bubbleHide);
        bubbleHide = new Runnable() {
            @Override
            public void run() {
                bubbleHide = null;
                if (bubble != null) bubble.setVisibility(View.GONE);
            }
        };
        ui.postDelayed(bubbleHide, durationMs > 0 ? durationMs : 2400);
        clamp();
        try {
            wm.updateViewLayout(root, lp);
        } catch (Exception ignored) {
        }
    }

    private void hideBubble() {
        if (bubbleHide != null) {
            ui.removeCallbacks(bubbleHide);
            bubbleHide = null;
        }
        if (bubble != null) bubble.setVisibility(View.GONE);
    }

    // ---------------- 状态刷新 ----------------

    private void startTicker() {
        if (ticking) return;
        ticking = true;
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                updateBall();
                refreshPanel();
                ui.postDelayed(this, 1200);
            }
        }, 600);
    }

    private void updateBall() {
        if (btn == null) return;
        boolean penfixOn = runner.isRunning();
        boolean kbOn = KbService.isRunning();
        boolean any = penfixOn || kbOn;
        btn.setText(any ? "■" : "▶");
        btn.setTextColor(any ? 0xFFD8FFE9 : 0xFFE6EDF3);
        if (btn.getBackground() instanceof GradientDrawable) {
            GradientDrawable g = (GradientDrawable) btn.getBackground().mutate();
            g.setColor(any ? 0xCC11703C : 0xCC1F2933);
        }
    }

    private void refreshPanel() {
        if (panel == null) return;
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        boolean showPenfix = sp.getBoolean(P_SHOW_PENFIX, false);
        boolean showKb = KbConfig.showInBall(this);
        boolean showArea = AreaConfig.showInBall(this) && AreaConfig.isEnabled(this);

        stPenfix.setVisibility(showPenfix ? View.VISIBLE : View.GONE);
        btnPenfix.setVisibility(showPenfix ? View.VISIBLE : View.GONE);
        stKb.setVisibility(showKb ? View.VISIBLE : View.GONE);
        btnKb.setVisibility(showKb ? View.VISIBLE : View.GONE);
        stArea.setVisibility(showArea ? View.VISIBLE : View.GONE);
        root.findViewById(R.id.btn_area).setVisibility(showArea ? View.VISIBLE : View.GONE);

        boolean penfixOn = runner.isRunning();
        stPenfix.setText(penfixOn ? "抬笔 · 监听中" : "抬笔 · 停止");
        btnPenfix.setText(penfixOn ? "停止抬笔" : "启动抬笔");

        boolean kbWant = KbConfig.wantRun(this);
        stKb.setText(kbWant ? "映射 · " + KbService.statusText() : "映射 · 停止");
        btnKb.setText(kbWant ? "停止映射" : "启动映射");

        stArea.setText(AreaConfig.statusLine(this));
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
                .build();
        startForeground(1001, n);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
