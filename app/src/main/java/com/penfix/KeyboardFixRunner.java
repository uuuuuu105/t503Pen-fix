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

    public static void ensureBinary(Context c) throws IOException {
        File f = binFile(c);
        InputStream in = c.getAssets().open(assetName());
        OutputStream out = new FileOutputStream(f);
        byte[] buf = new byte[8192];
        int n;
        try {
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
        } finally {
            try {
                out.close();
            } catch (Exception ignored) {
            }
            try {
                in.close();
            } catch (Exception ignored) {
            }
        }
        f.setReadable(true, true);
        f.setExecutable(true, true);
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

    /** 返回 {{path, name}, ...}，依赖 native 的 -l 模式（不读 /proc，避免权限差异）。 */
    public static List<String[]> listDevices(Context ctx) {
        List<String[]> ret = new ArrayList<String[]>();
        try {
            ensureBinary(ctx);
        } catch (Exception e) {
            return ret;
        }
        Process p = null;
        try {
            p = new ProcessBuilder("su", "-c",
                    "exec " + binFile(ctx).getAbsolutePath() + " -l")
                    .redirectErrorStream(true).start();
            BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
            String line;
            while ((line = br.readLine()) != null) {
                if (!line.startsWith("DEV ")) continue;
                String rest = line.substring(4).trim();
                int sp = rest.indexOf(' ');
                String path = sp > 0 ? rest.substring(0, sp) : rest;
                String name = sp > 0 ? rest.substring(sp + 1).trim() : "";
                ret.add(new String[]{path, name});
            }
            p.waitFor();
        } catch (Exception ignored) {
        } finally {
            if (p != null) {
                try {
                    p.destroy();
                } catch (Exception ignored) {
                }
            }
        }
        return ret;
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
