package com.penfix;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 内置 DNS：默认走阿里公共 DNS（223.5.5.5 / 223.6.6.6），UDP 53 直查 A 记录。
 *
 * 为什么不用系统解析：本机 netd 常被运营商/校园网投毒或超时，GitHub、网易 CDN 首包能卡十几秒。
 * 这里只做一件事——把域名换成 IP，TLS 的 SNI 和证书校验仍按原域名走（见 {@link AliTls}）。
 * 失败一律回落系统解析，不让 DNS 成为新的单点。
 */
public final class AliDns {

    private static final String[] SERVERS = {"223.5.5.5", "223.6.6.6"};
    private static final int TIMEOUT_MS = 1500;
    private static final Map<String, Entry> CACHE = new HashMap<String, Entry>();
    /** 阿里返回的 IP 连不上（被墙/绕路）时，这个域名先冷却，直接走系统解析。 */
    private static final Map<String, Long> DEAD = new HashMap<String, Long>();
    private static volatile boolean ENABLED = true;

    private static final class Entry {
        InetAddress[] ips;
        long expire;
    }

    private AliDns() {
    }

    public static void load(Context c) {
        try {
            ENABLED = c.getSharedPreferences("penfix", Context.MODE_PRIVATE)
                    .getBoolean("dns_ali", true);
        } catch (Throwable ignored) {
        }
    }

    public static boolean enabled() {
        return ENABLED;
    }

    public static void setEnabled(Context c, boolean on) {
        ENABLED = on;
        try {
            SharedPreferences sp = c.getSharedPreferences("penfix", Context.MODE_PRIVATE);
            sp.edit().putBoolean("dns_ali", on).apply();
        } catch (Throwable ignored) {
        }
    }

    public static InetAddress[] system(String host) {
        try {
            InetAddress[] ips = InetAddress.getAllByName(host);
            return ips == null ? new InetAddress[0] : ips;
        } catch (Throwable ignored) {
            return new InetAddress[0];
        }
    }

    /** 阿里这条路对某个域名失效，冷却 5 分钟。 */
    static void markDead(String host) {
        synchronized (DEAD) {
            if (DEAD.size() > 32) DEAD.clear();
            DEAD.put(host, System.currentTimeMillis() + 5 * 60 * 1000L);
        }
    }

    private static boolean dead(String host) {
        synchronized (DEAD) {
            Long t = DEAD.get(host);
            return t != null && t > System.currentTimeMillis();
        }
    }

    /**
     * 只对 GitHub 系域名用阿里解析。国内 CDN（豆包 aka/byteimg、网易 126.net）用系统 DNS
     * 才能拿到就近节点；拿阿里解析出的远端 IP 去连，典型症状就是 connection reset。
     */
    static boolean useAli(String host) {
        String h = host.toLowerCase();
        return h.endsWith("github.com") || h.endsWith("githubusercontent.com")
                || h.endsWith("githubassets.com") || h.endsWith("github.io");
    }

    public static InetAddress[] lookup(String host) {
        if (host == null || host.length() == 0) return new InetAddress[0];
        if (!ENABLED || dead(host) || !useAli(host)) return system(host);
        if (isIpv4(host)) {
            try {
                return new InetAddress[]{InetAddress.getByName(host)};
            } catch (Throwable ignored) {
                return new InetAddress[0];
            }
        }
        synchronized (CACHE) {
            Entry e = CACHE.get(host);
            if (e != null && e.expire > System.currentTimeMillis()) return e.ips;
        }
        long ttl = 300;
        InetAddress[] ips = query(host);
        if (ips.length == 0) {
            try {
                ips = InetAddress.getAllByName(host);
            } catch (Throwable ignored) {
                ips = new InetAddress[0];
            }
            ttl = 60;
        }
        synchronized (CACHE) {
            if (CACHE.size() > 64) CACHE.clear();
            Entry e = new Entry();
            e.ips = ips;
            e.expire = System.currentTimeMillis() + ttl * 1000L;
            CACHE.put(host, e);
        }
        return ips;
    }

    /** 直接问阿里 DNS；两个都失败返回空数组，由调用方回落。 */
    public static InetAddress[] query(String host) {
        for (String srv : SERVERS) {
            try {
                InetAddress[] r = udp(srv, host);
                if (r.length > 0) return r;
            } catch (Throwable ignored) {
            }
        }
        return new InetAddress[0];
    }

    private static InetAddress[] udp(String server, String host) throws Exception {
        int id = new Random().nextInt(0xFFFF);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bos);
        out.writeShort(id);
        out.writeShort(0x0100);   // RD=1
        out.writeShort(1);        // qd
        out.writeShort(0);
        out.writeShort(0);
        out.writeShort(0);
        for (String part : host.split("\\.")) {
            byte[] b = part.getBytes("US-ASCII");
            out.writeByte(b.length);
            out.write(b);
        }
        out.writeByte(0);
        out.writeShort(1);        // A
        out.writeShort(1);        // IN
        byte[] req = bos.toByteArray();

        DatagramSocket sock = new DatagramSocket();
        try {
            sock.setSoTimeout(TIMEOUT_MS);
            sock.send(new DatagramPacket(req, req.length,
                    new InetSocketAddress(server, 53)));
            byte[] buf = new byte[1500];
            DatagramPacket resp = new DatagramPacket(buf, buf.length);
            sock.receive(resp);
            return parse(buf, resp.getLength(), id);
        } finally {
            sock.close();
        }
    }

    private static InetAddress[] parse(byte[] d, int len, int id) {
        if (len < 12) return new InetAddress[0];
        if (u16(d, 0) != id) return new InetAddress[0];
        int qd = u16(d, 4);
        int an = u16(d, 6);
        int off = 12;
        for (int i = 0; i < qd && off < len; i++) {
            off = skipName(d, off);
            off += 4;
        }
        List<InetAddress> ips = new ArrayList<InetAddress>();
        for (int i = 0; i < an && off + 10 < len; i++) {
            off = skipName(d, off);
            if (off + 10 > len) break;
            int type = u16(d, off);
            int rdlen = u16(d, off + 8);
            off += 10;
            if (off + rdlen > len) break;
            if (type == 1 && rdlen == 4) {
                byte[] ip = new byte[]{d[off], d[off + 1], d[off + 2], d[off + 3]};
                try {
                    ips.add(InetAddress.getByAddress(ip));
                } catch (Throwable ignored) {
                }
            }
            off += rdlen;
        }
        return ips.toArray(new InetAddress[0]);
    }

    /** 压缩指针直接跳过 2 字节；普通标签逐段走。 */
    private static int skipName(byte[] d, int off) {
        int guard = 0;
        while (off < d.length && guard++ < 128) {
            int b = d[off] & 0xFF;
            if (b == 0) return off + 1;
            if ((b & 0xC0) == 0xC0) return off + 2;
            off += 1 + b;
        }
        return off;
    }

    private static int u16(byte[] d, int off) {
        return ((d[off] & 0xFF) << 8) | (d[off + 1] & 0xFF);
    }

    private static boolean isIpv4(String s) {
        int dots = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '.') dots++;
            else if (c < '0' || c > '9') return false;
        }
        return dots == 3;
    }
}
