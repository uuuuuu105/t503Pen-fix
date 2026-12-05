package com.penfix;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.widget.ImageView;
import android.widget.LinearLayout;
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

        final EditText etW = (EditText) root.findViewById(R.id.et_w);
        final EditText etR = (EditText) root.findViewById(R.id.et_r);
        final EditText etA = (EditText) root.findViewById(R.id.et_alpha);
        etW.setText(String.valueOf(sp.getInt(FloatingService.P_WIN_W, 240)));
        etR.setText(String.valueOf(sp.getInt(FloatingService.P_WIN_R, 24)));
        etA.setText(String.valueOf(FloatingService.winAlpha(act)));
        root.findViewById(R.id.btn_apply_size).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int w = clampInt(etW.getText().toString(), 240, 180, 340);
                int r = clampInt(etR.getText().toString(), 24, 0, 40);
                int a = clampInt(etA.getText().toString(), 55, 20, 100);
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
        View checkUpdate = root.findViewById(R.id.btn_check_update);
        if (sp.getBoolean("dev_mode", false)) {
            // 开发者模式用的是本地 dev 模块和本地草稿，更新整包会把现场换掉；
            // 这里直接屏蔽入口，UpdateChecker.check 里还有第二道兜底。
            if (checkUpdate != null) checkUpdate.setVisibility(View.GONE);
            if (etUp != null) etUp.setVisibility(View.GONE);
            if (upState != null) upState.setText("开发者模式：更新检查已屏蔽");
        } else if (checkUpdate != null) {
            checkUpdate.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (etUp != null) {
                        sp.edit().putString(UpdateChecker.P_BASE,
                                etUp.getText().toString().trim()).apply();
                    }
                    UpdateChecker.check(act, upState);
                }
            });
        }
        ((TextView) root.findViewById(R.id.tv_changelog)).setText(Changelog.all());
        refreshDevMode();
    }

    /** 开发者模式可能在设置页绑定之后才开启，入口要跟着隐藏。 */
    public void refreshDevMode() {
        boolean dev = sp.getBoolean("dev_mode", false);
        View check = act.findViewById(R.id.btn_check_update);
        View base = act.findViewById(R.id.et_update_base);
        TextView state = (TextView) act.findViewById(R.id.tv_update_state);
        if (check != null) check.setVisibility(dev ? View.GONE : View.VISIBLE);
        if (base != null) base.setVisibility(dev ? View.GONE : View.VISIBLE);
        if (dev && state != null) state.setText("开发者模式：更新检查已屏蔽");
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

        final boolean dark = Theme.dark(act);
        final TextView bn = (TextView) root.findViewById(R.id.btn_night);
        final TextView bd = (TextView) root.findViewById(R.id.btn_day);
        if (bn != null && bd != null) {
            styleSeg(bn, dark);
            styleSeg(bd, !dark);
            bn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (Theme.dark(act)) return;
                    sp.edit().putBoolean(Theme.P_DARK, true).apply();
                    act.recreate();
                }
            });
            bd.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!Theme.dark(act)) return;
                    sp.edit().putBoolean(Theme.P_DARK, false).apply();
                    act.recreate();
                }
            });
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
