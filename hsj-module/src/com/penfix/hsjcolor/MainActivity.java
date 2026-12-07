package com.penfix.hsjcolor;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** 模块自带的控制面板：在模块 App 里点按钮，广播给画世界Pro 进程。 */
public class MainActivity extends Activity {

    private TextView logView;
    private EditText hexInput;
    private BroadcastReceiver resultRx;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(16));
        root.setBackgroundColor(0xFF121212);

        TextView title = new TextView(this);
        title.setText("HSJ 画笔颜色 v2");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(20f);
        root.addView(title);

        TextView tip = new TextView(this);
        tip.setText("1. LSPosed 里启用本模块，作用域勾「画世界Pro」\n"
                + "2. 打开画世界Pro 进一张画布\n"
                + "3. 回来这里点「读取」，或直接 adb 看 PF-HSJ 日志");
        tip.setTextColor(0xFFAAAAAA);
        tip.setTextSize(13f);
        tip.setPadding(0, dp(8), 0, dp(12));
        root.addView(tip);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        hexInput = new EditText(this);
        hexInput.setHint("#FF3366");
        hexInput.setText("#FF3366");
        hexInput.setTextColor(0xFFFFFFFF);
        hexInput.setHintTextColor(0xFF666666);
        hexInput.setInputType(InputType.TYPE_CLASS_TEXT);
        hexInput.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(hexInput, lp);

        Button setBtn = new Button(this);
        setBtn.setText("写字段");
        setBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                send("set", text(hexInput));
            }
        });
        row.addView(setBtn);
        Button setAllBtn = new Button(this);
        setAllBtn.setText("写全部");
        setAllBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                send("setall", text(hexInput));
            }
        });
        row.addView(setAllBtn);
        root.addView(row);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);

        row2.addView(btn("读取", "get", false), weight());
        row2.addView(btn("全量dump", "dump", false), weight());
        row2.addView(btn("画笔覆盖", "paint", true), weight());
        root.addView(row2);

        LinearLayout row2b = new LinearLayout(this);
        row2b.setOrientation(LinearLayout.HORIZONTAL);
        row2b.addView(btn("① 快照", "snap", false), weight());
        row2b.addView(btn("② 对比", "diff", false), weight());
        row2b.addView(btn("③ 锁定", "lock", false), weight());
        root.addView(row2b);

        LinearLayout row3 = new LinearLayout(this);
        row3.setOrientation(LinearLayout.HORIZONTAL);
        row3.addView(btn("停止覆盖", "off", false), weight());
        row3.addView(btn("诊断", "diag", false), weight());
        row3.addView(btn("清屏", null, false), weight());
        root.addView(row3);

        ScrollView sv = new ScrollView(this);
        logView = new TextView(this);
        logView.setTextColor(0xFF8FE388);
        logView.setTextSize(12f);
        logView.setTextIsSelectable(true);
        logView.setPadding(0, dp(10), 0, 0);
        sv.addView(logView);
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);

        resultRx = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                String t = i == null ? null : i.getStringExtra("text");
                if (t != null) append(t);
            }
        };
        IntentFilter f = new IntentFilter(Ctl.ACTION_RESULT);
        try {
            registerReceiver(resultRx, f, 2);
        } catch (Throwable t) {
            registerReceiver(resultRx, f);
        }
    }

    @Override
    protected void onDestroy() {
        try {
            unregisterReceiver(resultRx);
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    private Button btn(String label, final String cmd, final boolean withHex) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (cmd == null) {
                    logView.setText("");
                    return;
                }
                send(cmd, withHex ? text(hexInput) : null);
            }
        });
        return b;
    }

    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    }

    private void send(String cmd, String hex) {
        Intent i = new Intent(Ctl.ACTION_CMD);
        i.setPackage(Ctl.PKG);
        i.putExtra("cmd", cmd);
        if (hex != null) i.putExtra("hex", hex);
        sendBroadcast(i);
        append("> " + cmd + (hex == null ? "" : " " + hex));
    }

    private static String text(EditText e) {
        Editable ed = e.getText();
        return ed == null ? "" : ed.toString();
    }

    private void append(String s) {
        CharSequence old = logView.getText();
        String base = old == null ? "" : old.toString();
        if (base.length() > 12000) base = base.substring(base.length() - 8000);
        logView.setText(base + s + "\n");
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
