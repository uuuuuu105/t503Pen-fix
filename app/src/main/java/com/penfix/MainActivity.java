package com.penfix;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 左侧菜单 + 右侧内容：
 *   未选中 → 右侧全空白
 *   选中 penfix / keyboardfix / 投射 → 展开对应面板
 * 再次点击同一项可取消选中。左侧底部是「启用悬浮窗」总开关。
 */
public class MainActivity extends Activity {

    private static final int NONE = 0;
    private static final int PENFIX = 1;
    private static final int KEYBOARD = 2;
    private static final int AREA = 3;

    private int selected = NONE;
    private View panelPenfix;
    private View panelKeyboard;
    private View panelArea;
    private TextView tvNavRoot;
    private View navPenfix;
    private View navKeyboard;
    private View navArea;
    private CompoundButton cbFloat;

    private PenfixSection penfix;
    private KeyboardSection keyboard;
    private AreaSection area;
    private SharedPreferences sp;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        getWindow().setStatusBarColor(0xFF0A0C0F);
        getWindow().setNavigationBarColor(0xFF0F1216);
        sp = getSharedPreferences(FloatingService.PREFS, MODE_PRIVATE);

        panelPenfix = findViewById(R.id.panel_penfix);
        panelKeyboard = findViewById(R.id.panel_keyboard);
        panelArea = findViewById(R.id.panel_area);
        tvNavRoot = (TextView) findViewById(R.id.tv_nav_root);
        navPenfix = findViewById(R.id.btn_nav_penfix);
        navKeyboard = findViewById(R.id.btn_nav_keyboard);
        navArea = findViewById(R.id.btn_nav_area);
        cbFloat = (CompoundButton) findViewById(R.id.cb_float);

        penfix = new PenfixSection(this);
        penfix.bind(panelPenfix);

        keyboard = new KeyboardSection(this);
        keyboard.bind(panelKeyboard);

        area = new AreaSection(this);
        area.bind(panelArea);

        navPenfix.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                select(PENFIX);
            }
        });
        navKeyboard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                select(KEYBOARD);
            }
        });
        navArea.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                select(AREA);
            }
        });
        findViewById(R.id.btn_nav_root).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                checkRoot();
            }
        });

        cbFloat.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                setFloatEnabled(checked);
            }
        });

        select(PENFIX);

        Intent it = getIntent();
        if (it != null && android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(it.getAction())) {
            penfix.onUsbIntent(it);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(intent.getAction())) {
            penfix.onUsbIntent(intent);
        }
    }

    private void select(int which) {
        selected = which;
        panelPenfix.setVisibility(which == PENFIX ? View.VISIBLE : View.GONE);
        panelKeyboard.setVisibility(which == KEYBOARD ? View.VISIBLE : View.GONE);
        panelArea.setVisibility(which == AREA ? View.VISIBLE : View.GONE);
        navPenfix.setSelected(which == PENFIX);
        navKeyboard.setSelected(which == KEYBOARD);
        navArea.setSelected(which == AREA);
        if (which == AREA) {
            area.refreshInfo();
            area.refreshStatus();
        }
        View shown = which == PENFIX ? panelPenfix
                : which == KEYBOARD ? panelKeyboard
                : which == AREA ? panelArea : null;
        if (shown != null) {
            shown.setAlpha(0f);
            shown.setTranslationY(dp(10));
            shown.animate().alpha(1f).translationY(0f)
                    .setDuration(200)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .start();
        }
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    // ---------------- 悬浮窗总开关 ----------------

    private boolean canOverlay() {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);
    }

    private void setFloatEnabled(boolean on) {
        if (on) {
            if (!canOverlay()) {
                toast("先授予悬浮窗权限");
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception ignored) {
                }
                cbFloat.setChecked(false);
                return;
            }
            sp.edit().putBoolean(FloatingService.P_ENABLED, true).apply();
            Intent i = new Intent(this, FloatingService.class);
            i.putExtra(FloatingService.EXTRA_DEVICE,
                    sp.getString(FloatingService.KEY_DEVICE, "/dev/input/event17"));
            i.putExtra(FloatingService.EXTRA_TIMEOUT,
                    sp.getString(FloatingService.KEY_TIMEOUT, ScriptRunner.DEFAULT_TIMEOUT));
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
            else startService(i);
            toast("悬浮窗已启用");
        } else {
            sp.edit().putBoolean(FloatingService.P_ENABLED, false).apply();
            stopService(new Intent(this, FloatingService.class));
            toast("悬浮窗已关闭");
        }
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
                            tvNavRoot.setText("● su 可用");
                            tvNavRoot.setTextColor(0xFF3FB950);
                        } else {
                            tvNavRoot.setText("● 无 su");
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
        area.refreshInfo();
        cbFloat.setOnCheckedChangeListener(null);
        cbFloat.setChecked(sp.getBoolean(FloatingService.P_ENABLED, false));
        cbFloat.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                setFloatEnabled(checked);
            }
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        keyboard.onPause();
        penfix.onPause();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
