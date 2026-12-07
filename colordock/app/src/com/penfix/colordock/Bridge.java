package com.penfix.colordock;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * 和目标 App 里的 hook 通讯：本机 socket，不走广播。
 *
 * 容器（VirtualApp）里 guest 收不到外部广播，但 127.0.0.1 的端口是全机共享的，
 * 所以容器内外都能连。协议一行一条：
 *
 *   发  GET / SET #RRGGBB / PING
 *   收  OK #AARRGGBB [extra] / ERR 原因
 */
public final class Bridge {

    public static final int PORT_REVERIE = 47311;
    public static final int PORT_PROCRAFT = 47312;

    public static final String TARGET_REVERIE = "com.reverie.paint";
    public static final String TARGET_PROCRAFT = "io.github.artcraftandroid.procraft";

    private Bridge() { }

    public static int portOf(String pkg) {
        return TARGET_PROCRAFT.equals(pkg) ? PORT_PROCRAFT : PORT_REVERIE;
    }

    public static String nameOf(String pkg) {
        return TARGET_PROCRAFT.equals(pkg) ? "ProCraft" : "ReveriePaint";
    }

    /** 同步请求，必须在线程里调。返回回复行，失败返回 "ERR ..."。 */
    public static String call(String pkg, String cmd, int timeoutMs) {
        int port = portOf(pkg);
        Socket s = null;
        try {
            s = new Socket();
            s.connect(new InetSocketAddress("127.0.0.1", port), timeoutMs);
            s.setSoTimeout(timeoutMs);
            OutputStream out = s.getOutputStream();
            out.write((cmd + "\n").getBytes("UTF-8"));
            out.flush();
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
            String line = r.readLine();
            return line == null ? "ERR 空回复" : line;
        } catch (java.net.ConnectException e) {
            return "ERR 未连接（" + nameOf(pkg) + " 没在跑，或模块没启用）";
        } catch (java.net.SocketTimeoutException e) {
            return "ERR 超时";
        } catch (Throwable t) {
            return "ERR " + t;
        } finally {
            try { if (s != null) s.close(); } catch (Throwable ignored) { }
        }
    }

    /** 把 #RRGGBB / #AARRGGBB 归一到 #RRGGBB，失败返回 null。 */
    public static String normHex(String s) {
        if (s == null) return null;
        s = s.trim().replace("#", "").replace(" ", "");
        if (s.length() == 6) return "#" + s.toUpperCase();
        if (s.length() == 8) return "#" + s.substring(2).toUpperCase();
        if (s.length() == 3) {
            StringBuilder sb = new StringBuilder("#");
            for (int i = 0; i < 3; i++) sb.append(s.charAt(i)).append(s.charAt(i));
            return sb.toString().toUpperCase();
        }
        return null;
    }

    public static boolean isOk(String reply) {
        return reply != null && reply.startsWith("OK");
    }
}
