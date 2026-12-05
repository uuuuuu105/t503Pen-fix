package com.penfix.modules.quick;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.penfix.FloatingService;
import com.penfix.KbConfig;
import com.penfix.KbService;
import com.penfix.MainActivity;
import com.penfix.ScriptRunner;
import com.penfix.Theme;
import com.penfix.module.ModuleManager;
import com.penfix.module.WindowModule;

/**
 * 「快捷悬浮窗」：第一个 WindowModule 示例，自己开一条独立小窗。
 * 抬笔 / 映射 两个开关 + 回主界面 + 关闭；整条可拖动。
 */
public class QuickModule implements WindowModule {

    private static final String ID = "quick";

    private Context ctx;
    private TextView pen, kb;
    private BroadcastReceiver rx;
    private Handler handler;
    private Runnable tick;
    private int accent;

    @Override
    public View createWindow(Context host) {
        ctx = host.getApplicationContext();
        accent = brighten(Theme.accent(host));

        LinearLayout bar = new LinearLayout(host);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(5), dp(5), dp(5));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0181E26);
        bg.setCornerRadius(dp(22));
        bg.setStroke(dp(1), 0x40FFFFFF);
        bar.setBackground(bg);

        pen = chip(host);
        pen.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    ctx.sendBroadcast(new Intent(FloatingService.ACTION_PEN_TOGGLE)
                            .setPackage(ctx.getPackageName()));
                } catch (Throwable ignored) {
                }
            }
        });
        bar.addView(pen, chipLp());

        kb = chip(host);
        kb.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleKb();
            }
        });
        bar.addView(kb, chipLp());

        TextView open = chip(host);
        open.setText("主界面");
        open.setTextColor(0xFFB8C2CE);
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    Intent i = new Intent(ctx, MainActivity.class);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(i);
                } catch (Throwable ignored) {
                }
            }
        });
        bar.addView(open, chipLp());

        TextView close = chip(host);
        close.setText("×");
        close.setTextSize(14);
        close.setTextColor(0xFF8C96A4);
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ModuleManager.setWindowEnabled(ctx, ID, false);
                try {
                    ctx.sendBroadcast(new Intent(FloatingService.ACTION_MODULE)
                            .setPackage(ctx.getPackageName()));
                } catch (Throwable ignored) {
                }
            }
        });
        bar.addView(close, chipLp());

        refresh();

        rx = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                refresh();
            }
        };
        IntentFilter f = new IntentFilter(FloatingService.ACTION_STATE);
        if (Build.VERSION.SDK_INT >= 33) {
            host.registerReceiver(rx, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            host.registerReceiver(rx, f);
        }

        handler = new Handler(Looper.getMainLooper());
        tick = new Runnable() {
            @Override
            public void run() {
                refresh();
                if (handler != null) handler.postDelayed(this, 1200);
            }
        };
        handler.postDelayed(tick, 1200);
        return bar;
    }

    @Override
    public void destroyWindow() {
        try {
            if (rx != null) ctx.unregisterReceiver(rx);
        } catch (Throwable ignored) {
        }
        rx = null;
        if (handler != null) {
            handler.removeCallbacksAndMessages(null);
            handler = null;
        }
        tick = null;
        ctx = null;
    }

    /** 日间强调色偏深，直接放深色小窗上看不清，往白色提一档。 */
    private int brighten(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        float lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f;
        if (lum < 0.6f) {
            r = (r + 255) / 2;
            g = (g + 255) / 2;
            b = (b + 255) / 2;
        }
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private void toggleKb() {
        if (ctx == null) return;
        boolean on = KbService.isRunning() || KbConfig.wantRun(ctx);
        Intent i = new Intent(ctx, KbService.class);
        i.setAction(on ? KbService.ACTION_STOP : KbService.ACTION_START);
        try {
            if (!on && Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
            else ctx.startService(i);
        } catch (Throwable ignored) {
        }
        if (handler != null) handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                refresh();
            }
        }, 600);
    }

    private void refresh() {
        if (ctx == null) return;
        boolean p = ScriptRunner.RUNNING;
        boolean k = KbService.isRunning() || KbConfig.wantRun(ctx);
        style(pen, p, "抬笔");
        style(kb, k, "映射");
    }

    private void style(TextView t, boolean on, String label) {
        if (t == null) return;
        t.setText((on ? "● " : "○ ") + label);
        t.setTextColor(on ? accent : 0xFF9AA5B1);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(16));
        g.setColor(on ? ((accent & 0x00FFFFFF) | 0x33000000) : 0x14FFFFFF);
        g.setStroke(dp(1), on ? accent : 0x26FFFFFF);
        t.setBackground(g);
    }

    private TextView chip(Context c) {
        TextView t = new TextView(c);
        t.setTextSize(12);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), dp(5), dp(10), dp(5));
        t.setTextColor(0xFF9AA5B1);
        return t;
    }

    private LinearLayout.LayoutParams chipLp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.leftMargin = dp(4);
        return p;
    }

    private int dp(int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
