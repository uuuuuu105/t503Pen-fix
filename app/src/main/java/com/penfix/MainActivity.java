package com.penfix;

import android.app.Activity;
import android.content.Intent;
import android.hardware.usb.UsbManager;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 左侧菜单 + 右侧内容：
 *   未选中 → 右侧全空白
 *   选中 penfix / keyboardfix → 展开对应面板
 * 再次点击同一项可取消选中。
 */
public class MainActivity extends Activity {

    private static final int NONE = 0;
    private static final int PENFIX = 1;
    private static final int KEYBOARD = 2;

    private int selected = NONE;
    private View panelPenfix;
    private View panelKeyboard;
    private TextView tvNavRoot;
    private Button navPenfix;
    private Button navKeyboard;

    private PenfixSection penfix;
    private KeyboardSection keyboard;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        panelPenfix = findViewById(R.id.panel_penfix);
        panelKeyboard = findViewById(R.id.panel_keyboard);
        tvNavRoot = (TextView) findViewById(R.id.tv_nav_root);
        navPenfix = (Button) findViewById(R.id.btn_nav_penfix);
        navKeyboard = (Button) findViewById(R.id.btn_nav_keyboard);

        penfix = new PenfixSection(this);
        penfix.bind(panelPenfix);

        keyboard = new KeyboardSection(this);
        keyboard.bind(panelKeyboard);

        navPenfix.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                select(selected == PENFIX ? NONE : PENFIX);
            }
        });
        navKeyboard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                select(selected == KEYBOARD ? NONE : KEYBOARD);
            }
        });
        findViewById(R.id.btn_nav_root).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                checkRoot();
            }
        });

        select(NONE);

        // 由 USB 插入事件拉起时，直接展开 penfix 面板并申请访问权限
        Intent it = getIntent();
        if (it != null && UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(it.getAction())) {
            select(PENFIX);
        }
        penfix.onUsbIntent(it);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(intent.getAction())) {
            select(PENFIX);
        }
        penfix.onUsbIntent(intent);
    }

    private void select(int which) {
        selected = which;
        panelPenfix.setVisibility(which == PENFIX ? View.VISIBLE : View.GONE);
        panelKeyboard.setVisibility(which == KEYBOARD ? View.VISIBLE : View.GONE);
        navPenfix.setSelected(which == PENFIX);
        navKeyboard.setSelected(which == KEYBOARD);
    }

    private void checkRoot() {
        tvNavRoot.setText("… 校验中");
        tvNavRoot.setTextColor(0xFFD29922);
        new Thread(new Runnable() {
            @Override
            public void run() {
                final boolean ok = RootShell.hasRoot();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (ok) {
                            tvNavRoot.setText("● su 可用\nuid=0");
                            tvNavRoot.setTextColor(0xFF3FB950);
                        } else {
                            tvNavRoot.setText("● su 不可用\n两个工具都无法工作");
                            tvNavRoot.setTextColor(0xFFF85149);
                        }
                        Toast.makeText(MainActivity.this,
                                ok ? "su 可用" : "su 不可用", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        penfix.refreshOverlay();
        penfix.onResume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        keyboard.onPause();
        penfix.onPause();
    }
}
