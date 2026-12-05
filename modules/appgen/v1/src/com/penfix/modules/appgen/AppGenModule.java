package com.penfix.modules.appgen;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.penfix.Theme;
import com.penfix.module.Module;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * 应用生成模块：填几个字段 → 离线模板生成单文件 HTML → 预览 / 保存 / 分享。
 * 也可以填一个 OpenAI 兼容接口，让模型直接写页面（Key 只存本机）。
 */
public class AppGenModule implements Module {

    private static final String[] ACCENTS = {
            "#3B82F6", "#8B5CF6", "#10B981", "#F59E0B", "#EF4444", "#0F172A"
    };

    /** 切类型时，用户没手动改过功能点就换成该类型的示例内容。 */
    private static final String[] DEFAULT_POINTS = {
            "简单好上手\n数据存在本地\n随时能改",
            "买咖啡豆\n清洗滤杯\n记录风味",
            "餐饮\n交通\n购物\n其他",
            "设定一个目标日\n临近时看一眼",
            "随手算一算"
    };

    private Activity host;
    private ViewGroup box;
    private SharedPreferences sp;

    private EditText etName;
    private EditText etDesc;
    private EditText etPoints;
    private TextView pointsLabel;
    private boolean pointsTouched;
    private boolean suppressPoints;
    private EditText etEndpoint;
    private EditText etKey;
    private EditText etModel;
    private LinearLayout typeRow;
    private LinearLayout colorRow;
    private LinearLayout aiPanel;
    private CheckBox cbAi;
    private TextView status;

    private int type = 0;
    private int accentIdx = 0;
    private String html;
    private Uri lastUri;
    private String lastPath;
    private Dialog previewDialog;
    private boolean busy;

    // ---------------- 生命周期 ----------------

    @Override
    public void mount(Activity host, ViewGroup container) {
        this.host = host;
        this.box = container;
        this.sp = host.getSharedPreferences("pfmod_appgen", Context.MODE_PRIVATE);

        LinearLayout root = new LinearLayout(host);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, dp(12), 0, dp(8));

        root.addView(titleRow());
        root.addView(sub("填几个字段就能出页面；离线模板不用联网，AI 生成需要自己的接口"));

        root.addView(label("应用名"));
        etName = input("例如：今日咖啡", 1, false);
        etName.setText(sp.getString("name", "我的应用"));
        root.addView(etName);

        root.addView(label("类型"));
        typeRow = new LinearLayout(host);
        typeRow.setOrientation(LinearLayout.HORIZONTAL);
        HorizontalScrollView hs = new HorizontalScrollView(host);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(typeRow);
        root.addView(hs);
        type = Math.max(0, Math.min(Templates.TYPES.length - 1, sp.getInt("type", 0)));
        rebuildTypes();

        root.addView(label("主色"));
        colorRow = new LinearLayout(host);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(colorRow);
        accentIdx = sp.getInt("accent", 0);
        rebuildColors();

        root.addView(label("一句话简介"));
        etDesc = input("一句话说清它是干什么的", 1, false);
        etDesc.setText(sp.getString("desc", ""));
        root.addView(etDesc);

        pointsLabel = label("功能点 / 内容（一行一个）");
        root.addView(pointsLabel);
        etPoints = input("一行一个；待办会变成初始清单，记账会变成分类", 3, true);
        String savedPoints = sp.getString("points", null);
        if (savedPoints == null) {
            etPoints.setText(DEFAULT_POINTS[type]);
            pointsTouched = false;
        } else {
            etPoints.setText(savedPoints);
            pointsTouched = true;
        }
        root.addView(etPoints);
        etPoints.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                if (!suppressPoints) pointsTouched = true;
            }
        });
        updatePointsLabel();

        LinearLayout actions = new LinearLayout(host);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, dp(14), 0, 0);
        actions.addView(primary("生成预览"), new LinearLayout.LayoutParams(0, dp(42), 1f));

        TextView save = ghost("保存");
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(76), dp(42));
        slp.leftMargin = dp(8);
        actions.addView(save, slp);

        TextView his = ghost("历史");
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(76), dp(42));
        hlp.leftMargin = dp(8);
        actions.addView(his, hlp);
        root.addView(actions);

        TextView share = ghost("分享最近一次保存");
        LinearLayout.LayoutParams shlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        shlp.topMargin = dp(8);
        root.addView(share, shlp);

        // AI 区
        cbAi = new CheckBox(host);
        cbAi.setText("AI 生成（OpenAI 兼容接口）");
        cbAi.setTextSize(12);
        cbAi.setTextColor(Theme.text2(host));
        cbAi.setButtonTintList(ColorStateList.valueOf(Theme.accent(host)));
        cbAi.setChecked(sp.getBoolean("ai", false));
        cbAi.setPadding(0, dp(14), 0, 0);
        root.addView(cbAi);

        aiPanel = new LinearLayout(host);
        aiPanel.setOrientation(LinearLayout.VERTICAL);
        aiPanel.setVisibility(cbAi.isChecked() ? View.VISIBLE : View.GONE);

        aiPanel.addView(label("接口地址（到 /v1 即可）"));
        etEndpoint = input("https://api.openai.com/v1", 1, false);
        etEndpoint.setText(sp.getString("endpoint", ""));
        aiPanel.addView(etEndpoint);

        aiPanel.addView(label("API Key（只存本机）"));
        etKey = input("sk-...", 1, true);
        etKey.setText(sp.getString("key", ""));
        aiPanel.addView(etKey);

        aiPanel.addView(label("模型"));
        etModel = input("gpt-4o-mini / deepseek-chat …", 1, false);
        etModel.setText(sp.getString("model", ""));
        aiPanel.addView(etModel);
        root.addView(aiPanel);

        cbAi.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                aiPanel.setVisibility(cbAi.isChecked() ? View.VISIBLE : View.GONE);
                sp.edit().putBoolean("ai", cbAi.isChecked()).apply();
            }
        });

        status = new TextView(host);
        status.setTextSize(11);
        status.setTextColor(Theme.sub(host));
        status.setPadding(0, dp(10), 0, 0);
        status.setText("生成的页面可直接用浏览器打开；保存后去 Download/PenFixApps");
        root.addView(status);

        box.addView(root);

        ((TextView) actions.getChildAt(0)).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                generate();
            }
        });
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveCurrent();
            }
        });
        his.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showHistory();
            }
        });
        share.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shareLast();
            }
        });
    }

    @Override
    public void unmount() {
        if (previewDialog != null) {
            try {
                previewDialog.dismiss();
            } catch (Throwable ignored) {
            }
            previewDialog = null;
        }
        box = null;
        host = null;
    }

    // ---------------- 生成 ----------------

    private void generate() {
        if (busy) {
            toast("还在生成，稍等");
            return;
        }
        final String name = value(etName, "我的应用");
        final String desc = value(etDesc, "");
        final String pointsRaw = etPoints.getText().toString();
        final List<String> points = lines(pointsRaw);
        final String accent = ACCENTS[accentIdx];
        lastUri = null;
        lastPath = null;

        persist(name, desc, pointsRaw);

        if (cbAi != null && cbAi.isChecked()) {
            final String ep = value(etEndpoint, "");
            if (ep.length() == 0) {
                toast("先填接口地址，或关掉 AI 生成");
                return;
            }
            final String key = value(etKey, "");
            final String model = value(etModel, "");
            final String prompt = buildPrompt(name, desc, points);
            busy = true;
            status.setText("AI 生成中，通常 10~60 秒…");

            final Activity act = host;
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        final String out = AiClient.generate(ep, key, model, prompt);
                        act.runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                busy = false;
                                html = out;
                                status.setText("AI 已生成 " + out.length() + " 字符");
                                preview(out, name);
                            }
                        });
                    } catch (final Exception e) {
                        act.runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                busy = false;
                                String m = e.getMessage() == null ? e.toString() : e.getMessage();
                                status.setText("生成失败：" + m);
                                toast("生成失败，看下面状态");
                            }
                        });
                    }
                }
            }, "appgen-ai").start();
            return;
        }

        html = Templates.build(type, name, desc, accent, points);
        status.setText("已生成 " + html.length() + " 字符（离线模板）");
        preview(html, name);
    }

    private String buildPrompt(String name, String desc, List<String> points) {
        StringBuilder b = new StringBuilder();
        b.append("请生成一个「").append(Templates.TYPES[type]).append("」类型的移动端应用。\n")
                .append("应用名：").append(name).append("\n");
        if (desc.length() > 0) b.append("一句话简介：").append(desc).append("\n");
        b.append("主色：").append(ACCENTS[accentIdx]).append("\n");
        if (!points.isEmpty()) {
            b.append("功能点：\n");
            for (String p : points) b.append("- ").append(p).append("\n");
        }
        b.append("要求：单文件 HTML，内联 CSS/JS，不使用任何外部资源；中文界面；")
                .append("手机竖屏优先；交互真实可用，需要存储就用 localStorage。");
        return b.toString();
    }

    // ---------------- 预览 ----------------

    private void preview(String page, String name) {
        if (host == null) return;
        if (previewDialog != null) {
            try {
                previewDialog.dismiss();
            } catch (Throwable ignored) {
            }
            previewDialog = null;
        }
        final Dialog d = new Dialog(host);
        previewDialog = d;
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(host);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.dark(host) ? 0xFF0B1118 : 0xFFF5F7FB);

        LinearLayout bar = new LinearLayout(host);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14), dp(10), dp(10), dp(10));

        TextView t = new TextView(host);
        t.setText(name + " · 预览");
        t.setTextSize(13);
        t.setTextColor(Theme.text(host));
        t.setSingleLine(true);
        t.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(t);

        TextView close = ghost("关闭");
        close.setTextSize(12);
        bar.addView(close);
        root.addView(bar);

        WebView wv = new WebView(host);
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSupportZoom(false);
        wv.setWebViewClient(new WebViewClient());
        wv.setBackgroundColor(Theme.dark(host) ? 0xFF0A0F16 : 0xFFF5F7FB);
        wv.loadDataWithBaseURL("https://appgen.local/", page, "text/html", "utf-8", null);
        root.addView(wv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        d.setContentView(root);
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                d.dismiss();
            }
        });
        d.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialog) {
                try {
                    wv.destroy();
                } catch (Exception ignored) {
                }
                if (previewDialog == d) previewDialog = null;
            }
        });
        d.show();
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Theme.dark(host) ? 0xFF0B1118 : 0xFFF5F7FB));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                    (int) (host.getResources().getDisplayMetrics().heightPixels * 0.92));
        }
    }

    // ---------------- 保存 / 分享 ----------------

    private void saveCurrent() {
        if (html == null || html.length() == 0) {
            toast("先生成一次");
            return;
        }
        try {
            String name = value(etName, "我的应用");
            saveInternal(name, html);
            String where = export(name, html);
            status.setText("已保存：" + where);
            toast("已保存");
        } catch (Exception e) {
            String m = e.getMessage() == null ? e.toString() : e.getMessage();
            status.setText("保存失败：" + m);
            toast("保存失败：" + m);
        }
    }

    private File saveInternal(String name, String page) throws Exception {
        File dir = new File(host.getFilesDir(), "appgen");
        if (!dir.exists()) dir.mkdirs();
        File f = new File(dir, System.currentTimeMillis() + "-" + safeName(name) + ".html");
        FileOutputStream fo = new FileOutputStream(f);
        fo.write(page.getBytes("UTF-8"));
        fo.close();
        return f;
    }

    private String export(String name, String page) throws Exception {
        String fileName = safeName(name) + "-" + System.currentTimeMillis() + ".html";
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            v.put(MediaStore.MediaColumns.MIME_TYPE, "text/html");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/PenFixApps");
            Uri uri = host.getContentResolver()
                    .insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new Exception("创建下载项失败");
            OutputStream os = host.getContentResolver().openOutputStream(uri);
            if (os == null) throw new Exception("打不开输出流");
            os.write(page.getBytes("UTF-8"));
            os.close();
            lastUri = uri;
            lastPath = null;
            return "Download/PenFixApps/" + fileName;
        }
        File dir = new File(host.getExternalFilesDir(null), "PenFixApps");
        if (!dir.exists()) dir.mkdirs();
        File f = new File(dir, fileName);
        FileOutputStream fo = new FileOutputStream(f);
        fo.write(page.getBytes("UTF-8"));
        fo.close();
        lastUri = null;
        lastPath = f.getAbsolutePath();
        return lastPath;
    }

    private void shareLast() {
        try {
            if (lastUri != null) {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/html");
                i.putExtra(Intent.EXTRA_STREAM, lastUri);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                host.startActivity(Intent.createChooser(i, "分享页面"));
                return;
            }
            if (lastPath != null) {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_TEXT, lastPath);
                host.startActivity(Intent.createChooser(i, "分享路径"));
                return;
            }
            toast("先保存一次");
        } catch (Exception e) {
            toast("分享失败：" + e.getMessage());
        }
    }

    private void showHistory() {
        try {
            File dir = new File(host.getFilesDir(), "appgen");
            final File[] files = dir.listFiles();
            if (files == null || files.length == 0) {
                toast("还没有历史页面");
                return;
            }
            Arrays.sort(files, new Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    return Long.compare(b.lastModified(), a.lastModified());
                }
            });
            int n = Math.min(12, files.length);
            final String[] names = new String[n];
            for (int i = 0; i < n; i++) {
                names[i] = files[i].getName().replace(".html", "");
            }
            new AlertDialog.Builder(host)
                    .setTitle("历史页面")
                    .setItems(names, new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            try {
                                byte[] buf = new byte[(int) files[which].length()];
                                java.io.FileInputStream in = new java.io.FileInputStream(files[which]);
                                int off = 0;
                                while (off < buf.length) {
                                    int r = in.read(buf, off, buf.length - off);
                                    if (r <= 0) break;
                                    off += r;
                                }
                                in.close();
                                html = new String(buf, "UTF-8");
                                lastUri = null;
                                lastPath = null;
                                preview(html, names[which]);
                            } catch (Exception e) {
                                toast("读取失败");
                            }
                        }
                    })
                    .setNegativeButton("关闭", null)
                    .show();
        } catch (Exception e) {
            toast("打开历史失败：" + e.getMessage());
        }
    }

    // ---------------- 状态 ----------------

    private void persist(String name, String desc, String points) {
        sp.edit().putString("name", name).putString("desc", desc)
                .putString("points", points).putInt("type", type)
                .putInt("accent", accentIdx)
                .putString("endpoint", value(etEndpoint, ""))
                .putString("key", value(etKey, ""))
                .putString("model", value(etModel, ""))
                .apply();
    }

    private List<String> lines(String raw) {
        List<String> out = new ArrayList<String>();
        if (raw == null) return out;
        String[] arr = raw.split("\n");
        for (String s : arr) {
            String t = s.trim();
            if (t.length() > 0) out.add(t);
        }
        return out;
    }

    private String value(EditText e, String def) {
        if (e == null) return def;
        String s = e.getText().toString().trim();
        return s.length() == 0 ? def : s;
    }

    private String safeName(String name) {
        String s = name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        if (s.length() > 32) s = s.substring(0, 32);
        return s.length() == 0 ? "app" : s;
    }

    // ---------------- 视图 ----------------

    private void rebuildTypes() {
        if (typeRow == null) return;
        typeRow.removeAllViews();
        for (int i = 0; i < Templates.TYPES.length; i++) {
            final int idx = i;
            boolean on = i == type;
            TextView t = new TextView(host);
            t.setText(Templates.TYPES[i]);
            t.setTextSize(12);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(14), 0, dp(14), 0);
            t.setTextColor(on ? 0xFFFFFFFF : Theme.text2(host));
            t.setBackground(bg(on ? Theme.accent(host) : 0x00000000,
                    on ? 0 : Theme.dark(host) ? 0xFF27313D : 0xFFE1E7EF));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
            lp.rightMargin = dp(8);
            typeRow.addView(t, lp);
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    type = idx;
                    rebuildTypes();
                    rebuildColors();
                    if (!pointsTouched) {
                        suppressPoints = true;
                        etPoints.setText(DEFAULT_POINTS[idx]);
                        suppressPoints = false;
                        pointsTouched = false;
                    }
                    updatePointsLabel();
                    sp.edit().putInt("type", type).apply();
                    if (status != null) status.setText(Templates.TYPES[type] + "：" + Templates.TYPE_HINT[type]);
                }
            });
        }
    }

    private void updatePointsLabel() {
        if (pointsLabel == null) return;
        if (type == 1) pointsLabel.setText("初始待办（一行一个）");
        else if (type == 2) pointsLabel.setText("支出分类（一行一个）");
        else pointsLabel.setText("功能点 / 内容（一行一个）");
    }

    private void rebuildColors() {
        if (colorRow == null) return;
        colorRow.removeAllViews();
        accentIdx = Math.max(0, Math.min(ACCENTS.length - 1, accentIdx));
        for (int i = 0; i < ACCENTS.length; i++) {
            final int idx = i;
            View dot = new View(host);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(Color.parseColor(ACCENTS[i]));
            if (i == accentIdx) {
                g.setStroke(dp(3), Theme.dark(host) ? 0xFFFFFFFF : 0xFF111827);
            }
            dot.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(30), dp(30));
            lp.rightMargin = dp(12);
            lp.topMargin = dp(6);
            colorRow.addView(dot, lp);
            dot.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    accentIdx = idx;
                    rebuildColors();
                    sp.edit().putInt("accent", accentIdx).apply();
                }
            });
        }
    }

    private View titleRow() {
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView t = new TextView(host);
        t.setText("应用生成");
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
        tag.setBackground(bg(0x1AFFFFFF, 0));
        tag.setPadding(dp(8), dp(3), dp(8), dp(3));
        row.addView(tag);
        return row;
    }

    private TextView sub(String s) {
        TextView t = new TextView(host);
        t.setText(s);
        t.setTextSize(11);
        t.setTextColor(Theme.sub(host));
        t.setPadding(0, dp(4), 0, 0);
        return t;
    }

    private TextView label(String s) {
        TextView t = new TextView(host);
        t.setText(s);
        t.setTextSize(11);
        t.setTextColor(Theme.accent(host));
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setPadding(0, dp(14), 0, dp(6));
        t.setLetterSpacing(0.02f);
        return t;
    }

    private EditText input(String hint, int minLines, boolean mono) {
        EditText e = new EditText(host);
        e.setTextSize(13);
        if (mono) e.setTypeface(Typeface.MONOSPACE);
        e.setTextColor(Theme.text(host));
        e.setHintTextColor(Theme.sub(host));
        e.setHint(hint);
        e.setGravity(Gravity.TOP);
        e.setInputType(InputType.TYPE_CLASS_TEXT
                | (minLines > 1 ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        e.setMinLines(minLines);
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        e.setBackground(inputBg());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        e.setLayoutParams(lp);
        return e;
    }

    private TextView primary(String s) {
        TextView t = new TextView(host);
        t.setText(s);
        t.setTextSize(14);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(0xFFFFFFFF);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setBackground(bg(Theme.accent(host), 0));
        return t;
    }

    private TextView ghost(String s) {
        TextView t = new TextView(host);
        t.setText(s);
        t.setTextSize(13);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(Theme.text(host));
        t.setBackground(Theme.ghost(host, 12));
        return t;
    }

    private GradientDrawable bg(int color, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        if (stroke != 0) g.setStroke(dp(1), stroke);
        g.setCornerRadius(dp(12));
        return g;
    }

    private GradientDrawable inputBg() {
        boolean dark = Theme.dark(host);
        GradientDrawable g = new GradientDrawable();
        g.setColor(dark ? 0xFF0D1117 : 0xFFFFFFFF);
        g.setStroke(dp(1), dark ? 0xFF27313D : 0xFFE1E7EF);
        g.setCornerRadius(dp(12));
        return g;
    }

    private int dp(int v) {
        return Math.round(v * host.getResources().getDisplayMetrics().density);
    }

    private void toast(String s) {
        if (host != null) Toast.makeText(host, s, Toast.LENGTH_SHORT).show();
    }
}
