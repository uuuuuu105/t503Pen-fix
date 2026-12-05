package com.penfix;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * 更新器：查 GitHub 最新 Release → 下载 APK → 验签 → 安装。
 *
 * 只有「整包自更新」这一条路：dex 热修在 ART 上不可靠，不做。
 * root：su 拷贝到 /data/local/tmp 后 pm install -r，静默；
 * 非 root：FileProvider 交系统安装器，需要用户点确认。
 *
 * 注意：GitHub 未认证接口是按 IP 限流的（60 次/小时），本机出口 IP 常常已经被别人用完，
 * 所以 403/429 必须当成「检查失败」，绝不能当成「已是最新」。
 */
public final class UpdateChecker {

    static final String API = "https://api.github.com/repos/uuuuuu105/t503Pen-fix/releases/latest";
    /** APK 签名证书 SHA-256，改签名就必须同步改这里，否则更新会被自己拒掉。 */
    static final String CERT_SHA256 = "3c73507b9ed0b325b4b4668c871cae91fb12a1fda8857abba83c6cc4715e4366";
    static final String DIR = "updates";
    /** 自定义更新源前缀，例如 https://gh-proxy.com ；留空走官方。 */
    public static final String P_BASE = "update_base";
    static final String REPO = "https://github.com/uuuuuu105/t503Pen-fix";

    private UpdateChecker() {
    }

    public static void check(final Activity act, final TextView status) {
        state(act, status, "正在检查…");
        final String base = base(act);
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final Release r = fetch(base);
                    if (r == null) {
                        state(act, status, "检查失败：返回内容不完整");
                        return;
                    }
                    final String cur = versionName(act);
                    if (!newer(r.tag, cur)) {
                        state(act, status, "已是最新（本地 " + cur + " / 远端 " + strip(r.tag) + "）");
                        return;
                    }
                    state(act, status, "发现 v" + strip(r.tag));
                    act.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            ask(act, status, r);
                        }
                    });
                } catch (ApiException e) {
                    state(act, status, e.getMessage());
                } catch (Exception e) {
                    state(act, status, "检查失败：" + shortMsg(e));
                }
            }
        }, "penfix-update-check").start();
    }

    // ---------------- 网络 ----------------

    private static final class Release {
        String tag = "";
        String body = "";
        String html = "";
        String apkUrl = "";
        long size = 0;
    }

    private static final class ApiException extends Exception {
        ApiException(String m) {
            super(m);
        }
    }

    /** 读「更新源前缀」，去掉尾部斜杠；不是 http(s) 开头就当没填。 */
    static String base(Activity act) {
        String s = act.getSharedPreferences(FloatingService.PREFS, Activity.MODE_PRIVATE)
                .getString(P_BASE, "");
        if (s == null) return "";
        s = s.trim();
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s.startsWith("http") ? s : "";
    }

    private static Release fetch(String base) throws Exception {
        // 每次检查都带一个时间戳：GitHub 的 /releases/latest 有 60 秒缓存，
        // 镜像站的页面缓存更久（按 URL 存），不破缓存会把刚发的版本看漏。
        String bust = "t=" + System.currentTimeMillis();
        // 填了前缀就完全走镜像，不碰 api.github.com（很多人连不上）
        if (base.length() > 0) return fetchByHtml(base, bust);
        HttpURLConnection c = open(API + "?" + bust);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        int code;
        try {
            code = c.getResponseCode();
        } catch (IOException e) {
            c.disconnect();
            throw new ApiException("检查失败：网络不可达");
        }
        if (code == 403 || code == 429) {
            c.disconnect();
            // 接口按 IP 限流（60 次/小时），分享出口 IP 的情况下经常直接 403。
            // 退回抓 releases/latest 的跳转地址，不经过 API、不计额度。
            return fetchByHtml("", bust);
        }
        if (code != 200) {
            c.disconnect();
            throw new ApiException("检查失败：HTTP " + code);
        }
        String body = readAll(c.getInputStream());
        c.disconnect();

        JSONObject o = new JSONObject(body);
        Release r = new Release();
        r.tag = o.optString("tag_name", "");
        r.body = o.optString("body", "");
        r.html = o.optString("html_url", "");
        JSONArray assets = o.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.optJSONObject(i);
                if (a == null) continue;
                String name = a.optString("name", "");
                if (name.endsWith(".apk")) {
                    r.apkUrl = a.optString("browser_download_url", "");
                    r.size = a.optLong("size", 0);
                    break;
                }
            }
        }
        if (r.tag.length() == 0) return null;
        return r;
    }

    /** 限流兜底：/releases/latest 会 302 到 /releases/tag/vX.Y，从最终地址取 tag。 */
    private static Release fetchByHtml(String base, String bust) throws Exception {
        HttpURLConnection c = open(base + REPO + "/releases/latest?" + bust);
        int code;
        try {
            code = c.getResponseCode();
        } catch (IOException e) {
            c.disconnect();
            throw new ApiException("检查失败：网络不可达");
        }
        String finalUrl = c.getURL().toString();
        if (finalUrl.indexOf("/tag/") < 0) {
            String loc = c.getHeaderField("Location");
            if (loc != null && loc.length() > 0) {
                finalUrl = loc.startsWith("http") ? loc : "https://github.com" + loc;
            }
        }
        String body = "";
        if (code == 200) {
            try {
                body = readCapped(c.getInputStream(), 600 * 1024);
            } catch (Exception ignored) {
            }
        }
        c.disconnect();
        if (code != 200 && code != 302) throw new ApiException("检查失败：HTTP " + code);

        String tag = "";
        int i = finalUrl.indexOf("/tag/");
        if (i >= 0) {
            tag = finalUrl.substring(i + 5);
            int q = tag.indexOf('?');
            if (q > 0) tag = tag.substring(0, q);
            if (tag.startsWith("v") || tag.startsWith("V")) tag = tag.substring(1);
        }
        if (tag.length() == 0 && body.length() > 0) {
            // 镜像站一般直接返回页面，不再 302，只能从正文里挑最大的 tag
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("/releases/tag/v(\\d+(?:\\.\\d+)*)").matcher(body);
            String best = "";
            while (m.find()) {
                String t = m.group(1);
                if (best.length() == 0 || newer("v" + t, "v" + best)) best = t;
            }
            tag = best;
        }
        if (tag.length() == 0) throw new ApiException("检查失败：取不到版本号");

        Release r = new Release();
        r.tag = "v" + tag;
        // 附件名固定为 PenFix-<tag>.apk，由发版流程保证
        r.apkUrl = base + REPO + "/releases/download/v" + tag + "/PenFix-v" + tag + ".apk";
        r.html = base + REPO + "/releases/tag/v" + tag;
        r.body = base.length() > 0
                ? "经自定义更新源找到新版本。"
                : "GitHub 接口被限流，只拿到了版本号。\n完整更新说明点「浏览器打开」看 Release 页。";
        return r;
    }

    private static String readCapped(InputStream in, int max) throws IOException {
        byte[] buf = new byte[8192];
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        int n;
        while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
            if (bos.size() >= max) break;
        }
        in.close();
        return new String(bos.toByteArray(), "UTF-8");
    }

    private static HttpURLConnection open(String u) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(20000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "PenFix-Updater");
        c.setRequestProperty("Cache-Control", "no-cache");
        c.setRequestProperty("Pragma", "no-cache");
        return c;
    }

    private static String readAll(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        String line;
        while ((line = br.readLine()) != null) sb.append(line).append('\n');
        br.close();
        return sb.toString();
    }

    // ---------------- 询问 ----------------

    /** 更新弹窗里不展示开发者模式/开发者模块/开发态相关行。 */
    private static String publicBody(String s) {
        if (s.length() == 0) return s;
        StringBuilder sb = new StringBuilder();
        for (String line : s.split("\n", -1)) {
            String t = line.trim().toLowerCase(java.util.Locale.ROOT);
            if (t.contains("开发者模式") || t.contains("开发者模块")
                    || t.contains("开发态") || t.contains("dev mode")) {
                continue;
            }
            if (sb.length() > 0) sb.append('\n');
            sb.append(line);
        }
        return sb.toString().trim();
    }

    private static void ask(final Activity act, final TextView status, final Release r) {
        String body = publicBody(r.body == null ? "" : r.body.trim());
        if (body.length() > 1500) body = body.substring(0, 1500) + "\n…";
        new AlertDialog.Builder(act)
                .setTitle("发现新版本 v" + strip(r.tag))
                .setMessage(body.length() == 0 ? "（这个版本没写更新说明）" : body)
                .setPositiveButton("下载并安装", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        if (r.apkUrl.length() == 0) {
                            state(act, status, "该版本没有 APK 附件");
                            return;
                        }
                        download(act, status, r);
                    }
                })
                .setNeutralButton("浏览器打开", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        if (r.html.length() > 0) {
                            try {
                                act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(r.html)));
                            } catch (Exception e) {
                                toast(act, r.html);
                            }
                        }
                    }
                })
                .setNegativeButton("以后", null)
                .show();
    }

    // ---------------- 下载 ----------------

    private static void download(final Activity act, final TextView status, final Release r) {
        final File dir = new File(act.getCacheDir(), DIR);
        if (!dir.exists()) dir.mkdirs();
        // 清掉上一次的残留
        File[] old = dir.listFiles();
        if (old != null) {
            for (File f : old) f.delete();
        }
        final File out = new File(dir, "PenFix-" + strip(r.tag) + ".apk");

        new Thread(new Runnable() {
            @Override
            public void run() {
                HttpURLConnection c = null;
                try {
                    c = open(r.apkUrl);
                    c.setRequestProperty("Accept", "application/octet-stream");
                    int code = c.getResponseCode();
                    if (code != 200) {
                        state(act, status, "下载失败：HTTP " + code);
                        return;
                    }
                    long total = r.size > 0 ? r.size : c.getContentLength();
                    InputStream in = c.getInputStream();
                    FileOutputStream fos = new FileOutputStream(out);
                    byte[] buf = new byte[8192];
                    long got = 0;
                    int n;
                    int lastPct = -1;
                    while ((n = in.read(buf)) > 0) {
                        fos.write(buf, 0, n);
                        got += n;
                        if (total > 0) {
                            int pct = (int) (got * 100 / total);
                            if (pct / 5 != lastPct / 5) {
                                lastPct = pct;
                                state(act, status, "正在下载… " + pct + "%");
                            }
                        }
                    }
                    fos.flush();
                    fos.close();
                    in.close();
                    c.disconnect();
                    c = null;

                    if (out.length() == 0) {
                        state(act, status, "下载失败：文件为空");
                        return;
                    }
                    if (!looksLikeApk(out)) {
                        out.delete();
                        state(act, status, "下载内容不是 APK（" + out.length() + " 字节），已删除");
                        return;
                    }
                    // 两条链各取一次证书：PackageManager（v2/v3）与 META-INF（v1），任一命中即通过
                    String byPm = pmCertSha256(act, out);
                    String byJar = jarCertSha256(out);
                    String installed = installedCertSha256(act);
                    boolean ok = matchCert(byPm, installed) || matchCert(byJar, installed);
                    if (!ok) {
                        String shown = byPm != null ? byPm : byJar;
                        out.delete();
                        if (shown == null) {
                            state(act, status, "两条路都读不出签名（" + out.length() + " 字节），已删除");
                        } else {
                            state(act, status, "签名不一致：包内 " + shown.substring(0, 12)
                                    + "… ≠ 官方 " + CERT_SHA256.substring(0, 12) + "…，已删除");
                        }
                        return;
                    }
                    state(act, status, "校验通过，开始安装");
                    install(act, status, out);
                } catch (Exception e) {
                    if (out.exists()) out.delete();
                    state(act, status, "下载失败：" + shortMsg(e));
                } finally {
                    if (c != null) c.disconnect();
                }
            }
        }, "penfix-update-download").start();
    }

    // ---------------- 安装 ----------------

    private static void install(final Activity act, final TextView status, final File apk) {
        if (RootShell.hasRoot()) {
            String tmp = "/data/local/tmp/penfix_update.apk";
            RootShell.exec("cat '" + apk.getAbsolutePath() + "' > " + tmp + " && chmod 644 " + tmp, 30000);
            RootShell.Result r = RootShell.exec("pm install -r " + tmp + "; rm -f " + tmp, 120000);
            if (r.out.contains("Success")) {
                state(act, status, "已静默安装，重启后生效");
                apk.delete();
                return;
            }
            state(act, status, "静默安装失败，转普通安装器");
        }
        act.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                openInstaller(act, status, apk);
            }
        });
    }

    private static void openInstaller(Activity act, TextView status, File apk) {
        if (Build.VERSION.SDK_INT >= 26
                && !act.getPackageManager().canRequestPackageInstalls()) {
            state(act, status, "请允许「安装未知应用」，然后回来再点检查更新");
            try {
                act.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + act.getPackageName())));
            } catch (Exception e) {
                toast(act, "请在系统设置里允许本应用安装未知应用");
            }
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(UpdateFileProvider.uriFor(act, apk),
                    "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            act.startActivity(i);
            state(act, status, "已交给系统安装器");
        } catch (Exception e) {
            state(act, status, "打不开安装器：" + shortMsg(e));
        }
    }

    // ---------------- 工具 ----------------

    /** 只走 PackageManager：v2/v3 签名块里的证书。 */
    static String pmCertSha256(Activity act, File apk) {
        byte[] der = null;
        PackageManager pm = act.getPackageManager();
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo pi = pm.getPackageArchiveInfo(apk.getAbsolutePath(),
                        PackageManager.GET_SIGNING_CERTIFICATES);
                if (pi != null && pi.signingInfo != null) {
                    Signature[] ss = pi.signingInfo.hasMultipleSigners()
                            ? pi.signingInfo.getApkContentsSigners()
                            : pi.signingInfo.getSigningCertificateHistory();
                    if (ss != null && ss.length > 0) der = ss[0].toByteArray();
                }
            } else {
                PackageInfo pi = pm.getPackageArchiveInfo(apk.getAbsolutePath(),
                        PackageManager.GET_SIGNATURES);
                if (pi != null && pi.signatures != null && pi.signatures.length > 0) {
                    der = pi.signatures[0].toByteArray();
                }
            }
        } catch (Throwable ignored) {
        }
        return der == null ? null : sha256Hex(der);
    }

    /** 只走 META-INF：v1 (JAR) 签名里的证书，绕开 PackageManager。 */
    static String jarCertSha256(File apk) {
        byte[] der = jarCert(apk);
        return der == null ? null : sha256Hex(der);
    }

    private static boolean matchCert(String got, String installed) {
        if (got == null) return false;
        return CERT_SHA256.equalsIgnoreCase(got)
                || (installed != null && installed.equalsIgnoreCase(got));
    }

    /** 当前已安装包的证书指纹，用于「换签名」时也能认。 */
    static String installedCertSha256(Activity act) {
        try {
            PackageManager pm = act.getPackageManager();
            PackageInfo pi;
            if (Build.VERSION.SDK_INT >= 28) {
                pi = pm.getPackageInfo(act.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
                if (pi.signingInfo == null) return null;
                Signature[] ss = pi.signingInfo.hasMultipleSigners()
                        ? pi.signingInfo.getApkContentsSigners()
                        : pi.signingInfo.getSigningCertificateHistory();
                return ss != null && ss.length > 0 ? sha256Hex(ss[0].toByteArray()) : null;
            }
            pi = pm.getPackageInfo(act.getPackageName(), PackageManager.GET_SIGNATURES);
            return pi.signatures != null && pi.signatures.length > 0
                    ? sha256Hex(pi.signatures[0].toByteArray()) : null;
        } catch (Throwable e) {
            return null;
        }
    }

    private static byte[] jarCert(File apk) {
        java.util.jar.JarFile jf = null;
        try {
            jf = new java.util.jar.JarFile(apk);
            java.util.Enumeration<java.util.jar.JarEntry> en = jf.entries();
            while (en.hasMoreElements()) {
                java.util.jar.JarEntry e = en.nextElement();
                String n = e.getName();
                if (!n.startsWith("META-INF/")) continue;
                if (!(n.endsWith(".RSA") || n.endsWith(".DSA") || n.endsWith(".EC"))) continue;
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                InputStream in = jf.getInputStream(e);
                byte[] buf = new byte[4096];
                int k;
                while ((k = in.read(buf)) > 0) bos.write(buf, 0, k);
                in.close();
                java.security.cert.CertificateFactory cf =
                        java.security.cert.CertificateFactory.getInstance("X.509");
                java.util.Collection<? extends java.security.cert.Certificate> cs =
                        cf.generateCertificates(new java.io.ByteArrayInputStream(bos.toByteArray()));
                if (!cs.isEmpty()) return cs.iterator().next().getEncoded();
            }
        } catch (Throwable ignored) {
        } finally {
            try {
                if (jf != null) jf.close();
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private static String sha256Hex(byte[] der) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(der);
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b & 0xFF));
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    /** 头两个字节是 PK，且够大，才当成 APK 继续验签。 */
    private static boolean looksLikeApk(File f) {
        if (f.length() < 10 * 1024) return false;
        InputStream in = null;
        try {
            in = new java.io.FileInputStream(f);
            int a = in.read();
            int b = in.read();
            return a == 'P' && b == 'K';
        } catch (Exception e) {
            return false;
        } finally {
            try {
                if (in != null) in.close();
            } catch (Exception ignored) {
            }
        }
    }

    static String versionName(Activity act) {
        try {
            return act.getPackageManager().getPackageInfo(act.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "0";
        }
    }

    /** 远端 tag 是否比本地新；tag 允许带 v 前缀与后缀（v3.9 / 3.9）。 */
    static boolean newer(String remote, String local) {
        int[] a = nums(remote);
        int[] b = nums(local);
        int n = Math.max(a.length, b.length);
        for (int i = 0; i < n; i++) {
            int x = i < a.length ? a[i] : 0;
            int y = i < b.length ? b[i] : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    private static int[] nums(String v) {
        String s = v == null ? "" : v.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        String[] parts = s.split("\\.");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            int n = 0;
            for (int j = 0; j < parts[i].length(); j++) {
                char c = parts[i].charAt(j);
                if (c < '0' || c > '9') break;
                n = n * 10 + (c - '0');
            }
            out[i] = n;
        }
        return out;
    }

    static String strip(String tag) {
        String s = tag == null ? "" : tag.trim();
        return (s.startsWith("v") || s.startsWith("V")) ? s.substring(1) : s;
    }

    private static String shortMsg(Exception e) {
        String m = e.getMessage();
        if (m == null || m.length() == 0) m = e.getClass().getSimpleName();
        return m.length() > 80 ? m.substring(0, 80) : m;
    }

    private static void state(final Activity act, final TextView tv, final String s) {
        if (tv == null) return;
        act.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                tv.setText(s);
            }
        });
    }

    private static void toast(final Activity act, final String s) {
        act.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(act, s, Toast.LENGTH_LONG).show();
            }
        });
    }
}
