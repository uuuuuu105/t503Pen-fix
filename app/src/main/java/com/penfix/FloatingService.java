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
        btn = root.findViewById(R.id.btn);
        barLabel = (TextView) root.findViewById(R.id.bar_label);
        avatar = (android.widget.ImageView) root.findViewById(R.id.bar_avatar);
        chev = (android.widget.ImageView) root.findViewById(R.id.bar_chev);
        bubble = (TextView) root.findViewById(R.id.bubble);
        panel = root.findViewById(R.id.panel);
        stPenfix = (TextView) root.findViewById(R.id.st_penfix);
        stKb = (TextView) root.findViewById(R.id.st_kb);
        stArea = (TextView) root.findViewById(R.id.st_area);
        btnPenfix = (android.widget.Button) root.findViewById(R.id.btn_penfix);
        btnKb = (android.widget.Button) root.findViewById(R.id.btn_kb);
        grpPenfix = root.findViewById(R.id.grp_penfix);
        grpKb = root.findViewById(R.id.grp_kb);
        grpArea = root.findViewById(R.id.grp_area);
        railPenfix = root.findViewById(R.id.rail_penfix);
        railKb = root.findViewById(R.id.rail_kb);
        railArea = root.findViewById(R.id.rail_area);

        glass = new FrostedGlass(dens).setRadiusDp(16f, dens).setBaseTint(0xF20E1319);
        panel.setBackground(glass);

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

        // 不再申请 FLAG_BLUR_BEHIND：悬浮窗在平板上会让合成器把整屏都糊掉，
        // 而且多数 OEM 对 overlay 直接忽略。改成自带磨砂纹理的实色底板。

        try {
            wm.addView(root, lp);
        } catch (Exception e) {
            toast("悬浮窗添加失败：" + e.getMessage());
            stopSelf();
            return;
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).registerOnSharedPreferenceChangeListener(prefsWatcher);
        stateRx = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                updateBall();
                if (expanded) refreshPanel();
            }
        };
        IntentFilter sf = new IntentFilter(ACTION_STATE);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(stateRx, sf, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(stateRx, sf);
        }
        bindTouch();
        bindPanel();
        relayout(false);
        selectRail(0);
        refreshPanel();
    }

    /** 用户导入过图标就用它，没导入就留默认的播放/停止球。 */
    private final SharedPreferences.OnSharedPreferenceChangeListener prefsWatcher =
            new SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override
                public void onSharedPreferenceChanged(SharedPreferences p, String key) {
                    if (P_BALL_IMG.equals(key)) ui.post(new Runnable() {
                        @Override
                        public void run() {
                            loadBallImage();
                        }
                    });
                }
            };

    private void loadBallImage() {
        if (ball == null) return;
        Bitmap bmp = null;
        if (getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(P_BALL_IMG, false)) {
            java.io.File f = new java.io.File(getFilesDir(), "ball_img.png");
            if (f.exists()) {
                try {
                    bmp = android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath());
                } catch (Throwable ignored) {
                }
            }
        }
        ball.setImage(bmp).setIconVisible(bmp == null);
    }

    /** 左轨切换右侧内容。选中项决定 panel_body 里哪一组可见。 */
    private void selectRail(int i) {
        railSel = i;
        railPenfix.setSelected(i == 0);
        railKb.setSelected(i == 1);
        railArea.setSelected(i == 2);
        grpPenfix.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
        grpKb.setVisibility(i == 1 ? View.VISIBLE : View.GONE);
        grpArea.setVisibility(i == 2 ? View.VISIBLE : View.GONE);
        refreshPanel();
        if (expanded) relayout(true);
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
                notifyState(FloatingService.this);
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
                        notifyState(FloatingService.this);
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
                                notifyState(FloatingService.this);
                                if (r.ok) showBubble("已完成校准", 2200);
                                else toast(r.msg.split("\n")[0]);
                            }
                        });
                    }
                }).start();
            }
        });
        root.findViewById(R.id.rail_close).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setExpanded(false, true);
            }
        });
        railPenfix.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectRail(0);
            }
        });
        railKb.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectRail(1);
            }
        });
        railArea.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectRail(2);
            }
        });
    }

    private void bindTouch() {
        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        btn.setOnTouchListener(new View.OnTouchListener() {
            float downRawX, downRawY;
            int startBallX, startBallY;
            boolean moved;
            boolean longPressed;
            Runnable longPress;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = e.getRawX();
                        downRawY = e.getRawY();
                        startBallX = ballX;
                        startBallY = ballY;
                        moved = false;
                        longPressed = false;
                        longPress = new Runnable() {
                            @Override
                            public void run() {
                                longPressed = true;
                                if (expanded) {
                                    setExpanded(false, true);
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
                        if (!moved && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
                            moved = true;
                            if (longPress != null) {
                                ui.removeCallbacks(longPress);
                                longPress = null;
                            }
                            // 拖动的瞬间收起面板，避免方向翻转时跟手抖动
                            if (expanded) setExpanded(false, false);
                        }
                        if (moved) {
                            ballX = startBallX + dx;
                            ballY = startBallY + dy;
                            clampBall();
                            relayout(false);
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
                            setExpanded(!expanded, true);
                        } else if (moved) {
                            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                                    .putInt(P_BALL_X, ballX).putInt(P_BALL_Y, ballY).apply();
                        }
                        return true;
                }
                return false;
            }
        });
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
        if (ballX < 0) ballX = 0;
        if (ballY < 0) ballY = 0;
        if (ballX + barW > sw) ballX = Math.max(0, sw - barW);
        if (ballY + barH > sh) ballY = Math.max(0, sh - barH);
    }

    /**
     * 重新排布窗口：圆钮按屏幕绝对坐标摆，面板/气泡按方向摆，窗口原点取三者包围盒左上。
     * 这样圆钮的屏幕位置永远等于 ballX/ballY。
     */
    private void relayout(boolean wantExpand) {
        if (root == null || wm == null) return;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int sw = dm.widthPixels;
        int sh = dm.heightPixels;

        int pw = Math.min(panelWidth, sw - dp(8));
        int ph = 0;
        if (wantExpand) {
            panel.measure(View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int want = panel.getMeasuredHeight();
            int maxH = Math.max(barH * 3, sh - barH - gap - dp(20));
            ph = Math.min(want, maxH);
            ViewGroup.LayoutParams plp = panel.getLayoutParams();
            if (plp.width != pw || plp.height != ph) {
                plp.width = pw;
                plp.height = ph;
                panel.setLayoutParams(plp);
            }
        }

        int bubbleW = 0;
        int bubbleH = 0;
        if (!wantExpand && bubble != null && bubble.getVisibility() == View.VISIBLE) {
            bubble.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            bubbleW = bubble.getMeasuredWidth();
            bubbleH = bubble.getMeasuredHeight();
        }

        // 量一下胶囊：宽度是 wrap_content，算位置要用实际值
        btn.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(barH, View.MeasureSpec.EXACTLY));
        barW = Math.max(dp(112), Math.min(btn.getMeasuredWidth(), dp(260)));

        // 面板永远左对齐胶囊、向下展开。不翻面、不按屏幕半区猜方向。
        int panelLeft = ballX;
        int top = ballY + barH + gap;
        if (wantExpand) {
            if (panelLeft + pw > sw - dp(8)) panelLeft = Math.max(dp(8), sw - dp(8) - pw);
            if (top + ph > sh - dp(8)) top = Math.max(dp(8), sh - dp(8) - ph);
        }

        // 提示条贴在胶囊正下方，放不下就翻到上方
        int bx = 0;
        int by = 0;
        if (bubbleW > 0) {
            bx = Math.max(dp(4), Math.min(ballX, sw - dp(4) - bubbleW));
            by = ballY + barH + dp(6);
            if (by + bubbleH > sh - dp(4)) by = Math.max(dp(4), ballY - dp(6) - bubbleH);
        }

        int winX = ballX;
        int winY = ballY;
        if (wantExpand) {
            winX = Math.min(winX, panelLeft);
            winY = Math.min(winY, top);
        }
        if (bubbleW > 0) {
            winX = Math.min(winX, bx);
            winY = Math.min(winY, by);
        }
        if (winX < 0) winX = 0;
        if (winY < 0) winY = 0;

        FrameLayout.LayoutParams blp = (FrameLayout.LayoutParams) btn.getLayoutParams();
        blp.leftMargin = ballX - winX;
        blp.topMargin = ballY - winY;
        btn.setLayoutParams(blp);

        if (wantExpand) {
            FrameLayout.LayoutParams plp2 = (FrameLayout.LayoutParams) panel.getLayoutParams();
            plp2.leftMargin = panelLeft - winX;
            plp2.topMargin = top - winY;
            panel.setLayoutParams(plp2);
        }

        if (bubbleW > 0) {
            FrameLayout.LayoutParams tlp = (FrameLayout.LayoutParams) bubble.getLayoutParams();
            tlp.leftMargin = bx - winX;
            tlp.topMargin = by - winY;
            bubble.setLayoutParams(tlp);
        }

        grewRight = true;
        panelTopScreen = top;
        panelLeftScreen = panelLeft;
        panelHeight = ph;

        lp.x = winX;
        lp.y = winY;
        try {
            wm.updateViewLayout(root, lp);
        } catch (Exception ignored) {
        }
    }

    // ---------------- 展开 / 收起动画 ----------------

    private void setExpanded(final boolean on, boolean animate) {
        if (expanded == on && !animating) return;
        expanded = on;
        if (chev != null) {
            chev.animate().rotation(on ? 180f : 0f).setDuration(200).start();
        }
        if (on) {
            hideBubble();
            refreshPanel();
        }

        if (!animate) {
            animating = false;
            panel.animate().cancel();
            panel.setAlpha(1f);
            panel.setScaleX(1f);
            panel.setScaleY(1f);
            panel.setTranslationY(0f);
            panel.setVisibility(on ? View.VISIBLE : View.GONE);
            relayout(on);
            return;
        }

        animating = true;
        if (on) {
            relayout(true);
            panel.setVisibility(View.VISIBLE);
            panel.setAlpha(0f);
            panel.setScaleX(1f);
            panel.setScaleY(0.90f);
            panel.setTranslationY(-dp(10));
            applyPivot();
            panel.animate()
                    .alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                    .setDuration(240)
                    .setInterpolator(new DecelerateInterpolator())
                    .withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            animating = false;
                        }
                    })
                    .start();
            bounceBall();
        } else {
            applyPivot();
            panel.animate()
                    .alpha(0f).scaleX(1f).scaleY(0.94f)
                    .translationY(-dp(6))
                    .setDuration(180)
                    .setInterpolator(new DecelerateInterpolator())
                    .withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            panel.setVisibility(View.GONE);
                            panel.setAlpha(1f);
                            panel.setScaleX(1f);
                            panel.setScaleY(1f);
                            panel.setTranslationY(0f);
                            relayout(false);
                            animating = false;
                        }
                    })
                    .start();
        }
    }

    /** 缩放的锚点放在靠近圆钮的那条边，视觉上像是从球里长出来 */
    private void applyPivot() {
        if (panelHeight <= 0) return;
        float pivotX = ballX - panelLeftScreen;
        if (pivotX < 0) pivotX = 0;
        if (pivotX > panelWidth) pivotX = panelWidth;
        panel.setPivotX(pivotX);
        panel.setPivotY(0f);
    }

    private void bounceBall() {
        btn.animate().cancel();
        btn.setScaleX(1f);
        btn.setScaleY(1f);
        btn.animate().scaleX(1.04f).scaleY(0.94f).setDuration(90).withEndAction(new Runnable() {
            @Override
            public void run() {
                btn.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
            }
        }).start();
    }

    // ---------------- 气泡 ----------------

    private void showBubble(String text, long durationMs) {
        if (bubble == null) return;
        if (expanded) return;
        bubble.setText(text == null ? "" : text);
        bubble.setVisibility(View.VISIBLE);
        bubble.setAlpha(0f);
        bubble.setTranslationY(-dp(6));
        relayout(false);
        bubble.animate().alpha(1f).translationY(0f)
                .setDuration(200).setInterpolator(new DecelerateInterpolator()).start();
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
                                relayout(false);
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
        if (bubble != null) {
            bubble.animate().cancel();
            bubble.setAlpha(1f);
            bubble.setTranslationY(0f);
            bubble.setVisibility(View.GONE);
        }
    }

    // ---------------- 状态刷新 ----------------

    /**
     * 以前这里 1.2 秒醒一次，整机进不了深睡，老化电池上会加速掉电。
     * 现在全部事件驱动：谁改了状态谁发 ACTION_STATE。
     * 这里只留一个 30 秒的兜底，读两个 boolean，不做任何 IO。
     */
    private void startTicker() {
        if (ticking) return;
        ticking = true;
        updateBall();
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (root == null) return;
                updateBall();
                if (expanded) refreshPanel();
                ui.postDelayed(this, 30000);
            }
        }, 30000);
    }

    private void updateBall() {
        if (btn == null) return;
        boolean penfixOn = runner.isRunning();
        boolean kbOn = KbService.isRunning();
        boolean any = penfixOn || kbOn;
        if (ball == null) {
            ball = new BallDrawable(getResources().getDisplayMetrics().density);
            avatar.setBackground(ball);
            loadBallImage();
        }
        ball.setRunning(any);
        btn.setBackgroundResource(any ? R.drawable.bg_bar_on : R.drawable.bg_bar);
        String label = !any ? "数位板修复"
                : penfixOn && kbOn ? "抬笔 + 映射 运行中"
                : penfixOn ? "抬笔 运行中" : "映射 运行中";
        if (!label.equals(barLabel.getText().toString())) barLabel.setText(label);
    }

    private void refreshPanel() {
        if (panel == null) return;
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        // 「在悬浮窗显示」这几个开关仍然决定左轨条目出不出现，
        // 只是不再决定整块内容的显隐——那是左轨选中项的事。
        boolean showPenfix = sp.getBoolean(P_SHOW_PENFIX, false);
        boolean showKb = KbConfig.showInBall(this);
        boolean showArea = AreaConfig.showInBall(this) && AreaConfig.isEnabled(this);
        railPenfix.setVisibility(showPenfix ? View.VISIBLE : View.GONE);
        railKb.setVisibility(showKb ? View.VISIBLE : View.GONE);
        railArea.setVisibility(showArea ? View.VISIBLE : View.GONE);
        if ((railSel == 0 && !showPenfix) || (railSel == 1 && !showKb) || (railSel == 2 && !showArea)) {
            int fallback = showPenfix ? 0 : showKb ? 1 : showArea ? 2 : -1;
            if (fallback != railSel && fallback >= 0) selectRail(fallback);
        }
        grpPenfix.setVisibility(railSel == 0 ? View.VISIBLE : View.GONE);
        grpKb.setVisibility(railSel == 1 ? View.VISIBLE : View.GONE);
        grpArea.setVisibility(railSel == 2 ? View.VISIBLE : View.GONE);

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
