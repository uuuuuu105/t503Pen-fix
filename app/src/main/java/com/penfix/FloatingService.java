package com.penfix;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.graphics.PixelFormat;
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
 * 悬浮窗前台服务：一个可拖动的小圆钮。
 * 单击 = 开始 / 停止；长按 = 关闭悬浮窗。
 */
public class FloatingService extends Service {

    public static final String ACTION_STOP = "com.penfix.action.STOP";
    public static final String EXTRA_DEVICE = "extra_device";
    public static final String PREFS = "penfix";
    public static final String KEY_DEVICE = "device";
    public static final String KEY_TIMEOUT = "timeout";
    public static final String EXTRA_TIMEOUT = "extra_timeout";

    private static final int IDLE = 0;
    private static final int CHECKING = 1;
    private static final int RUNNING = 2;
    private static final int ERROR = 3;

    private WindowManager wm;
    private View root;
    private TextView btn;
    private WindowManager.LayoutParams lp;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ScriptRunner runner = new ScriptRunner();
    private int state = IDLE;
    private String device = "/dev/input/event17";
    private String timeoutSec = ScriptRunner.DEFAULT_TIMEOUT;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        device = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(KEY_DEVICE, "/dev/input/event17");
        timeoutSec = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(KEY_TIMEOUT, ScriptRunner.DEFAULT_TIMEOUT);
        startForegroundSafe();
        showOverlay();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            if (ACTION_STOP.equals(intent.getAction())) {
                stopSelf();
                return START_NOT_STICKY;
            }
            String d = intent.getStringExtra(EXTRA_DEVICE);
            if (d != null && d.length() > 0) {
                device = d;
            }
            String t = intent.getStringExtra(EXTRA_TIMEOUT);
            if (t != null && t.length() > 0) {
                timeoutSec = t;
            }
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (pendingReset != null) {
            ui.removeCallbacks(pendingReset);
            pendingReset = null;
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

    // ---------------- 悬浮窗 ----------------

    private void showOverlay() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        root = LayoutInflater.from(this).inflate(R.layout.floating_window, null);
        btn = (TextView) root.findViewById(R.id.btn);

        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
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
        setState(IDLE);
    }

    private void bindTouch() {
        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        root.setOnTouchListener(new View.OnTouchListener() {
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
                                stopSelf();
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
                            onButtonClick();
                        }
                        return true;
                }
                return false;
            }
        });
    }

    private void setState(int s) {
        state = s;
        if (btn == null) {
            return;
        }
        int bg;
        String text;
        int fg;
        switch (s) {
            case CHECKING:
                bg = 0xCC8A6D1F;
                text = "…";
                fg = 0xFFFFF3C4;
                break;
            case RUNNING:
                bg = 0xCC11703C;
                text = "■";
                fg = 0xFFD8FFE9;
                break;
            case ERROR:
                bg = 0xCC7A1F1F;
                text = "!";
                fg = 0xFFFFD9D9;
                break;
            case IDLE:
            default:
                bg = 0xCC1F2933;
                text = "▶";
                fg = 0xFFE6EDF3;
                break;
        }
        btn.setText(text);
        btn.setTextColor(fg);
        if (btn.getBackground() instanceof GradientDrawable) {
            GradientDrawable g = (GradientDrawable) btn.getBackground().mutate();
            g.setColor(bg);
        }
    }

    private Runnable pendingReset;

    private void flashError(final String msg) {
        setState(ERROR);
        toast(msg);
        if (pendingReset != null) {
            ui.removeCallbacks(pendingReset);
        }
        pendingReset = new Runnable() {
            @Override
            public void run() {
                pendingReset = null;
                if (!runner.isRunning()) {
                    setState(IDLE);
                }
            }
        };
        ui.postDelayed(pendingReset, 1800);
    }

    // ---------------- 主逻辑 ----------------

    private void onButtonClick() {
        if (state == RUNNING || runner.isRunning()) {
            runner.stop(this);
            setState(IDLE);
            toast("已停止");
            return;
        }
        startFix();
    }

    private void startFix() {
        setState(CHECKING);
        new Thread(new Runnable() {
            @Override
            public void run() {
                if (!RootShell.hasRoot()) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            flashError("su 不可用，无法发送事件");
                        }
                    });
                    return;
                }
                if (!RootShell.pathExists(device)) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            flashError(device + " 不存在");
                        }
                    });
                    return;
                }
                try {
                    runner.start(FloatingService.this, device, timeoutSec, new ScriptRunner.LogListener() {
                        @Override
                        public void onLine(final String line) {
                            ui.post(new Runnable() {
                                @Override
                                public void run() {
                                    if (!runner.isRunning() && state == RUNNING) {
                                        setState(IDLE);
                                    }
                                }
                            });
                        }
                    });
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            setState(RUNNING);
                            toast("监听中：" + device + " @ " + timeoutSec + "s");
                        }
                    });
                } catch (final Exception ex) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            flashError("启动失败：" + ex.getMessage());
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
        Notification n = b.setContentTitle("PenFix")
                .setContentText("悬浮按钮运行中")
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
