package com.penfix;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 开发者模式 → 历史版本。
 * 只负责把选中的 APK 交给独立容器；不调用系统 PackageInstaller，不往真机装。
 */
public class HistoryActivity extends Activity {

    static final String CONTAINER_PKG = "com.carlos.multiapp";
    static final String CONTAINER_HOME = "com.penfix.container.ContainerHomeActivity";
    static final String CONTAINER_IMPORT = "com.penfix.container.ImportActivity";
    static final String APK_MIME = "application/vnd.android.package-archive";
    private static final String P_LAST = "history_last_version";
    private static final String P_WIPE = "history_wipe";

    private final List<HistoryVersion> all = new ArrayList<HistoryVersion>();
    private LinearLayout listBox;
    private TextView state;
    private TextView count;
    private Button installContainer;
    private Button openContainer;
    private CheckBox wipe;
    private EditText search;
    private SharedPreferences sp;
    private String last;
    private boolean busy;
    private boolean copyingContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sp = getSharedPreferences(FloatingService.PREFS, MODE_PRIVATE);
        last = sp.getString(P_LAST, "");
        buildUi();
        Theme.apply(this);
        paint();
        all.addAll(HistoryStore.load(this));
        count.setText(all.size() + " 个内置版本");
        render();
        refreshContainerState();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshContainerState();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(16), dp(20), dp(18));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = new TextView(this);
        back.setText("‹");
        back.setTextSize(30);
        back.setGravity(Gravity.CENTER);
        back.setPadding(0, 0, dp(8), dp(2));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        head.addView(back, new LinearLayout.LayoutParams(dp(32), dp(42)));

        TextView title = new TextView(this);
        title.setText("历史版本");
        title.setTextSize(21);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        head.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tag = new TextView(this);
        tag.setText("DEV");
        tag.setTextSize(10);
        tag.setPadding(dp(7), dp(3), dp(7), dp(3));
        head.addView(tag);
        root.addView(head);

        TextView sub = new TextView(this);
        sub.setText("内置历代 APK · 只装进容器，不碰真机");
        sub.setTextSize(12);
        sub.setPadding(0, dp(4), 0, dp(12));
        root.addView(sub);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(12));
        box.setBackground(Theme.ghost(this, 14));

        TextView boxTitle = new TextView(this);
        boxTitle.setText("PenFix 容器");
        boxTitle.setTextSize(14);
        boxTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        box.addView(boxTitle);

        state = new TextView(this);
        state.setTextSize(11);
        state.setPadding(0, dp(3), 0, dp(2));
        box.addView(state);

        TextView tip = new TextView(this);
        tip.setText("容器是独立 APK，容器内的 PenFix 不会出现在系统应用列表。首次使用需安装一次容器。");
        tip.setTextSize(11);
        tip.setLineSpacing(0, 1.15f);
        tip.setPadding(0, dp(4), 0, dp(8));
        box.addView(tip);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        installContainer = ghost("安装容器");
        installContainer.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                installContainer();
            }
        });
        bar.addView(installContainer);
        openContainer = ghost("打开容器");
        openContainer.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openContainer();
            }
        });
        bar.addView(openContainer);
        box.addView(bar);

        wipe = new CheckBox(this);
        wipe.setText("切换时清空旧版数据");
        wipe.setTextSize(12);
        wipe.setChecked(sp.getBoolean(P_WIPE, true));
        wipe.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sp.edit().putBoolean(P_WIPE, wipe.isChecked()).apply();
            }
        });
        box.addView(wipe);
        root.addView(box, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        search = new EditText(this);
        search.setSingleLine(true);
        search.setTextSize(13);
        search.setHint("搜索版本，如 3.16 / 3.1.1");
        search.setPadding(dp(12), dp(8), dp(12), dp(8));
        search.setBackground(Theme.ghost(this, 10));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable e) {
                render();
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(12);
        root.addView(search, slp);

        count = new TextView(this);
        count.setTextSize(11);
        count.setPadding(dp(2), dp(8), 0, dp(4));
        root.addView(count);

        ScrollView scroll = new ScrollView(this);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(listBox, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
    }

    private void paint() {
        // Theme.apply 之后统一补一次；新加的控件不走 XML，必须显式上色。
        View root = ((ViewGroup) findViewById(android.R.id.content)).getChildAt(0);
        if (root instanceof ViewGroup) {
            ((ViewGroup) root).setBackground(Theme.pageBackground(this));
        }
        int text = Theme.text(this);
        int sub = Theme.sub(this);
        int accent = Theme.accent(this);
        if (root instanceof ViewGroup) tintText((ViewGroup) root, text, sub, accent);
        if (state != null) state.setTextColor(sub);
        if (count != null) count.setTextColor(sub);
    }

    private void tintText(ViewGroup g, int text, int sub, int accent) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v instanceof Button) {
                ((Button) v).setTextColor(accent);
            } else if (v instanceof EditText) {
                ((EditText) v).setTextColor(text);
                ((EditText) v).setHintTextColor(sub);
            } else if (v instanceof CheckBox) {
                ((CheckBox) v).setTextColor(text);
            } else if (v instanceof TextView) {
                TextView t = (TextView) v;
                CharSequence s = t.getText();
                if (s != null && (s.toString().startsWith("内置历代") || s.toString().startsWith("容器是")
                        || s.toString().startsWith("搜索") || s.toString().startsWith("切换时"))) {
                    t.setTextColor(sub);
                } else {
                    t.setTextColor(text);
                }
            }
            if (v instanceof ViewGroup) tintText((ViewGroup) v, text, sub, accent);
        }
    }

    private void render() {
        if (listBox == null) return;
        listBox.removeAllViews();
        String q = search == null ? "" : search.getText().toString().trim().toLowerCase();
        int shown = 0;
        for (HistoryVersion v : all) {
            if (q.length() > 0) {
                String hay = (v.version + " " + v.file + " " + v.code).toLowerCase();
                if (!hay.contains(q)) continue;
            }
            listBox.addView(row(v));
            shown++;
        }
        if (count != null) count.setText(shown + " / " + all.size() + " 个版本");
        if (all.isEmpty()) {
            TextView t = new TextView(this);
            t.setText("assets/history 里没有找到 APK。");
            t.setTextSize(12);
            t.setTextColor(Theme.sub(this));
            t.setPadding(0, dp(12), 0, 0);
            listBox.addView(t);
        }
    }

    private View row(final HistoryVersion v) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(13), dp(11), dp(13), dp(11));
        card.setBackground(Theme.ghost(this, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(9);
        card.setLayoutParams(lp);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView ver = new TextView(this);
        ver.setText("v" + v.version);
        ver.setTextSize(15);
        ver.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        head.addView(ver, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView size = new TextView(this);
        size.setText(v.sizeText());
        size.setTextSize(11);
        head.addView(size);
        card.addView(head);

        TextView meta = new TextView(this);
        meta.setText(v.codeText() + " · " + v.file.replace("PenFix-", ""));
        meta.setTextSize(10);
        meta.setPadding(0, dp(3), 0, dp(8));
        card.addView(meta);

        Button go = ghost(last != null && last.equals(v.version) ? "再次安装" : "装进容器");
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View btn) {
                installVersion(v, (Button) btn);
            }
        });
        card.addView(go);

        Theme.applyTo(card);
        ver.setTextColor(Theme.text(this));
        size.setTextColor(Theme.sub(this));
        meta.setTextColor(Theme.sub(this));
        go.setTextColor(Theme.accent(this));
        return card;
    }

    private void refreshContainerState() {
        if (state == null) return;
        boolean installed = isContainerInstalled();
        boolean importable = hasImportActivity();
        if (!installed) {
            state.setText("未安装 · 首次切换需安装一次容器");
            state.setTextColor(Theme.sub(this));
            installContainer.setText("安装容器");
            openContainer.setEnabled(false);
            openContainer.setAlpha(0.45f);
        } else if (!importable) {
            state.setText("已安装但版本过旧 · 请重装容器");
            state.setTextColor(0xFFFFB86B);
            installContainer.setText("重装容器");
            openContainer.setEnabled(false);
            openContainer.setAlpha(0.45f);
        } else {
            state.setText("已安装 · 历史版本只隔离在这里");
            state.setTextColor(Theme.accent(this));
            installContainer.setText("重装容器");
            openContainer.setEnabled(true);
            openContainer.setAlpha(1f);
        }
    }

    private boolean isContainerInstalled() {
        try {
            getPackageManager().getPackageInfo(CONTAINER_PKG, 0);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    private boolean hasImportActivity() {
        try {
            getPackageManager().getActivityInfo(new ComponentName(CONTAINER_PKG, CONTAINER_IMPORT), 0);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    private void installVersion(final HistoryVersion v, final Button btn) {
        if (busy) return;
        if (!isContainerInstalled() || !hasImportActivity()) {
            toast("先安装/重装容器");
            installContainer();
            return;
        }
        busy = true;
        btn.setEnabled(false);
        btn.setText("准备…");
        state.setText("正在准备 v" + v.version + "…");
        state.setTextColor(Theme.sub(this));
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final File apk = HistoryStore.copyToCache(HistoryActivity.this, v);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            busy = false;
                            btn.setEnabled(true);
                            startImport(v, apk);
                        }
                    });
                } catch (final Throwable e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            busy = false;
                            btn.setEnabled(true);
                            btn.setText("装进容器");
                            fail("准备失败：" + brief(e));
                        }
                    });
                }
            }
        }, "penfix-history-copy").start();
    }

    private void startImport(HistoryVersion v, File apk) {
        Uri uri = HistoryFileProvider.uriFor(this, apk);
        Intent i = new Intent();
        i.setComponent(new ComponentName(CONTAINER_PKG, CONTAINER_IMPORT));
        i.setDataAndType(uri, APK_MIME);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        i.putExtra("package_name", "com.penfix");
        i.putExtra("wipe", wipe.isChecked());
        i.putExtra("launch", true);
        i.putExtra("label", "v" + v.version);
        try {
            startActivity(i);
            sp.edit().putString(P_LAST, v.version).apply();
            last = v.version;
            state.setText("已交给容器：v" + v.version);
            state.setTextColor(Theme.accent(this));
        } catch (Throwable e) {
            fail("容器入口不可用，请重装容器");
            installContainer();
        }
    }

    private void installContainer() {
        if (copyingContainer) return;
        copyingContainer = true;
        installContainer.setEnabled(false);
        state.setText("正在准备容器安装包…");
        state.setTextColor(Theme.sub(this));
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    File dir = new File(getCacheDir(), UpdateChecker.DIR);
                    if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("无法创建缓存目录");
                    File out = new File(dir, "PenFixContainer.apk");
                    copyAsset("container/PenFixContainer.apk", out);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            copyingContainer = false;
                            installContainer.setEnabled(true);
                            state.setText("请在系统安装器中确认安装容器");
                            state.setTextColor(Theme.accent(HistoryActivity.this));
                            openInstaller(out);
                        }
                    });
                } catch (final Throwable e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            copyingContainer = false;
                            installContainer.setEnabled(true);
                            fail("容器安装包准备失败：" + brief(e));
                        }
                    });
                }
            }
        }, "penfix-container-copy").start();
    }

    private void openInstaller(File apk) {
        try {
            Uri uri = UpdateFileProvider.uriFor(this, apk);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, APK_MIME);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable e) {
            toast("没有可用的系统安装器");
        }
    }

    private void openContainer() {
        try {
            Intent i = new Intent();
            i.setComponent(new ComponentName(CONTAINER_PKG, CONTAINER_HOME));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable e) {
            try {
                Intent i = getPackageManager().getLaunchIntentForPackage(CONTAINER_PKG);
                if (i != null) {
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                } else {
                    toast("容器没有启动入口");
                }
            } catch (Throwable e2) {
                toast("打不开容器");
            }
        }
    }

    private void copyAsset(String asset, File out) throws Exception {
        InputStream in = getAssets().open(asset);
        FileOutputStream os = new FileOutputStream(out);
        try {
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            os.flush();
        } finally {
            try { os.close(); } catch (Throwable ignored) {}
            try { in.close(); } catch (Throwable ignored) {}
        }
    }

    private void fail(String msg) {
        state.setText(msg);
        state.setTextColor(0xFFFF8FB1);
        toast(msg);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private static String brief(Throwable e) {
        String m = e.getMessage();
        if (m == null || m.length() == 0) m = e.getClass().getSimpleName();
        return m.length() > 100 ? m.substring(0, 100) : m;
    }

    private Button ghost(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTextColor(Theme.accent(this));
        b.setBackground(Theme.ghost(this, 12));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(14), 0, dp(14), 0);
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
        lp.rightMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
