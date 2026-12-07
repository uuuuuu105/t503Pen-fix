package com.penfix;

import android.content.Context;
import android.content.res.AssetManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** 历史 APK 全部在 assets/history，读取索引、复制到 cache 后交给容器。 */
final class HistoryStore {

    private HistoryStore() {
    }

    static List<HistoryVersion> load(Context c) {
        List<HistoryVersion> out = new ArrayList<HistoryVersion>();
        try {
            AssetManager am = c.getAssets();
            InputStream in = am.open("history/index.json");
            byte[] buf = new byte[8192];
            StringBuilder sb = new StringBuilder();
            int n;
            while ((n = in.read(buf)) > 0) sb.append(new String(buf, 0, n, "UTF-8"));
            in.close();
            JSONArray arr = new JSONArray(sb.toString());
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String file = o.optString("file", "");
                if (file.length() == 0 || file.contains("/") || file.contains("..")) continue;
                out.add(new HistoryVersion(file,
                        o.optString("version", versionFromFile(file)),
                        o.optInt("code", 0),
                        o.optLong("size", 0),
                        o.optString("sha256", ""),
                        o.optString("package", "com.penfix")));
            }
        } catch (Throwable ignored) {
        }
        if (out.isEmpty()) {
            try {
                String[] files = c.getAssets().list("history");
                if (files != null) {
                    for (String f : files) {
                        if (f == null || !f.toLowerCase().endsWith(".apk")) continue;
                        out.add(new HistoryVersion(f, versionFromFile(f), 0, 0, "", "com.penfix"));
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        Collections.sort(out, new Comparator<HistoryVersion>() {
            @Override
            public int compare(HistoryVersion a, HistoryVersion b) {
                // 历史版本必须按 versionCode 倒序：3.17.x 是废弃实验线，
                // versionName 更高但 versionCode 只有 49~53，不能排到 3.16.62 前面。
                if (a.code != b.code) return a.code > b.code ? -1 : 1;
                return compareVersion(b.version, a.version);
            }
        });
        return out;
    }

    static String versionFromFile(String file) {
        String s = file;
        if (s.startsWith("PenFix-v")) s = s.substring("PenFix-v".length());
        if (s.toLowerCase().endsWith(".apk")) s = s.substring(0, s.length() - 4);
        return s;
    }

    /** 版本号按数字段比较，避免 3.9 排在 3.16 后面。 */
    static int compareVersion(String a, String b) {
        String[] x = a.split("[^0-9]+");
        String[] y = b.split("[^0-9]+");
        int n = Math.max(x.length, y.length);
        for (int i = 0; i < n; i++) {
            int xi = i < x.length && x[i].length() > 0 ? parseInt(x[i]) : 0;
            int yi = i < y.length && y[i].length() > 0 ? parseInt(y[i]) : 0;
            if (xi != yi) return xi < yi ? -1 : 1;
        }
        return a.compareToIgnoreCase(b);
    }

    private static int parseInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (Throwable e) {
            return 0;
        }
    }

    /** 复制到 cache/history；同名文件大小和 sha256 对得上就复用。 */
    static File copyToCache(Context c, HistoryVersion v) throws Exception {
        if (v.file.contains("/") || v.file.contains("..")) throw new IllegalArgumentException("bad file");
        File dir = new File(c.getCacheDir(), "history");
        if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("无法创建历史版本目录");
        File out = new File(dir, v.file);
        if (out.isFile() && (v.size <= 0 || out.length() == v.size)) {
            if (v.sha256.length() == 0 || v.sha256.equals(sha256(out))) return out;
        }
        File tmp = new File(dir, v.file + ".part");
        InputStream in = c.getAssets().open(v.assetPath());
        FileOutputStream os = new FileOutputStream(tmp);
        try {
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            os.flush();
        } finally {
            try { os.close(); } catch (Throwable ignored) {}
            try { in.close(); } catch (Throwable ignored) {}
        }
        if (!tmp.renameTo(out)) {
            // 某些文件系统 rename 覆盖失败，先删再重命名。
            out.delete();
            if (!tmp.renameTo(out)) throw new IllegalStateException("无法写入 " + v.file);
        }
        if (v.sha256.length() > 0 && !v.sha256.equals(sha256(out))) {
            out.delete();
            throw new IllegalStateException(v.file + " 校验失败");
        }
        return out;
    }

    static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        InputStream in = new java.io.FileInputStream(f);
        try {
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        } finally {
            try { in.close(); } catch (Throwable ignored) {}
        }
        byte[] d = md.digest();
        StringBuilder sb = new StringBuilder(d.length * 2);
        for (byte b : d) sb.append(String.format(java.util.Locale.US, "%02x", b & 0xff));
        return sb.toString();
    }
}
