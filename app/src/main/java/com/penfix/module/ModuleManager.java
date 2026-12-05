package com.penfix.module;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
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
    /** 备用源：直接打 raw，别走 github.com 的 302。 */
    public static final String DEFAULT_REPO = "https://raw.githubusercontent.com/uuuuuu105/t503Pen-fix/modules/";
    private static final String OLD_REPO = "https://github.com/uuuuuu105/t503Pen-fix/raw/modules/";
    /** 内置豆包镜像：index.json 里每个模块带绝对 url，不依赖同目录。 */
    public static final String MIRROR_INDEX = "https://aka.doubaocdn.com/s/2XwXIFATUx";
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
            if (v.equals(OLD_REPO.substring(0, OLD_REPO.length() - 1))) return DEFAULT_REPO;
            if (v.equals("https://raw.githubusercontent.com/uuuuuu105/t503Pen-fix/modules"))
                return MIRROR_INDEX;
            return v;
        }
        // 没填专属仓库时，跟着更新器那个镜像前缀走，省得两处都填
        String mirror = sp.getString("update_base", "");
        if (mirror != null && mirror.trim().length() > 0) {
            String v = mirror.trim();
            while (v.endsWith("/")) v = v.substring(0, v.length() - 1);
            // 以前这里少了分隔斜杠，https://前缀 + https://地址 直接拼成非法 URL
            if (!v.startsWith("http")) return MIRROR_INDEX;
            return v + "/" + DEFAULT_REPO;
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

    /** 本地文件安装；sha 非空则校验。返回是否替换了同 id 的旧版本。 */
    public static ModuleInfo install(Context c, File src, String expectSha) throws Exception {
        if (src == null || !src.exists() || src.length() == 0) throw new Exception("文件不存在或为空");
        String sha = sha256(src);
        if (expectSha != null && expectSha.length() > 0 && !expectSha.equalsIgnoreCase(sha)) {
            throw new Exception("sha256 不符：得到 " + sha.substring(0, 12) + "…");
        }
        ModuleInfo m = readMeta(src);
        if (m.id.length() == 0 || m.entry.length() == 0) throw new Exception("module.json 缺 id/entry");
        if (!m.id.matches("[a-z0-9_-]{1,32}")) throw new Exception("模块 id 不合法：" + m.id);

        File dst = new File(dir(c), m.id + "-" + m.version + ".jar");
        if (dst.exists()) dst.delete();
        copy(src, dst);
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
        try {
            return fetchOne(c, base);
        } catch (Exception e) {
            // 豆包镜像挂了就回 GitHub raw，别让更新链断在一处
            if (base.equals(MIRROR_INDEX)) {
                try {
                    return fetchOne(c, DEFAULT_REPO);
                } catch (Exception e2) {
                    throw new Exception("镜像[" + host(base) + "]：" + msg(e)
                            + " / GitHub[" + host(DEFAULT_REPO) + "]：" + msg(e2));
                }
            }
            throw e;
        }
    }

    private static String host(String url) {
        try {
            return new java.net.URL(url).getHost();
        } catch (Throwable t) {
            return url != null && url.length() > 30 ? url.substring(0, 30) : String.valueOf(url);
        }
    }

    private static String msg(Exception e) {
        String s = e.getMessage();
        return s == null || s.length() == 0 ? e.getClass().getSimpleName() : s;
    }

    private static List<ModuleInfo> fetchOne(Context c, String base) throws Exception {
        // 豆包镜像是 aka 的短链，末尾没有 .json；只按后缀判断会拼成
        // .../2XwXIFATUx/index.json 这种不存在的路径，然后一路走到 GitHub 被 reset。
        boolean isIndexUrl = base.endsWith(".json") || base.equals(MIRROR_INDEX);
        String url = isIndexUrl
                ? base + (base.indexOf('?') >= 0 ? "&" : "?") + "t=" + System.currentTimeMillis()
                : base + "/index.json?t=" + System.currentTimeMillis();
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        com.penfix.AliTls.tune(conn);
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(15000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", "PenFix-Module");
        conn.setRequestProperty("Cache-Control", "no-cache");
        int code = conn.getResponseCode();
        if (code != 200) {
            conn.disconnect();
            throw new Exception("仓库 HTTP " + code);
        }
        String body = readAll(conn.getInputStream(), 512 * 1024);
        conn.disconnect();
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
                m.url = o.optString("url", "");
                if (m.url.length() == 0) {
                    String dir = isIndexUrl ? base.substring(0, base.lastIndexOf('/')) : base;
                    m.url = dir + "/" + m.file;
                }
                if (m.id.length() > 0 && m.file.length() > 0) out.add(m);
            }
        }
        return out;
    }

    /** 下载并安装；进度回调在子线程。 */
    public static ModuleInfo download(Context c, ModuleInfo m, Progress p) throws Exception {
        try {
            return downloadFrom(c, m, m.url, p);
        } catch (Exception e) {
            // 豆包镜像的 jar 拉不动就回 GitHub 同名文件，索引里的 sha256 照样校验
            if (m.file == null || m.file.length() == 0) throw e;
            String alt = DEFAULT_REPO + "/" + m.file;
            if (alt.equals(m.url)) throw e;
            return downloadFrom(c, m, alt, p);
        }
    }

    private static ModuleInfo downloadFrom(Context c, ModuleInfo m, String src, Progress p)
            throws Exception {
        File tmp = new File(c.getCacheDir(), "mod_" + m.id + ".part");
        // raw.githubusercontent 对同名 jar 有缓存，版本号不变内容变了会拿到旧包 → sha256 不符
        String dl = src + (src.indexOf('?') >= 0 ? "&" : "?")
                + "t=" + System.currentTimeMillis();
        HttpURLConnection conn = (HttpURLConnection) new URL(dl).openConnection();
        com.penfix.AliTls.tune(conn);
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
