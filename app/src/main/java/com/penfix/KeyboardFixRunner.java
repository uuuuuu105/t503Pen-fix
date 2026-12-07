package com.penfix;

import android.content.Context;
import android.os.Build;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * keyboardfix 的运行层：把 native 二进制从 assets 释放到私有目录，
 * 写映射表，然后 su -c "exec fixkey -d dev1 -d dev2 -m map" 拉起。
 *
 * 用 exec 的目的是让 su 直接把进程替换成 fixkey，
 * 这样 Java 侧 destroy() 能真正杀掉它，而不是只杀掉外壳。
 */
public final class KeyboardFixRunner {

    public static final String BIN = "fixkey";
    public static final String MAP = "keymap.conf";

    public interface Log {
        void onLine(String line);
    }

    /** 一次设备扫描的结果：列表 + 实际尝试过的命令与输出，空列表时用来排障。 */
    public static final class ScanResult {
        public final List<String[]> devices = new ArrayList<String[]>();
        public String source = "";
        public String diagnostic = "";
    }

    private Process proc;
    private volatile boolean running = false;

    public boolean isRunning() {
        return running;
    }

    public static File binFile(Context c) {
        return new File(c.getFilesDir(), BIN);
    }

    public static File mapFile(Context c) {
        return new File(c.getFilesDir(), MAP);
    }

    public static String assetName() {
        String abi = Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0
                ? Build.SUPPORTED_ABIS[0] : "arm64-v8a";
        if (abi.contains("arm64")) return "bin/fixkey-arm64";
        if (abi.contains("x86_64")) return "bin/fixkey-x64";
        return "bin/fixkey-arm";
    }

    /**
     * 释放/更新 fixkey。先写临时文件再 rename 覆盖：
     * 旧实现直接覆盖正在运行的 fixkey，会撞上 Linux 的 ETXTBSY（Text file busy），
     * 扫描时 ensureBinary 抛异常，界面就表现为「一个设备都扫不到」。
     */
    public static synchronized void ensureBinary(Context c) throws IOException {
        File f = binFile(c);
        File dir = f.getParentFile();
        if (dir != null && !dir.exists()) dir.mkdirs();
        File tmp = new File(dir, BIN + ".new");
        InputStream in = null;
        OutputStream out = null;
        try {
            in = c.getAssets().open(assetName());
            out = new FileOutputStream(tmp);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
        } finally {
            try {
                if (out != null) out.close();
            } catch (Exception ignored) {
            }
            try {
                if (in != null) in.close();
            } catch (Exception ignored) {
            }
        }
        tmp.setReadable(true, true);
        tmp.setExecutable(true, true);
        // rename 会替换目录项，正在运行的旧 inode 不受影响，不会 ETXTBSY。
        if (tmp.renameTo(f)) return;
        if (f.exists() && !f.delete()) {
            throw new IOException("无法替换 " + f.getAbsolutePath());
        }
        if (!tmp.renameTo(f)) {
            throw new IOException("无法安装 " + f.getAbsolutePath());
        }
    }

    public static void writeMap(Context c, String content) throws IOException {
        FileOutputStream fos = new FileOutputStream(mapFile(c));
        try {
            fos.write(content.getBytes("UTF-8"));
        } finally {
            fos.close();
        }
    }

    public synchronized void start(Context ctx, List<String> devices, String mapContent, Log log)
            throws Exception {
        start(ctx, devices, mapContent, false, log);
    }

    /**
     * @param grabPower true 时连含电源键的设备也强行独占（-g）。默认 false，
     *                  fixkey 会把带电源键的设备降级成旁路，保证长按电源还能唤出关机菜单。
     */
    public synchronized void start(Context ctx, List<String> devices, String mapContent,
                                   boolean grabPower, Log log) throws Exception {
        killNow();
        ensureBinary(ctx);
        writeMap(ctx, mapContent);

        File bin = binFile(ctx);
        File map = mapFile(ctx);
        StringBuilder cmd = new StringBuilder();
        cmd.append("chmod 700 ").append(bin.getAbsolutePath())
                .append("; chmod 600 ").append(map.getAbsolutePath())
                .append("; exec ").append(bin.getAbsolutePath());
        for (int i = 0; i < devices.size(); i++) {
            cmd.append(" -d ").append(devices.get(i));
        }
        cmd.append(" -m ").append(map.getAbsolutePath());
        if (grabPower) cmd.append(" -g");

        proc = new ProcessBuilder("su", "-c", cmd.toString()).redirectErrorStream(true).start();
        running = true;
        pump(proc, log);
    }

    public synchronized void stop(Context ctx) {
        running = false;
        killNow();
    }

    /**
     * 只按进程名精确杀，不用 pkill -f：
     * -f 会匹配整条命令行，把抓键那个 `fixkey -c all` 也一起带走，
     * 而且可能误伤正在执行的 su 外壳。
     */
    private void killNow() {
        if (proc != null) {
            try {
                proc.destroy();
            } catch (Exception ignored) {
            }
            proc = null;
        }
        try {
            RootShell.exec("for p in $(pidof fixkey); do kill -9 $p 2>/dev/null; done", 2000);
        } catch (Exception ignored) {
        }
        if (daemonAlive(null)) {
            try {
                RootShell.exec("pkill -f " + BIN, 1500);
            } catch (Exception ignored) {
            }
        }
    }

    private void pump(final Process p, final Log log) {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    BufferedReader br = new BufferedReader(
                            new InputStreamReader(p.getInputStream(), "UTF-8"));
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (log != null) log.onLine(line);
                    }
                } catch (Exception ignored) {
                } finally {
                    running = false;
                }
            }
        });
        t.setDaemon(true);
        t.start();
    }

    // ---------------- 设备枚举与按键捕获 ----------------

    /**
     * 扫描输入设备。三条路依次试，任何一条能出结果就返回：
     * 1. fixkey -l（自有 native，最快，但需要 /data 可执行）
     * 2. getevent -pl（系统自带，走 shell 域，避开 app 数据执行限制）
     * 3. su 下直接读 /sys/class/input/eventX/device/name（兜底）
     * 全部为空时把每条命令的 rc 和输出带回界面，不再只显示一句「没读到设备」。
     */
    public static ScanResult scanDevices(Context ctx) {
        ScanResult r = new ScanResult();
        StringBuilder log = new StringBuilder();
        File bin = binFile(ctx);
        try {
            ensureBinary(ctx);
        } catch (Exception e) {
            log.append("[安装 fixkey] ").append(e).append('\n');
        }

        if (bin.isFile()) {
            RootShell.Result n = RootShell.exec(
                    bin.getAbsolutePath() + " -l 2>&1; echo __RC:$?", 5000);
            List<String[]> list = InputDeviceParser.parseDevLines(n.out);
            log.append("[fixkey -l] rc=").append(n.code).append('\n')
                    .append(tail(n.out, 1200)).append('\n');
            if (!list.isEmpty()) {
                r.devices.addAll(list);
                r.source = "fixkey";
                r.diagnostic = log.toString();
                return r;
            }
        }

        RootShell.Result g = RootShell.exec("getevent -pl 2>&1; echo __RC:$?", 5000);
        List<String[]> gl = InputDeviceParser.parseGetevent(g.out);
        log.append("[getevent -pl] rc=").append(g.code).append('\n')
                .append(tail(g.out, 1200)).append('\n');
        if (!gl.isEmpty()) {
            r.devices.addAll(gl);
            r.source = "getevent";
            r.diagnostic = log.toString();
            return r;
        }

        String cmd = "for f in /dev/input/event*; do [ -e \"$f\" ] || continue; "
                + "n=$(cat \"/sys/class/input/${f##*/}/device/name\" 2>/dev/null); "
                + "echo \"DEV $f $n\"; done; echo __RC:$?";
        RootShell.Result s = RootShell.exec(cmd, 5000);
        List<String[]> sl = InputDeviceParser.parseDevLines(s.out);
        log.append("[sysfs] rc=").append(s.code).append('\n')
                .append(tail(s.out, 1200)).append('\n');
        if (!sl.isEmpty()) {
            r.devices.addAll(sl);
            r.source = "sysfs";
            r.diagnostic = log.toString();
            return r;
        }

        r.diagnostic = log.toString();
        return r;
    }

    private static String tail(String s, int max) {
        if (s == null) return "";
        s = s.trim();
        if (s.length() <= max) return s;
        return s.substring(0, max) + "…";
    }

    /**
     * 守护进程是否还活着。用来在服务被系统重启后"接管"已有进程，
     * 而不是把还跑得好好的 fixkey 杀掉重开（那就是用户看到的"映射突然重启"）。
     *
     * 用 pidof 按进程名匹配，不用 pgrep -f：后者会匹配到这条检查命令自己。
     */
    public static boolean daemonAlive(Context c) {
        try {
            RootShell.Result r = RootShell.exec(
                    "pidof fixkey 2>/dev/null || ps -A -o NAME 2>/dev/null | grep -x fixkey", 1500);
            return r != null && r.out != null && r.out.trim().length() > 0;
        } catch (Throwable e) {
            return false;
        }
    }

    /**
     * 等守护进程真正退出（内核释放 EVIOCGRAB 是异步的）。
     */
    public static boolean waitDead(Context c, long ms) {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            if (!daemonAlive(c)) return true;
            try {
                Thread.sleep(80);
            } catch (InterruptedException ignored) {
                return false;
            }
        }
        return !daemonAlive(c);
    }

    /**
     * 监听所有输入设备，返回第一个「按下」的键码，写入 outDev[0]。
     * spec 传 "all" 时自动扫描全部 event 节点。
     *
     * @return 键码；超时或失败返回 -1
     */
    public static int captureKey(Context ctx, String spec, int timeoutMs, String[] outDev) {
        Process p = null;
        try {
            ensureBinary(ctx);
            p = new ProcessBuilder("su", "-c",
                    "exec " + binFile(ctx).getAbsolutePath() + " -c " + spec + " " + timeoutMs)
                    .redirectErrorStream(true).start();
            BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("CAP ")) {
                    String[] t = line.trim().split("\\s+");
                    if (t.length >= 2) {
                        if (t.length >= 3 && outDev != null && outDev.length > 0) {
                            outDev[0] = t[2];
                        }
                        return Integer.parseInt(t[1]);
                    }
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (p != null) {
                try {
                    p.destroy();
                } catch (Exception ignored) {
                }
            }
        }
        return -1;
    }
}
