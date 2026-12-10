package com.penfix;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.net.Uri;
import android.os.Process;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** 设置页：悬浮窗配色 / 背景图 / 参数 / 关于。 */
public class SettingsSection {

    public static final int REQ_BG = 72;
    static final String BG_FILE = "win_bg.png";
    /** 更新公告是否展开；默认折叠，只露最近三条。 */
    static final String P_CL_OPEN = "changelog_open";
    private static final int CL_COLLAPSED_LINES = 3;

    private TextView tvChangelog;
    private TextView tvClToggle;

    private static final int[] PRESET = FloatingService.PRESETS;
    private static final String[] PRESET_NAME = FloatingService.PRESET_NAMES;

    private final Activity act;
    private final SharedPreferences sp;
    private View[] swatches = new View[0];
    private TextView tvPalette;
    private TextView tvBgState;
    private ImageView ivPreview;
    private int selected = 0;

    public SettingsSection(Activity a) {
        act = a;
        sp = a.getSharedPreferences(FloatingService.PREFS, Activity.MODE_PRIVATE);
    }

    public void bind(View root) {
        if (root == null) return;

        swatches = new View[]{
                root.findViewById(R.id.sw_0), root.findViewById(R.id.sw_1),
                root.findViewById(R.id.sw_2), root.findViewById(R.id.sw_3)};
        tvPalette = (TextView) root.findViewById(R.id.tv_palette_name);
        selected = sp.getInt(FloatingService.P_WIN_PRESET, 0);
        if (selected < 0 || selected >= PRESET.length) selected = 0;

        for (int i = 0; i < swatches.length; i++) {
            final int idx = i;
            swatches[i].setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selected = idx;
                    sp.edit().putInt(FloatingService.P_WIN_PRESET, idx).apply();
                    paintSwatches();

        final EditText etBase = (EditText) root.findViewById(R.id.et_base);
        int curBase = sp.getInt(FloatingService.P_WIN_BASE, 0);
        if (curBase != 0) etBase.setText(String.format("#%06X", curBase & 0xFFFFFF));
        root.findViewById(R.id.btn_apply_base).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String raw = etBase.getText().toString().trim();
                if (raw.length() == 0) {
                    sp.edit().putInt(FloatingService.P_WIN_BASE, 0).apply();
                    toast("已恢复预设底板");
                } else {
                    Integer c = parse(raw);
                    if (c == null) {
                        toast("颜色要写成 #RRGGBB");
                        return;
                    }
                    sp.edit().putInt(FloatingService.P_WIN_BASE, c).apply();
                    etBase.setText(String.format("#%06X", c & 0xFFFFFF));
                    toast("底板色已应用");
                }
                paintSwatches();
                FloatingService.notifyStyle(act);
            }
        });
                    FloatingService.notifyStyle(act);
                    toast("配色：" + PRESET_NAME[idx]);
                }
            });
        }
        paintSwatches();

        final EditText etOn = (EditText) root.findViewById(R.id.et_on);
        final EditText etOff = (EditText) root.findViewById(R.id.et_off);
        etOn.setText(String.format("#%06X", sp.getInt(FloatingService.P_ON_COLOR, 0x3DDC97) & 0xFFFFFF));
        etOff.setText(String.format("#%06X", sp.getInt(FloatingService.P_OFF_COLOR, 0xF08A5D) & 0xFFFFFF));
        root.findViewById(R.id.btn_apply_color).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Integer on = parse(etOn.getText().toString());
                Integer off = parse(etOff.getText().toString());
                if (on == null || off == null) {
                    toast("颜色要写成 #RRGGBB");
                    return;
                }
                sp.edit().putInt(FloatingService.P_ON_COLOR, on)
                        .putInt(FloatingService.P_OFF_COLOR, off).apply();
                etOn.setText(String.format("#%06X", on & 0xFFFFFF));
                etOff.setText(String.format("#%06X", off & 0xFFFFFF));
                FloatingService.notifyStyle(act);
                toast("状态色已应用");
            }
        });

        tvBgState = (TextView) root.findViewById(R.id.tv_bg_state);
        ivPreview = (ImageView) root.findViewById(R.id.iv_bg_preview);
        refreshBgState();
        root.findViewById(R.id.btn_bg_pick).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickBg();
            }
        });
        root.findViewById(R.id.btn_bg_clear).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new File(act.getFilesDir(), BG_FILE).delete();
                sp.edit().putBoolean(FloatingService.P_WIN_BG, false).apply();
                refreshBgState();
                FloatingService.notifyStyle(act);
                toast("已清除背景图");
            }
        });

        bindFloatingParams(root);

        bindTheme(root);

        TextView ver = (TextView) root.findViewById(R.id.tv_version);
        String vn = "—";
        try {
            vn = act.getPackageManager().getPackageInfo(act.getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        ver.setText("当前版本 " + vn);
        TextView gh = (TextView) root.findViewById(R.id.tv_github);
        gh.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Changelog.GITHUB)));
                } catch (Exception e) {
                    toast(Changelog.GITHUB);
                }
            }
        });
        final TextView upState = (TextView) root.findViewById(R.id.tv_update_state);
        final EditText etUp = (EditText) root.findViewById(R.id.et_update_base);
        if (etUp != null) etUp.setText(sp.getString(UpdateChecker.P_BASE, ""));
        root.findViewById(R.id.btn_check_update).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (etUp != null) {
                    sp.edit().putString(UpdateChecker.P_BASE,
                            etUp.getText().toString().trim()).apply();
                }
                UpdateChecker.check(act, upState);
            }
        });
        bindChangelog(root);

        bindQuit(root);
    }

    /** 更新公告默认折叠成三行，点标题行的按钮或公告本身展开 / 收起，状态记住。 */
    private void bindChangelog(View root) {
        tvChangelog = (TextView) root.findViewById(R.id.tv_changelog);
        tvClToggle = (TextView) root.findViewById(R.id.tv_cl_toggle);
        if (tvChangelog == null || tvClToggle == null) return;
        tvChangelog.setText(Changelog.all());
        // 日间底色下薄荷绿对比度不够，按钮字色按主题取强调色。
        tvClToggle.setTextColor(Theme.accent(act));
        View.OnClickListener l = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setChangelogOpen(!sp.getBoolean(P_CL_OPEN, false));
            }
        };
        tvClToggle.setOnClickListener(l);
        tvChangelog.setOnClickListener(l);
        applyChangelogState();
    }

    /** @param open true 展开；写盘并刷新，设置页未绑定时只记状态。 */
    public void setChangelogOpen(boolean open) {
        sp.edit().putBoolean(P_CL_OPEN, open).apply();
        if (tvChangelog != null) applyChangelogState();
    }

    private void applyChangelogState() {
        boolean open = sp.getBoolean(P_CL_OPEN, false);
        tvChangelog.setMaxLines(open ? Integer.MAX_VALUE : CL_COLLAPSED_LINES);
        tvClToggle.setText(open ? "收起" : "展开");
    }

    /** 设置页最底部的兜底退出：停掉所有常驻服务，再用 root force-stop 清进程。 */
    private void bindQuit(View root) {
        View btn = root.findViewById(R.id.btn_quit);
        if (btn == null) return;
        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmQuit();
            }
        });
    }

    private void confirmQuit() {
        new AlertDialog.Builder(act)
                .setTitle("完全退出 PenFix")
                .setMessage("会停止悬浮窗、键映射和播放器，并结束当前进程。下次打开需要重新启动悬浮窗。")
                .setPositiveButton("完全退出", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        quitCompletely();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void quitCompletely() {
        final String pkg = act.getPackageName();

        // 先关总开关：即使系统稍后重启服务，onCreate/onStartCommand 也会直接收尾。
        sp.edit().putBoolean(FloatingService.P_ENABLED, false).apply();
        KbConfig.setWantRun(act, false);
        try {
            Player.stop(act);
        } catch (Throwable ignored) {
        }

        // 通知已在跑的服务收尾；stopService 负责兜底移除 overlay / 前台通知。
        try {
            Intent fs = new Intent(act, FloatingService.class);
            fs.setAction(FloatingService.ACTION_STOP);
            act.startService(fs);
        } catch (Throwable ignored) {
        }
        act.stopService(new Intent(act, FloatingService.class));

        try {
            Intent kb = new Intent(act, KbService.class);
            kb.setAction(KbService.ACTION_STOP);
            act.startService(kb);
        } catch (Throwable ignored) {
        }
        act.stopService(new Intent(act, KbService.class));
        act.stopService(new Intent(act, PlayerService.class));

        // 先把最近任务里的卡片移除；root force-stop 只负责杀进程，不保证清任务栈。
        try {
            act.finishAndRemoveTask();
        } catch (Throwable ignored) {
        }

        toast("正在完全退出…");

        new Thread(new Runnable() {
            @Override
            public void run() {
                // root 下用 am force-stop 走系统级清理，连带取消粘性重启；
                // 没有 root 或命令失败时，退回结束自身进程。
                try {
                    if (RootShell.hasRoot()) {
                        RootShell.exec("am force-stop " + pkg, 8000);
                    }
                } catch (Throwable ignored) {
                }
                act.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            act.finishAndRemoveTask();
                        } catch (Throwable ignored) {
                        }
                        Process.killProcess(Process.myPid());
                    }
                });
            }
        }).start();
    }

    private void bindFloatingParams(View root) {
        final Switch sw = (Switch) root.findViewById(R.id.sw_split);
        final TextView hint = (TextView) root.findViewById(R.id.tv_split_hint);
        final LinearLayout box = (LinearLayout) root.findViewById(R.id.win_params_box);
        if (sw == null || box == null) return;
        sw.setChecked(FloatingService.splitOn(act));
        sw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                sp.edit().putBoolean(FloatingService.P_SPLIT, isChecked).apply();
                refreshFloatingParams(box, hint);
                FloatingService.notifyStyle(act);
            }
        });
        refreshFloatingParams(box, hint);
    }

    private void refreshFloatingParams(LinearLayout box, TextView hint) {
        box.removeAllViews();
        boolean split = FloatingService.splitOn(act);
        if (hint != null) {
            hint.setText(split
                    ? "收起 / 展开 / 灵动岛各自独立；圆角范围 0–150dp。"
                    : "展开与灵动岛跟随悬浮窗；灵动岛宽度保持 168dp。");
        }

        int masterW = sp.getInt(FloatingService.P_WIN_W, 240);
        int masterR = FloatingService.winRadius(act);
        int masterA = FloatingService.winAlpha(act);

        if (!split) {
            addParamGroup(box, "悬浮窗（收起 / 展开共用）");
            addSlider(box, "宽度", "dp", FloatingService.P_WIN_W,
                    masterW, 180, 340);
            addSlider(box, "圆角", "dp", FloatingService.P_WIN_R,
                    masterR, 0, 150);
            addSlider(box, "不透明度", "%", FloatingService.P_WIN_ALPHA,
                    masterA, 20, 100);
        } else {
            addParamGroup(box, "悬浮窗 · 收起");
            addSlider(box, "宽度", "dp", FloatingService.P_WIN_W,
                    masterW, 180, 340);
            addSlider(box, "圆角", "dp", FloatingService.P_WIN_R,
                    masterR, 0, 150);
            addSlider(box, "不透明度", "%", FloatingService.P_WIN_ALPHA,
                    masterA, 20, 100);

            addParamGroup(box, "悬浮窗 · 展开");
            addSlider(box, "宽度", "dp", FloatingService.P_EXP_W,
                    sp.getInt(FloatingService.P_EXP_W, masterW), 180, 340);
            addSlider(box, "圆角", "dp", FloatingService.P_EXP_R,
                    sp.getInt(FloatingService.P_EXP_R, masterR), 0, 150);
            addSlider(box, "不透明度", "%", FloatingService.P_EXP_A,
                    sp.getInt(FloatingService.P_EXP_A, masterA), 20, 100);

            addParamGroup(box, "灵动岛");
            addSlider(box, "宽度", "dp", FloatingService.P_ISL_W,
                    sp.getInt(FloatingService.P_ISL_W, FloatingService.ISLAND_W_DP), 120, 340);
            addSlider(box, "圆角", "dp", FloatingService.P_ISL_R,
                    sp.getInt(FloatingService.P_ISL_R, masterR), 0, 150);
            addSlider(box, "不透明度", "%", FloatingService.P_ISL_A,
                    sp.getInt(FloatingService.P_ISL_A, masterA), 20, 100);
        }

        addParamGroup(box, "顶部吸附");
        addSnapDelaySlider(box);
    }

    /** 两个等待都用 0.1s 步长，0 表示立即收岛。 */
    private void addSnapDelaySlider(LinearLayout box) {
        addDelaySlider(box, "移动后等待", FloatingService.P_SNAP_DELAY,
                FloatingService.snapDelayMs(act), 2000);
        addDelaySlider(box, "点击追加", FloatingService.P_SNAP_CLICK_EXTRA,
                FloatingService.snapClickExtraMs(act), 3000);

        TextView note = new TextView(act);
        note.setText("拖到顶部中间静默「移动后等待」后吸附；只点击、位置没变时再追加「点击追加」。0 为立即。");
        note.setTextSize(11);
        note.setTextColor(act.getResources().getColor(R.color.text_2));
        note.setPadding(0, 0, 0, dp(4));
        box.addView(note);
    }

    private void addDelaySlider(LinearLayout box, String label, final String key,
                                int ms, int maxMs) {
        final int step = 100;
        final int maxStep = Math.max(0, maxMs / step);
        int progress = Math.max(0, Math.min(maxStep, Math.round(ms / (float) step)));

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(4), 0, dp(2));

        LinearLayout top = new LinearLayout(act);
        top.setOrientation(LinearLayout.HORIZONTAL);
        TextView name = new TextView(act);
        name.setText(label);
        name.setTextSize(12);
        name.setTextColor(act.getResources().getColor(R.color.text_2));
        top.addView(name, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView val = new TextView(act);
        val.setText(delayLabel(progress * step));
        val.setTextSize(12);
        val.setTextColor(Theme.accent(act));
        top.addView(val);
        row.addView(top);

        SeekBar bar = new SeekBar(act);
        bar.setMax(maxStep);
        bar.setProgress(progress);
        bar.setPadding(0, dp(2), 0, dp(2));
        int accent = Theme.accent(act);
        bar.setProgressTintList(ColorStateList.valueOf(accent));
        bar.setThumbTintList(ColorStateList.valueOf(accent));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int p, boolean fromUser) {
                int delay = p * step;
                val.setText(delayLabel(delay));
                sp.edit().putInt(key, delay).apply();
            }
            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }
            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        row.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(34)));
        box.addView(row);
    }

    private String delayLabel(int ms) {
        if (ms <= 0) return "立即";
        return String.format(java.util.Locale.US, "%.1fs", ms / 1000f);
    }

    private void addParamGroup(LinearLayout box, String title) {
        TextView t = new TextView(act);
        t.setText(title);
        t.setTextSize(12);
        t.setTextColor(Theme.accent(act));
        t.setPadding(0, dp(12), 0, dp(2));
        box.addView(t);
    }

    private void addSlider(LinearLayout box, String label, String unit,
                           final String key, int value, final int min, final int max) {
        final int v = Math.max(min, Math.min(max, value));
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(4), 0, dp(2));

        LinearLayout top = new LinearLayout(act);
        top.setOrientation(LinearLayout.HORIZONTAL);
        TextView name = new TextView(act);
        name.setText(label);
        name.setTextSize(12);
        name.setTextColor(act.getResources().getColor(R.color.text_2));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        top.addView(name, nlp);

        final TextView val = new TextView(act);
        val.setText(v + unit);
        val.setTextSize(12);
        val.setTextColor(Theme.accent(act));
        top.addView(val);
        row.addView(top);

        SeekBar bar = new SeekBar(act);
        bar.setMax(max - min);
        bar.setProgress(v - min);
        bar.setPadding(0, dp(2), 0, dp(2));
        int accent = Theme.accent(act);
        bar.setProgressTintList(ColorStateList.valueOf(accent));
        bar.setThumbTintList(ColorStateList.valueOf(accent));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int nv = min + progress;
                val.setText(nv + unit);
                sp.edit().putInt(key, nv).apply();
            }
            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }
            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                FloatingService.notifyStyle(act);
            }
        });
        row.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(34)));
        box.addView(row);
    }

    private void paintSwatches() {
        int customBase = sp.getInt(FloatingService.P_WIN_BASE, 0);
        for (int i = 0; i < swatches.length; i++) {
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(PRESET[i]);
            boolean on = customBase == 0 && i == selected;
            g.setStroke(dp(on ? 2 : 1),
                    on ? Theme.accent(act) : act.getResources().getColor(R.color.border));
            swatches[i].setBackground(g);
            swatches[i].setSelected(on);
        }
        if (tvPalette != null) {
            if (customBase != 0) {
                tvPalette.setText(String.format("自定义 %06X", customBase & 0xFFFFFF));
            } else {
                tvPalette.setText(PRESET_NAME[selected] + "（预设 " + (selected + 1) + "/4）");
            }
        }
    }

    private void pickBg() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        try {
            act.startActivityForResult(i, REQ_BG);
        } catch (Exception e) {
            toast("没有可用的图片选择器");
        }
    }

    /** Activity 转发 onActivityResult 过来。 */
    public void onActivityResult(int req, int res, Intent data) {
        if (req != REQ_BG || res != Activity.RESULT_OK || data == null || data.getData() == null) return;
        try {
            java.io.File dst = new java.io.File(act.getFilesDir(), BG_FILE);
            saveScaled(data.getData(), dst, 1600);
            if (!dst.exists() || dst.length() == 0) throw new Exception("写入为空");
            if (FloatingService.winAlpha(act) > 80) {
                // 底板太实会把整张图压成一片纯色，导入时顺手降到能看见
                sp.edit().putInt(FloatingService.P_WIN_ALPHA, 50).apply();
            }
            sp.edit().putBoolean(FloatingService.P_WIN_BG, true).apply();
            refreshBgState();
            FloatingService.notifyStyle(act);
            toast("背景图已更新，悬浮窗立即生效");
        } catch (Exception e) {
            sp.edit().putBoolean(FloatingService.P_WIN_BG, false).apply();
            refreshBgState();
            toast("读取图片失败：" + e.getMessage());
        }
    }

    /** 大图先按 2 的幂次降采样再存，避免 decodeFile 直接 OOM 后静默回退成纯色。 */
    private void saveScaled(Uri uri, File dst, int max) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        InputStream in0 = act.getContentResolver().openInputStream(uri);
        BitmapFactory.decodeStream(in0, null, o);
        if (in0 != null) in0.close();
        int sample = 1;
        while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= max) sample *= 2;

        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        o2.inPreferredConfig = Bitmap.Config.ARGB_8888;
        InputStream in = act.getContentResolver().openInputStream(uri);
        Bitmap bmp = BitmapFactory.decodeStream(in, null, o2);
        if (in != null) in.close();
        if (bmp == null) throw new Exception("解码失败");

        FileOutputStream out = new FileOutputStream(dst);
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
        out.close();
        bmp.recycle();
    }

    private void refreshBgState() {
        if (tvBgState == null) return;
        boolean on = hasBg();
        tvBgState.setText(on ? "当前：自定义背景图（已生效）" : "当前：无背景图，使用纯色底板");
        if (ivPreview != null) {
            if (on) {
                File f = new File(act.getFilesDir(), BG_FILE);
                Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath());
                if (b != null) {
                    ivPreview.setImageBitmap(b);
                    ivPreview.setVisibility(View.VISIBLE);
                } else {
                    ivPreview.setVisibility(View.GONE);
                }
            } else {
                ivPreview.setImageDrawable(null);
                ivPreview.setVisibility(View.GONE);
            }
        }
    }

    // ---------------- 主题 ----------------

    private void bindTheme(View root) {
        LinearLayout row = (LinearLayout) root.findViewById(R.id.theme_row);
        final int cur = Theme.id(act);
        if (row != null) {
            row.removeAllViews();
            for (int i = 0; i < Theme.NAMES.length; i++) {
                final int idx = i;
                LinearLayout item = new LinearLayout(act);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
                item.setPadding(dp(3), dp(2), dp(3), dp(2));

                View sw = new View(act);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(34), dp(34));
                sw.setLayoutParams(slp);
                GradientDrawable g = new GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM, Theme.swatch(idx, Theme.dark(act)));
                g.setCornerRadius(dp(10));
                g.setStroke(dp(idx == cur ? 2 : 1),
                        idx == cur ? Theme.accent(act) : act.getResources().getColor(R.color.border));
                sw.setBackground(g);

                TextView name = new TextView(act);
                name.setText(Theme.NAMES[i]);
                name.setTextSize(9);
                name.setPadding(0, dp(5), 0, 0);
                name.setTextColor(idx == cur ? Theme.accent(act)
                        : act.getResources().getColor(R.color.text_3));

                item.addView(sw);
                item.addView(name);
                item.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        sp.edit().putInt(Theme.P_ID, idx).apply();
                        act.recreate();
                    }
                });
                row.addView(item);
            }
        }

        final ViewGroup segHost = (ViewGroup) root.findViewById(R.id.seg_host);
        if (segHost != null) {
            final int curMode = Theme.mode(act);
            segHost.removeAllViews();
            com.dshgo.uikit.widget.SegmentedControl seg =
                    new com.dshgo.uikit.widget.SegmentedControl(act);
            seg.setItems("跟随系统", "浅色", "深色");
            seg.setSelectedIndex(curMode, false);
            seg.setOnSegmentChangeListener(
                    new com.dshgo.uikit.widget.SegmentedControl.OnSegmentChangeListener() {
                        @Override
                        public void onSegmentChanged(com.dshgo.uikit.widget.SegmentedControl v,
                                                     int index, boolean byUser) {
                            if (!byUser || index == Theme.mode(act)) return;
                            Theme.setMode(act, index);
                            act.recreate();
                        }
                    });
            segHost.addView(seg, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(38)));
        }
    }

    /** 选中段填强调色、未选中透明；字色按底色亮度挑，日间夜间都不会白底白字。 */
    private void styleSeg(TextView v, boolean on) {
        int accent = Theme.accent(act);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(18));
        if (on) {
            g.setColor(accent);
            v.setTextColor(Theme.contrast(accent));
        } else {
            g.setColor(0x00000000);
            v.setTextColor(Theme.dark(act) ? 0xFF8C96A4 : 0xFF6C7887);
        }
        v.setBackground(g);
        v.setMinWidth(dp(72));
    }

    private boolean hasBg() {
        return sp.getBoolean(FloatingService.P_WIN_BG, false)
                && new File(act.getFilesDir(), BG_FILE).exists();
    }

    private static Integer parse(String s) {
        if (s == null) return null;
        s = s.trim();
        if (!s.startsWith("#")) s = "#" + s;
        if (s.length() != 7) return null;
        try {
            return 0xFF000000 | Integer.parseInt(s.substring(1), 16);
        } catch (Exception e) {
            return null;
        }
    }

    private static int clampInt(String s, int def, int min, int max) {
        try {
            int v = Integer.parseInt(s.trim());
            return Math.max(min, Math.min(max, v));
        } catch (Exception e) {
            return def;
        }
    }

    private int dp(int v) {
        return Math.round(v * act.getResources().getDisplayMetrics().density);
    }

    private void toast(String s) {
        Toast.makeText(act, s, Toast.LENGTH_SHORT).show();
    }
}
