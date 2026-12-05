package com.penfix.modules.netlogin;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 网易云官方登录接口的最小实现。
 *
 * 对应 netease_cookie.py：
 *   - 扫码：/api/login/qrcode/unikey → /api/login/qrcode/client/login 轮询 800/801/802/803
 *   - 手机号：weapi /weapi/login/cellphone（密码 MD5 或短信 captcha）
 *   - 校验：/api/nuser/account/get
 *   - 导出：cookie.txt / cookie.json / cookie.env
 * 以及 demo_play.py 的 song/detail + enhance/player/url + song/lyric。
 *
 * 只跟 music.163.com 通信，不读本机数据库、不上传 Cookie。
 * Cookie 的持久化交给宿主 NetEase.setCookie（AES/GCM），本类只在内存里持有。
 */
final class NeteaseApi {

    static final String BASE = "https://music.163.com";
    private static final String UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";

    static final int QR_EXPIRED = 800;
    static final int QR_WAITING = 801;
    static final int QR_SCANNED = 802;
    static final int QR_OK = 803;

    private final Map<String, String> jar = new LinkedHashMap<String, String>();

    static class NeteaseException extends Exception {
        NeteaseException(String msg) {
            super(msg);
        }
    }

    static class Account {
        String nickname = "";
        String userId = "";
        String vip = "普通用户";
        String avatar = "";
        int level;
        int vipType;
    }

    static class Qr {
        String key = "";
        String url = "";
    }

    static class LoginResult {
        boolean ok;
        String message = "";
    }

    static class Demo {
        long id;
        String name = "";
        String artist = "";
        int br;
        String type = "";
        String url = "";
        String error = "";
        final List<String> lyrics = new ArrayList<String>();
    }

    // ---------------- Cookie ----------------

    void clear() {
        jar.clear();
    }

    void loadCookie(String text) {
        jar.clear();
        mergeCookie(text);
    }

    /** 合并一段 "a=1; b=2"；已存在的键覆盖。 */
    void mergeCookie(String text) {
        if (text == null) return;
        String t = text.trim();
        if (t.toLowerCase().startsWith("cookie:")) t = t.substring(7).trim();
        for (String part : t.split(";")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            String k = part.substring(0, eq).trim();
            String v = part.substring(eq + 1).trim();
            if (k.length() > 0) jar.put(k, v);
        }
    }

    boolean hasCookie() {
        return jar.containsKey("MUSIC_U") && jar.get("MUSIC_U").length() > 0;
    }

    /** 带设备参数的 Cookie 串；MUSIC_U / __csrf 排前面，兼容第三方播放器。 */
    String cookie() {
        Map<String, String> d = new LinkedHashMap<String, String>(jar);
        // 即使没登录也带设备参数：免费档取流接口认这两项，缺了会直接 -110。
        if (!d.containsKey("os")) d.put("os", "pc");
        if (!d.containsKey("appver")) d.put("appver", "8.9.70");
        String[] order = {"MUSIC_U", "MUSIC_A", "__csrf", "NMTID",
                "_ntes_nuid", "_ntes_nnid", "os", "appver"};
        StringBuilder sb = new StringBuilder();
        for (String k : order) {
            if (!d.containsKey(k)) continue;
            if (sb.length() > 0) sb.append("; ");
            sb.append(k).append('=').append(d.get(k));
        }
        for (Map.Entry<String, String> e : d.entrySet()) {
            if (contains(order, e.getKey())) continue;
            if (sb.length() > 0) sb.append("; ");
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    private static boolean contains(String[] arr, String v) {
        for (String s : arr) if (s.equals(v)) return true;
        return false;
    }

    private void captureCookies(HttpURLConnection conn) {
        try {
            for (Map.Entry<String, List<String>> e : conn.getHeaderFields().entrySet()) {
                if (e.getKey() == null || !"Set-Cookie".equalsIgnoreCase(e.getKey())) continue;
                for (String raw : e.getValue()) {
                    if (raw == null) continue;
                    String first = raw.split(";", 2)[0];
                    int eq = first.indexOf('=');
                    if (eq <= 0) continue;
                    String k = first.substring(0, eq).trim();
                    String v = first.substring(eq + 1).trim();
                    boolean dead = raw.toLowerCase().contains("max-age=0")
                            || raw.contains("1970");
                    if (dead || v.length() == 0) jar.remove(k);
                    else jar.put(k, v);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    // ---------------- 扫码 ----------------

    Qr qrCreate() throws Exception {
        JSONObject j = json(http(BASE + "/api/login/qrcode/unikey?type=1", null));
        if (j.optInt("code") != 200 || j.optString("unikey", "").length() == 0) {
            throw new NeteaseException("获取二维码失败：" + brief(j));
        }
        Qr q = new Qr();
        q.key = j.optString("unikey");
        q.url = BASE + "/login?codekey=" + q.key;
        return q;
    }

    /** 返回 800/801/802/803；803 时顺带把响应里的 cookie 收进 jar。 */
    int qrPoll(String key) throws Exception {
        JSONObject j = json(http(BASE + "/api/login/qrcode/client/login?type=1&key="
                + URLEncoder.encode(key, "UTF-8"), null));
        int code = j.optInt("code");
        if (code == QR_OK) {
            String inline = j.optString("cookie", "");
            if (inline.length() > 0) mergeCookie(inline);
        }
        return code;
    }

    // ---------------- 手机号 / 短信 ----------------

    void smsSend(String phone) throws Exception {
        JSONObject p = new JSONObject();
        p.put("cellphone", phone);
        p.put("ctcode", "86");
        p.put("countrycode", "86");
        JSONObject j = postWeapi("/weapi/sms/captcha/sent", p);
        int code = j.optInt("code");
        if (code != 200) {
            throw new NeteaseException(msgOf(j, code));
        }
    }

    LoginResult phoneLogin(String phone, String password, String captcha) throws Exception {
        JSONObject p = new JSONObject();
        p.put("phone", phone);
        p.put("countrycode", "86");
        p.put("rememberLogin", "true");
        if (captcha != null && captcha.length() > 0) {
            p.put("captcha", captcha);
        } else if (password != null && password.length() > 0) {
            p.put("password", md5(password));
        } else {
            LoginResult r = new LoginResult();
            r.message = "需要密码或验证码";
            return r;
        }

        LoginResult out = new LoginResult();
        JSONObject j = postWeapi("/weapi/login/cellphone", p);
        int code = j.optInt("code");
        if (code == 200) {
            out.ok = true;
            out.message = "登录成功";
            return out;
        }
        if (code == 501) out.message = "账号不存在";
        else if (code == 502) out.message = "账号或密码错误";
        else if (code == 503) out.message = "需要行为验证，请改用扫码登录";
        else out.message = msgOf(j, code);
        return out;
    }

    private JSONObject postWeapi(String path, JSONObject payload) throws Exception {
        String[] enc = Weapi.encrypt(payload.toString());
        String body = "params=" + URLEncoder.encode(enc[0], "UTF-8")
                + "&encSecKey=" + URLEncoder.encode(enc[1], "UTF-8");
        return json(http(BASE + path + "?csrf_token=", body));
    }

    private static String msgOf(JSONObject j, int code) {
        String m = j.optString("message", "");
        if (m.length() == 0) m = j.optString("msg", "");
        return m.length() == 0 ? "登录失败(code=" + code + ")" : m;
    }

    static String md5(String s) throws Exception {
        MessageDigest md = MessageDigest.getInstance("MD5");
        byte[] d = md.digest(s.getBytes("UTF-8"));
        StringBuilder sb = new StringBuilder();
        for (byte b : d) sb.append(String.format("%02x", b & 0xFF));
        return sb.toString();
    }

    // ---------------- 账号 ----------------

    /** 未登录 / Cookie 失效返回 null。 */
    Account account() throws Exception {
        JSONObject root = json(http(BASE + "/api/nuser/account/get", null));
        JSONObject acc = root.optJSONObject("account");
        JSONObject pro = root.optJSONObject("profile");
        if (acc == null && pro == null) return null;
        Account a = new Account();
        if (acc != null) {
            a.userId = String.valueOf(acc.optLong("id", 0));
            a.nickname = acc.optString("userName", "");
            a.vipType = acc.optInt("vipType", 0);
        }
        if (pro != null) {
            if (pro.optString("nickname", "").length() > 0) a.nickname = pro.optString("nickname");
            if (pro.optLong("userId", 0) > 0) a.userId = String.valueOf(pro.optLong("userId"));
            a.avatar = pro.optString("avatarUrl", "");
            a.level = pro.optInt("level", 0);
            if (a.vipType == 0) a.vipType = pro.optInt("vipType", 0);
        }
        if (a.nickname.length() == 0) a.nickname = "(未命名)";
        a.vip = (a.vipType == 11 || a.vipType == 110) ? "黑胶VIP"
                : (a.vipType != 0 ? "音乐包" : "普通用户");
        return a;
    }

    // ---------------- 取流测试（demo_play） ----------------

    Demo demo(long songId) {
        Demo d = new Demo();
        d.id = songId;
        try {
            JSONObject detail = json(http(BASE + "/api/song/detail?ids=%5B" + songId + "%5D", null));
            JSONArray songs = detail.optJSONArray("songs");
            JSONObject s = songs == null || songs.length() == 0 ? null : songs.optJSONObject(0);
            if (s != null) {
                d.name = s.optString("name", "未知曲目");
                JSONArray ar = s.optJSONArray("artists");
                StringBuilder sb = new StringBuilder();
                if (ar != null) {
                    for (int i = 0; i < ar.length(); i++) {
                        JSONObject a = ar.optJSONObject(i);
                        if (a == null) continue;
                        if (sb.length() > 0) sb.append('/');
                        sb.append(a.optString("name", ""));
                    }
                }
                d.artist = sb.toString();
            }

            JSONObject info = json(http(BASE + "/api/song/enhance/player/url?ids=%5B"
                    + songId + "%5D&br=320000", null));
            JSONArray data = info.optJSONArray("data");
            JSONObject o = data == null || data.length() == 0 ? null : data.optJSONObject(0);
            takeUrl(d, o);

            // 老接口偶尔只给 VIP 返回 320k，免费档反而 -110；再按 v1 的
            // exhigh → higher → standard 依次试，跟宿主播放器一个思路。
            String[] levels = {"exhigh", "higher", "standard"};
            for (int i = 0; i < levels.length && d.url.length() == 0; i++) {
                JSONObject v1 = json(http(BASE + "/api/song/enhance/player/url/v1?ids=%5B"
                        + songId + "%5D&level=" + levels[i] + "&encodeType=mp3", null));
                JSONArray vd = v1.optJSONArray("data");
                JSONObject vo = vd == null || vd.length() == 0 ? null : vd.optJSONObject(0);
                takeUrl(d, vo);
            }
            if (d.url.length() == 0) {
                if (d.error.length() == 0) d.error = "接口未返回播放地址";
            } else {
                d.error = "";
            }

            JSONObject lyric = json(http(BASE + "/api/song/lyric?id=" + songId
                    + "&lv=1&kv=1&tv=-1", null));
            JSONObject lrc = lyric.optJSONObject("lrc");
            String text = lrc == null ? "" : lrc.optString("lyric", "");
            for (String line : text.split("\\r?\\n")) {
                if (line.trim().length() == 0) continue;
                // 跳过 [00:00.000] 作词 : 黄家驹 这类制作信息，预览从正文开始
                if (line.matches("^\\[[^\\]]+\\]\\s*(作词|作曲|编曲|制作人|录音|混音|母带|和声|监制|出品|发行|词|曲)\\s*[:：].*$")) {
                    continue;
                }
                d.lyrics.add(line);
                if (d.lyrics.size() >= 8) break;
            }
        } catch (Throwable t) {
            d.error = t.getMessage() == null ? t.toString() : t.getMessage();
        }
        return d;
    }

    private static void takeUrl(Demo d, JSONObject o) {
        if (o == null) return;
        String u = o.optString("url", "");
        if (u != null && u.length() > 0) {
            d.url = u;
            d.br = o.optInt("br", 0);
            d.type = o.optString("type", "");
            d.error = "";
            return;
        }
        if (d.error.length() > 0) return;
        int code = o.optInt("code", 0);
        if (code == 404) d.error = "曲目不存在或已下架";
        else if (code == -110) d.error = "需要登录 / 该曲目需要会员";
        else if (code == -102) d.error = "需要会员";
        else if (code != 0) d.error = "接口未返回播放地址（code=" + code + "）";
    }

    // ---------------- 导出 ----------------

    File export(File base, Account acc) throws Exception {
        File out = new File(base, "netease_cookie_out");
        if (!out.exists() && !out.mkdirs()) throw new Exception("无法创建目录：" + out);

        String ck = cookie();
        write(new File(out, "cookie.txt"), ck + "\n");

        JSONObject data = new JSONObject();
        data.put("cookie", ck);
        JSONObject cookies = new JSONObject();
        for (Map.Entry<String, String> e : jar.entrySet()) cookies.put(e.getKey(), e.getValue());
        data.put("cookies", cookies);
        if (acc != null) {
            JSONObject a = new JSONObject();
            a.put("nickname", acc.nickname);
            a.put("userId", acc.userId);
            a.put("vip", acc.vip);
            a.put("vipType", acc.vipType);
            data.put("account", a);
        }
        data.put("saved_at", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()));
        data.put("note", "Cookie 等同于账号凭证，请勿分享");
        write(new File(out, "cookie.json"), data.toString(2) + "\n");

        StringBuilder env = new StringBuilder();
        for (Map.Entry<String, String> e : jar.entrySet()) {
            env.append("export ").append(e.getKey()).append("=\"")
                    .append(e.getValue()).append("\"\n");
        }
        write(new File(out, "cookie.env"), env.toString());

        return out;
    }

    private static void write(File f, String text) throws Exception {
        FileOutputStream fo = new FileOutputStream(f);
        try {
            fo.write(text.getBytes("UTF-8"));
        } finally {
            fo.close();
        }
    }

    // ---------------- HTTP ----------------

    private JSONObject json(String body) throws Exception {
        if (body == null) throw new NeteaseException("网易返回空");
        try {
            return new JSONObject(body);
        } catch (Throwable t) {
            throw new NeteaseException("返回无法解析：" + brief(body));
        }
    }

    private static String brief(Object o) {
        String s = String.valueOf(o);
        return s.length() > 120 ? s.substring(0, 120) + "…" : s;
    }

    private String http(String url, String formBody) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(15000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", UA);
            conn.setRequestProperty("Referer", BASE + "/");
            conn.setRequestProperty("Origin", BASE);
            conn.setRequestProperty("Accept", "*/*");
            conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9");
            conn.setRequestProperty("Accept-Encoding", "identity");
            String ck = cookie();
            if (ck.length() > 0) conn.setRequestProperty("Cookie", ck);

            if (formBody != null) {
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type",
                        "application/x-www-form-urlencoded");
                byte[] data = formBody.getBytes("UTF-8");
                conn.setFixedLengthStreamingMode(data.length);
                OutputStream os = conn.getOutputStream();
                try {
                    os.write(data);
                } finally {
                    os.close();
                }
            }

            int code = conn.getResponseCode();
            InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String body = read(in);
            captureCookies(conn);
            if (code != 200) {
                throw new NeteaseException("网易 HTTP " + code
                        + (body != null && body.length() > 0 ? "：" + brief(body) : ""));
            }
            return body;
        } finally {
            conn.disconnect();
        }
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
