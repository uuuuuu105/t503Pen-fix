package com.penfix.colordock;

import android.app.Service;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 悬浮窗：一颗常驻胶囊 + 展开面板。
 *
 *   胶囊    色块 + #RRGGBB，长按拖动
 *   点胶囊   展开面板：输入框 + 读 / 写 / 换目标 / 关
 */
public class DockService extends Service {

    public static final String EXTRA_TARGET = "target";

    private WindowManager wm;
    private View chip;
    private View panel;
    private WindowManager.LayoutParams lpChip;
    private WindowManager.LayoutParams lpPanel;

    private TextView chipHex;
    private View chipDot;
    private TextView panelTitle;
    private TextView panelHint;
    private EditText input;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private String target = Bridge.TARGET_REVERIE;
    private String lastHex = "#000000";
    private int dragDownX, dragDownY;
    private int dragStartX, dragStartY;
    private boolean dragging;

    @Override
    public IBinder onBind(Intent i) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        keepAlive();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        buildChip();
    }

    /** 前台服务，避免划走 App 后悬浮窗被回收。 */
    private void keepAlive() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                android.app.NotificationManager nm =
                        (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                if (nm != null && nm.getNotificationChannel("dock") == null) {
                    android.app.NotificationChannel ch = new android.app.NotificationChannel(
                            "dock", "取色悬浮窗", android.app.NotificationManager.IMPORTANCE_MIN);
                    nm.createNotificationChannel(ch);
                }
                android.app.Notification.Builder b = android.os.Build.VERSION.SDK_INT >= 26
                        ? new android.app.Notification.Builder(this, "dock")
                        : new android.app.Notification.Builder(this);
                b.setContentTitle("取色悬浮窗运行中")
                        .setSmallIcon(android.R.drawable.ic_menu_edit)
                        .setOngoing(true);
                startForeground(1001, b.build());
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent it, int flags, int startId) {
        if (it != null && it.getStringExtra(EXTRA_TARGET) != null) {
            target = it.getStringExtra(EXTRA_TARGET);
        }
        if (chip != null && chip.getParent() == null) {
            try { wm.addView(chip, lpChip); } catch (Throwable ignored) { }
        }
        refreshTargetLabel();
        pollOnce();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        try { if (panel != null) wm.removeView(panel); } catch (Throwable ignored) { }
        try { if (chip != null) wm.removeView(chip); } catch (Throwable ignored) { }
        super.onDestroy();
    }

    // ---------------------------------------------------------------- 胶囊

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private void buildChip() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(10), dp(6), dp(12), dp(6));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF01A1A1A);
        bg.setCornerRadius(dp(20));
        bg.setStroke(dp(1), 0x40FFFFFF);
        box.setBackground(bg);

        chipDot = new View(this);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(Color.parseColor(lastHex));
        dot.setStroke(dp(1), 0x66FFFFFF);
        chipDot.setBackground(dot);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(14), dp(14));
        dlp.rightMargin = dp(8);
        box.addView(chipDot, dlp);

        chipHex = new TextView(this);
        chipHex.setText(lastHex);
        chipHex.setTextColor(0xFFFFFFFF);
        chipHex.setTextSize(12f);
        box.addView(chipHex);

        chip = box;
        lpChip = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                android.graphics.PixelFormat.TRANSLUCENT);
        lpChip.gravity = Gravity.TOP | Gravity.START;
        lpChip.x = dp(8);
        lpChip.y = dp(160);

        chip.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        dragDownX = (int) e.getRawX();
                        dragDownY = (int) e.getRawY();
                        dragStartX = lpChip.x;
                        dragStartY = lpChip.y;
                        dragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = (int) e.getRawX() - dragDownX;
                        int dy = (int) e.getRawY() - dragDownY;
                        if (!dragging && (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6))) dragging = true;
                        if (dragging) {
                            lpChip.x = dragStartX + dx;
                            lpChip.y = dragStartY + dy;
                            try { wm.updateViewLayout(chip, lpChip); } catch (Throwable ignored) { }
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!dragging) openPanel();
                        return true;
                }
                return false;
            }
        });

        try { wm.addView(chip, lpChip); } catch (Throwable ignored) { }
    }

    // ---------------------------------------------------------------- 面板

    private void openPanel() {
        try { wm.removeView(chip); } catch (Throwable ignored) { }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(12));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0181818);
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(1), 0x40FFFFFF);
        box.setBackground(bg);

        panelTitle = new TextView(this);
        panelTitle.setText("取色  ·  " + Bridge.nameOf(target));
        panelTitle.setTextColor(0xFFFFFFFF);
        panelTitle.setTextSize(13f);
        box.addView(panelTitle);

        panelHint = new TextView(this);
        panelHint.setText("点「读」拉当前画笔色");
        panelHint.setTextColor(0xFF9E9E9E);
        panelHint.setTextSize(11f);
        panelHint.setPadding(0, dp(4), 0, dp(8));
        box.addView(panelHint);

        input = new EditText(this);
        input.setSingleLine(true);
        input.setText(lastHex);
        input.setTextSize(16f);
        input.setTextColor(0xFFFFFFFF);
        input.setHint("#FF3366");
        input.setHintTextColor(0xFF666666);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setBackgroundColor(0x22FFFFFF);
        input.setPadding(dp(8), dp(6), dp(8), dp(6));
        box.addView(input);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(8), 0, 0);
        row.addView(mkBtn("读", new View.OnClickListener() {
            public void onClick(View v) { doRead(); }
        }), weight());
        row.addView(mkBtn("写", new View.OnClickListener() {
            public void onClick(View v) { doWrite(); }
        }), weight());
        box.addView(row);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setPadding(0, dp(6), 0, 0);
        row2.addView(mkBtn("换目标", new View.OnClickListener() {
            public void onClick(View v) { switchTarget(); }
        }), weight());
        row2.addView(mkBtn("关", new View.OnClickListener() {
            public void onClick(View v) { closePanel(); }
        }), weight());
        box.addView(row2);

        panel = box;
        lpPanel = new WindowManager.LayoutParams(
                dp(230),
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                android.graphics.PixelFormat.TRANSLUCENT);
        lpPanel.gravity = Gravity.TOP | Gravity.START;
        lpPanel.x = lpChip.x;
        lpPanel.y = lpChip.y;
        lpPanel.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        try { wm.addView(panel, lpPanel); } catch (Throwable ignored) { }

        doRead();
    }

    private void closePanel() {
        try { wm.removeView(panel); } catch (Throwable ignored) { }
        panel = null;
        try { wm.addView(chip, lpChip); } catch (Throwable ignored) { }
    }

    private void switchTarget() {
        target = Bridge.TARGET_PROCRAFT.equals(target) ? Bridge.TARGET_REVERIE : Bridge.TARGET_PROCRAFT;
        if (panelTitle != null) panelTitle.setText("取色  ·  " + Bridge.nameOf(target));
        doRead();
    }

    private Button mkBtn(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(13f);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    }

    // ---------------------------------------------------------------- 动作

    private void doRead() {
        final String pkg = target;
        hint("读取中…");
        new Thread(new Runnable() {
            public void run() {
                final String reply = Bridge.call(pkg, "GET", 1200);
                ui.post(new Runnable() {
                    public void run() {
                        if (Bridge.isOk(reply)) {
                            String hex = firstHex(reply);
                            if (hex != null) setColor(hex);
                            hint(reply);
                        } else {
                            hint(reply);
                        }
                    }
                });
            }
        }).start();
    }

    private void doWrite() {
        final String pkg = target;
        final String hex = Bridge.normHex(input == null ? null : input.getText().toString());
        if (hex == null) { hint("颜色格式不对，要 #RRGGBB"); return; }
        hint("写入中…");
        new Thread(new Runnable() {
            public void run() {
                final String reply = Bridge.call(pkg, "SET " + hex, 1500);
                ui.post(new Runnable() {
                    public void run() {
                        if (Bridge.isOk(reply)) setColor(firstHex(reply));
                        hint(reply);
                    }
                });
            }
        }).start();
    }

    private void pollOnce() {
        new Thread(new Runnable() {
            public void run() {
                final String reply = Bridge.call(target, "GET", 1000);
                if (!Bridge.isOk(reply)) return;
                final String hex = firstHex(reply);
                if (hex == null) return;
                ui.post(new Runnable() {
                    public void run() { setColor(hex); }
                });
            }
        }).start();
    }

    private static String firstHex(String reply) {
        int i = reply.indexOf('#');
        if (i < 0 || i + 7 > reply.length()) return null;
        String s = reply.substring(i, i + 7);
        return Bridge.normHex(s);
    }

    private void setColor(String hex) {
        if (hex == null) return;
        lastHex = hex;
        if (chipHex != null) chipHex.setText(hex);
        if (input != null) input.setText(hex);
        try {
            if (chipDot != null) {
                GradientDrawable d = new GradientDrawable();
                d.setShape(GradientDrawable.OVAL);
                d.setColor(Color.parseColor(hex));
                d.setStroke(dp(1), 0x66FFFFFF);
                chipDot.setBackground(d);
            }
        } catch (Throwable ignored) { }
    }

    private void refreshTargetLabel() {
        if (chipHex != null && panelTitle == null) {
            // 胶囊上不显示目标名，节省宽度
        }
    }

    private void hint(final String s) {
        ui.post(new Runnable() {
            public void run() {
                if (panelHint != null) panelHint.setText(s);
            }
        });
    }
}
