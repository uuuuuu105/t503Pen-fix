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
    /** 只重载 fixkey，不停服务（改设置后用） */
    public static final String ACTION_RELOAD = "com.penfix.kb.RELOAD";

    private static volatile boolean running = false;
    /** 抓键期间挂起巡检，否则 2.5s 后守护进程又起来把设备独占回去。 */
    private static volatile boolean paused = false;
    private static volatile String status = "空闲";
    private static final StringBuilder LOG = new StringBuilder();

    private final KeyboardFixRunner runner = new KeyboardFixRunner();
    private Handler ui;
    private boolean loopScheduled = false;
    private long nextAllowed = 0;
    private int failCount = 0;
    private long startAt = 0;
    private long lastStartAt = 0;
    private long lastAttachAt = 0;
    /** 下一轮巡检间隔：跑得好就少醒，出问题才加密。 */
    private int nextDelay = 2500;
    private volatile boolean starting = false;
    private BroadcastReceiver usbRx;

    public static boolean isRunning() {
        return running;
    }

    /** 抓键前调用：停掉守护进程并挂起巡检，让 /dev/input 重新可读。 */
    public static void pauseForCapture(Context c) {
        paused = true;
        try {
            new KeyboardFixRunner().stop(c);
        } catch (Throwable ignored) {
        }
        running = false;
        status = "抓键中（映射已暂停）";
        FloatingService.notifyState(c);
        appendLog("→ 抓键：暂停映射，释放设备独占");
    }

    /** 抓键后调用：恢复巡检，想要的映射会在下一轮 tick 自动回来。 */
    public static void resumeAfterCapture() {
        paused = false;
        status = "已恢复";
        appendLog("→ 抓键结束，恢复映射");
    }

    public static boolean isPaused() {
        return paused;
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
                    // 有的板子一次插入会连发好几条 attach，防抖一下，别把映射反复重启
                    long now = System.currentTimeMillis();
                    if (now - lastAttachAt < 1500) return;
                    lastAttachAt = now;
                    status = "设备接入，重新加载";
                    appendLog("USB attach → 重新加载");
                    failCount = 0;
                    nextAllowed = 0;
                    FloatingService.bubble(KbService.this, "设备接入，重新加载");
                    restartFix();
                } else if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(a)) {
                    status = "设备断开，等待重连";
                    appendLog("USB detach → 释放设备，等待重连");
                    FloatingService.bubble(KbService.this, "设备断开，等待重连");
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
        // 用户「完全退出」后 wantRun=false。系统按 START_STICKY 重启时 intent 为 null，
        // 不能默认走 ACTION_START 把键映射又拉起来。
        if (intent == null && !KbConfig.wantRun(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_RELOAD.equals(action)) {
            KbConfig.setWantRun(this, true);
            startForegroundSafe();
            appendLog("→ 设置变更，重载映射");
            status = "重载中";
            restartFix();
            return START_STICKY;
        }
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
                scheduleTick(nextDelay);
            }
        }, delay);
    }

    private void tick() {
        nextDelay = 2500;
        if (!KbConfig.wantRun(this)) return;
        if (paused) {
            nextDelay = 15000;
            return;
        }
        if (runner.isRunning()) {
            running = true;
            // 运行正常时没必要 2.5 秒醒一次，10 秒够用，掉线也能在 10 秒内被捞回来
            nextDelay = 10000;
            return;
        }
        long now = System.currentTimeMillis();
        // 服务被系统回收后重启时，守护进程往往还活着。
        // 这时直接接管，不要再杀一次——那一下就是用户看到的"映射突然重启"。
        if (KeyboardFixRunner.daemonAlive(this)) {
            running = true;
            status = "运行中（已接管现有进程）";
            appendLog("接管已在运行的 fixkey，未重启");
            return;
        }
        running = false;
        // 刚起过就别立刻再起，避免 pump 提前 EOF 造成的抖动风暴
        if (lastStartAt > 0 && now - lastStartAt < 3000) return;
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
            nextDelay = 8000;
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
            runner.start(this, devs, mr.map, KbConfig.grabPower(this), new KeyboardFixRunner.Log() {
                @Override
                public void onLine(String line) {
                    appendLog(line);
                }
            });
            running = true;
            startAt = System.currentTimeMillis();
            lastStartAt = System.currentTimeMillis();
            status = "运行中：" + devs.size() + " 设备 / " + mr.pairs + " 条映射";
            appendLog("启动 " + devs + " 映射 " + mr.pairs + " 条（最多 " + mr.maxTargets + " 目标）");
            failCount = 0;
            nextAllowed = 0;
            FloatingService.notifyState(this);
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
        FloatingService.notifyState(this);
    }

    // ---------------- 通知 ----------------

    private void startForegroundSafe() {
        String ch = "penfix_kb";
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                NotificationChannel c = new NotificationChannel(ch, "键映射", NotificationManager.IMPORTANCE_MIN);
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
        Notification n = b.setContentTitle("数位板修复 · keyboardfix")
                .setContentText("键映射常驻中，设备重连会自动重载")
                .setSmallIcon(android.R.drawable.ic_menu_manage)
                .setContentIntent(pi)
                .setOngoing(true)

                .setShowWhen(false)
                .setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_SECRET)
                .build();
        startForeground(1002, n);
    }
}
