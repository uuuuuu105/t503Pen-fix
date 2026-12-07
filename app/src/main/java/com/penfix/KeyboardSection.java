package com.penfix;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.method.ScrollingMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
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
    private final Handler ui = new Handler(Looper.getMainLooper());

    private LinearLayout container;
    private TextView tvStatus;
    private TextView tvLog;
    private EditText etDev;
    private Button btnToggle;

    private final List<View[]> rows = new ArrayList<View[]>();
    private EditText lastField;
    private boolean lastIsDst;
    private boolean polling = false;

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
        root.findViewById(R.id.btn_kb_ref).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showKeyRef();
            }
        });
        btnToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (KbConfig.wantRun(act)) {
                    stop();
                } else {
                    start();
                }
            }
        });

        android.widget.CompoundButton cbBall = (android.widget.CompoundButton) root.findViewById(R.id.cb_kb_ball);
        cbBall.setChecked(prefs.getBoolean(KbConfig.PREF_SHOW_BALL, false));
        cbBall.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean v) {
                prefs.edit().putBoolean(KbConfig.PREF_SHOW_BALL, v).apply();
            }
        });

        // 默认关：含电源键的设备不独占，长按电源照常弹关机/重启菜单
        android.widget.CompoundButton cbGrabPower =
                (android.widget.CompoundButton) root.findViewById(R.id.cb_kb_grabpower);
        cbGrabPower.setChecked(KbConfig.grabPower(act));
        cbGrabPower.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean v) {
                KbConfig.setGrabPower(act, v);
                log(v ? "已改为强行独占含电源键的设备（长按电源可能失效）"
                        : "含电源键的设备改为旁路，长按电源恢复正常");
                if (KbConfig.wantRun(act)) {
                    Intent i = new Intent(act, KbService.class);
                    i.setAction(KbService.ACTION_RELOAD);
                    act.startService(i);
                    log("正在重载映射以应用该设置…");
                }
            }
        });

        restore();
        refreshStatus();
        startPolling();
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
        etSrc.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean has) {
                if (has) {
                    lastField = etSrc;
                    lastIsDst = false;
                }
            }
        });
        etSrc.setText(src);
        final EditText etDst = mkInput("目标，可填 115,114", false, "目标键码");
        etDst.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean has) {
                if (has) {
                    lastField = etDst;
                    lastIsDst = true;
                }
            }
        });
        etDst.setText(dst);

        TextView arrow = new TextView(act);
        arrow.setText("→");
        arrow.setTextColor(0xFF7BF7C4);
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

        android.widget.ImageButton del = new android.widget.ImageButton(act);
        del.setImageResource(R.drawable.ic_close);
        del.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        del.setBackgroundResource(R.drawable.bg_ghost);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(44), dp(48));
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
        Theme.applyTo(row);
        rows.add(new View[]{row, etSrc, etDst});
    }

    // ---------------- 内置对照表 ----------------

    /** 常用 Linux input 键码；点条目填到最后光标的输入框，没有光标就复制。 */
    private void showKeyRef() {
        final Dialog d = new Dialog(act);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(14), dp(16), dp(12));
        box.setBackground(Theme.ghost(act, 18));
        box.setFocusableInTouchMode(true);
        box.requestFocus();

        TextView title = new TextView(act);
        title.setText("键码对照表");
        title.setTextSize(17);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Theme.text(act));
        box.addView(title);

        TextView note = new TextView(act);
        note.setText("Linux input (evdev) 数值，不是 Android KeyEvent.KEYCODE_*。");
        note.setTextSize(10);
        note.setTextColor(Theme.sub(act));
        note.setPadding(0, dp(4), 0, dp(10));
        box.addView(note);

        final EditText search = new EditText(act);
        search.setHint("搜索：回车 / ENTER / 28 / 0x1C");
        search.setHintTextColor(Theme.sub(act));
        search.setTextColor(Theme.text(act));
        search.setTextSize(12);
        search.setSingleLine(true);
        search.setBackground(Theme.ghost(act, 10));
        search.setPadding(dp(10), dp(8), dp(10), dp(8));
        box.addView(search, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(act);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(list, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        slp.topMargin = dp(8);
        box.addView(sv, slp);

        TextView foot = new TextView(act);
        foot.setText("点条目 → 填到最后点过的输入框；没有则复制到剪贴板");
        foot.setTextSize(9.5f);
        foot.setTextColor(Theme.sub(act));
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, dp(8), 0, 0);
        box.addView(foot);

        renderKeyList(list, "", d);

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                renderKeyList(list, e.toString().trim(), d);
            }
        });

        d.setContentView(box, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
            android.util.DisplayMetrics dm = act.getResources().getDisplayMetrics();
            int ww = Math.min((int) (dm.widthPixels * 0.92), dp(600));
            w.setLayout(ww, (int) (dm.heightPixels * 0.82));
        }
        d.show();
    }

    private void renderKeyList(LinearLayout list, String q, final Dialog d) {
        list.removeAllViews();
        String group = "";
        int n = 0;
        for (final KeyCodes.K k : KeyCodes.all()) {
            if (!KeyCodes.match(k, q)) continue;
            if (!k.group.equals(group)) {
                group = k.group;
                TextView h = new TextView(act);
                h.setText(group);
                h.setTextSize(10);
                h.setTypeface(Typeface.DEFAULT_BOLD);
                h.setTextColor(Theme.accent(act));
                h.setPadding(dp(4), dp(12), dp(4), dp(4));
                list.addView(h);
            }

            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(8), dp(8), dp(8), dp(8));
            row.setBackground(Theme.ghost(act, 9));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = dp(4);
            row.setLayoutParams(rlp);

            LinearLayout texts = new LinearLayout(act);
            texts.setOrientation(LinearLayout.VERTICAL);
            row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView name = new TextView(act);
            name.setText(k.name);
            name.setTextSize(12);
            name.setTextColor(Theme.text(act));
            texts.addView(name);

            TextView linux = new TextView(act);
            linux.setText(k.linux);
            linux.setTextSize(9);
            linux.setTypeface(Typeface.MONOSPACE);
            linux.setTextColor(Theme.sub(act));
            texts.addView(linux);

            TextView code = new TextView(act);
            code.setText(k.code + "  " + k.hex());
            code.setTextSize(11);
            code.setTypeface(Typeface.MONOSPACE);
            code.setTextColor(Theme.accent(act));
            row.addView(code);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    String val = String.valueOf(k.code);
                    ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("keycode", val));
                    if (lastField != null && lastField.getParent() != null) {
                        String old = lastField.getText().toString().trim();
                        boolean append = lastIsDst && old.length() > 0;
                        lastField.setText(append ? old + "," + val : val);
                        Toast.makeText(act, (append ? "已追加 " : "已填入 ") + k.name + " = " + val,
                                Toast.LENGTH_SHORT).show();
                        d.dismiss();
                    } else {
                        Toast.makeText(act, "已复制 " + k.name + " = " + val, Toast.LENGTH_SHORT).show();
                    }
                }
            });
            list.addView(row);
            n++;
        }
        if (n == 0) {
            TextView empty = new TextView(act);
            empty.setText("没有匹配的键名或数值");
            empty.setTextSize(12);
            empty.setTextColor(Theme.sub(act));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(30), 0, 0);
            list.addView(empty);
        }
    }

    private Button mkMini(String text, View.OnClickListener l) {
        Button b = new Button(act);
        b.setText(text);
        b.setTextSize(12f);
        b.setTextColor(0xFF7BF7C4);
        b.setBackgroundResource(R.drawable.bg_ghost);
        b.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(48));
        lp.leftMargin = dp(3);
        b.setLayoutParams(lp);
        b.setOnClickListener(l);
        return b;
    }

    private EditText mkInput(String hint, boolean numberOnly, String typeHint) {
        EditText et = new EditText(act);
        et.setHint(hint);
        et.setHintTextColor(0xFF8C96A4);
        et.setTextColor(0xFFEDF2F7);
        et.setTextSize(12f);
        et.setTypeface(Typeface.MONOSPACE);
        et.setInputType(numberOnly ? InputType.TYPE_CLASS_NUMBER : InputType.TYPE_CLASS_TEXT);
        et.setSingleLine(true);
        et.setBackgroundResource(R.drawable.bg_input);
        et.setPadding(dp(8), dp(8), dp(8), dp(8));
        et.setHeight(dp(48));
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
                final KeyboardFixRunner.ScanResult r = KeyboardFixRunner.scanDevices(act);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (r.devices.isEmpty()) {
                            log("扫描失败，三条路都没有返回设备：\n" + r.diagnostic);
                            toast("没读到设备，日志里有每条命令的实际输出");
                            return;
                        }
                        log("扫描到 " + r.devices.size() + " 个设备（来源：" + r.source + "）");
                        showDeviceDialog(r.devices);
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
        // 以前这里直接拒绝"映射正在跑"，结果就是用户点了抓键什么也抓不到。
        // 现在改成：先挂起映射并等内核释放 EVIOCGRAB，抓完再自动恢复。
        final boolean wasOn = KbService.isRunning() || KbConfig.wantRun(act);
        KbService.pauseForCapture(act);
        toast(wasOn ? "已暂停映射，请按下要抓取的按键（15 秒）" : "请按下要抓取的按键，15 秒内");
        log("等待按键…（笔侧键就是 BTN_STYLUS 331/332）");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String[] dev = new String[1];
                int code = -1;
                try {
                    // 杀掉到内核放行之间有个时间差，等它真的死了再开监听
                    KeyboardFixRunner.waitDead(act, 900);
                    code = KeyboardFixRunner.captureKey(act, "all", 15000, dev);
                } finally {
                    KbService.resumeAfterCapture();
                }
                final int got = code;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (got > 0) {
                            String cur = target.getText().toString().trim();
                            if (append && cur.length() > 0) {
                                if (!cur.contains(String.valueOf(got))) {
                                    target.setText(cur + "," + got);
                                }
                            } else {
                                target.setText(String.valueOf(got));
                            }
                            log("捕获到键码 " + got + (dev[0] != null ? "，来自 " + dev[0] : ""));
                            if (dev[0] != null && !devices().contains(dev[0])) {
                                log("提示：该键不属于当前设备列表，如需要请把它加入设备");
                            }
                        } else {
                            toast("没抓到按键");
                            log("捕获超时。BTN_TOOL_ 与 BTN_TOUCH 被有意忽略，请按侧键或其它实体键");
                        }
                        if (wasOn) log("映射将在 2 秒内自动恢复");
                        refreshStatus();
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

        persist();
        prefs.edit().putString(KbConfig.PREF_DEVICES, join(devs))
                .putString("kb_device", join(devs)).apply();

        KbConfig.MapResult mr = KbConfig.buildMap(act);
        if (mr.map == null) {
            toast(mr.error);
            KbService.logLine("✗ 校验失败：" + mr.error);
            setStatus("● 配置有误", 0xFFFF7B7B);
            return;
        }

        KbConfig.setWantRun(act, true);
        Intent i = new Intent(act, KbService.class);
        i.setAction(KbService.ACTION_START);
        if (android.os.Build.VERSION.SDK_INT >= 26) act.startForegroundService(i);
        else act.startService(i);

        FloatingService.notifyState(act);
        KbService.logLine("→ 请求常驻：设备 " + devs.size() + "，映射 " + mr.pairs + " 条，单源最多 "
                + mr.maxTargets + " 目标");
        setStatus("… 启动中", 0xFFF2C94C);
        refreshStatus();
    }

    /** 停止只改期望状态，服务自己收尾；不停 Activity，不影响悬浮窗 */
    private void stop() {
        KbConfig.setWantRun(act, false);
        Intent i = new Intent(act, KbService.class);
        i.setAction(KbService.ACTION_STOP);
        act.startService(i);
        FloatingService.notifyState(act);
        KbService.logLine("→ 请求停止，释放设备");
        refreshStatus();
    }

    private void startPolling() {
        if (polling) return;
        polling = true;
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                refreshStatus();
                ui.postDelayed(this, 1000);
            }
        }, 500);
    }

    private void refreshStatus() {
        boolean run = KbService.isRunning();
        boolean want = KbConfig.wantRun(act);
        if (run) {
            setStatus("● 运行中 · " + KbService.statusText(), 0xFF5AE29A);
            btnToggle.setText("停止映射");
        } else if (want) {
            setStatus("… 常驻中 · " + KbService.statusText(), 0xFFF2C94C);
            btnToggle.setText("停止映射");
        } else {
            setStatus("● 空闲（设备重连会自动恢复）", 0xFF8C96A4);
            btnToggle.setText("启动映射");
        }
        String log = KbService.logText();
        if (log.length() > 0 && tvLog != null) {
            if (log.length() > 8000) log = log.substring(0, 8000);
            tvLog.setText(log);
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
        KbService.logLine(line);
        String next = line + "\n" + tvLog.getText().toString();
        if (next.length() > 8000) next = next.substring(0, 8000);
        tvLog.setText(next);
    }

    private void toast(String s) {
        Toast.makeText(act, s, Toast.LENGTH_SHORT).show();
    }
}
