package com.penfix.colordock;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 引导页：给悬浮窗权限、起停服务。 */
public class MainActivity extends Activity {

    private TextView status;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(20));
        root.setBackgroundColor(0xFF101010);

        TextView title = new TextView(this);
        title.setText("取色悬浮窗");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(22f);
        root.addView(title);

        TextView tip = new TextView(this);
        tip.setText(
                "1. 允许「显示在其他应用上层」\n"
                        + "2. 启动悬浮窗\n"
                        + "3. 在容器里打开 ReveriePaint 或 ProCraft\n"
                        + "4. 点胶囊 → 读 / 写\n\n"
                        + "需要配合 hook 模块（PenFix-ColorDock-Hook.apk）\n"
                        + "在容器的 Xposed 里启用，作用域勾这两个 App。\n\n"
                        + "通讯走 127.0.0.1:47311(Reverie) / 47312(ProCraft)，\n"
                        + "不走广播 —— 容器里的 guest 收不到外部广播。");
        tip.setTextColor(0xFFB0B0B0);
        tip.setTextSize(13f);
        tip.setLineSpacing(dp(3), 1f);
        tip.setPadding(0, dp(14), 0, dp(16));
        root.addView(tip);

        status = new TextView(this);
        status.setTextColor(0xFF8FE388);
        status.setTextSize(13f);
        status.setPadding(0, 0, 0, dp(14));
        root.addView(status);

        root.addView(mk("① 授予悬浮窗权限", new View.OnClickListener() {
            public void onClick(View v) { askOverlay(); }
        }));
        root.addView(mk("② 启动悬浮窗", new View.OnClickListener() {
            public void onClick(View v) { start(Bridge.TARGET_REVERIE); }
        }));
        root.addView(mk("② 启动（目标 ProCraft）", new View.OnClickListener() {
            public void onClick(View v) { start(Bridge.TARGET_PROCRAFT); }
        }));
        root.addView(mk("停止", new View.OnClickListener() {
            public void onClick(View v) {
                stopService(new Intent(MainActivity.this, DockService.class));
                status.setText("已停止");
            }
        }));

        setContentView(root);
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private Button mk(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setGravity(Gravity.CENTER);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    private void askOverlay() {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (Throwable ignored) { }
        }
        refresh();
    }

    private void start(String target) {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            status.setText("还没有悬浮窗权限");
            return;
        }
        Intent i = new Intent(this, DockService.class);
        i.putExtra(DockService.EXTRA_TARGET, target);
        startService(i);
        status.setText("已启动 → " + Bridge.nameOf(target));
    }

    private void refresh() {
        boolean ok = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);
        status.setText(ok ? "悬浮窗权限：已授予" : "悬浮窗权限：未授予");
        status.setTextColor(ok ? 0xFF8FE388 : 0xFFFF8A65);
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
