package com.penfix.modules.buildfix;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.penfix.Theme;
import com.penfix.module.Module;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 构建排障模块：把 Gradle / NDK / adb 的报错粘进来，用本地规则库定位根因。
 * 纯离线，日志不联网、不上传。
 */
public class BuildFixModule implements Module {

    private Activity host;
    private ViewGroup box;

    private EditText etLog;
    private EditText etSearch;
    private LinearLayout resultBox;
    private LinearLayout kbList;
    private LinearLayout diagPanel;
    private LinearLayout kbPanel;
    private TextView tabDiag;
    private TextView tabKb;
    private TextView status;

    private boolean kbMode = false;

    // ---------------- 生命周期 ----------------

    @Override
    public void mount(Activity host, ViewGroup container) {
        this.host = host;
        this.box = container;

        LinearLayout root = new LinearLayout(host);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, dp(12), 0, dp(8));

        root.addView(titleRow());
        root.addView(subText("粘贴 Gradle / NDK / adb 报错，本地规则匹配；日志不出手机"));

        LinearLayout tabs = new LinearLayout(host);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
        tlp.topMargin = dp(12);
        tabs.setLayoutParams(tlp);

        tabDiag = tab("诊断");
        tabKb = tab("速查");
        tabs.addView(tabDiag, new LinearLayout.LayoutParams(0, dp(36), 1f));
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(dp(8), dp(36));
        tabs.addView(new View(host), gap);
        tabs.addView(tabKb, new LinearLayout.LayoutParams(0, dp(36), 1f));
        root.addView(tabs);

        tabDiag.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                switchTab(false);
            }
        });
        tabKb.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                switchTab(true);
            }
        });

        diagPanel = new LinearLayout(host);
        diagPanel.setOrientation(LinearLayout.VERTICAL);
        root.addView(diagPanel);
        buildDiagPanel();

        kbPanel = new LinearLayout(host);
        kbPanel.setOrientation(LinearLayout.VERTICAL);
        kbPanel.setVisibility(View.GONE);
        root.addView(kbPanel);
        buildKbPanel();

        status = new TextView(host);
        status.setTextSize(11);
        status.setTextColor(Theme.sub(host));
        status.setPadding(0, dp(10), 0, 0);
        status.setText("规则库 " + Rules.ALL.size() + " 条 · 命中越多分越高");
        root.addView(status);

        box.addView(root);
        switchTab(false);
    }

    @Override
    public void unmount() {
        box = null;
        host = null;
    }

    // ---------------- 诊断页 ----------------

    private void buildDiagPanel() {
        etLog = new EditText(host);
        etLog.setTextSize(11);
        etLog.setTypeface(Typeface.MONOSPACE);
        etLog.setTextColor(Theme.text(host));
        etLog.setHintTextColor(Theme.sub(host));
        etLog.setHint("把构建失败的第一段报错粘进来，例如：\n* What went wrong:\nA problem occurred configuring project ':app'.\n> SDK location not found.");
        etLog.setGravity(Gravity.TOP);
        etLog.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        etLog.setMinLines(6);
        etLog.setMaxLines(10);
        etLog.setBackground(inputBg());
        etLog.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        diagPanel.addView(etLog, lp);

        HorizontalScrollView hs = new HorizontalScrollView(host);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout bar = new LinearLayout(host);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(0, dp(10), dp(4), 0);
        hs.addView(bar);

        bar.addView(primary("诊断"));
        bar.addView(ghost("粘贴"));
        bar.addView(ghost("示例"));
        bar.addView(ghost("清空"));
        diagPanel.addView(hs);

        resultBox = new LinearLayout(host);
        resultBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(4);
        diagPanel.addView(resultBox, rlp);

        ((TextView) bar.getChildAt(0)).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                diagnose();
            }
        });
        ((TextView) bar.getChildAt(1)).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                paste();
            }
        });
        ((TextView) bar.getChildAt(2)).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                etLog.setText(SAMPLE);
                diagnose();
            }
        });
        ((TextView) bar.getChildAt(3)).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                etLog.setText("");
                resultBox.removeAllViews();
                status.setText("规则库 " + Rules.ALL.size() + " 条 · 命中越多分越高");
            }
        });
    }

    private void paste() {
        try {
            ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) {
                Toast.makeText(host, "剪贴板是空的", Toast.LENGTH_SHORT).show();
                return;
            }
            CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(host);
            etLog.setText(cs == null ? "" : cs.toString());
            etLog.setSelection(etLog.getText().length());
        } catch (Exception e) {
            Toast.makeText(host, "读剪贴板失败", Toast.LENGTH_SHORT).show();
        }
    }

    private void diagnose() {
        String text = etLog.getText().toString();
        resultBox.removeAllViews();
        if (text.trim().length() == 0) {
            Toast.makeText(host, "先粘一段报错", Toast.LENGTH_SHORT).show();
            return;
        }

        String first = firstError(text);
        if (first != null) {
            LinearLayout c = card();
            c.addView(sectionTitle("定位到的首个错误"));
            TextView code = mono(first);
            c.addView(code);
            resultBox.addView(c);
        }

        List<Hit> hits = match(text);
        if (hits.isEmpty()) {
            LinearLayout c = card();
            c.addView(sectionTitle("没有命中规则"));
            c.addView(body("先确认粘进来的是第一段报错，别只贴最后一行 Build failed。可以试："));
            c.addView(step("1. 加 --stacktrace / --info 再跑一次，拿完整栈"));
            c.addView(step("2. 把报错原文的关键词拿去搜 issue（aapt2 / namespace / ndkVersion 等）"));
            c.addView(step("3. 清缓存重试：./gradlew clean --refresh-dependencies"));
            c.addView(step("4. 还不行就二分：注释掉最近加的依赖或插件"));
            resultBox.addView(c);
            status.setText("未命中 · 共 " + Rules.ALL.size() + " 条规则");
            return;
        }

        int n = Math.min(3, hits.size());
        for (int i = 0; i < n; i++) {
            resultBox.addView(hitCard(hits.get(i), i == 0));
        }
        status.setText("命中 " + hits.size() + " 条，展示前 " + n + " 条");
    }

    private View hitCard(Hit h, final boolean top) {
        LinearLayout c = card();

        LinearLayout head = new LinearLayout(host);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView t = new TextView(host);
        t.setText((top ? "① " : "") + h.rule.title);
        t.setTextSize(14);
        t.setTextColor(Theme.text(host));
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(t);

        TextView lv = new TextView(host);
        lv.setText(h.rule.level);
        lv.setTextSize(10);
        lv.setTextColor("高".equals(h.rule.level) ? 0xFFFF6B6B : 0xFFFFB020);
        lv.setBackground(bg(host, 0x1AFFFFFF, 0x00000000));
        lv.setPadding(dp(8), dp(3), dp(8), dp(3));
        head.addView(lv);
        c.addView(head);

        TextView score = new TextView(host);
        score.setText("命中 " + h.score + " 条特征");
        score.setTextSize(10);
        score.setTextColor(Theme.sub(host));
        score.setPadding(0, dp(3), 0, dp(8));
        c.addView(score);

        if (h.evidence != null) {
            c.addView(mono(h.evidence));
        }

        TextView causeTitle = sectionTitle("根因");
        causeTitle.setPadding(0, dp(10), 0, dp(2));
        c.addView(causeTitle);
        c.addView(body(h.rule.cause));

        TextView stepTitle = sectionTitle("修复");
        stepTitle.setPadding(0, dp(10), 0, dp(2));
        c.addView(stepTitle);
        for (int i = 0; i < h.rule.steps.length; i++) {
            c.addView(step((i + 1) + ". " + h.rule.steps[i]));
        }

        if (h.rule.cmds.length > 0) {
            TextView cmdTitle = sectionTitle("可直接粘");
            cmdTitle.setPadding(0, dp(10), 0, dp(2));
            c.addView(cmdTitle);
            for (String cmd : h.rule.cmds) {
                LinearLayout row = new LinearLayout(host);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, dp(4), 0, 0);

                TextView code = mono(cmd);
                code.setLayoutParams(new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                row.addView(code);

                TextView cp = ghost("复制");
                cp.setTextSize(11);
                final String value = cmd;
                cp.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        copy(value);
                    }
                });
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
                clp.leftMargin = dp(8);
                row.addView(cp, clp);
                c.addView(row);
            }
        }
        return c;
    }

    // ---------------- 速查页 ----------------

    private void buildKbPanel() {
        etSearch = new EditText(host);
        etSearch.setTextSize(13);
        etSearch.setTextColor(Theme.text(host));
        etSearch.setHintTextColor(Theme.sub(host));
        etSearch.setHint("搜关键词：aapt / 签名 / ndk / multidex…");
        etSearch.setSingleLine(true);
        etSearch.setBackground(inputBg());
        etSearch.setPadding(dp(12), 0, dp(12), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        lp.topMargin = dp(12);
        kbPanel.addView(etSearch, lp);

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                renderKb(s.toString().trim().toLowerCase());
            }
        });

        kbList = new LinearLayout(host);
        kbList.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        klp.topMargin = dp(4);
        kbPanel.addView(kbList, klp);

        renderKb("");
    }

    private void renderKb(String q) {
        if (kbList == null) return;
        kbList.removeAllViews();
        int shown = 0;
        for (final Rule r : Rules.ALL) {
            if (q.length() > 0 && !matchesQuery(r, q)) continue;
            shown++;
            kbList.addView(kbCard(r));
        }
        if (shown == 0) {
            kbList.addView(body("没有匹配「" + q + "」的规则"));
        }
    }

    private boolean matchesQuery(Rule r, String q) {
        if (r.title.toLowerCase().contains(q)) return true;
        if (r.cause.toLowerCase().contains(q)) return true;
        for (String p : r.patterns) {
            if (p.contains(q)) return true;
        }
        return false;
    }

    private View kbCard(final Rule r) {
        LinearLayout c = card();

        LinearLayout head = new LinearLayout(host);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView t = new TextView(host);
        t.setText(r.title);
        t.setTextSize(13);
        t.setTextColor(Theme.text(host));
        t.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(t);

        TextView arrow = new TextView(host);
        arrow.setText("展开");
        arrow.setTextSize(11);
        arrow.setTextColor(Theme.accent(host));
        head.addView(arrow);
        c.addView(head);

        final LinearLayout bodyBox = new LinearLayout(host);
        bodyBox.setOrientation(LinearLayout.VERTICAL);
        bodyBox.setVisibility(View.GONE);

        TextView cause = body(r.cause);
        cause.setPadding(0, dp(8), 0, 0);
        bodyBox.addView(cause);

        for (int i = 0; i < r.steps.length; i++) {
            bodyBox.addView(step((i + 1) + ". " + r.steps[i]));
        }
        for (String cmd : r.cmds) {
            bodyBox.addView(mono(cmd));
        }
        c.addView(bodyBox);

        head.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean show = bodyBox.getVisibility() != View.VISIBLE;
                bodyBox.setVisibility(show ? View.VISIBLE : View.GONE);
                arrow.setText(show ? "收起" : "展开");
            }
        });
        return c;
    }

    private void switchTab(boolean kb) {
        kbMode = kb;
        if (diagPanel != null) diagPanel.setVisibility(kb ? View.GONE : View.VISIBLE);
        if (kbPanel != null) kbPanel.setVisibility(kb ? View.VISIBLE : View.GONE);
        if (tabDiag != null) {
            tabDiag.setTextColor(kb ? Theme.sub(host) : 0xFFFFFFFF);
            tabDiag.setBackground(bg(host, kb ? 0x00000000 : Theme.accent(host), 0x00000000));
            tabKb.setTextColor(kb ? 0xFFFFFFFF : Theme.sub(host));
            tabKb.setBackground(bg(host, kb ? Theme.accent(host) : 0x00000000, 0x00000000));
        }
        if (!kb && status != null) {
            status.setText("规则库 " + Rules.ALL.size() + " 条 · 命中越多分越高");
        }
        if (kb && status != null) {
            status.setText("速查 · 共 " + Rules.ALL.size() + " 条规则");
        }
    }

    // ---------------- 匹配 ----------------

    static final class Hit {
        final Rule rule;
        final int score;
        final String evidence;

        Hit(Rule r, int s, String e) {
            rule = r;
            score = s;
            evidence = e;
        }
    }

    private List<Hit> match(String text) {
        String low = text.toLowerCase();
        List<Hit> out = new ArrayList<Hit>();
        for (Rule r : Rules.ALL) {
            int score = 0;
            String ev = null;
            for (String p : r.patterns) {
                int idx = low.indexOf(p);
                if (idx >= 0) {
                    score++;
                    if (ev == null) ev = lineAt(text, idx);
                }
            }
            if (score > 0) out.add(new Hit(r, score, ev));
        }
        Collections.sort(out, new Comparator<Hit>() {
            @Override
            public int compare(Hit a, Hit b) {
                return b.score - a.score;
            }
        });
        return out;
    }

    private String lineAt(String text, int idx) {
        int s = text.lastIndexOf('\n', idx) + 1;
        int e = text.indexOf('\n', idx);
        if (e < 0) e = text.length();
        String line = text.substring(s, e).trim();
        if (line.length() > 180) line = line.substring(0, 180) + "…";
        return line;
    }

    private String firstError(String text) {
        String[] lines = text.split("\n");
        for (String raw : lines) {
            String t = raw.trim();
            if (t.length() == 0) continue;
            String l = t.toLowerCase();
            if (t.startsWith("FAILURE:") || l.contains("error:") || l.contains("exception")
                    || l.contains("what went wrong") || l.contains("failed")) {
                if (t.length() > 180) t = t.substring(0, 180) + "…";
                return t;
            }
        }
        return null;
    }

    // ---------------- 视图小工具 ----------------

    private View titleRow() {
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView t = new TextView(host);
        t.setText("构建排障");
        t.setTextSize(15);
        t.setTextColor(Theme.text(host));
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(t);

        TextView tag = new TextView(host);
        tag.setText("模块 v1");
        tag.setTextSize(10);
        tag.setTextColor(Theme.accent(host));
        tag.setBackground(bg(host, 0x1AFFFFFF, 0x00000000));
        tag.setPadding(dp(8), dp(3), dp(8), dp(3));
        row.addView(tag);
        return row;
    }

    private TextView subText(String s) {
        TextView t = new TextView(host);
        t.setText(s);
        t.setTextSize(11);
        t.setTextColor(Theme.sub(host));
        t.setPadding(0, dp(4), 0, 0);
        return t;
    }

    private TextView tab(String s) {
        TextView t = new TextView(host);
        t.setText(s);
        t.setTextSize(13);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(Theme.sub(host));
        t.setBackground(bg(host, 0x00000000, 0x00000000));
        return t;
    }

    private TextView primary(String s) {
        TextView t = new TextView(host);
        t.setText(s);
        t.setTextSize(13);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(0xFFFFFFFF);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setBackground(bg(host, Theme.accent(host), 0x00000000));
        t.setPadding(dp(18), 0, dp(18), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        t.setLayoutParams(lp);
        return t;
    }

    private TextView ghost(String s) {
        TextView t = new TextView(host);
        t.setText(s);
        t.setTextSize(13);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(Theme.text(host));
        t.setBackground(Theme.ghost(host, 12));
        t.setPadding(dp(14), 0, dp(14), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        lp.leftMargin = dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(host);
        c.setOrientation(LinearLayout.VERTICAL);
        boolean dark = Theme.dark(host);
        GradientDrawable g = new GradientDrawable();
        g.setColor(dark ? 0xFF141B24 : 0xFFFFFFFF);
        g.setStroke(dp(1), dark ? 0xFF27313D : 0xFFE3E9F1);
        g.setCornerRadius(dp(16));
        c.setBackground(g);
        c.setPadding(dp(14), dp(12), dp(14), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        c.setLayoutParams(lp);
        return c;
    }

    private TextView sectionTitle(String s) {
        TextView t = new TextView(host);
        t.setText(s);
        t.setTextSize(11);
        t.setTextColor(Theme.accent(host));
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    private TextView body(String s) {
        TextView t = new TextView(host);
        t.setText(s);
        t.setTextSize(12);
        t.setTextColor(Theme.text2(host));
        t.setLineSpacing(dp(2), 1f);
        t.setPadding(0, dp(4), 0, 0);
        return t;
    }

    private TextView step(String s) {
        TextView t = new TextView(host);
        t.setText(s);
        t.setTextSize(12);
        t.setTextColor(Theme.text2(host));
        t.setLineSpacing(dp(2), 1f);
        t.setPadding(0, dp(4), 0, 0);
        return t;
    }

    private TextView mono(String s) {
        TextView t = new TextView(host);
        t.setText(s);
        t.setTextSize(11);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextColor(Theme.dark(host) ? 0xFF9BE7B0 : 0xFF0F6B3A);
        t.setTextIsSelectable(true);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Theme.dark(host) ? 0xFF0C1219 : 0xFFF2F6F3);
        g.setCornerRadius(dp(8));
        t.setBackground(g);
        t.setPadding(dp(10), dp(7), dp(10), dp(7));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        t.setLayoutParams(lp);
        return t;
    }

    private GradientDrawable inputBg() {
        boolean dark = Theme.dark(host);
        GradientDrawable g = new GradientDrawable();
        g.setColor(dark ? 0xFF0D1117 : 0xFFFFFFFF);
        g.setStroke(dp(1), dark ? 0xFF27313D : 0xFFE3E9F1);
        g.setCornerRadius(dp(12));
        return g;
    }

    private GradientDrawable bg(Context c, int color, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        if (stroke != 0) g.setStroke(dp(1), stroke);
        g.setCornerRadius(dp(12));
        return g;
    }

    private void copy(String s) {
        try {
            ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("penfix", s));
            Toast.makeText(host, "已复制", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(host, "复制失败", Toast.LENGTH_SHORT).show();
        }
    }

    private int dp(int v) {
        return Math.round(v * host.getResources().getDisplayMetrics().density);
    }

    private static final String SAMPLE =
            "* What went wrong:\n"
                    + "A problem occurred configuring project ':app'.\n"
                    + "> SDK location not found. Define a valid SDK location with an ANDROID_HOME environment "
                    + "variable or by setting the sdk.dir path in your project's local properties file at "
                    + "'/work/app/local.properties'.";
}
