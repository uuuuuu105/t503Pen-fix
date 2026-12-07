package com.penfix.colordock.hook;

import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;

import de.robv.android.xposed.XposedBridge;

/**
 * 目标进程里的桥：监听 127.0.0.1 的一个端口，按行收命令。
 *
 *   GET        -> OK #RRGGBB
 *   SET #RRGGBB-> OK #RRGGBB
 *   PING       -> OK alive
 *
 * 为什么不用广播：容器（VirtualApp）里 guest 收不到外部 App 发的广播，
 * 但 loopback 端口是全机共享的，容器内外都能连。
 */
public final class ColorServer {

    public interface Handler {
        /** 返回一行回复。 */
        String handle(String cmd);
    }

    private static final String TAG = "PF-DOCK";
    private static ServerSocket ss;
    private static int boundPort = -1;

    private ColorServer() { }

    public static void start(final int port, final Handler h) {
        if (boundPort == port) return;
        boundPort = port;
        Thread t = new Thread(new Runnable() {
            public void run() {
                try {
                    ss = new ServerSocket(port, 8, InetAddress.getByName("127.0.0.1"));
                    log("监听 127.0.0.1:" + port);
                    while (true) {
                        final Socket s = ss.accept();
                        Thread w = new Thread(new Runnable() {
                            public void run() { serve(s, h); }
                        });
                        w.setDaemon(true);
                        w.start();
                    }
                } catch (Throwable e) {
                    log("监听失败(" + port + "): " + e);
                }
            }
        });
        t.setDaemon(true);
        t.start();
    }

    private static void serve(Socket s, Handler h) {
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
            OutputStream out = s.getOutputStream();
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.length() == 0) continue;
                String reply;
                try {
                    reply = h.handle(line);
                } catch (Throwable e) {
                    reply = "ERR " + e;
                }
                out.write((reply + "\n").getBytes("UTF-8"));
                out.flush();
            }
        } catch (Throwable ignored) {
        } finally {
            try { s.close(); } catch (Throwable ignored) { }
        }
    }

    public static void log(String s) {
        Log.i(TAG, s);
        try { XposedBridge.log(TAG + " " + s); } catch (Throwable ignored) { }
    }
}
