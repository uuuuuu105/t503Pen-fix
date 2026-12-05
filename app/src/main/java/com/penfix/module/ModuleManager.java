package com.penfix.module;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 模块仓库：安装 / 列表 / 加载 / 卸载。
 *
 * 模块格式：普通 zip(jar)，根目录下
 *   classes.dex   —— d8 产物
 *   module.json   —— {"id","name","version","entry"}
 *
 * 没有 XXXXX 签名/资源表：模块不打包资源，UI 全用代码建；
 * 完整性靠 index.json 里的 sha256（HTTPS 下发）。
 */
public final class ModuleManager {

    public static final String DIR = "modules";
    public static final String DEFAULT_REPO = "https://github.com/uuuuuu105/t503Pen-fix/raw/modules/";
    public static final String P_REPO = "module_repo";

    private ModuleManager() {
    }

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), DIR);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** 仓库地址：优先用设置页填的镜像前缀，再拼默认地址。 */
    public static String repo(Context c) {
        SharedPreferences sp = c.getSharedPreferences("penfix", Context.MODE_PRIVATE);
        String s = sp.getString(P_REPO, "");
        if (s != null && s.trim().length() > 0) {
            String v = s.trim();
            while (v.endsWith("/")) v = v.substring(0, v.length() - 1);
            return v;
        }
        // 没填专属仓库时，跟着更新器那个镜像前缀走，省得两处都填
        String mirror = sp.getString("update_base", "");
        if (mirror != null && mirror.trim().length() > 0) {
            String v = mirror.trim();
            while (v.endsWith("/")) v = v.substring(0, v.length() - 1);
            return v + DEFAULT_REPO;
        }
        return DEFAULT_REPO;
    }

    // ---------------- 已安装 ----------------

    public static List<ModuleInfo> installed(Context c) {
        SharedPreferences sp = c.getSharedPreferences("penfix", Context.MODE_PRIVATE);
        List<ModuleInfo> out = new ArrayList<ModuleInfo>();
        for (Map.Entry<String, ?> e : sp.getAll().entrySet()) {
            String k = e.getKey();
            if (!k.startsWith("mod.") || !k.endsWith(".file")) continue;
            String id = k.substring(4, k.length() - 5);
            ModuleInfo m = new ModuleInfo();
            m.id = id;
            m.file = String.valueOf(e.getValue());
            m.name = sp.getString("mod." + id + ".name", id);
            m.entry = sp.getString("mod." + id + ".entry", "");
            m.version = sp.getInt("mod." + id + ".version", 0);
            m.sha256 = sp.getString("mod." + id + ".sha256", "");
            m.jar = new File(dir(c), m.file);
            if (m.jar.exists()) out.add(m);
        }
        Collections.sort(out, new Comparator<ModuleInfo>() {
            @Override
            public int compare(ModuleInfo a, ModuleInfo b) {
                return a.label().compareToIgnoreCase(b.label());
            }
        });
        return out;
    }

    // ---------------- 安装 ----------------

    /** 本地文件安装；sha 非空则校验（加密包校验的是密文 sha）。返回是否替换了同 id 的旧版本。 */
    public static ModuleInfo install(Context c, File src, String expectSha) throws Exception {
        if (src == null || !src.exists() || src.length() == 0) throw new Exception("文件不存在或为空");
        String sha = sha256(src);
        if (expectSha != null && expectSha.length() > 0 && !expectSha.equalsIgnoreCase(sha)) {
            throw new Exception("sha256 不符：得到 " + sha.substring(0, 12) + "…");
        }
        File use = src;
        File temp = null;
        if (com.penfix.ModuleCrypto.isEncrypted(src)) {
            try {
                byte[] plain = com.penfix.ModuleCrypto.decrypt(moduleKey(c), readFile(src));
                temp = new File(c.getCacheDir(), "mod_dec_" + System.nanoTime() + ".jar");
                FileOutputStream fo = new FileOutputStream(temp);
                fo.write(plain);
                fo.close();
                use = temp;
            } catch (Exception e) {
                throw new Exception("模块解密失败：" + e.getMessage());
            }
        }
        try {
            return installPlain(c, use, sha);
        } finally {
            if (temp != null) temp.delete();
        }
    }

    private static ModuleInfo installPlain(Context c, File use, String sha) throws Exception {
        ModuleInfo m = readMeta(use);
        if (m.id.length() == 0 || m.entry.length() == 0) throw new Exception("module.json 缺 id/entry");
        if (!m.id.matches("[a-z0-9_-]{1,32}")) throw new Exception("模块 id 不合法：" + m.id);

        File dst = new File(dir(c), m.id + "-" + m.version + ".jar");
        if (dst.exists()) dst.delete();
        copy(use, dst);
        m.jar = dst;
        m.sha256 = sha;
        m.size = dst.length();
        m.file = dst.getName();

        SharedPreferences sp = c.getSharedPreferences("penfix", Context.MODE_PRIVATE);
        // 旧版本文件删掉，避免 codeCache 里越堆越多
        String old = sp.getString("mod." + m.id + ".file", "");
        if (old.length() > 0 && !old.equals(m.file)) {
            File of = new File(dir(c), old);
            if (of.exists()) of.delete();
        }
        wipeCacheDir(c, m.id);
        sp.edit()
                .putString("mod." + m.id + ".file", m.file)
                .putString("mod." + m.id + ".name", m.name)
                .putString("mod." + m.id + ".entry", m.entry)
                .putString("mod." + m.id + ".sha256", sha)
                .putInt("mod." + m.id + ".version", m.version)
                .apply();
        return m;
    }

    /** 模块密钥：本地 secret + APK 签名证书 SHA-256，换签名解不开。 */
    private static byte[] moduleKey(Context c) throws Exception {
        PackageManager pm = c.getPackageManager();
        Signature[] sigs = null;
        if (Build.VERSION.SDK_INT >= 28) {
            PackageInfo pi = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
            if (pi.signingInfo != null) sigs = pi.signingInfo.getApkContentsSigners();
        }
        if (sigs == null || sigs.length == 0) {
            PackageInfo pi = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNATURES);
            sigs = pi.signatures;
        }
        if (sigs == null || sigs.length == 0) throw new Exception("读不到签名证书");
        byte[] sigSha = MessageDigest.getInstance("SHA-256").digest(sigs[0].toByteArray());
        return com.penfix.ModuleCrypto.key(com.penfix.ModuleKey.secret(), sigSha);
    }

    /** codeCacheDir/mod_<id> 里的 oat 是上一版 dex 的，换版本/重装必须清。 */
    private static void wipeCacheDir(Context c, String id) {
        try {
            deleteTree(new File(c.getCodeCacheDir(), "mod_" + id));
        } catch (Throwable ignored) {
        }
    }

    private static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) deleteTree(k);
        }
        f.delete();
    }

    public static void uninstall(Context c, String id) {
        SharedPreferences sp = c.getSharedPreferences("penfix", Context.MODE_PRIVATE);
        String f = sp.getString("mod." + id + ".file", "");
        if (f.length() > 0) {
            File of = new File(dir(c), f);
            if (of.exists()) of.delete();
        }
        // dex 优化产物一起清掉，免得同版本重装时用回旧的 oat
        wipeCacheDir(c, id);
        sp.edit()
                .remove("mod." + id + ".file")
                .remove("mod." + id + ".name")
                .remove("mod." + id + ".entry")
                .remove("mod." + id + ".sha256")
                .remove("mod." + id + ".version")
                .apply();
    }

    private static ModuleInfo readMeta(File jar) throws Exception {
        ZipFile z = new ZipFile(jar);
        try {
            ZipEntry e = z.getEntry("module.json");
            if (e == null) throw new Exception("不是模块包：缺 module.json");
            InputStream in = z.getInputStream(e);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            JSONObject o = new JSONObject(new String(bos.toByteArray(), "UTF-8"));
            ModuleInfo m = new ModuleInfo();
            m.id = o.optString("id", "");
            m.name = o.optString("name", m.id);
            m.entry = o.optString("entry", "");
            m.version = o.optInt("version", 1);
            return m;
        } finally {
            z.close();
        }
    }

    // ---------------- 加载 ----------------

    /** 用 DexClassLoader 实例化入口类。jar 路径在私有目录，DEX 优化产物放在 codeCache。 */
    public static Module load(Context c, ModuleInfo m) throws Exception {
        Object o = instantiate(c, m);
        if (!(o instanceof Module)) throw new Exception(m.entry + " 没有实现 com.penfix.module.Module");
        return (Module) o;
    }

    /** 找第一个实现了 {@link OverlayModule} 的已装模块（悬浮窗用），没有就返回 null。 */
    public static OverlayModule loadOverlay(Context c) {
        for (ModuleInfo m : installed(c)) {
            if (!overlayEnabled(c, m.id)) continue;
            try {
                Object o = instantiate(c, m);
                if (o instanceof OverlayModule) return (OverlayModule) o;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    /** 悬浮窗展示开关：装了但不想显示时关掉，不用卸载。默认开。 */
    public static boolean overlayEnabled(Context c, String id) {
        return c.getSharedPreferences("penfix", Context.MODE_PRIVATE)
                .getBoolean("mod." + id + ".overlay_on", true);
    }

    public static void setOverlayEnabled(Context c, String id, boolean on) {
        c.getSharedPreferences("penfix", Context.MODE_PRIVATE).edit()
                .putBoolean("mod." + id + ".overlay_on", on).apply();
    }

    /** 能不能在模块页里直接打开（实现 {@link Module}）。 */
    public static boolean isPage(Context c, ModuleInfo m) {
        try {
            return instantiate(c, m) instanceof Module;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 独立悬浮窗模块的实例 + id。 */
    public static class WindowEntry {
        public String id;
        public WindowModule module;
    }

    /** 所有装了、且实现了 WindowModule 的模块（不管开关），宿主启动时逐个对开关。 */
    public static List<WindowEntry> windowEntries(Context c) {
        List<WindowEntry> out = new ArrayList<WindowEntry>();
        for (ModuleInfo m : installed(c)) {
            try {
                Object o = instantiate(c, m);
                if (o instanceof WindowModule) {
                    WindowEntry e = new WindowEntry();
                    e.id = m.id;
                    e.module = (WindowModule) o;
                    out.add(e);
                }
            } catch (Throwable ignored) {
            }
        }
        return out;
    }

    /** 模块页判断要不要露「独立窗」按钮。 */
    public static boolean isWindow(Context c, ModuleInfo m) {
        try {
            return instantiate(c, m) instanceof WindowModule;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean windowEnabled(Context c, String id) {
        return c.getSharedPreferences("penfix", Context.MODE_PRIVATE)
                .getBoolean("mod." + id + ".window_on", false);
    }

    public static void setWindowEnabled(Context c, String id, boolean on) {
        c.getSharedPreferences("penfix", Context.MODE_PRIVATE).edit()
                .putBoolean("mod." + id + ".window_on", on).apply();
    }

    /** 指定 id 的模块是不是 OverlayModule，用来给模块页打标签。 */
    public static boolean isOverlay(Context c, ModuleInfo m) {
        try {
            return instantiate(c, m) instanceof OverlayModule;
        } catch (Throwable t) {
            return false;
        }
    }

    private static Object instantiate(Context c, ModuleInfo m) throws Exception {
        if (m.jar == null || !m.jar.exists()) throw new Exception("jar 已丢失");
        File opt = new File(c.getCodeCacheDir(), "mod_" + m.id);
        if (!opt.exists()) opt.mkdirs();
        dalvik.system.DexClassLoader cl = new dalvik.system.DexClassLoader(
                m.jar.getAbsolutePath(), opt.getAbsolutePath(), null,
                Module.class.getClassLoader());
        Class<?> k = Class.forName(m.entry, true, cl);
        return k.newInstance();
    }

    // ---------------- 远端索引 ----------------

    public static List<ModuleInfo> fetchIndex(Context c, String repo) throws Exception {
        String base = repo == null || repo.length() == 0 ? repo(c) : repo;
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        String body = null;
        if (isGitHubRepo(base)) {
            // raw.githubusercontent 走 Fastly，index.json 同文件名会缓存 max-age=300，
            // 刚推的模块版本手机上要等最多 5 分钟。contents API 不经过那层缓存。
            try {
                body = httpText("https://api.github.com/repos/uuuuuu105/t503Pen-fix/contents/index.json?ref=modules",
                        "application/vnd.github.raw");
            } catch (Throwable ignored) {
            }
        }
        if (body == null) {
            String url = base + "/index.json?t=" + System.currentTimeMillis();
            body = httpText(url, null);
        }
        JSONObject root = new JSONObject(body);
        JSONArray arr = root.optJSONArray("modules");
        List<ModuleInfo> out = new ArrayList<ModuleInfo>();
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                ModuleInfo m = new ModuleInfo();
                m.id = o.optString("id", "");
                m.name = o.optString("name", m.id);
                m.entry = o.optString("entry", "");
                m.file = o.optString("file", "");
                m.version = o.optInt("version", 1);
                m.size = o.optLong("size", 0);
                m.sha256 = o.optString("sha256", "");
                m.url = base + "/" + m.file;
                JSONObject enc = o.optJSONObject("enc");
                if (enc != null) {
                    m.encFile = enc.optString("file", "");
                    m.encSize = enc.optLong("size", 0);
                    m.encSha256 = enc.optString("sha256", "");
                    m.encMinHost = enc.optString("min_host", "");
                    m.encUrl = base + "/" + m.encFile;
                }
                if (m.id.length() > 0 && m.file.length() > 0) out.add(m);
            }
        }
        return out;
    }

    private static boolean isGitHubRepo(String base) {
        return base.startsWith("https://github.com/uuuuuu105/t503Pen-fix/raw/modules")
                || base.startsWith("https://raw.githubusercontent.com/uuuuuu105/t503Pen-fix/modules")
                || base.startsWith("http://raw.githubusercontent.com/uuuuuu105/t503Pen-fix/modules");
    }

    private static String httpText(String url, String accept) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(15000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", "PenFix-Module");
        conn.setRequestProperty("Cache-Control", "no-cache, no-store");
        conn.setRequestProperty("Pragma", "no-cache");
        if (accept != null) conn.setRequestProperty("Accept", accept);
        int code = conn.getResponseCode();
        if (code != 200) {
            conn.disconnect();
            throw new Exception("HTTP " + code);
        }
        String body = readAll(conn.getInputStream(), 512 * 1024);
        conn.disconnect();
        if (body == null || body.trim().length() == 0) throw new Exception("空响应");
        if (body.trim().startsWith("{\"message\"")) throw new Exception("API 限流");
        return body;
    }

    /** 下载并安装；进度回调在子线程。 */
    public static ModuleInfo download(Context c, ModuleInfo m, Progress p) throws Exception {
        // 宿主够新且仓库给了加密包，就拉加密版（老宿主仍然走明文 file，不会断）
        if (m.encFile != null && m.encFile.length() > 0 && atLeast(appVersion(c), m.encMinHost)) {
            m.file = m.encFile;
            m.url = m.encUrl;
            m.size = m.encSize;
            m.sha256 = m.encSha256;
        }
        File tmp = new File(c.getCacheDir(), "mod_" + m.id + ".part");
        // raw.githubusercontent 对同名 jar 有缓存，版本号不变内容变了会拿到旧包 → sha256 不符
        String dl = m.url + (m.url.indexOf('?') >= 0 ? "&" : "?")
                + "t=" + System.currentTimeMillis();
        HttpURLConnection conn = (HttpURLConnection) new URL(dl).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", "PenFix-Module");
        int code = conn.getResponseCode();
        if (code != 200) {
            conn.disconnect();
            throw new Exception("下载 HTTP " + code);
        }
        long total = m.size > 0 ? m.size : conn.getContentLength();
        InputStream in = new BufferedInputStream(conn.getInputStream());
        FileOutputStream out = new FileOutputStream(tmp);
        byte[] buf = new byte[8192];
        long got = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            got += n;
            if (p != null && total > 0) p.onProgress((int) (got * 100 / total));
        }
        out.close();
        in.close();
        conn.disconnect();
        try {
            return install(c, tmp, m.sha256);
        } finally {
            tmp.delete();
        }
    }

    public interface Progress {
        void onProgress(int pct);
    }

    // ---------------- 工具 ----------------

    private static String appVersion(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionName == null ? "" : pi.versionName;
        } catch (Throwable t) {
            return "";
        }
    }

    /** "3.16.10" >= "3.16.9"，逐段数字比较；min 为空视为不满足。 */
    private static boolean atLeast(String v, String min) {
        if (v == null || min == null || min.length() == 0) return false;
        String[] a = v.split("\\.");
        String[] b = min.split("\\.");
        int n = Math.max(a.length, b.length);
        for (int i = 0; i < n; i++) {
            int x = i < a.length ? parseIntSafe(a[i]) : 0;
            int y = i < b.length ? parseIntSafe(b[i]) : 0;
            if (x != y) return x > y;
        }
        return true;
    }

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s.replaceAll("[^0-9].*$", ""));
        } catch (Throwable t) {
            return 0;
        }
    }

    private static byte[] readFile(File f) throws IOException {
        InputStream in = new FileInputStream(f);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return bos.toByteArray();
    }

    public static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        InputStream in = new java.io.FileInputStream(f);
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        in.close();
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format("%02x", b & 0xFF));
        return sb.toString();
    }

    private static void copy(File src, File dst) throws IOException {
        InputStream in = new java.io.FileInputStream(src);
        FileOutputStream out = new FileOutputStream(dst);
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        out.close();
        in.close();
    }

    private static String readAll(InputStream in, int max) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
            if (bos.size() >= max) break;
        }
        in.close();
        return new String(bos.toByteArray(), "UTF-8");
    }
}
