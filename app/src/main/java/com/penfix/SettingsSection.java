package com.penfix;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** 设置页：悬浮窗配色 / 背景图 / 参数 / 关于。 */
public class SettingsSection {

    public static final int REQ_BG = 72;
    static final String BG_FILE = "win_bg.png";

    private static final int[] PRESET = {0x0E1319, 0x101826, 0x1A1410, 0x000000};
    private static final String[] PRESET_NAME = {"墨黑", "深蓝", "暖褐", "纯黑"};

    private final Activity act;
    private final SharedPreferences sp;
    private View[] swatches = new View[0];
    private TextView tvPalette;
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
                    FloatingService.notifyStyle(act);
                    toast("配色：" + PRESET_NAME[idx]);
                }
            });
        }
        paintSwatches();

        final EditText etOn = (EditText) root.findViewById(R.id.et_on);
        final EditText etOff = (EditText) root.findViewById(R.id.et_off);
        etOn.setText(String.format("#%06X", sp.getInt(FloatingService.P_ON_COLOR, 0x3DDC97)));
        etOff.setText(String.format("#%06X", sp.getInt(FloatingService.P_OFF_COLOR, 0xF08A5D)));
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
                FloatingService.notifyStyle(act);
                toast("状态色已应用");
            }
        });

        final TextView bgState = (TextView) root.findViewById(R.id.tv_bg_state);
        bgState.setText(hasBg() ? "当前：自定义背景图" : "当前：无背景图，使用纯色底板");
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
                bgState.setText("当前：无背景图，使用纯色底板");
                FloatingService.notifyStyle(act);
                toast("已清除背景图");
            }
        });

        final EditText etW = (EditText) root.findViewById(R.id.et_w);
        final EditText etR = (EditText) root.findViewById(R.id.et_r);
        final EditText etA = (EditText) root.findViewById(R.id.et_alpha);
        etW.setText(String.valueOf(sp.getInt(FloatingService.P_WIN_W, 240)));
        etR.setText(String.valueOf(sp.getInt(FloatingService.P_WIN_R, 24)));
        etA.setText(String.valueOf(sp.getInt(FloatingService.P_WIN_ALPHA, 95)));
        root.findViewById(R.id.btn_apply_size).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int w = clampInt(etW.getText().toString(), 240, 180, 340);
                int r = clampInt(etR.getText().toString(), 24, 0, 40);
                int a = clampInt(etA.getText().toString(), 95, 40, 100);
                etW.setText(String.valueOf(w));
                etR.setText(String.valueOf(r));
                etA.setText(String.valueOf(a));
                sp.edit().putInt(FloatingService.P_WIN_W, w)
                        .putInt(FloatingService.P_WIN_R, r)
                        .putInt(FloatingService.P_WIN_ALPHA, a).apply();
                FloatingService.notifyStyle(act);
                toast("参数已应用");
            }
        });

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
        ((TextView) root.findViewById(R.id.tv_changelog)).setText(Changelog.all());
    }

    private void paintSwatches() {
        for (int i = 0; i < swatches.length; i++) {
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(PRESET[i]);
            g.setStroke(dp(i == selected ? 2 : 1),
                    act.getResources().getColor(i == selected ? R.color.mint : R.color.border));
            swatches[i].setBackground(g);
            swatches[i].setSelected(i == selected);
        }
        if (tvPalette != null) tvPalette.setText(PRESET_NAME[selected] + "（预设 " + (selected + 1) + "/4）");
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
            InputStream in = act.getContentResolver().openInputStream(data.getData());
            FileOutputStream out = new FileOutputStream(new File(act.getFilesDir(), BG_FILE));
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.close();
            in.close();
            sp.edit().putBoolean(FloatingService.P_WIN_BG, true).apply();
            FloatingService.notifyStyle(act);
            toast("背景图已更新");
        } catch (Exception e) {
            toast("读取图片失败：" + e.getMessage());
        }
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
