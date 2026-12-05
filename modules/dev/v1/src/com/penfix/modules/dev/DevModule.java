package com.penfix.modules.dev;

import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.graphics.Typeface;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.penfix.FloatingService;
import com.penfix.RootShell;
import com.penfix.Theme;
import com.penfix.module.Module;
import com.penfix.module.ModuleManager;

/**
 * 开发者模式：进开发者模式后自动装上的调试页。
 * 只做本机诊断：环境信息、su shell、重载模块、拉仓库索引。
 */
public class DevModule implements Module {

    private Activity host;
    private TextView out;
    private EditText cmd;

    @Override
    public void mount(final Activity host, ViewGroup box) {
        this.host = host;
        Context c = host;

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, dp(c, 12), 0, 0);

        LinearLayout titleRow = new LinearLayout(c);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(c);
        title.setText("开发者模式");
        title.setTextSize(15);
        title.setTextColor(Theme.accent(c));
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleRow.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView tag = new TextView(c);
        tag.setText("dev v1");
        tag.setTextSize(11);
        tag.setTextColor(Theme.sub(c));
        titleRow.addView(tag);
        root.addView(titleRow);

        TextView tip = new TextView(c);
        tip.setText("本机调试 · 命令走 su，输出只留在当前页");
        tip.setTextSize(11);
        tip.setTextColor(Theme.sub(c));
        tip.setPadding(0, dp(c, 2), 0, dp(c, 8));
        root.addView(tip);

        // ---- 环境 ----
        LinearLayout info = card(c);
        info.addView(line(c, "PenFix", appVersion(c)));
        info.addView(line(c, "Android", Build.VERSION.RELEASE + " · SDK " + Build.VERSION.SDK_INT));
        info.addView(line(c, "设备", Build.MANUFACTURER + " " + Build.MODEL));
        info.addView(line(c, "Root", RootShell.hasRoot() ? "su 可用" : "su 不可用"));
        info.addView(line(c, "主题", Theme.id(c) + (Theme.dark(c) ? " · dark" : " · light")));
        root.addView(info);

        // ---- Shell ----
        TextView sh = new TextView(c);
        sh.setText("Shell（su -c）");
        sh.setTextSize(12);
        sh.setTextColor(Theme.sub(c));
        sh.setPadding(0, dp(c, 12), 0, dp(c, 6));
        root.addView(sh);

        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        cmd = new EditText(c);
        cmd.setSingleLine(true);
        cmd.setTextSize(13);
        cmd.setTextColor(Theme.text(c));
        cmd.setHintTextColor(Theme.sub(c));
        cmd.setHint("id / getprop / ls -l /data");
        cmd.setBackground(Theme.ghost(c, 8));
        cmd.setPadding(dp(c, 10), dp(c, 8), dp(c, 10), dp(c, 8));
        row.addView(cmd, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button run = new Button(c);
        run.setText("执行");
        run.setAllCaps(false);
        run.setTextSize(13);
        run.setTextColor(Theme.accent(c));
        run.setBackground(Theme.ghost(c, 8));
        run.setStateListAnimator(null);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(dp(c, 64), dp(c, 40));
        rlp.leftMargin = dp(c, 8);
        row.addView(run, rlp);
        root.addView(row);

        out = new TextView(c);
        out.setTextSize(11);
        out.setTextColor(Theme.text2(c));
        out.setTypeface(Typeface.MONOSPACE);
        out.setTextIsSelectable(true);
        out.setPadding(dp(c, 10), dp(c, 10), dp(c, 10), dp(c, 10));
        out.setBackground(Theme.ghost(c, 8));
        out.setText("等待命令…");
        ScrollView sc = new ScrollView(c);
        sc.setBackground(Theme.ghost(c, 8));
        sc.addView(out, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 190));
        slp.topMargin = dp(c, 8);
        root.addView(sc, slp);

        run.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exec(cmd.getText().toString().trim());
            }
        });

        // ---- 快捷动作 ----
        LinearLayout acts = new LinearLayout(c);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(c, 10);
        acts.setLayoutParams(alp);

        Button reload = ghost(c, "重载模块");
        reload.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FloatingService.reloadModules(host);
                say("已请求重载模块/悬浮窗");
            }
        });
        acts.addView(reload);

        Button index = ghost(c, "拉仓库索引");
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.leftMargin = dp(c, 8);
        index.setLayoutParams(ilp);
        index.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                fetchIndex();
            }
        });
        acts.addView(index);
        root.addView(acts);

        box.addView(root);
    }

    @Override
    public void unmount() {
        host = null;
        out = null;
        cmd = null;
    }

    private void exec(final String command) {
        if (command.length() == 0) return;
        if (out != null) out.setText("$ " + command + "\n…");
        final Activity h = host;
        new Thread(new Runnable() {
            @Override
            public void run() {
                final RootShell.Result r = RootShell.exec(command, 10000);
                if (h == null) return;
                h.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (out != null) {
                            out.setText("$ " + command + "\n" + r.out + "\n[exit " + r.code + "]");
                        }
                    }
                });
            }
        }, "pfdev-shell").start();
    }

    private void fetchIndex() {
        say("拉索引…");
        final Activity h = host;
        new Thread(new Runnable() {
            @Override
            public void run() {
                String text;
                try {
                    StringBuilder sb = new StringBuilder();
                    for (com.penfix.module.ModuleInfo m : ModuleManager.fetchIndex(h, null)) {
                        sb.append(m.id).append("  v").append(m.version)
                                .append(m.encFile.length() > 0 ? "  [enc]" : "  [plain]")
                                .append('\n');
                    }
                    text = sb.length() == 0 ? "索引为空" : sb.toString();
                } catch (Exception e) {
                    text = "失败：" + e.getMessage();
                }
                final String f = text;
                if (h != null) h.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (out != null) out.setText(f);
                    }
                });
            }
        }, "pfdev-index").start();
    }

    private void say(String s) {
        if (out != null) out.setText(s);
    }

    private LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(Theme.ghost(c, 12));
        l.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        return l;
    }

    private LinearLayout line(Context c, String k, String v) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(c, 3), 0, dp(c, 3));
        TextView key = new TextView(c);
        key.setText(k);
        key.setTextSize(12);
        key.setTextColor(Theme.sub(c));
        key.setWidth(dp(c, 68));
        row.addView(key);
        TextView val = new TextView(c);
        val.setText(v);
        val.setTextSize(12);
        val.setTextColor(Theme.text(c));
        row.addView(val, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private Button ghost(Context c, String text) {
        Button b = new Button(c);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTextColor(Theme.accent(c));
        b.setBackground(Theme.ghost(c, 8));
        b.setStateListAnimator(null);
        b.setPadding(dp(c, 10), 0, dp(c, 10), 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        return b;
    }

    private String appVersion(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionName + " (" + pi.versionCode + ")";
        } catch (Throwable t) {
            return "?";
        }
    }

    private int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
