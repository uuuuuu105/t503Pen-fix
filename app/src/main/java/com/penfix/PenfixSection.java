package com.penfix;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.method.ScrollingMovementMethod;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

/** penfix 面板：悬浮按钮 + 空闲抬笔。 */
public final class PenfixSection {

    private static final int GREEN = 0xFF3FB950;
    private static final int RED = 0xFFF85149;
    private static final int YELLOW = 0xFFD29922;
    private static final int GREY = 0xFF8B949E;

    private final Activity act;
    private final SharedPreferences prefs;

    private TextView tvOverlay;
    private TextView tvRate;
    private TextView tvLog;
    private EditText etDevice;
    private EditText etTimeout;
    private UsbWatcher usb;

    private RadioGroup rgArea;
    private EditText etRatio;
    private CheckBox cbAreaAuto;
    private TextView tvArea;
    private boolean applyingArea = false;
    private static String lastAppliedKey = "";

    private static final String PREF_TC_MODE = "tc_mode";
    private static final String PREF_TC_RATIO = "tc_ratio";
    private static final String PREF_TC_AUTO = "tc_auto";

    public PenfixSection(Activity act) {
        this.act = act;
        this.prefs = act.getSharedPreferences(FloatingService.PREFS, Activity.MODE_PRIVATE);
    }

    public void bind(View root) {
        tvOverlay = (TextView) root.findViewById(R.id.tv_overlay);
        tvRate = (TextView) root.findViewById(R.id.tv_rate);
        tvLog = (TextView) root.findViewById(R.id.tv_log);
        etDevice = (EditText) root.findViewById(R.id.et_device);
        etTimeout = (EditText) root.findViewById(R.id.et_timeout);
        tvLog.setMovementMethod(new ScrollingMovementMethod());

        usb = new UsbWatcher(act, (TextView) root.findViewById(R.id.tv_usb));
        usb.bind(root);

        rgArea = (RadioGroup) root.findViewById(R.id.rg_area);
        etRatio = (EditText) root.findViewById(R.id.et_ratio);
        cbAreaAuto = (CheckBox) root.findViewById(R.id.cb_area_auto);
        tvArea = (TextView) root.findViewById(R.id.tv_area);

        int savedMode = prefs.getInt(PREF_TC_MODE, TabletConfig.MODE_AUTO);
        etRatio.setText(prefs.getString(PREF_TC_RATIO, "16:9"));
        cbAreaAuto.setChecked(prefs.getBoolean(PREF_TC_AUTO, true));
        if (savedMode == TabletConfig.MODE_MANUAL) {
            rgArea.check(R.id.rb_area_manual);
        } else if (savedMode == TabletConfig.MODE_STRETCH) {
            rgArea.check(R.id.rb_area_stretch);
        } else {
            rgArea.check(R.id.rb_area_auto);
        }
        updateRatioEnabled();

        rgArea.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                updateRatioEnabled();
                prefs.edit().putInt(PREF_TC_MODE, currentMode()).apply();
            }
        });
        cbAreaAuto.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                prefs.edit().putBoolean(PREF_TC_AUTO, checked).apply();
            }
        });
        root.findViewById(R.id.btn_apply_area).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.edit().putString(PREF_TC_RATIO, etRatio.getText().toString().trim()).apply();
                applyArea(false);
            }
        });

        usb.setOnAttach(new Runnable() {
            @Override
            public void run() {
                autoApplyIfNeeded();
            }
        });

        etDevice.setText(prefs.getString(FloatingService.KEY_DEVICE, "/dev/input/event17"));
        etTimeout.setText(prefs.getString(FloatingService.KEY_TIMEOUT, ScriptRunner.DEFAULT_TIMEOUT));

        etTimeout.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateRate();
            }
        });
        updateRate();

        root.findViewById(R.id.btn_overlay).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestOverlay();
            }
        });
        root.findViewById(R.id.btn_check).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                checkDevice();
            }
        });
        root.findViewById(R.id.btn_script).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showScript();
            }
        });
        root.findViewById(R.id.btn_start_float).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startFloat();
            }
        });
        root.findViewById(R.id.btn_stop_float).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                act.stopService(new Intent(act, FloatingService.class));
                log("已请求关闭悬浮窗");
            }
        });

        refreshOverlay();
    }

    public void onResume() {
        if (usb != null) usb.onResume();
        autoApplyIfNeeded();
    }

    // ---------------- 数位板区域 ----------------

    private int currentMode() {
        if (rgArea == null) return TabletConfig.MODE_AUTO;
        int id = rgArea.getCheckedRadioButtonId();
        if (id == R.id.rb_area_manual) return TabletConfig.MODE_MANUAL;
        if (id == R.id.rb_area_stretch) return TabletConfig.MODE_STRETCH;
        return TabletConfig.MODE_AUTO;
    }

    private void updateRatioEnabled() {
        if (etRatio == null) return;
        boolean manual = currentMode() == TabletConfig.MODE_MANUAL;
        etRatio.setEnabled(manual);
        etRatio.setAlpha(manual ? 1f : 0.45f);
    }

    /** 自动应用：只在模式/比率/分辨率/方向变化时下发，避免反复刷固件。 */
    private void autoApplyIfNeeded() {
        if (cbAreaAuto == null || !cbAreaAuto.isChecked()) return;
        if (rgArea == null) return;
        try {
            android.util.DisplayMetrics dm = TabletConfig.metrics(act);
            int mode = currentMode();
            String key = mode + "|" + etRatio.getText().toString().trim()
                    + "|" + dm.widthPixels + "x" + dm.heightPixels;
            if (key.equals(lastAppliedKey)) return;
            lastAppliedKey = key;
            applyArea(true);
        } catch (Exception ignored) {
        }
    }

    private void applyArea(final boolean quiet) {
        if (applyingArea) {
            toast("正在下发，稍等");
            return;
        }
        applyingArea = true;
        final int mode = currentMode();
        final String ratio = etRatio.getText().toString().trim();
        if (!quiet && tvArea != null) tvArea.setText("下发中…（USB 控制传输）");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final TabletConfig.Result r = TabletConfig.apply(act, mode, ratio);
                act.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        applyingArea = false;
                        if (tvArea != null) {
                            tvArea.setText((r.ok ? "✓ " : "✗ ") + r.msg);
                        }
                        if (!r.ok && !quiet) {
                            toast(r.msg.split("\n")[0]);
                        }
                        if (!quiet) log("区域下发：" + (r.ok ? "成功" : "失败") + "，" + r.msg.split("\n")[0]);
                    }
                });
            }
        }).start();
    }

    public void onPause() {
        if (usb != null) usb.onPause();
    }

    public void onUsbIntent(Intent intent) {
        if (usb != null) usb.onAttachIntent(intent);
    }

    public void refreshOverlay() {
        if (tvOverlay == null) return;
        if (canOverlay()) {
            set(tvOverlay, "● 已授予悬浮窗权限", GREEN);
        } else {
            set(tvOverlay, "● 未授予悬浮窗权限", RED);
        }
    }

    private boolean canOverlay() {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(act);
    }

    private void requestOverlay() {
        if (canOverlay()) {
            toast("悬浮窗权限已授予");
            refreshOverlay();
            return;
        }
        try {
            act.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + act.getPackageName())));
        } catch (Exception e) {
            toast("请手动到 设置 → 应用 → 特殊权限 → 悬浮窗 开启");
        }
    }

    private String currentDevice() {
        String d = etDevice.getText().toString().trim();
        if (d.length() == 0) {
            d = "/dev/input/event17";
            etDevice.setText(d);
        }
        prefs.edit().putString(FloatingService.KEY_DEVICE, d).apply();
        return d;
    }

    private void updateRate() {
        if (tvRate == null || etTimeout == null) return;
        float v;
        try {
            v = Float.parseFloat(etTimeout.getText().toString().trim());
        } catch (Exception e) {
            set(tvRate, "填纯数字，单位秒，例如 0.1", RED);
            return;
        }
        if (v <= 0 || v > 10) {
            set(tvRate, "取值需在 0.02 ~ 10 秒之间", RED);
            return;
        }
        int rate = Math.round(1f / v);
        if (v < 0.05f) {
            set(tvRate, "≈ " + rate + " 次/秒 getevent 进程，开销偏高", YELLOW);
        } else {
            set(tvRate, "≈ " + rate + " 次/秒 getevent 进程 · 越小越跟手，越大越省电", GREY);
        }
    }

    private void checkDevice() {
        final String dev = currentDevice();
        log("检测 " + dev + " …");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final boolean exists = RootShell.pathExists(dev);
                String probe = "";
                if (exists) {
                    probe = RootShell.exec("getevent -pl " + dev + " 2>&1 | head -20", 6000).out;
                }
                final String tip = probe;
                act.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (exists) {
                            log("节点存在：" + dev + "\n" + tip.trim());
                            toast("节点存在");
                        } else {
                            log("节点不存在：" + dev + "\n用 getevent -pl 查真实编号");
                            toast("节点不存在：" + dev);
                        }
                    }
                });
            }
        }).start();
    }

    private void showScript() {
        String t = etTimeout.getText().toString().trim();
        if (t.length() == 0) {
            t = ScriptRunner.DEFAULT_TIMEOUT;
        }
        final String script = ScriptRunner.buildScript(currentDevice(), t);

        TextView tv = new TextView(act);
        tv.setText(script);
        tv.setTextSize(11f);
        tv.setTypeface(android.graphics.Typeface.MONOSPACE);
        tv.setTextColor(0xFFC9D1D9);
        tv.setBackgroundColor(0xFF0D1117);
        tv.setPadding(28, 28, 28, 28);
        tv.setTextIsSelectable(true);
        tv.setMovementMethod(new ScrollingMovementMethod());

        new AlertDialog.Builder(act)
                .setTitle("将写入沙盒的 sh 脚本")
                .setView(tv)
                .setPositiveButton("关闭", null)
                .show();
    }

    private void startFloat() {
        if (!canOverlay()) {
            toast("先授予悬浮窗权限");
            requestOverlay();
            return;
        }
        final String dev = currentDevice();
        String t = etTimeout.getText().toString().trim();
        try {
            float v = Float.parseFloat(t);
            if (v <= 0 || v > 10) {
                toast("阈值需在 0.02 ~ 10 秒之间");
                return;
            }
        } catch (Exception e) {
            toast("阈值必须是数字，例如 0.1");
            return;
        }
        prefs.edit().putString(FloatingService.KEY_TIMEOUT, t).apply();

        Intent i = new Intent(act, FloatingService.class);
        i.putExtra(FloatingService.EXTRA_DEVICE, dev);
        i.putExtra(FloatingService.EXTRA_TIMEOUT, t);
        if (Build.VERSION.SDK_INT >= 26) {
            act.startForegroundService(i);
        } else {
            act.startService(i);
        }
        log("已启动悬浮窗，设备=" + dev + "，阈值=" + t + "s");
        toast("悬浮按钮已显示");
    }

    private void set(TextView tv, String text, int color) {
        tv.setText(text);
        tv.setTextColor(color);
    }

    private void log(String line) {
        if (tvLog == null) return;
        String next = line + "\n" + tvLog.getText().toString();
        if (next.length() > 8000) next = next.substring(0, 8000);
        tvLog.setText(next);
    }

    private void toast(String s) {
        Toast.makeText(act, s, Toast.LENGTH_SHORT).show();
    }
}
