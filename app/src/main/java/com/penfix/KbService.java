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
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.io.File;
import java.util.List;

/**
 * keyboardfix 常驻服务：负责 fixkey 守护进程的生死。
 *
 * - 循环加载：进程退出（被系统回收、设备重插、异常）后自动重启，指数退避
 * - 设备重连：USB attach 广播到达就杀掉旧进程重新加载，不再需要手动点
 * - 记住 wanted 状态，重启手机后由 BootReceiver 恢复
 */
public class KbService extends Service {

    public static final String ACTION_START = "com.penfix.kb.START";
    public static final String ACTION_STOP = "com.penfix.kb.STOP";

    private static volatile boolean running = false;
    private static volatile String status = "空闲";
    private static final StringBuilder LOG = new StringBuilder();

    private final KeyboardFixRunner runner = new KeyboardFixRunner();
    private Handler ui;
    private boolean loopScheduled = false;
    private long nextAllowed = 0;
    private int failCount = 0;
    private long startAt = 0;
    private volatile boolean starting = false;
    private BroadcastReceiver usbRx;

    public static boolean isRunning() {
        return running;
    }

    public static String statusText() {
        return status;
    }

    public static String logText() {
        synchronized (LOG) {
            return LOG.toString();
        }
    }

    public static void clearLog() {
        synchronized (LOG) {
            LOG.setLength(0);
        }
    }

    /** 供 UI 写入同一条日志流，面板与服务共用一份 */
    public static void logLine(String line) {
        if (line == null) return;
        appendLog(line);
    }

    private static void appendLog(String line) {
        synchronized (LOG) {
            LOG.insert(0, line + "\n");
            if (LOG.length() > 12000) LOG.setLength(12000);
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        ui = new Handler(Looper.getMainLooper());
        usbRx = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                String a = i.getAction();
                if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(a)) {
                    status = "设备接入，重新加载";
                    appendLog("USB attach → 重新加载");
                    failCount = 0;
                    nextAllowed = 0;
                    restartFix();
                } else if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(a)) {
                    status = "设备断开，等待重连";
                    appendLog("USB detach → 释放设备，等待重连");
                    stopFix();
                }
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        f.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(usbRx, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(usbRx, f);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            KbConfig.setWantRun(this, false);
            status = "已停止";
            appendLog("用户停止");
            stopFix();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        KbConfig.setWantRun(this, true);
        status = "启动中";
        startForegroundSafe();
        scheduleTick(300);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        stopFix();
        if (usbRx != null) {
            try {
                unregisterReceiver(usbRx);
            } catch (Exception ignored) {
            }
        }
        running = false;
        super.onDestroy();
    }

    // ---------------- 循环 ----------------

    private void scheduleTick(long delay) {
        if (loopScheduled) return;
        loopScheduled = true;
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                loopScheduled = false;
                tick();
                scheduleTick(2500);
            }
        }, delay);
    }

    private void tick() {
        if (!KbConfig.wantRun(this)) return;
        if (runner.isRunning()) {
            running = true;
            return;
        }
        running = false;
        long now = System.currentTimeMillis();
        if (startAt > 0 && now - startAt < 4000) {
            failCount++;
            startAt = 0;
        }
        if (now < nextAllowed) return;

        List<String> devs = KbConfig.devices(this);
        boolean any = false;
        for (String d : devs) {
            if (new File(d).exists()) {
                any = true;
                break;
            }
        }
        if (!any) {
            status = "等待设备插入";
            return;
        }
        startFix();
    }

    private void restartFix() {
        nextAllowed = System.currentTimeMillis() + 900;
        new Thread(new Runnable() {
            @Override
            public void run() {
                stopFix();
                ui.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (!KbConfig.wantRun(KbService.this)) return;
                        tick();
                    }
                }, 1000);
            }
        }).start();
    }

    /** su / pkill 都可能卡几秒，全部丢到工作线程，避免前台服务 ANR */
    private void startFix() {
        if (starting) return;
        starting = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    startFixNow();
                } finally {
                    starting = false;
                }
            }
        }).start();
    }

    private void startFixNow() {
        List<String> devs = KbConfig.devices(this);
        if (devs.isEmpty()) {
            status = "未配置设备";
            return;
        }
        KbConfig.MapResult mr = KbConfig.buildMap(this);
        if (mr.map == null) {
            status = "配置错误：" + mr.error;
            appendLog("配置错误：" + mr.error);
            failCount++;
            nextAllowed = System.currentTimeMillis() + 5000;
            return;
        }
        for (String d : devs) {
            if (!new File(d).exists()) {
                status = d + " 不存在";
                failCount++;
                nextAllowed = System.currentTimeMillis() + 3000;
                return;
            }
        }
        try {
            stopFix();
            runner.start(this, devs, mr.map, new KeyboardFixRunner.Log() {
                @Override
                public void onLine(String line) {
                    appendLog(line);
                }
            });
            running = true;
            startAt = System.currentTimeMillis();
            status = "运行中：" + devs.size() + " 设备 / " + mr.pairs + " 条映射";
            appendLog("启动 " + devs + " 映射 " + mr.pairs + " 条（最多 " + mr.maxTargets + " 目标）");
            failCount = 0;
            nextAllowed = 0;
        } catch (Exception e) {
            running = false;
            status = "启动失败：" + e.getMessage();
            appendLog("启动失败：" + e.getMessage());
            failCount++;
            long back = Math.min(15000, 1500L * (1L << Math.min(failCount, 4)));
            nextAllowed = System.currentTimeMillis() + back;
        }
    }

    private void stopFix() {
        runner.stop(this);
        running = false;
        if (status.startsWith("运行中")) status = "已停止";
    }

    // ---------------- 通知 ----------------

    private void startForegroundSafe() {
        String ch = "penfix_kb";
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                NotificationChannel c = new NotificationChannel(ch, "键映射", NotificationManager.IMPORTANCE_MIN);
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
        Notification n = b.setContentTitle("数位板修复 · keyboardfix")
                .setContentText("键映射常驻中，设备重连会自动重载")
                .setSmallIcon(android.R.drawable.ic_menu_manage)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
        startForeground(1002, n);
    }
}
