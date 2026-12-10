package com.penfix;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import com.penfix.module.Module;
import com.penfix.module.ModuleInfo;
import com.penfix.module.ModuleManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 模块页：装模块、开模块、从仓库热更新。
 * 模块是独立 dex，换版本只换 jar，宿主不用重装。
 */
public class ModuleSection {

    public static final int REQ_MODULE = 73;

    private final Activity act;
    private final SharedPreferences sp;

    private TextView state;
    private EditText etRepo;
    private LinearLayout boxInstalled;
    private LinearLayout boxRemote;
    /** 最近一次拉到的仓库列表；卸载/本地装完就地重渲染，不用再联网。 */
    private java.util.List<ModuleInfo> lastRemote;

    private String openId;
    private ViewGroup openBox;
    private Module openMod;

    public ModuleSection(Activity a) {
        act = a;
        sp = a.getSharedPreferences(FloatingService.PREFS, Activity.MODE_PRIVATE);
    }

    public void bind(View root) {
        if (root == null) return;
        state = (TextView) root.findViewById(R.id.tv_module_state);
        etRepo = (EditText) root.findViewById(R.id.et_module_repo);
        boxInstalled = (LinearLayout) root.findViewById(R.id.module_installed);
        boxRemote = (LinearLayout) root.findViewById(R.id.module_remote);

        if (etRepo != null) {
            etRepo.setText(sp.getString(ModuleManager.P_REPO, ""));
            // 以前只在失焦时保存，点"刷新"按钮不算失焦，填的地址经常白填。
            // 现在边打边存（400ms 防抖），换页/杀进程都不丢。
            final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
            final Runnable save = new Runnable() {
                @Override
                public void run() {
                    saveRepo();
                }
            };
            etRepo.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
                @Override public void afterTextChanged(android.text.Editable e) {
                    h.removeCallbacks(save);
                    h.postDelayed(save, 400);
                }
            });
        }

        View refresh = root.findViewById(R.id.btn_module_refresh);
        if (refresh != null) refresh.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveRepo();
                refreshRemote();
            }
        });
        View local = root.findViewById(R.id.btn_module_local);
        if (local != null) local.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                try {
                    act.startActivityForResult(i, REQ_MODULE);
                } catch (Exception e) {
                    state("没有可用的文件选择器");
                }
            }
        });
        bindRgb(root);
        refreshInstalled();
    }

    /** 内置的 RGB 灯带：写 prefs 后走 ACTION_STYLE，悬浮窗那边立即重建描边。 */
    private void bindRgb(View root) {
        final Button toggle = (Button) root.findViewById(R.id.btn_rgb_toggle);
        final SeekBar sbW = (SeekBar) root.findViewById(R.id.sb_rgb_w);
        final SeekBar sbS = (SeekBar) root.findViewById(R.id.sb_rgb_speed);
        final TextView lW = (TextView) root.findViewById(R.id.tv_rgb_w_label);
        final TextView lS = (TextView) root.findViewById(R.id.tv_rgb_speed_label);
        if (toggle == null || sbW == null || sbS == null) return;

        final int accent = Theme.accent(act);
        android.content.res.ColorStateList tint = android.content.res.ColorStateList.valueOf(accent);
        sbW.setProgressTintList(tint);
        sbW.setThumbTintList(tint);
        sbS.setProgressTintList(tint);
        sbS.setThumbTintList(tint);

        final boolean[] on = {sp.getBoolean(FloatingService.P_RGB_ON, true)};
        int w = Math.max(1, Math.min(6, sp.getInt(FloatingService.P_RGB_W, 3)));
        int spd = Math.max(10, Math.min(200, sp.getInt(FloatingService.P_RGB_SPEED, 60)));
        sbW.setProgress(w - 1);
        sbS.setProgress(spd - 10);
        lW.setText("粗细 " + w + "dp");
        lS.setText("速度 " + spd + "%");
        toggle.setText(on[0] ? "灯带：开" : "灯带：关");
        toggle.setTextColor(on[0] ? accent : Theme.sub(act));

        toggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                on[0] = !on[0];
                sp.edit().putBoolean(FloatingService.P_RGB_ON, on[0]).apply();
                toggle.setText(on[0] ? "灯带：开" : "灯带：关");
                toggle.setTextColor(on[0] ? accent : Theme.sub(act));
                FloatingService.notifyStyle(act);
            }
        });

        sbW.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                int w = p + 1;
                lW.setText("粗细 " + w + "dp");
                sp.edit().putInt(FloatingService.P_RGB_W, w).apply();
                if (fromUser) FloatingService.notifyStyle(act);
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });

        sbS.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                int v = p + 10;
                lS.setText("速度 " + v + "%");
                sp.edit().putInt(FloatingService.P_RGB_SPEED, v).apply();
                if (fromUser) FloatingService.notifyStyle(act);
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });
    }

    private void saveRepo() {
        if (etRepo == null) return;
        String s = etRepo.getText().toString().trim();
        sp.edit().putString(ModuleManager.P_REPO, s).apply();
    }

    // ---------------- 已安装 ----------------

    public void refreshInstalled() {
        if (boxInstalled == null) return;
        boxInstalled.removeAllViews();
        if (sp.getBoolean("dev_mode", false)) {
            boxInstalled.addView(devTestCard());
            boxInstalled.addView(devEditorCard());
            boxInstalled.addView(devCapsuleCard());
            boxInstalled.addView(historyCard());
        }
        List<ModuleInfo> list = ModuleManager.installed(act);
        if (list.isEmpty()) {
            TextView t = hint("还没装模块。可以从仓库拉，也可以本地装 jar。");
            boxInstalled.addView(t);
            return;
        }
        for (final ModuleInfo m : list) {
            View row = installedRow(m);
            Theme.applyTo(row);
            boxInstalled.addView(row);
        }
    }


    /** 只在开发者模式出现：图形化排版，导出 PNG 给人照着写模块。 */
    private View devEditorCard() {
        LinearLayout card = card();
        LinearLayout head = new LinearLayout(act);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView title = new TextView(act);
        title.setText("模块 UI 编辑器");
        title.setTextSize(14);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        title.setTextColor(Theme.text(act));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        head.addView(title, tlp);

        TextView tag = new TextView(act);
        tag.setText("DEV");
        tag.setTextSize(9);
        tag.setTextColor(Theme.accent(act));
        tag.setBackground(Theme.ghost(act, 8));
        tag.setPadding(dp(7), dp(3), dp(7), dp(3));
        head.addView(tag);
        card.addView(head);

        TextView sub = new TextView(act);
        sub.setText("拖控件、套内置模板，导出 PNG 发我照做");
        sub.setTextSize(11);
        sub.setTextColor(Theme.sub(act));
        sub.setPadding(0, dp(6), 0, 0);
        card.addView(sub);

        Button open = ghost("打开编辑器");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
        lp.topMargin = dp(10);
        open.setLayoutParams(lp);
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    act.startActivity(new Intent(act, UiDesignActivity.class));
                } catch (Exception e) {
                    state("打不开编辑器：" + brief(e));
                }
            }
        });
        card.addView(open);
        Theme.applyTo(card);
        title.setTextColor(Theme.text(act));
        sub.setTextColor(Theme.sub(act));
        tag.setTextColor(Theme.accent(act));
        return card;
    }

    /** 开发者模式：三种岛动画（点弹出 / 交叉淡化 / 兼容）。 */
    private View devCapsuleCard() {
        LinearLayout card = card();
        LinearLayout head = new LinearLayout(act);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView title = new TextView(act);
        title.setText("胶囊动画");
        title.setTextSize(14);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        title.setTextColor(Theme.text(act));
        head.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView tag = new TextView(act);
        tag.setText("DEV");
        tag.setTextSize(9);
        tag.setTextColor(Theme.accent(act));
        tag.setBackground(Theme.ghost(act, 8));
        tag.setPadding(dp(7), dp(3), dp(7), dp(3));
        head.addView(tag);
        card.addView(head);

        TextView sub = new TextView(act);
        sub.setText("点弹出：收起成点、再从点弹出；交叉淡化：header/岛双向淡化（3.16.65）；兼容：收起成点，展开时交叉淡化。");
        sub.setTextSize(11);
        sub.setTextColor(Theme.sub(act));
        sub.setPadding(0, dp(6), 0, 0);
        card.addView(sub);

        final int[] mode = {FloatingService.islandAnimMode(act)};
        final String[] names = {"点弹出", "交叉淡化", "兼容"};
        final String[] tips = {
                "已切到点弹出：收起成点，再从点弹出",
                "已切到交叉淡化：3.16.65 的 header/岛双向淡化",
                "已切到兼容：收起成点，展开时交叉淡化"};
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(10);
        row.setLayoutParams(rlp);

        final Button[] btns = new Button[3];
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            final Button b = ghost(names[i]);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dp(38), 1f);
            if (i > 0) blp.leftMargin = dp(8);
            b.setLayoutParams(blp);
            b.setPadding(0, 0, 0, 0);
            b.setTextColor(i == mode[0] ? Theme.accent(act) : Theme.sub(act));
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    mode[0] = idx;
                    FloatingService.setIslandAnimMode(act, idx);
                    for (int k = 0; k < btns.length; k++) {
                        btns[k].setTextColor(k == idx ? Theme.accent(act) : Theme.sub(act));
                    }
                    state(tips[idx]);
                }
            });
            btns[i] = b;
            row.addView(b);
        }
        card.addView(row);

        Theme.applyTo(card);
        title.setTextColor(Theme.text(act));
        sub.setTextColor(Theme.sub(act));
        tag.setTextColor(Theme.accent(act));
        return card;
    }

    /** 开发者模式：测试卡，完整 dshgo-kit Demo + 整体 PenFix / Demo 装进容器。 */
    private View devTestCard() {
        LinearLayout card = card();
        LinearLayout head = new LinearLayout(act);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView title = new TextView(act);
        title.setText("测试");
        title.setTextSize(14);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        title.setTextColor(Theme.text(act));
        head.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView tag = new TextView(act);
        tag.setText("DEV");
        tag.setTextSize(9);
        tag.setTextColor(Theme.accent(act));
        tag.setBackground(Theme.ghost(act, 8));
        tag.setPadding(dp(7), dp(3), dp(7), dp(3));
        head.addView(tag);
        card.addView(head);

        TextView sub = new TextView(act);
        sub.setText("dshgo-kit 全部可用组件 · 完整 Demo 内置，也可把 Demo 或当前 PenFix 装进独立容器测试");
        sub.setTextSize(11);
        sub.setTextColor(Theme.sub(act));
        sub.setLineSpacing(0, 1.15f);
        sub.setPadding(0, dp(6), 0, 0);
        card.addView(sub);

        LinearLayout bar = new LinearLayout(act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(10);
        bar.setLayoutParams(blp);

        Button preview = ghost("完整 Demo");
        preview.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    act.startActivity(new Intent(act,
                            com.dshgo.uikit.demo.GalleryActivity.class));
                } catch (Throwable e) {
                    state("打不开完整 Demo：" + brief(e));
                }
            }
        });
        bar.addView(preview);

        Button install = ghost("装 Demo 进容器");
        install.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                installTestApk();
            }
        });
        bar.addView(install);
        card.addView(bar);

        LinearLayout bar2 = new LinearLayout(act);
        bar2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams b2lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        b2lp.topMargin = dp(8);
        bar2.setLayoutParams(b2lp);
        Button self = ghost("装当前 PenFix 进容器");
        self.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                installPenFixToContainer();
            }
        });
        bar2.addView(self);
        card.addView(bar2);

        Theme.applyTo(card);
        title.setTextColor(Theme.text(act));
        sub.setTextColor(Theme.sub(act));
        tag.setTextColor(Theme.accent(act));
        preview.setTextColor(Theme.accent(act));
        install.setTextColor(Theme.accent(act));
        self.setTextColor(Theme.accent(act));
        return card;
    }

    /** 把当前正在运行的 PenFix APK 复制出来，交给容器安装，作为整体测试环境。 */
    private void installPenFixToContainer() {
        if (!ensureContainer()) return;
        final File src = new File(act.getApplicationInfo().sourceDir);
        if (!src.isFile()) {
            state("读不到当前 PenFix 安装包");
            return;
        }
        state("正在准备 PenFix 测试包…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    File dir = new File(act.getCacheDir(), "history");
                    if (!dir.exists() && !dir.mkdirs()) {
                        throw new IllegalStateException("无法创建缓存目录");
                    }
                    String vn = "test";
                    try {
                        vn = act.getPackageManager().getPackageInfo(act.getPackageName(), 0).versionName;
                    } catch (Throwable ignored) {
                    }
                    final String version = vn;
                    final File out = new File(dir, "PenFix-" + version + "-self.apk");
                    copyFile(src, out);
                    act.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            startContainerImport(out, act.getPackageName(), "PenFix " + version);
                        }
                    });
                } catch (final Throwable e) {
                    act.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            state("PenFix 测试包准备失败：" + brief(e));
                        }
                    });
                }
            }
        }, "penfix-self-apk").start();
    }

    /** 容器没装或版本过旧时，转到历史版本页安装/重装；返回是否可以直接导入。 */
    private boolean ensureContainer() {
        if (isContainerInstalled() && hasContainerImport()) return true;
        state("先安装/重装一次 PenFix 容器");
        try {
            act.startActivity(new Intent(act, HistoryActivity.class));
        } catch (Throwable e) {
            state("打不开历史版本：" + brief(e));
        }
        return false;
    }

    /** 把缓存里的 APK 通过 content:// 交给 PenFix 容器安装并启动。 */
    private void startContainerImport(File apk, String target, String label) {
        try {
            Uri uri = HistoryFileProvider.uriFor(act, apk);
            Intent i = new Intent();
            i.setComponent(new ComponentName(
                    HistoryActivity.CONTAINER_PKG,
                    HistoryActivity.CONTAINER_IMPORT));
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_ACTIVITY_NEW_TASK);
            i.putExtra("package_name", target);
            i.putExtra("wipe", true);
            i.putExtra("launch", true);
            i.putExtra("label", label);
            act.startActivity(i);
            state("已交给容器：" + label);
        } catch (Throwable e) {
            state("容器入口不可用：" + brief(e));
        }
    }

    /**
     * 把 assets/container 里的 dshgo-kit 安装包交给 PenFix 容器。
     * 不调用系统 PackageInstaller，不写进真机应用列表；容器首次使用需先在历史版本页安装一次。
     */
    private void installTestApk() {
        if (!ensureContainer()) return;
        state("正在准备 UI Kit 安装包…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    File dir = new File(act.getCacheDir(), "history");
                    if (!dir.exists() && !dir.mkdirs()) {
                        throw new IllegalStateException("无法创建缓存目录");
                    }
                    final File apk = new File(dir, "dshgo-kit-demo-v0.3.3-theme.apk");
                    copyAsset("container/dshgo-kit-demo-v0.3.3-theme.apk", apk);
                    String pkg = "com.dshgo.uikit.demo.v022";
                    try {
                        PackageInfo pi = act.getPackageManager()
                                .getPackageArchiveInfo(apk.getAbsolutePath(), 0);
                        if (pi != null && pi.packageName != null) pkg = pi.packageName;
                    } catch (Throwable ignored) {
                    }
                    final String target = pkg;
                    act.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            startContainerImport(apk, target, "UI Kit 测试");
                        }
                    });
                } catch (final Throwable e) {
                    act.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            state("安装包准备失败：" + brief(e));
                        }
                    });
                }
            }
        }, "penfix-test-apk").start();
    }

    private void copyAsset(String asset, File out) throws Exception {
        InputStream in = act.getAssets().open(asset);
        FileOutputStream os = new FileOutputStream(out);
        try {
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            os.flush();
        } finally {
            try {
                os.close();
            } catch (Throwable ignored) {
            }
            try {
                in.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private void copyFile(File src, File out) throws Exception {
        InputStream in = new java.io.FileInputStream(src);
        FileOutputStream os = new FileOutputStream(out);
        try {
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            os.flush();
        } finally {
            try {
                os.close();
            } catch (Throwable ignored) {
            }
            try {
                in.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private boolean isContainerInstalled() {
        try {
            act.getPackageManager().getPackageInfo(HistoryActivity.CONTAINER_PKG, 0);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    private boolean hasContainerImport() {
        try {
            act.getPackageManager().getActivityInfo(new ComponentName(
                    HistoryActivity.CONTAINER_PKG, HistoryActivity.CONTAINER_IMPORT), 0);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    /** 开发者模式：历代 APK 列表，只装进独立容器，不碰真机。 */
    private View historyCard() {
        LinearLayout card = card();
        LinearLayout head = new LinearLayout(act);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView title = new TextView(act);
        title.setText("历史版本");
        title.setTextSize(14);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        title.setTextColor(Theme.text(act));
        head.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView tag = new TextView(act);
        tag.setText("DEV");
        tag.setTextSize(9);
        tag.setTextColor(Theme.accent(act));
        tag.setBackground(Theme.ghost(act, 8));
        tag.setPadding(dp(7), dp(3), dp(7), dp(3));
        head.addView(tag);
        card.addView(head);

        TextView sub = new TextView(act);
        sub.setText("内置 " + HistoryStore.load(act).size() + " 个 APK，选版本装进独立容器；不调用系统安装器");
        sub.setTextSize(11);
        sub.setTextColor(Theme.sub(act));
        sub.setPadding(0, dp(6), 0, 0);
        card.addView(sub);

        Button open = ghost("打开版本库");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
        lp.topMargin = dp(10);
        open.setLayoutParams(lp);
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    act.startActivity(new Intent(act, HistoryActivity.class));
                } catch (Throwable e) {
                    state("打不开历史版本：" + brief(e));
                }
            }
        });
        card.addView(open);
        Theme.applyTo(card);
        title.setTextColor(Theme.text(act));
        sub.setTextColor(Theme.sub(act));
        tag.setTextColor(Theme.accent(act));
        open.setTextColor(Theme.accent(act));
        return card;
    }

    private View installedRow(final ModuleInfo m) {
        LinearLayout card = card();
        LinearLayout head = new LinearLayout(act);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView title = new TextView(act);
        title.setText(m.label());
        title.setTextSize(13);
        title.setTextColor(Theme.text(act));
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(title);

        TextView ver = new TextView(act);
        ver.setText("v" + m.version);
        ver.setTextSize(12);
        ver.setTextColor(Theme.sub(act));
        head.addView(ver);
        card.addView(head);

        LinearLayout bar = new LinearLayout(act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(10);
        bar.setLayoutParams(blp);

        final boolean inPage = ModuleManager.isPage(act, m);
        final boolean overlayOnly = !inPage && ModuleManager.isOverlay(act, m);
        final Button open = ghost(overlayOnly ? "挂到悬浮窗" : "打开");
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (overlayOnly) {
                    FloatingService.reloadModules(act);
                    state(m.label() + " 是悬浮窗模块，已请求重挂");
                    return;
                }
                if (m.id.equals(openId)) {
                    closeModule();
                    open.setText("打开");
                    state("已收起 " + m.label());
                } else {
                    boolean ok = openModule(m, (LinearLayout) v.getTag());
                    open.setText(ok ? "收起" : "打开");
                }
            }
        });
        bar.addView(open);

        Button del = ghost("卸载");
        del.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (m.id.equals(openId)) closeModule();
                ModuleManager.uninstall(act, m.id);
                state("已卸载 " + m.label());
                refreshInstalled();
                rerenderRemote();
                FloatingService.reloadModules(act);
            }
        });
        bar.addView(del);

        // 悬浮窗模块给一个开关：关掉只是不在悬浮窗显示，不用卸载
        if (ModuleManager.isOverlay(act, m)) {
            final boolean[] on = {ModuleManager.overlayEnabled(act, m.id)};
            final Button sw = ghost(on[0] ? "悬浮窗：开" : "悬浮窗：关");
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.leftMargin = dp(8);
            sw.setLayoutParams(slp);
            sw.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    on[0] = !on[0];
                    ModuleManager.setOverlayEnabled(act, m.id, on[0]);
                    sw.setText(on[0] ? "悬浮窗：开" : "悬浮窗：关");
                    FloatingService.reloadModules(act);
                    state(m.label() + (on[0] ? " 已显示在悬浮窗" : " 已从悬浮窗移除"));
                }
            });
            bar.addView(sw);
        }
        // 实现了 WindowModule 的模块：可以自己开一个独立悬浮窗（3.16.9）
        if (ModuleManager.isWindow(act, m)) {
            final boolean[] won = {ModuleManager.windowEnabled(act, m.id)};
            final Button wb = ghost(won[0] ? "独立窗：开" : "独立窗：关");
            LinearLayout.LayoutParams wlp2 = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wlp2.leftMargin = dp(8);
            wb.setLayoutParams(wlp2);
            wb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!won[0] && !FloatingService.enabled(act)) {
                        state("先在设置里打开悬浮窗总开关");
                        return;
                    }
                    won[0] = !won[0];
                    ModuleManager.setWindowEnabled(act, m.id, won[0]);
                    wb.setText(won[0] ? "独立窗：开" : "独立窗：关");
                    FloatingService.reloadModules(act);
                    state(m.label() + (won[0] ? " 已开独立窗" : " 独立窗已关"));
                }
            });
            bar.addView(wb);
        }
        card.addView(bar);

        LinearLayout host = new LinearLayout(act);
        host.setOrientation(LinearLayout.VERTICAL);
        card.addView(host);
        open.setTag(host);
        Theme.applyTo(card);
        return card;
    }

    // ---------------- 远端 ----------------

    private void refreshRemote() {
        if (boxRemote == null) return;
        boxRemote.removeAllViews();
        boxRemote.addView(hint("正在拉仓库…"));
        final String repo = ModuleManager.repo(act);
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<ModuleInfo> list = ModuleManager.fetchIndex(act, repo);
                    act.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            renderRemote(list);
                            state("仓库有 " + list.size() + " 个模块");
                        }
                    });
                } catch (final Exception e) {
                    act.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            boxRemote.removeAllViews();
                            boxRemote.addView(hint("拉取失败：" + brief(e)));
                            state("仓库拉取失败");
                        }
                    });
                }
            }
        }, "penfix-mod-index").start();
    }

    private void renderRemote(List<ModuleInfo> list) {
        lastRemote = list;
        boxRemote.removeAllViews();
        if (list.isEmpty()) {
            boxRemote.addView(hint("仓库里没有模块。"));
            return;
        }
        Map<String, Integer> inst = new HashMap<String, Integer>();
        for (ModuleInfo i : ModuleManager.installed(act)) inst.put(i.id, i.version);
        for (final ModuleInfo m : list) {
            Integer cur = inst.get(m.id);
            View row = remoteRow(m, cur == null ? 0 : cur);
            Theme.applyTo(row);
            boxRemote.addView(row);
        }
    }

    /** 已装/卸载后只重画远端卡片，不再拉一次网络。 */
    private void rerenderRemote() {
        if (boxRemote == null) return;
        if (lastRemote == null) {
            refreshRemote();
        } else {
            renderRemote(lastRemote);
        }
    }

    private View remoteRow(final ModuleInfo m, final int installedVer) {
        LinearLayout card = card();
        TextView title = new TextView(act);
        title.setText(m.label() + "  v" + m.version);
        title.setTextSize(13);
        title.setTextColor(Theme.text(act));
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        card.addView(title);

        TextView sub = new TextView(act);
        sub.setText(m.id + (m.size > 0 ? " · " + (m.size / 1024) + " KB" : ""));
        sub.setTextSize(11);
        sub.setTextColor(Theme.sub(act));
        sub.setPadding(0, dp(4), 0, 0);
        card.addView(sub);

        Button install = ghost("安装");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
        lp.topMargin = dp(10);
        install.setLayoutParams(lp);
        if (installedVer >= m.version) {
            install.setText("已安装");
            install.setEnabled(false);
        } else if (installedVer > 0) {
            install.setText("更新到 v" + m.version);
        }
        install.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                install.setText("下载…");
                install.setEnabled(false);
                downloadAndInstall(m, install);
            }
        });
        card.addView(install);
        Theme.applyTo(card);
        return card;
    }

    private void downloadAndInstall(final ModuleInfo m, final Button btn) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    ModuleInfo got = ModuleManager.download(act, m, new ModuleManager.Progress() {
                        @Override
                        public void onProgress(final int pct) {
                            act.runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    btn.setText(pct + "%");
                                }
                            });
                        }
                    });
                    final String msg = "已装 " + got.label() + " v" + got.version;
                    act.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            state(msg);
                            refreshInstalled();
                            rerenderRemote();
                            FloatingService.reloadModules(act);
                        }
                    });
                } catch (final Exception e) {
                    act.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            btn.setText("安装");
                            btn.setEnabled(true);
                            state("安装失败：" + brief(e));
                        }
                    });
                }
            }
        }, "penfix-mod-dl").start();
    }

    // ---------------- 本地安装 ----------------

    public void onActivityResult(int req, int res, Intent data) {
        if (req != REQ_MODULE || res != Activity.RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        state("正在安装本地模块…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    File tmp = new File(act.getCacheDir(), "local_module.jar");
                    InputStream in = act.getContentResolver().openInputStream(uri);
                    FileOutputStream out = new FileOutputStream(tmp);
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    out.close();
                    in.close();
                    final ModuleInfo m = ModuleManager.install(act, tmp, "");
                    tmp.delete();
                    act.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            state("已装 " + m.label() + " v" + m.version);
                            refreshInstalled();
                            rerenderRemote();
                            FloatingService.reloadModules(act);
                        }
                    });
                } catch (final Exception e) {
                    act.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            state("安装失败：" + brief(e));
                        }
                    });
                }
            }
        }, "penfix-mod-local").start();
    }

    // ---------------- 打开 / 收起 ----------------

    private boolean openModule(ModuleInfo m, LinearLayout host) {
        if (host == null) return false;
        closeModule();
        try {
            Module mod = ModuleManager.load(act, m);
            mod.mount(act, host);
            Theme.applyTo(host);
            openId = m.id;
            openBox = host;
            openMod = mod;
            state("已打开 " + m.label() + " v" + m.version);
            return true;
        } catch (Throwable t) {
            host.removeAllViews();
            state("加载失败：" + t.getClass().getSimpleName() + " · " + brief(t));
            return false;
        }
    }

    private void closeModule() {
        if (openMod != null) {
            try {
                openMod.unmount();
            } catch (Throwable ignored) {
            }
        }
        if (openBox != null) openBox.removeAllViews();
        openMod = null;
        openBox = null;
        openId = null;
    }

    // ---------------- 小工具 ----------------

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(act);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundResource(R.drawable.bg_card);
        int p = dp(14);
        c.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        c.setLayoutParams(lp);
        return c;
    }

    private Button ghost(String text) {
        Button b = new Button(act);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTextColor(Theme.text(act));
        b.setBackground(Theme.ghost(act, 14));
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

    private TextView hint(String s) {
        TextView t = new TextView(act);
        t.setText(s);
        t.setTextSize(12);
        t.setTextColor(Theme.sub(act));
        t.setPadding(0, dp(10), 0, dp(2));
        return t;
    }

    private void state(String s) {
        if (state != null) state.setText(s);
    }

    private static String brief(Throwable e) {
        String m = e.getMessage();
        if (m == null || m.length() == 0) m = e.getClass().getSimpleName();
        return m.length() > 80 ? m.substring(0, 80) : m;
    }

    private int dp(int v) {
        return Math.round(v * act.getResources().getDisplayMetrics().density);
    }
}
