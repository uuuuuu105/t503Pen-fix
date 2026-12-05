package com.penfix;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 网易云：歌单 + 取流。
 *
 * 只用一条 cookie（MUSIC_U 那段，用户自己从浏览器或抓包里拿的）：
 *   GET /api/v6/playlist/detail?id=<id>&n=1000        歌单元数据，公开歌单不需要登录
 *   GET /api/song/enhance/player/url/v1?ids=[id]&level=standard|exhigh&encodeType=mp3
 *     不带 cookie 也能拿到免费曲目的 128k 直链；VIP/版权曲目必须带 cookie，
 *     拿不到时 url 为 null（不会给你 403 那种明显信号）。
 *
 * 接口是私有的，随版本会变；频率高了会限流，所以调用方必须缓存。
 */
public final class NetEase {

    private static final String UA =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/120.0 Mobile Safari/537.36";
    public static final String P_COOKIE = "ne_cookie";

    private NetEase() {
    }

    public static String cookie(Context c) {
        return Secret.get(c, P_COOKIE);
    }

    public static void setCookie(Context c, String v) {
        Secret.put(c, P_COOKIE, v == null ? "" : v.trim());
    }

    public static class Song {
        public long id;
        public String name = "";
        public String artist = "";
        public String album = "";
        public String cover = "";
        public long durMs;

        public String label() {
            return artist.length() == 0 ? name : name + " - " + artist;
        }
    }

    public static class Playlist {
        public long id;
        public String name = "";
        public String cover = "";
        public int total;
        public final List<Song> songs = new ArrayList<Song>();
    }

    /** 从分享文案/链接里抠 id：支持带 id= 的链接、/playlist/123、纯数字。 */
    public static long idOf(String s) {
        if (s == null) return 0;
        String t = s.trim();
        if (t.matches("\\d{3,20}")) return Long.parseLong(t);
        Matcher m = Pattern.compile("[?&#]id=(\\d{3,20})").matcher(t);
        if (m.find()) return Long.parseLong(m.group(1));
        m = Pattern.compile("/playlist/(\\d{3,20})").matcher(t);
        if (m.find()) return Long.parseLong(m.group(1));
        m = Pattern.compile("(\\d{5,20})").matcher(t);
        if (m.find()) return Long.parseLong(m.group(1));
        return 0;
    }

    public static Playlist playlist(Context c, String linkOrId) throws Exception {
        long id = idOf(linkOrId);
        if (id <= 0) throw new Exception("链接里没找到歌单 id");
        String body = get("https://music.163.com/api/v6/playlist/detail?id=" + id + "&n=1000",
                cookie(c));
        JSONObject root = new JSONObject(body);
        JSONObject p = root.optJSONObject("playlist");
        if (p == null) throw new Exception("歌单不存在，或需要登录才能看");
        Playlist out = new Playlist();
        out.id = id;
        out.name = p.optString("name", "歌单 " + id);
        out.cover = p.optString("coverImgUrl", "");
        out.total = p.optInt("trackCount", 0);

        // v6 detail 的 tracks 现在只给前 10 首（匿名），真清单在 trackIds 里。
        // 用 api/song/detail 按 id 批量补全，200 个一批，URL 长度安全。
        JSONArray trackIds = p.optJSONArray("trackIds");
        if (trackIds != null && trackIds.length() > 0) {
            if (out.total <= 0) out.total = trackIds.length();
            // 200 个 id 的 URL 能到 4KB，部分节点直接 414/截断，表现就是"只回来几首"。
            // 50 个一批，失败就地拆成 20 个再试一次。
            java.util.Set<Long> seen = new java.util.HashSet<Long>();
            for (int off = 0; off < trackIds.length(); off += 50) {
                int end = Math.min(off + 50, trackIds.length());
                fetchBatch(c, trackIds, off, end, out, seen);
            }
        }

        if (out.songs.isEmpty()) {
            JSONArray tracks = p.optJSONArray("tracks");
            if (tracks != null) {
                for (int i = 0; i < tracks.length(); i++) {
                    Song s = parseNew(tracks.optJSONObject(i));
                    if (s != null) out.songs.add(s);
                }
            }
        }
        if (out.total < out.songs.size()) out.total = out.songs.size();
        return out;
    }

    /** 拉一批 song/detail；失败时把这一批拆成 20 个一组再试。 */
    private static void fetchBatch(Context c, JSONArray trackIds, int from, int to,
                                   Playlist out, java.util.Set<Long> seen) {
        StringBuilder sb = new StringBuilder("[");
        int n = 0;
        for (int i = from; i < to; i++) {
            JSONObject o = trackIds.optJSONObject(i);
            long sid = o == null ? 0 : o.optLong("id", 0);
            if (sid <= 0 || seen.contains(sid)) continue;
            if (n > 0) sb.append(',');
            sb.append(sid);
            n++;
        }
        sb.append(']');
        if (n == 0) return;
        try {
            String b = get("https://music.163.com/api/song/detail?ids=%5B"
                    + sb.substring(1, sb.length() - 1) + "%5D", cookie(c));
            JSONArray songs = new JSONObject(b).optJSONArray("songs");
            if (songs == null) throw new Exception("no songs");
            for (int i = 0; i < songs.length(); i++) {
                Song s = parseOld(songs.optJSONObject(i));
                if (s != null && s.id > 0 && seen.add(s.id)) out.songs.add(s);
            }
        } catch (Throwable t) {
            if (n > 20) {
                int mid = from + (to - from) / 2;
                fetchBatch(c, trackIds, from, mid, out, seen);
                fetchBatch(c, trackIds, mid, to, out, seen);
            }
            // 20 个也失败就真跳过，最后还有 tracks 兜底
        }
    }

    /** 曲库只存了 id 时，用 song/detail 把封面补回来。 */
    public static String coverOf(Context c, long id) {
        try {
            String b = get("https://music.163.com/api/song/detail?ids=%5B" + id + "%5D", cookie(c));
            JSONArray songs = new JSONObject(b).optJSONArray("songs");
            if (songs == null || songs.length() == 0) return "";
            JSONObject o = songs.optJSONObject(0);
            if (o == null) return "";
            JSONObject al = o.optJSONObject("al");
            if (al != null) return al.optString("picUrl", "");
            JSONObject album = o.optJSONObject("album");
            return album == null ? "" : album.optString("picUrl", "");
        } catch (Throwable t) {
            return "";
        }
    }

    /** 新版 schema（v6 detail / track/all）：ar / al.picUrl / dt。 */
    private static Song parseNew(JSONObject t) {
        if (t == null) return null;
        Song s = new Song();
        s.id = t.optLong("id", 0);
        s.name = t.optString("name", "?");
        s.durMs = t.optLong("dt", 0);
        JSONArray ar = t.optJSONArray("ar");
        StringBuilder sb = new StringBuilder();
        if (ar != null) {
            for (int k = 0; k < ar.length(); k++) {
                JSONObject a = ar.optJSONObject(k);
                if (a == null) continue;
                if (sb.length() > 0) sb.append('/');
                sb.append(a.optString("name", ""));
            }
        }
        s.artist = sb.toString();
        JSONObject al = t.optJSONObject("al");
        if (al != null) {
            s.album = al.optString("name", "");
            s.cover = al.optString("picUrl", "");
        }
        return s.id > 0 ? s : null;
    }

    /** 旧版 schema（api/song/detail）：artists / album.picUrl / duration。 */
    private static Song parseOld(JSONObject t) {
        if (t == null) return null;
        Song s = new Song();
        s.id = t.optLong("id", 0);
        s.name = t.optString("name", "?");
        s.durMs = t.optLong("duration", 0);
        JSONArray ar = t.optJSONArray("artists");
        StringBuilder sb = new StringBuilder();
        if (ar != null) {
            for (int k = 0; k < ar.length(); k++) {
                JSONObject a = ar.optJSONObject(k);
                if (a == null) continue;
                if (sb.length() > 0) sb.append('/');
                sb.append(a.optString("name", ""));
            }
        }
        s.artist = sb.toString();
        JSONObject al = t.optJSONObject("album");
        if (al != null) {
            s.album = al.optString("name", "");
            s.cover = al.optString("picUrl", "");
        }
        return s.id > 0 ? s : null;
    }

    /** 拉封面。图不大（几十 KB），直接读字节再按 maxPx 降采样，别整张原图进内存。 */
    public static Bitmap bitmap(String url, int maxPx) {
        if (url == null || url.length() == 0) return null;
        try {
            byte[] data = bytes(url);
            if (data == null || data.length == 0) return null;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            int sample = 1;
            int big = Math.max(o.outWidth, o.outHeight);
            while (maxPx > 0 && big / sample > maxPx * 2) sample *= 2;
            BitmapFactory.Options d = new BitmapFactory.Options();
            d.inSampleSize = sample;
            d.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeByteArray(data, 0, data.length, d);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 取一条可播的直链；拿不到返回 null。先试 exhigh，失败退 standard。 */
    public static String songUrl(Context c, long songId) {
        String ck = cookie(c);
        String[] levels = ck.length() == 0
                ? new String[]{"standard"}
                : new String[]{"exhigh", "standard"};
        for (String lv : levels) {
            try {
                String body = get("https://music.163.com/api/song/enhance/player/url/v1"
                        + "?ids=%5B" + songId + "%5D&level=" + lv + "&encodeType=mp3", ck);
                JSONObject root = new JSONObject(body);
                JSONArray d = root.optJSONArray("data");
                if (d == null || d.length() == 0) continue;
                JSONObject o = d.optJSONObject(0);
                if (o == null || o.isNull("url")) continue;
                String u = o.optString("url", "");
                // 接口给的是 http://，targetSdk 28+ 默认禁明文，CDN 支持 https，直接换掉
                if (u.startsWith("http://")) u = "https://" + u.substring(7);
                if (u.startsWith("http")) return u;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    // ---------------- HTTP ----------------

    private static String get(String url, String cookie) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(15000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", UA);
        conn.setRequestProperty("Referer", "https://music.163.com/");
        conn.setRequestProperty("Accept-Encoding", "identity");
        if (cookie != null && cookie.length() > 0) conn.setRequestProperty("Cookie", cookie);
        int code = conn.getResponseCode();
        InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        String body = read(in);
        conn.disconnect();
        if (code != 200) throw new Exception("网易 HTTP " + code);
        if (body == null || body.length() == 0) throw new Exception("网易返回空");
        return body;
    }

    private static byte[] bytes(String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(15000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", UA);
        conn.setRequestProperty("Referer", "https://music.163.com/");
        if (conn.getResponseCode() != 200) return null;
        InputStream in = conn.getInputStream();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        conn.disconnect();
        return bos.toByteArray();
    }

    private static String read(InputStream in) {
        if (in == null) return "";
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Throwable t) {
            return "";
        }
    }
}
