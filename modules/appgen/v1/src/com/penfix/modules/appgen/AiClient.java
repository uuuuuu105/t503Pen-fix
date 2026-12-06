package com.penfix.modules.appgen;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** OpenAI 兼容接口的最小客户端：只发一次 chat/completions，取回 HTML。 */
final class AiClient {

    private static final String SYS =
            "你是一名资深前端工程师。请生成一个完整可运行的单文件 HTML5 应用："
                    + "移动端优先，CSS 与 JS 全部内联，不引用任何外部图片、字体、脚本或 CDN。"
                    + "界面要精致、留白合理、支持深色模式（prefers-color-scheme）。"
                    + "只输出 HTML 代码本身，不要解释，不要 Markdown 代码块以外的文字。";

    private AiClient() {
    }

    static String generate(String endpoint, String key, String model, String prompt)
            throws Exception {
        String url = normalize(endpoint);
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(120000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        if (key != null && key.trim().length() > 0) {
            c.setRequestProperty("Authorization", "Bearer " + key.trim());
        }

        JSONObject body = new JSONObject();
        body.put("model", model == null || model.trim().length() == 0 ? "gpt-4o-mini" : model.trim());
        body.put("temperature", 0.6);
        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject().put("role", "system").put("content", SYS));
        msgs.put(new JSONObject().put("role", "user").put("content", prompt));
        body.put("messages", msgs);

        OutputStream os = c.getOutputStream();
        os.write(body.toString().getBytes("UTF-8"));
        os.close();

        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String text = read(in);
        if (code >= 400) {
            throw new Exception("HTTP " + code + "：" + brief(text));
        }

        JSONObject j = new JSONObject(text);
        String content = j.getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content");
        String html = extractHtml(content);
        if (html.length() < 40) throw new Exception("返回内容不像 HTML");
        return html;
    }

    /** 允许填 https://api.openai.com/v1 或完整的 .../chat/completions。 */
    private static String normalize(String endpoint) {
        String e = endpoint == null ? "" : endpoint.trim();
        while (e.endsWith("/")) e = e.substring(0, e.length() - 1);
        if (e.length() == 0) throw new IllegalArgumentException("接口地址为空");
        if (e.contains("/chat/completions")) return e;
        return e + "/chat/completions";
    }

    private static String extractHtml(String s) {
        String t = s == null ? "" : s.trim();
        int i = t.indexOf("```html");
        if (i >= 0) {
            int start = t.indexOf('\n', i);
            int end = t.indexOf("```", start < 0 ? i + 7 : start + 1);
            if (start > 0 && end > start) return t.substring(start + 1, end).trim();
        }
        int a = t.indexOf("```");
        if (a >= 0) {
            int start = t.indexOf('\n', a);
            int end = t.indexOf("```", start < 0 ? a + 3 : start + 1);
            if (start > 0 && end > start) t = t.substring(start + 1, end).trim();
        }
        int doc = t.toLowerCase().indexOf("<!doctype");
        if (doc < 0) doc = t.toLowerCase().indexOf("<html");
        if (doc > 0) t = t.substring(doc);
        return t.trim();
    }

    private static String read(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return new String(bo.toByteArray(), "UTF-8");
    }

    private static String brief(String s) {
        if (s == null) return "";
        s = s.replace("\n", " ").trim();
        return s.length() > 160 ? s.substring(0, 160) + "…" : s;
    }
}
