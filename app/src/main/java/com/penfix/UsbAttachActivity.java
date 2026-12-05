package com.penfix;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

/**
 * USB 插入时的静默入口（透明 Activity）。
 *
 * 插板 → 系统把这里拉起（无界面）→ 没有访问权限就先弹系统授权框 → 有权限后
 * 若已开启投射且设备指纹一致，后台重发区域设置 → 悬浮窗右侧冒「已完成校准」→ 自己 finish。
 * 只有勾了「插入时打开界面」才跳主界面。
 */
public class UsbAttachActivity extends Activity {

    private static final String ACTION_PERM = "com.penfix.action.USB_PERM";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private BroadcastReceiver rx;
    private boolean done = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent it = getIntent();
        boolean attach = it != null
                && UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(it.getAction());
        if (!attach) {
            finish();
            return;
        }

        final UsbManager um = (UsbManager) getSystemService(Context.USB_SERVICE);
        final UsbDevice dev = TabletConfig.findTablet(this);
        if (um == null || dev == null) {
            finish();
            return;
        }

        if (um.hasPermission(dev)) {
            applyAndGo();
            return;
        }

        // 没权限：弹系统「允许访问 T503」对话框，授权后再下发
        rx = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                if (ACTION_PERM.equals(i.getAction())) {
                    if (um.hasPermission(dev)) applyAndGo();
                    else finish();
                }
            }
        };
        IntentFilter f = new IntentFilter(ACTION_PERM);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(rx, f, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(rx, f);
        }
        Intent perm = new Intent(ACTION_PERM).setPackage(getPackageName());
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getBroadcast(this, 0, perm, flags);
        try {
            um.requestPermission(dev, pi);
        } catch (Exception e) {
            finish();
            return;
        }
        // 用户不点授权框就自己退出
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                finish();
            }
        }, 15000);
    }

    private void applyAndGo() {
        if (done) return;
        done = true;
        // 映射服务没开时由这里补一条接入提示；映射开着时 KbService 自己会提示，避免重复。
        if (!KbService.isRunning()) {
            FloatingService.bubble(this, "设备已接入");
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                TabletConfig.Result r = null;
                try {
                    r = AreaConfig.applyIfSameDevice(UsbAttachActivity.this);
                } catch (Throwable ignored) {
                }
                final boolean ok = r != null && r.ok;
                // 悬浮窗已经开着就别再把主界面拽到前台——状态它自己会在胶囊上写。
                final boolean open = AreaConfig.openUi(UsbAttachActivity.this)
                        && !FloatingService.enabled(UsbAttachActivity.this);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (ok) FloatingService.bubble(UsbAttachActivity.this, "已完成校准");
                        if (open) {
                            Intent i = new Intent(UsbAttachActivity.this, MainActivity.class);
                            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(i);
                        }
                        finish();
                    }
                });
            }
        }).start();
    }

    @Override
    protected void onDestroy() {
        if (rx != null) {
            try {
                unregisterReceiver(rx);
            } catch (Exception ignored) {
            }
            rx = null;
        }
        super.onDestroy();
    }
}
