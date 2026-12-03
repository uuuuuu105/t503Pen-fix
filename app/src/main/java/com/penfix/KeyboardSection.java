package com.penfix;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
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

/**
 * keyboardfix 面板：独占一个或多个输入设备，把源键码改写成一组目标键码。
 * 一个源可对应多个目标（同时按下 B+C）；支持从设备直接抓取按键码。
 */
public final class KeyboardSection {

    private static final String PREF_SLOTS = "kb_slots";
    private static final String PREF_DEVICES = "kb_devices";
    private static final String PREF_DEVICE_OLD = "kb_device";
    private static final int MIN_SLOTS = 4;
    private static final int MAX_CODE = 0x2ff;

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
        String saved = prefs.getString(PREF_DEVICES, null);
        if (saved == null) saved = prefs.getString(PREF_DEVICE_OLD, "/dev/input/event16");
        etDev.setText(saved);

        root.findViewById(R.id.btn_kcheck).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                checkDevice();
            }
        });
        root.findViewById(R.id.btn_kscan).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                scanDevices();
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

        final EditText etSrc = mkInput("源", true, "源键码");
        etSrc.setText(src);
        final EditText etDst = mkInput("目标，可填 115,114", false, "目标键码");
        etDst.setText(dst);

        TextView arrow = new TextView(act);
        arrow.setText("→");
        arrow.setTextColor(0xFF58A6FF);
        arrow.setTextSize(13f);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.leftMargin = dp(3);
        alp.rightMargin = dp(3);
        arrow.setLayoutParams(alp);

        Button capSrc = mkMini("抓", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                capture(etSrc, false);
            }
        });
        Button capDst = mkMini("抓", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                capture(etDst, true);
            }
        });

        Button del = new Button(act);
        del.setText("×");
        del.setTextSize(14f);
        del.setTextColor(0xFF8B949E);
        del.setBackgroundResource(R.drawable.bg_nav);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(32), dp(36));
        dlp.leftMargin = dp(4);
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

        etSrc.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        etDst.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1.35f));

        row.addView(etSrc);
        row.addView(capSrc);
        row.addView(arrow);
        row.addView(etDst);
        row.addView(capDst);
        row.addView(del);

        container.addView(row);
        rows.add(new View[]{row, etSrc, etDst});
    }

    private Button mkMini(String text, View.OnClickListener l) {
        Button b = new Button(act);
        b.setText(text);
        b.setTextSize(10f);
        b.setTextColor(0xFF58A6FF);
        b.setBackgroundResource(R.drawable.bg_nav);
        b.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(30), dp(36));
        lp.leftMargin = dp(3);
        b.setLayoutParams(lp);
        b.setOnClickListener(l);
        return b;
    }

    private EditText mkInput(String hint, boolean numberOnly, String typeHint) {
        EditText et = new EditText(act);
        et.setHint(hint);
        et.setHintTextColor(0xFF3E4C5A);
        et.setTextColor(0xFFE6EDF3);
        et.setTextSize(12f);
        et.setTypeface(Typeface.MONOSPACE);
        et.setInputType(numberOnly ? InputType.TYPE_CLASS_NUMBER : InputType.TYPE_CLASS_TEXT);
        et.setSingleLine(true);
        et.setBackgroundResource(R.drawable.bg_input);
        et.setPadding(dp(8), dp(8), dp(8), dp(8));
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

    // ---------------- 设备 ----------------

    private List<String> devices() {
        List<String> out = new ArrayList<String>();
        String raw = etDev.getText().toString().trim();
        for (String s : raw.split("[,，\\s]+")) {
            s = s.trim();
            if (s.length() == 0) continue;
            if (!out.contains(s)) out.add(s);
        }
        return out;
    }

    private void checkDevice() {
        final List<String> devs = devices();
        if (devs.isEmpty()) {
            toast("先填设备节点");
            return;
        }
        log("检测 " + devs.size() + " 个节点…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final StringBuilder sb = new StringBuilder();
                for (String dev : devs) {
                    boolean exists = RootShell.pathExists(dev);
                    sb.append(exists ? "✓ " : "✗ ").append(dev);
                    if (exists) {
                        String probe = RootShell.exec("getevent -pl " + dev + " 2>&1 | head -6", 6000).out;
                        String name = "";
                        for (String ln : probe.split("\n")) {
                            if (ln.contains("name:")) {
                                name = ln.trim();
                                break;
                            }
                        }
                        sb.append("  ").append(name);
                    }
                    sb.append('\n');
                }
                act.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        log(sb.toString().trim());
                        toast("检测完成，详见日志");
                    }
                });
            }
        }).start();
    }

    private void scanDevices() {
        log("扫描输入设备…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<String[]> list = KeyboardFixRunner.listDevices(act);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        showDeviceDialog(list);
                    }
                });
            }
        }).start();
    }

    private void showDeviceDialog(List<String[]> list) {
        if (list.isEmpty()) {
            toast("没读到设备，先确认 su 可用");
            log("未读到任何 /dev/input/event*");
            return;
        }
        // 笔/数位板/触摸类排前面，方便找目标设备
        List<String[]> sorted = new ArrayList<String[]>();
        List<String[]> rest = new ArrayList<String[]>();
        for (String[] d : list) {
            String low = d[1] == null ? "" : d[1].toLowerCase();
            if (low.contains("pen") || low.contains("stylus") || low.contains("tablet")
                    || low.contains("wacom") || low.contains("touch")) {
                sorted.add(d);
            } else {
                rest.add(d);
            }
        }
        sorted.addAll(rest);

        final List<String[]> shown = sorted;
        final String[] items = new String[shown.size()];
        final boolean[] checked = new boolean[shown.size()];
        List<String> cur = devices();
        for (int i = 0; i < shown.size(); i++) {
            String path = shown.get(i)[0];
            String name = shown.get(i)[1] == null ? "" : shown.get(i)[1];
            if (name.length() > 22) name = name.substring(0, 22) + "…";
            items[i] = path.replace("/dev/input/", "") + "  " + name;
            checked[i] = cur.contains(path);
        }

        new AlertDialog.Builder(act)
                .setTitle("选择要独占的设备（可多选）")
                .setMultiChoiceItems(items, checked, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which, boolean isChecked) {
                        checked[which] = isChecked;
                    }
                })
                .setPositiveButton("确定", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        StringBuilder sb = new StringBuilder();
                        int n = 0;
                        for (int i = 0; i < checked.length; i++) {
                            if (!checked[i]) continue;
                            if (n > 0) sb.append(',');
                            sb.append(shown.get(i)[0]);
                            n++;
                        }
                        if (n == 0) {
                            toast("至少选一个设备");
                            return;
                        }
                        etDev.setText(sb.toString());
                        persist();
                        log("设备列表已更新：" + sb);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ---------------- 按键捕获 ----------------

    /**
     * 监听全部输入设备，抓第一个按下的键。
     * append=true 时把码追加成多目标（逗号分隔）。
     */
    private void capture(final EditText target, final boolean append) {
        if (runner.isRunning()) {
            toast("先停止映射再抓键，否则按键会被独占吞掉");
            return;
        }
        toast("请按下要抓取的按键，15 秒内");
        log("等待按键…（笔侧键就是 BTN_STYLUS 331/332）");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String[] dev = new String[1];
                final int code = KeyboardFixRunner.captureKey(act, "all", 15000, dev);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (code > 0) {
                            String cur = target.getText().toString().trim();
                            if (append && cur.length() > 0) {
                                if (!cur.contains(String.valueOf(code))) {
                                    target.setText(cur + "," + code);
                                }
                            } else {
                                target.setText(String.valueOf(code));
                            }
                            log("捕获到键码 " + code + (dev[0] != null ? "，来自 " + dev[0] : ""));
                            if (dev[0] != null && !devices().contains(dev[0])) {
                                log("提示：该键不属于当前设备列表，如需要请把它加入设备");
                            }
                        } else {
                            toast("没抓到按键");
                            log("捕获超时。BTN_TOOL_ 与 BTN_TOUCH 被有意忽略，请按侧键或其它实体键");
                        }
                    }
                });
            }
        }).start();
    }

    // ---------------- 运行 ----------------

    private void start() {
        final List<String> devs = devices();
        if (devs.isEmpty()) {
            toast("至少填一个设备节点");
            return;
        }
        for (String d : devs) {
            if (!d.startsWith("/dev/input/")) {
                toast("设备节点应以 /dev/input/ 开头：" + d);
                return;
            }
        }

        final StringBuilder map = new StringBuilder();
        map.append("# 由 keyboardfix 生成：源键码 目标键码 [目标键码2 ...]\n");
        int pairs = 0;
        int maxTargets = 0;
        for (int i = 0; i < rows.size(); i++) {
            String a = ((EditText) rows.get(i)[1]).getText().toString().trim();
            String b = ((EditText) rows.get(i)[2]).getText().toString().trim();
            if (a.length() == 0 && b.length() == 0) continue;
            if (a.length() == 0 || b.length() == 0) {
                toast("第 " + (i + 1) + " 个槽位只填了一半");
                return;
            }
            int src;
            try {
                src = Integer.parseInt(a);
            } catch (Exception e) {
                toast("第 " + (i + 1) + " 个槽位源键码不是数字");
                return;
            }
            if (src <= 0 || src > MAX_CODE) {
                toast("源键码应在 1 ~ 767 之间");
                return;
            }
            List<Integer> dsts = new ArrayList<Integer>();
            for (String t : b.split("[,，\\s]+")) {
                if (t.length() == 0) continue;
                int d;
                try {
                    d = Integer.parseInt(t);
                } catch (Exception e) {
                    toast("第 " + (i + 1) + " 个槽位目标键码含非法内容：" + t);
                    return;
                }
                if (d <= 0 || d > MAX_CODE) {
                    toast("目标键码应在 1 ~ 767 之间");
                    return;
                }
                if (!dsts.contains(d)) dsts.add(d);
            }
            if (dsts.isEmpty()) {
                toast("第 " + (i + 1) + " 个槽位没有有效目标");
                return;
            }
            if (dsts.size() > 8) {
                toast("第 " + (i + 1) + " 个槽位目标超过 8 个，native 侧上限为 8");
                return;
            }
            map.append(src);
            for (int d : dsts) {
                map.append(' ').append(d);
            }
            map.append('\n');
            pairs++;
            if (dsts.size() > maxTargets) maxTargets = dsts.size();
        }
        if (pairs == 0) {
            toast("至少配一条映射");
            return;
        }

        persist();
        prefs.edit().putString(PREF_DEVICES, join(devs)).apply();

        expectStop = false;
        setStatus("… 启动中", 0xFFD29922);
        log("尝试独占 " + devs.size() + " 个设备，映射 " + pairs + " 条，单源最多 " + maxTargets + " 个目标");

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
                for (String d : devs) {
                    if (!RootShell.pathExists(d)) {
                        final String dd = d;
                        ui.post(new Runnable() {
                            @Override
                            public void run() {
                                setStatus("● 节点不存在", 0xFFF85149);
                                log("设备不存在：" + dd + "（用「扫描设备」重新选）");
                            }
                        });
                        return;
                    }
                }
                try {
                    runner.start(act, devs, content, new KeyboardFixRunner.Log() {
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

    private String join(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(list.get(i));
        }
        return sb.toString();
    }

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
