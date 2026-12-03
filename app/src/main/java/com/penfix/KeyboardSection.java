package com.penfix;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.method.ScrollingMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** keyboardfix 面板：独占输入设备，按槽位把源键码改写成目标键码。 */
public final class KeyboardSection {

    private static final String PREF_SLOTS = "kb_slots";
    private static final String PREF_DEVICE = "kb_device";
    private static final int MIN_SLOTS = 4;

    private final Activity act;
    private final SharedPreferences prefs;
    private final KeyboardFixRunner runner = new KeyboardFixRunner();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private LinearLayout container;
    private TextView tvStatus;
    private TextView tvLog;
    private EditText etDev;
    private Button btnToggle;

    private final List<View[]> rows = new ArrayList<View[]>();
    private boolean expectStop = false;

    public KeyboardSection(Activity act) {
        this.act = act;
        this.prefs = act.getSharedPreferences(FloatingService.PREFS, Activity.MODE_PRIVATE);
    }

    public void bind(View root) {
        container = (LinearLayout) root.findViewById(R.id.slot_container);
        tvStatus = (TextView) root.findViewById(R.id.tv_kstatus);
        tvLog = (TextView) root.findViewById(R.id.tv_klog);
        etDev = (EditText) root.findViewById(R.id.et_kdev);
        btnToggle = (Button) root.findViewById(R.id.btn_ktoggle);

        tvLog.setMovementMethod(new ScrollingMovementMethod());
        etDev.setText(prefs.getString(PREF_DEVICE, "/dev/input/event16"));

        root.findViewById(R.id.btn_kcheck).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                checkDevice();
            }
        });
        root.findViewById(R.id.btn_add_slot).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                addRow("", "");
                persist();
                log("已添加槽位");
            }
        });
        btnToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (runner.isRunning()) {
                    stop();
                } else {
                    start();
                }
            }
        });

        restore();
        refreshStatus();
    }

    // ---------------- 槽位 ----------------

    private void addRow(String src, String dst) {
        final LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(6);
        row.setLayoutParams(rlp);

        EditText etSrc = mkInput("源键码");
        etSrc.setText(src);
        EditText etDst = mkInput("目标键码");
        etDst.setText(dst);

        TextView arrow = new TextView(act);
        arrow.setText("→");
        arrow.setTextColor(0xFF58A6FF);
        arrow.setTextSize(14f);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.leftMargin = dp(6);
        alp.rightMargin = dp(6);
        arrow.setLayoutParams(alp);

        Button del = new Button(act);
        del.setText("×");
        del.setTextSize(15f);
        del.setTextColor(0xFF8B949E);
        del.setBackgroundResource(R.drawable.bg_nav);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(38), dp(38));
        dlp.leftMargin = dp(6);
        del.setLayoutParams(dlp);
        del.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                container.removeView(row);
                for (int i = 0; i < rows.size(); i++) {
                    if (rows.get(i)[0] == row) {
                        rows.remove(i);
                        break;
                    }
                }
                if (rows.size() < MIN_SLOTS) {
                    addRow("", "");
                }
                persist();
            }
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        etSrc.setLayoutParams(lp);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        etDst.setLayoutParams(lp2);

        row.addView(etSrc);
        row.addView(arrow);
        row.addView(etDst);
        row.addView(del);

        container.addView(row);
        rows.add(new View[]{row, etSrc, etDst});
    }

    private EditText mkInput(String hint) {
        EditText et = new EditText(act);
        et.setHint(hint);
        et.setHintTextColor(0xFF3E4C5A);
        et.setTextColor(0xFFE6EDF3);
        et.setTextSize(12f);
        et.setTypeface(Typeface.MONOSPACE);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setSingleLine(true);
        et.setBackgroundResource(R.drawable.bg_input);
        et.setPadding(dp(10), dp(8), dp(10), dp(8));
        et.setHeight(dp(42));
        return et;
    }

    private void restore() {
        String saved = prefs.getString(PREF_SLOTS, null);
        if (saved == null) {
            for (int i = 0; i < MIN_SLOTS; i++) {
                addRow("", "");
            }
            return;
        }
        String[] parts = saved.split("\\|", -1);
        int n = 0;
        for (String p : parts) {
            String a = "";
            String b = "";
            int idx = p.indexOf(':');
            if (idx >= 0) {
                a = p.substring(0, idx);
                b = p.substring(idx + 1);
            }
            addRow(a, b);
            n++;
        }
        while (n < MIN_SLOTS) {
            addRow("", "");
            n++;
        }
    }

    private void persist() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < rows.size(); i++) {
            EditText s = (EditText) rows.get(i)[1];
            EditText d = (EditText) rows.get(i)[2];
            if (i > 0) sb.append('|');
            sb.append(s.getText().toString().trim()).append(':').append(d.getText().toString().trim());
        }
        prefs.edit().putString(PREF_SLOTS, sb.toString()).apply();
    }

    // ---------------- 运行 ----------------

    private void checkDevice() {
        final String dev = etDev.getText().toString().trim();
        log("检测 " + dev + " …");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final boolean exists = RootShell.pathExists(dev);
                String probe = "";
                if (exists) {
                    probe = RootShell.exec("getevent -pl " + dev + " 2>&1 | head -24", 6000).out;
                }
                final String tip = probe;
                act.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (exists) {
                            log("节点存在：" + dev + "\n" + tip.trim());
                        } else {
                            log("节点不存在：" + dev + "\n用 getevent -pl 列出真实编号");
                        }
                        toast(exists ? "节点存在" : "节点不存在");
                    }
                });
            }
        }).start();
    }

    private void start() {
        final String dev = etDev.getText().toString().trim();
        if (!dev.startsWith("/dev/input/")) {
            toast("设备节点应以 /dev/input/ 开头");
            return;
        }
        prefs.edit().putString(PREF_DEVICE, dev).apply();

        final StringBuilder map = new StringBuilder();
        map.append("# 由 keyboardfix 生成：源键码 目标键码\n");
        int pairs = 0;
        for (int i = 0; i < rows.size(); i++) {
            String a = ((EditText) rows.get(i)[1]).getText().toString().trim();
            String b = ((EditText) rows.get(i)[2]).getText().toString().trim();
            if (a.length() == 0 && b.length() == 0) continue;
            if (a.length() == 0 || b.length() == 0) {
                toast("第 " + (i + 1) + " 个槽位只填了一半");
                return;
            }
            int src;
            int dst;
            try {
                src = Integer.parseInt(a);
                dst = Integer.parseInt(b);
            } catch (Exception e) {
                toast("第 " + (i + 1) + " 个槽位不是数字");
                return;
            }
            if (src < 0 || dst < 0 || src > 0x2ff || dst > 0x2ff) {
                toast("键码应在 0 ~ 767 之间");
                return;
            }
            map.append(src).append(' ').append(dst).append('\n');
            pairs++;
        }
        if (pairs == 0) {
            toast("至少配一条映射");
            return;
        }

        persist();
        expectStop = false;
        setStatus("… 启动中", 0xFFD29922);
        log("尝试独占 " + dev + "，映射 " + pairs + " 条");

        final String content = map.toString();
        new Thread(new Runnable() {
            @Override
            public void run() {
                if (!RootShell.hasRoot()) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            setStatus("● su 不可用", 0xFFF85149);
                            log("su 校验失败，未启动");
                        }
                    });
                    return;
                }
                if (!RootShell.pathExists(dev)) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            setStatus("● 节点不存在", 0xFFF85149);
                            log("设备不存在：" + dev);
                        }
                    });
                    return;
                }
                try {
                    runner.start(act, dev, content, new KeyboardFixRunner.Log() {
                        @Override
                        public void onLine(final String line) {
                            ui.post(new Runnable() {
                                @Override
                                public void run() {
                                    log(line);
                                }
                            });
                        }
                    });
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            refreshStatus();
                            watch();
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            setStatus("● 启动失败", 0xFFF85149);
                            log("启动失败：" + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    private void stop() {
        expectStop = true;
        runner.stop(act);
        log("已停止，设备已释放");
        refreshStatus();
    }

    private void watch() {
        if (!runner.isRunning()) {
            refreshStatus();
            return;
        }
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (runner.isRunning()) {
                    watch();
                } else {
                    refreshStatus();
                    if (!expectStop) {
                        log("进程已退出（设备可能被占用或被系统回收）");
                    }
                    expectStop = false;
                }
            }
        }, 1000);
    }

    private void refreshStatus() {
        boolean run = runner.isRunning();
        if (run) {
            setStatus("● 运行中", 0xFF3FB950);
            btnToggle.setText("停止映射");
        } else {
            setStatus("● 空闲", 0xFF8B949E);
            btnToggle.setText("启动映射");
        }
    }

    public void onPause() {
        persist();
    }

    // ---------------- 小工具 ----------------

    private int dp(int v) {
        return (int) (v * act.getResources().getDisplayMetrics().density + 0.5f);
    }

    private void setStatus(String s, int color) {
        tvStatus.setText(s);
        tvStatus.setTextColor(color);
    }

    private void log(String line) {
        String next = line + "\n" + tvLog.getText().toString();
        if (next.length() > 8000) next = next.substring(0, 8000);
        tvLog.setText(next);
    }

    private void toast(String s) {
        Toast.makeText(act, s, Toast.LENGTH_SHORT).show();
    }
}
