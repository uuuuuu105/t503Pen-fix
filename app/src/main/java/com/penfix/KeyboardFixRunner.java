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

/**
 * keyboardfix 的运行层：把 native 二进制从 assets 释放到私有目录，
 * 写映射表，然后 su -c "exec fixkey dev map" 拉起。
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

    public synchronized void start(Context ctx, String device, String mapContent, Log log)
            throws Exception {
        killNow();
        ensureBinary(ctx);
        writeMap(ctx, mapContent);

        File bin = binFile(ctx);
        File map = mapFile(ctx);
        String cmd = "chmod 700 " + bin.getAbsolutePath()
                + "; chmod 600 " + map.getAbsolutePath()
                + "; exec " + bin.getAbsolutePath() + " " + device + " " + map.getAbsolutePath();

        proc = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
        running = true;
        pump(proc, log);
    }

    public synchronized void stop(Context ctx) {
        running = false;
        killNow();
    }

    private void killNow() {
        if (proc != null) {
            try {
                proc.destroy();
            } catch (Exception ignored) {
            }
            proc = null;
        }
        try {
            RootShell.exec("pkill -f " + BIN, 2000);
        } catch (Exception ignored) {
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
}
