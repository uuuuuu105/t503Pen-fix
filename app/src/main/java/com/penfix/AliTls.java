package com.penfix;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * 把「阿里 DNS 解析出的 IP」和「原来的域名」拼在一起：TCP 连 IP，TLS 仍按域名握手。
 *
 * 这层故意做成 SSLSocketFactory，而不是改全局 DNS：
 *   - 域名不变 → SNI、证书校验、HSTS、Cookie 域全都保持原语义；
 *   - 只影响我们自己 setSSLSocketFactory 的连接，别把系统里其他 App 的解析也带偏。
 */
public final class AliTls extends SSLSocketFactory {

    private static final AliTls INST = new AliTls();
    private final SSLSocketFactory base;

    private AliTls() {
        SSLSocketFactory f;
        try {
            f = (SSLSocketFactory) SSLSocketFactory.getDefault();
        } catch (Throwable t) {
            f = null;
        }
        base = f;
    }

    public static AliTls get() {
        return INST.base == null ? null : INST;
    }

    /** 给 HttpURLConnection 装上；非 https 原样不动。 */
    public static void tune(HttpURLConnection c) {
        AliTls f = get();
        if (f == null) return;
        // 国内 CDN 不掺和：系统 DNS 给的才是就近节点
        try {
            if (!AliDns.useAli(c.getURL().getHost())) return;
        } catch (Throwable ignored) {
        }
        if (c instanceof HttpsURLConnection) {
            try {
                ((HttpsURLConnection) c).setSSLSocketFactory(f);
            } catch (Throwable ignored) {
            }
        }
    }

    private Socket dial(String host, int port, InetAddress local, int localPort) throws IOException {
        List<InetAddress> ips = new ArrayList<InetAddress>();
        int aliCount = 0;
        if (AliDns.enabled()) {
            for (InetAddress ip : AliDns.lookup(host)) {
                if (!ips.contains(ip)) ips.add(ip);
            }
            aliCount = ips.size();
        }
        // 阿里那条路被墙/绕路时不能把整次请求拖死：后面补系统解析的地址
        for (InetAddress ip : AliDns.system(host)) {
            if (!ips.contains(ip)) ips.add(ip);
        }

        IOException last = null;
        for (int i = 0; i < ips.size(); i++) {
            boolean viaAli = i < aliCount;
            Socket raw = new Socket();
            try {
                if (local != null) raw.bind(new InetSocketAddress(local, localPort));
                raw.connect(new InetSocketAddress(ips.get(i), port), viaAli ? 4000 : 8000);
                raw.setSoTimeout(viaAli ? 6000 : 15000);
                raw.setTcpNoDelay(true);
                SSLSocket s = (SSLSocket) base.createSocket(raw, host, port, true);
                SSLParameters p = s.getSSLParameters();
                p.setEndpointIdentificationAlgorithm("HTTPS");
                s.setSSLParameters(p);
                s.startHandshake();
                s.setSoTimeout(15000);
                if (!viaAli && aliCount > 0) AliDns.markDead(host);
                return s;
            } catch (IOException e) {
                last = e;
                try {
                    raw.close();
                } catch (Throwable ignored) {
                }
            } catch (Throwable t) {
                try {
                    raw.close();
                } catch (Throwable ignored) {
                }
            }
        }
        // 阿里的地址一个都没打通：这个域名先别用阿里了，省得每次先等 4 秒
        if (aliCount > 0) AliDns.markDead(host);
        if (last != null) throw last;
        throw new IOException("解析不到 " + host + " 的地址");
    }

    @Override
    public String[] getDefaultCipherSuites() {
        return base.getDefaultCipherSuites();
    }

    @Override
    public String[] getSupportedCipherSuites() {
        return base.getSupportedCipherSuites();
    }

    @Override
    public Socket createSocket(Socket s, String host, int port, boolean autoClose) throws IOException {
        return base.createSocket(s, host, port, autoClose);
    }

    @Override
    public Socket createSocket(String host, int port) throws IOException {
        return dial(host, port, null, 0);
    }

    @Override
    public Socket createSocket(String host, int port, InetAddress localHost, int localPort)
            throws IOException {
        return dial(host, port, localHost, localPort);
    }

    @Override
    public Socket createSocket(InetAddress host, int port) throws IOException {
        return base.createSocket(host, port);
    }

    @Override
    public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort)
            throws IOException {
        return base.createSocket(address, port, localAddress, localPort);
    }
}
