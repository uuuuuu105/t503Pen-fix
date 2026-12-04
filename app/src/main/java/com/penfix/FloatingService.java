package com.penfix;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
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
    public static final String EXTRA_TEXT = "extra_text";

    public static final String EXTRA_DEVICE = "extra_device";
    public static final String EXTRA_TIMEOUT = "extra_timeout";

    public static final String PREFS = "penfix";
    public static final String KEY_DEVICE = "device";
    public static final String KEY_TIMEOUT = "timeout";

    public static final String P_ENABLED = "float_enabled";
    public static final String P_BALL_IMG = "ball_img";
    public static final String P_SHOW_PENFIX = "float_show_penfix";
    public static final String P_SHOW_KB = "float_show_kb";
    public static final String P_SHOW_AREA = "float_show_area";
    public static final String P_BALL_X = "float_x";
    public static final String P_BALL_Y = "float_y";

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

    // 圆的屏幕坐标（左上角，px）—— 唯一事实来源
    private int ballX = 0;
    private int ballY = 0;
    private int ballSize;
    private int gap;
    private int panelWidth;

    private boolean expanded = false;
    private LiquidGlass glass;
    private BallDrawable ball;
    private View grpPenfix, grpKb, grpArea;
    private View railPenfix, railKb, railArea;
    private int railSel = 0;
    private android.animation.ValueAnimator glassAnim;
    private boolean animating = false;
    private boolean grewRight = true;       // 面板朝哪边长
    private int panelTopScreen = 0;
    private int panelHeight = 0;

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
        ballSize = dp(54);
        gap = dp(6);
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
        btn = (TextView) root.findViewById(R.id.btn);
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

        glass = new LiquidGlass(dens).setRadiusDp(16f, dens).setDepthDp(9f, dens)
                .setBaseTint(0xE60E1319).setChromatic(true);
        panel.setBackground(glass);
        sweepGlass(0.06f, 0.94f, 900);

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

        // 真·毛玻璃只有一个来源：系统合成器替我们模糊窗口背后的内容。
        // API 31+ 且系统开了跨窗口模糊时才给；overlay 上很多 OEM 会直接忽略，
        // 忽略就当没发生，退回高不透明度的实心玻璃，不会花屏。
        boolean blurred = false;
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                if (wm.isCrossWindowBlurEnabled()) {
                    lp.setBlurBehindRadius(Math.round(20 * dens));
                    lp.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                    blurred = true;
                }
            } catch (Throwable ignored) {
            }
        }
        glass.setBaseTint(blurred ? 0x990E1319 : 0xE60E1319);
        glass.setBlurred(blurred);

        try {
            wm.addView(root, lp);
        } catch (Exception e) {
            toast("悬浮窗添加失败：" + e.getMessage());
            stopSelf();
            return;
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).registerOnSharedPreferenceChangeListener(prefsWatcher);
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
        if (ballX + ballSize > sw) ballX = Math.max(0, sw - ballSize);
        if (ballY + ballSize > sh) ballY = Math.max(0, sh - ballSize);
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
            int maxH = Math.max(ballSize * 2 + gap, sh - ballSize - dp(24));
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

        // 水平：小球在中线左侧就朝右长，右侧朝左长；放不下翻面
        // 面板压在球下面一点点，读起来是"从球里拉出来的一块板"
        int overlapH = dp(10);
        int overlapV = dp(16);
        boolean right = ballX + ballSize / 2 <= sw / 2;
        int panelLeft = 0;
        if (wantExpand) {
            if (right) {
                panelLeft = ballX + ballSize - overlapH;
                if (panelLeft + pw > sw) {
                    right = false;
                    panelLeft = ballX - pw + overlapH;
                }
            } else {
                panelLeft = ballX - pw + overlapH;
                if (panelLeft < 0) {
                    right = true;
                    panelLeft = ballX + ballSize - overlapH;
                }
            }
            if (panelLeft < 0) panelLeft = 0;
            if (panelLeft + pw > sw) panelLeft = Math.max(0, sw - pw);
        }

        // 垂直：默认与球顶对齐，超屏则底对齐球底，再夹进屏幕
        int top = ballY + ballSize - overlapV;
        if (wantExpand) {
            if (top + ph > sh - dp(8)) top = sh - dp(8) - ph;
            if (top < dp(8)) top = dp(8);
        }

        // 气泡：垂直居中贴球，横向优先跟随展开方向，放不下就翻面
        int bx = 0;
        int by = 0;
        boolean pillRight = true;
        if (bubbleW > 0) {
            // 胶囊左端被球盖住一半，两件东西读起来是一个连体形状
            pillRight = right;
            bx = pillRight ? ballX + ballSize / 2 : ballX + ballSize / 2 - bubbleW;
            if (bx + bubbleW > sw - dp(4)) {
                pillRight = false;
                bx = ballX + ballSize / 2 - bubbleW;
            }
            if (bx < dp(4)) {
                pillRight = true;
                bx = ballX + ballSize / 2;
            }
            if (bx + bubbleW > sw - dp(4)) bx = Math.max(dp(4), sw - dp(4) - bubbleW);
            by = ballY + (ballSize - bubbleH) / 2;
            if (by < dp(4)) by = dp(4);
            if (by + bubbleH > sh - dp(4)) by = Math.max(dp(4), sh - dp(4) - bubbleH);
        }

        // 窗口原点 = 包围盒左上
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
            bubble.setBackgroundResource(pillRight ? R.drawable.bg_pill_r : R.drawable.bg_pill_l);
            bubble.setPadding(pillRight ? dp(34) : dp(18), 0, pillRight ? dp(18) : dp(34), 0);
        }

        grewRight = right;
        panelTopScreen = top;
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
            panel.setTranslationX(0f);
            panel.setVisibility(on ? View.VISIBLE : View.GONE);
            relayout(on);
            return;
        }

        animating = true;
        if (on) {
            relayout(true);
            panel.setVisibility(View.VISIBLE);
            panel.setAlpha(0f);
            panel.setScaleX(0.88f);
            panel.setScaleY(0.88f);
            panel.setTranslationX((grewRight ? -1 : 1) * dp(12));
            applyPivot();
            panel.animate()
                    .alpha(1f).scaleX(1f).scaleY(1f).translationX(0f)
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
            sweepGlass(0.06f, 0.44f, 620);
        } else {
            applyPivot();
            panel.animate()
                    .alpha(0f).scaleX(0.9f).scaleY(0.9f)
                    .translationX((grewRight ? -1 : 1) * dp(8))
                    .setDuration(180)
                    .setInterpolator(new DecelerateInterpolator())
                    .withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            panel.setVisibility(View.GONE);
                            panel.setAlpha(1f);
                            panel.setScaleX(1f);
                            panel.setScaleY(1f);
                            panel.setTranslationX(0f);
                            relayout(false);
                            animating = false;
                        }
                    })
                    .start();
        }
    }

    /**
     * 让镜面高光沿边缘扫一小段。只在展开/交互时跑一次，不做常驻循环：
     * 悬浮窗是一直挂着的，常驻动画纯耗电，而且用户盯着看会觉得"这玻璃在自己动"。
     */
    private void sweepGlass(float from, float to, long ms) {
        if (glass == null) return;
        if (glassAnim != null) glassAnim.cancel();
        if (android.provider.Settings.Global.getFloat(getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) {
            glass.setPhase(to);
            return;
        }
        glassAnim = android.animation.ValueAnimator.ofFloat(from, to);
        glassAnim.setDuration(ms);
        glassAnim.setInterpolator(new DecelerateInterpolator());
        glassAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(android.animation.ValueAnimator a) {
                glass.setPhase((Float) a.getAnimatedValue());
            }
        });
        glassAnim.start();
    }

    /** 缩放的锚点放在靠近圆钮的那条边，视觉上像是从球里长出来 */
    private void applyPivot() {
        if (panelHeight <= 0) return;
        float pivotY = ballY - panelTopScreen + ballSize / 2f;
        if (pivotY < 0) pivotY = 0;
        if (pivotY > panelHeight) pivotY = panelHeight;
        panel.setPivotX(grewRight ? 0f : panelWidth);
        panel.setPivotY(pivotY);
    }

    private void bounceBall() {
        btn.animate().cancel();
        btn.setScaleX(1f);
        btn.setScaleY(1f);
        btn.animate().scaleX(1.12f).scaleY(1.12f).setDuration(90).withEndAction(new Runnable() {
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
        bubble.setTranslationX((grewRight ? 1 : -1) * dp(8));
        relayout(false);
        bubble.animate().alpha(1f).translationX(0f)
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
            bubble.setTranslationX(0f);
            bubble.setVisibility(View.GONE);
        }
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
        if (ball == null) {
            ball = new BallDrawable(getResources().getDisplayMetrics().density);
            btn.setBackground(ball);
            loadBallImage();
        }
        ball.setRunning(any);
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

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
