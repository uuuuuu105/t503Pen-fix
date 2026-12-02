package com.penfix;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.method.ScrollingMovementMethod;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private TextView tvRoot;
    private TextView tvOverlay;
    private TextView tvLog;
    private EditText etDevice;
    private EditText etTimeout;
    private TextView tvRate;
    private SharedPreferences prefs;

    private static final int GREEN = 0xFF3FB950;
    private static final int RED = 0xFFF85149;
    private static final int YELLOW = 0xFFD29922;
    private static final int GREY = 0xFF8B949E;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences(FloatingService.PREFS, MODE_PRIVATE);

        tvRoot = (TextView) findViewById(R.id.tv_root);
        tvOverlay = (TextView) findViewById(R.id.tv_overlay);
        tvLog = (TextView) findViewById(R.id.tv_log);
        etDevice = (EditText) findViewById(R.id.et_device);
        etTimeout = (EditText) findViewById(R.id.et_timeout);
        tvRate = (TextView) findViewById(R.id.tv_rate);
        tvLog.setMovementMethod(new ScrollingMovementMethod());

        etDevice.setText(prefs.getString(FloatingService.KEY_DEVICE, "/dev/input/event17"));
        etTimeout.setText(prefs.getString(FloatingService.KEY_TIMEOUT, ScriptRunner.DEFAULT_TIMEOUT));
        etTimeout.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                updateRateHint();
            }
        });
        updateRateHint();

        findViewById(R.id.btn_root).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                checkRoot();
            }
        });
        findViewById(R.id.btn_overlay).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestOverlay();
            }
        });
        findViewById(R.id.btn_check).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                checkDevice();
            }
        });
        findViewById(R.id.btn_script).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showScript();
            }
        });
        findViewById(R.id.btn_start).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startFloat();
            }
        });
        findViewById(R.id.btn_stop).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopFloat();
            }
        });

        log("就绪。设备节点默认 /dev/input/event17");
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshOverlay();
        if (tvRoot.getText().length() == 0) {
            status(tvRoot, "○ 未校验", GREY);
        }
    }

    // ---------------- 第一步：权限与 su ----------------

    private void checkRoot() {
        status(tvRoot, "校验中…", YELLOW);
        new Thread(new Runnable() {
            @Override
            public void run() {
                final boolean ok = RootShell.hasRoot();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (ok) {
                            status(tvRoot, "● su 可用（uid=0）", GREEN);
                        } else {
                            status(tvRoot, "● su 不可用，脚本无法发送事件", RED);
                        }
                        log("root 校验：" + (ok ? "通过" : "失败"));
                    }
                });
            }
        }).start();
    }

    private boolean canOverlay() {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);
    }

    private void requestOverlay() {
        if (canOverlay()) {
            toast("悬浮窗权限已授予");
            refreshOverlay();
            return;
        }
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            toast("请手动到 设置 → 应用 → 特殊权限 → 悬浮窗 开启");
        }
    }

    private void refreshOverlay() {
        if (canOverlay()) {
            status(tvOverlay, "● 悬浮窗权限已授予", GREEN);
        } else {
            status(tvOverlay, "● 未授予悬浮窗权限", RED);
        }
    }

    // ---------------- 第二步：设备节点 ----------------

    private String currentDevice() {
        String d = etDevice.getText().toString().trim();
        if (d.length() == 0) {
            d = "/dev/input/event17";
            etDevice.setText(d);
        }
        prefs.edit().putString(FloatingService.KEY_DEVICE, d).apply();
        return d;
    }

    /** 阈值折算成「每秒起多少个 getevent 进程」，让开销可见 */
    private void updateRateHint() {
        String t = etTimeout.getText().toString().trim();
        float v;
        try {
            v = Float.parseFloat(t);
        } catch (Exception e) {
            tvRate.setText("填纯数字，单位秒，例如 0.1");
            tvRate.setTextColor(RED);
            return;
        }
        if (v <= 0 || v > 10) {
            tvRate.setText("取值需在 0.02 ~ 10 秒之间");
            tvRate.setTextColor(RED);
            return;
        }
        int rate = Math.round(1f / v);
        if (v < 0.05f) {
            tvRate.setText("≈ " + rate + " 次/秒 getevent 进程，CPU 开销偏高");
            tvRate.setTextColor(YELLOW);
        } else {
            tvRate.setText("≈ " + rate + " 次/秒 getevent 进程 · 越小越跟手，越大越省电");
            tvRate.setTextColor(0xFF8B949E);
        }
    }

    /** 读取并校验阈值；非法时返回 null */
    private String currentTimeout() {
        String t = etTimeout.getText().toString().trim();
        float v;
        try {
            v = Float.parseFloat(t);
        } catch (Exception e) {
            toast("阈值必须是数字，例如 0.1");
            return null;
        }
        if (v <= 0 || v > 10) {
            toast("阈值需在 0.02 ~ 10 秒之间");
            return null;
        }
        prefs.edit().putString(FloatingService.KEY_TIMEOUT, t).apply();
        return t;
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
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (exists) {
                            log("节点存在：" + dev + "\n" + tip.trim());
                            toast("节点存在");
                        } else {
                            log("节点不存在：" + dev + "\n用 getevent -pl 查真实编号再改这里");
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
        TextView tv = new TextView(this);
        tv.setText(script);
        tv.setTextSize(11f);
        tv.setTypeface(android.graphics.Typeface.MONOSPACE);
        tv.setTextColor(0xFFC9D1D9);
        tv.setBackgroundColor(0xFF0D1117);
        tv.setPadding(28, 28, 28, 28);
        tv.setTextIsSelectable(true);
        tv.setMovementMethod(new ScrollingMovementMethod());

        new AlertDialog.Builder(this)
                .setTitle("将写入沙盒的 sh 脚本")
                .setView(tv)
                .setPositiveButton("关闭", null)
                .show();
    }

    // ---------------- 第三步：悬浮窗 ----------------

    private void startFloat() {
        if (!canOverlay()) {
            toast("先授予悬浮窗权限");
            requestOverlay();
            return;
        }
        final String dev = currentDevice();
        final String t = currentTimeout();
        if (t == null) {
            return;
        }
        Intent i = new Intent(this, FloatingService.class);
        i.putExtra(FloatingService.EXTRA_DEVICE, dev);
        i.putExtra(FloatingService.EXTRA_TIMEOUT, t);
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(i);
        } else {
            startService(i);
        }
        log("已启动悬浮窗，设备=" + dev + "，阈值=" + t + "s（改参数需再点一次本按钮）");
        toast("悬浮按钮已显示，拖到顺手的位置");
    }

    private void stopFloat() {
        stopService(new Intent(this, FloatingService.class));
        log("已请求关闭悬浮窗");
    }

    // ---------------- 小工具 ----------------

    private void status(TextView tv, String text, int color) {
        tv.setText(text);
        tv.setTextColor(color);
    }

    private void log(String line) {
        String old = tvLog.getText().toString();
        String next = line + "\n" + old;
        if (next.length() > 8000) {
            next = next.substring(0, 8000);
        }
        tvLog.setText(next);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
