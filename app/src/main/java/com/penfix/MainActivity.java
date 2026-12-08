package com.penfix;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.Switch;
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
    private static final int SETTINGS = 4;
    private static final int MODULE = 5;

    private int selected = NONE;
    private View panelPenfix;
    private View panelKeyboard;
    private View panelArea;
    private View panelSettings;
    private View panelModule;
    private TextView tvNavRoot;
    private View navPenfix;
    private View navKeyboard;
    private View navArea;
    private View navSettings;
    private View navModule;
    private Switch swFloat;
    private SwipeDeck deck;
    private boolean floatSyncing;

    private PenfixSection penfix;
    private KeyboardSection keyboard;
    private AreaSection area;
    private SettingsSection settings;
    private ModuleSection modules;
    private SharedPreferences sp;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        sp = getSharedPreferences(FloatingService.PREFS, MODE_PRIVATE);

        panelPenfix = findViewById(R.id.panel_penfix);
        panelKeyboard = findViewById(R.id.panel_keyboard);
        panelArea = findViewById(R.id.panel_area);
        panelSettings = findViewById(R.id.panel_settings);
        panelModule = findViewById(R.id.panel_module);
        tvNavRoot = (TextView) findViewById(R.id.tv_nav_root);
        navPenfix = findViewById(R.id.btn_nav_penfix);
        navKeyboard = findViewById(R.id.btn_nav_keyboard);
        navArea = findViewById(R.id.btn_nav_area);
        navSettings = findViewById(R.id.btn_nav_settings);
        navModule = findViewById(R.id.btn_nav_module);
        // 页面根布局都是透明 ScrollView，滑动时两页会互相透出来；先铺一层同款页面底色
        applyPageBackgrounds();
        deck = (SwipeDeck) findViewById(R.id.deck);
        if (deck != null) {
            deck.setOnSwipeListener(new SwipeDeck.OnSwipeListener() {
                @Override
                public void onSwipe(int dir) {
                    int next = navIndex(selected) + dir;
                    if (next >= 0 && next < NAV_ORDER.length) select(NAV_ORDER[next], dir);
                }
            });
        }
        swFloat = (Switch) findViewById(R.id.sw_float);
        if (swFloat != null) {
            swFloat.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    if (floatSyncing || checked == FloatingService.enabled(MainActivity.this)) return;
                    setFloatEnabled(checked);
                }
            });
        }

        penfix = new PenfixSection(this);
        if (panelPenfix != null) penfix.bind(panelPenfix);

        keyboard = new KeyboardSection(this);
        if (panelKeyboard != null) keyboard.bind(panelKeyboard);

        area = new AreaSection(this);
        if (panelArea != null) area.bind(panelArea);

        settings = new SettingsSection(this);
        if (panelSettings != null) settings.bind(panelSettings);

        modules = new ModuleSection(this);
        if (panelModule != null) modules.bind(panelModule);
        ensureBuiltinModules();

        navPenfix.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                tap(PENFIX);
            }
        });
        navKeyboard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                tap(KEYBOARD);
            }
        });
        navArea.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                tap(AREA);
            }
        });
        if (navModule != null) {
            navModule.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    tap(MODULE);
                }
            });
        }
        if (navSettings != null) {
            navSettings.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    tap(SETTINGS);
                }
            });
        }
        bindNavPress();
        tvNavRoot.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                checkRoot();
            }
        });

        // 平板：每个功能页由单列拆成左右双页（放在全部 bind 之后，卡片换父容器不影响 id 查找）
        BookPages.apply(panelPenfix);
        BookPages.apply(panelKeyboard);
        BookPages.apply(panelArea);
        BookPages.apply(panelSettings);
        BookPages.apply(panelModule);

        select(sp.getInt("nav_tab", PENFIX));
        // 放在所有 bind 之后：动态创建的槽位、按钮才能一起被着色
        Theme.apply(this);
        maybeShowChangelog();
        bindDevEntry();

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

    /** 更新后第一次打开：弹一次本版更新内容。 */
    private void maybeShowChangelog() {
        String vn = null;
        try {
            vn = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        if (vn == null) return;
        if (vn.equals(sp.getString(FloatingService.P_LAST_VERSION, ""))) return;
        sp.edit().putString(FloatingService.P_LAST_VERSION, vn).apply();
        new android.app.AlertDialog.Builder(this)
                .setTitle("已更新到 v" + vn)
                .setMessage(Changelog.forVersion(vn))
                .setPositiveButton("知道了", null)
                .setNeutralButton("完整更新记录", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        // 「完整更新记录」= 跳到设置页并直接展开更新公告
                        if (settings != null) settings.setChangelogOpen(true);
                        tap(SETTINGS);
                    }
                })
                .show();
    }

    /** 给每个页面铺上和窗口同色的不透明底，避免左右切换时上一页从新页的空隙里透出来。 */
    private void applyPageBackgrounds() {
        View[] all = {panelPenfix, panelKeyboard, panelArea, panelModule, panelSettings};
        for (int i = 0; i < all.length; i++) {
            if (all[i] != null) all[i].setBackground(Theme.pageBackground(this));
        }
    }

    private static final int[] NAV_ORDER = {PENFIX, KEYBOARD, AREA, MODULE, SETTINGS};

    private int navIndex(int tab) {
        for (int i = 0; i < NAV_ORDER.length; i++) {
            if (NAV_ORDER[i] == tab) return i;
        }
        return 0;
    }

    private View panelFor(int tab) {
        switch (tab) {
            case PENFIX: return panelPenfix;
            case KEYBOARD: return panelKeyboard;
            case AREA: return panelArea;
            case MODULE: return panelModule;
            case SETTINGS: return panelSettings;
            default: return null;
        }
    }

    /** 导航点按也走左右滑动：按页序算方向。 */
    private void tap(int which) {
        int from = navIndex(selected);
        int to = navIndex(which);
        select(which, from == to ? 0 : (to > from ? 1 : -1));
    }

    private void select(int which) {
        select(which, 0);
    }

    private void select(int which, int dir) {
        View old = panelFor(selected);
        selected = which;
        sp.edit().putInt("nav_tab", which).apply();

        View shown = panelFor(which);
        View[] all = {panelPenfix, panelKeyboard, panelArea, panelModule, panelSettings};
        boolean sliding = dir != 0 && old != null && shown != null && old != shown;
        for (int i = 0; i < all.length; i++) {
            View p = all[i];
            if (p == null) continue;
            boolean visible = p == shown || (sliding && p == old);
            p.setVisibility(visible ? View.VISIBLE : View.GONE);
            if (!visible) {
                p.animate().cancel();
                p.setTranslationX(0f);
                p.setTranslationY(0f);
                p.setAlpha(1f);
            }
        }

        navPenfix.setSelected(which == PENFIX);
        navKeyboard.setSelected(which == KEYBOARD);
        navArea.setSelected(which == AREA);
        if (navSettings != null) navSettings.setSelected(which == SETTINGS);
        if (navModule != null) navModule.setSelected(which == MODULE);
        Theme.refreshNav(this);
        if (which == AREA) {
            area.refreshInfo();
            area.refreshStatus();
        }
        if (which == MODULE && modules != null) modules.refreshInstalled();

        if (shown != null) {
            // 页面可能在不可见时由 Section 动态补过卡片；切回来时整页再刷一次主题，
            // 否则这些卡片会保留 XML/创建时的夜间底色，日间模式下整页发暗。
            Theme.applyTo(shown);
            if (sliding) {
                slide(shown, old, dir);
            } else {
                shown.animate().cancel();
                shown.setTranslationX(0f);
                shown.setAlpha(1f);
                if (old != null && old != shown) {
                    old.animate().cancel();
                    old.setVisibility(View.GONE);
                    old.setTranslationX(0f);
                    old.setTranslationY(0f);
                }
            }
            // 页面内容可能在不可见时变过高度，显示后重新均分左右页。
            if (shown.getTag() instanceof BookPages) ((BookPages) shown.getTag()).postRebalance();
        }
    }

    /** 切页：手机左右滑、平板上下滑；旧页 170ms 整页滑出，新页 260ms 滑入，不做淡入。 */
    private void slide(final View in, final View out, int dir) {
        boolean vertical = getResources().getBoolean(R.bool.deck_vertical);
        float span;
        if (vertical) {
            span = deck != null && deck.getHeight() > 0
                    ? deck.getHeight() : getResources().getDisplayMetrics().heightPixels;
        } else {
            span = deck != null && deck.getWidth() > 0
                    ? deck.getWidth() : getResources().getDisplayMetrics().widthPixels;
        }
        in.animate().cancel();
        out.animate().cancel();
        in.bringToFront();
        in.setAlpha(1f);
        in.setTranslationX(0f);
        in.setTranslationY(0f);

        if (vertical) {
            in.setTranslationY(dir > 0 ? span : -span);
            in.animate().translationY(0f).setDuration(260).setInterpolator(Motion.EASE).start();
            out.animate().translationY(dir > 0 ? -span * 1.05f : span * 1.05f)
                    .setDuration(170).setInterpolator(Motion.EASE)
                    .withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            out.setVisibility(View.GONE);
                            out.setTranslationY(0f);
                        }
                    }).start();
        } else {
            in.setTranslationX(dir > 0 ? span : -span);
            in.animate().translationX(0f).setDuration(260).setInterpolator(Motion.EASE).start();
            out.animate().translationX(dir > 0 ? -span * 1.05f : span * 1.05f)
                    .setDuration(170).setInterpolator(Motion.EASE)
                    .withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            out.setVisibility(View.GONE);
                            out.setTranslationX(0f);
                        }
                    }).start();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (settings != null) settings.onActivityResult(req, res, data);
        if (modules != null) modules.onActivityResult(req, res, data);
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
                syncFloatSwitch();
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
            syncFloatSwitch();
        } else {
            sp.edit().putBoolean(FloatingService.P_ENABLED, false).apply();
            stopService(new Intent(this, FloatingService.class));
            toast("悬浮窗已关闭");
            syncFloatSwitch();
        }
    }

    /** 悬浮窗开关与状态行跟着运行状态走。 */
    private void syncFloatSwitch() {
        boolean on = FloatingService.enabled(this);
        if (swFloat != null) {
            floatSyncing = true;
            swFloat.setChecked(on);
            floatSyncing = false;
        }
        TextView state = (TextView) findViewById(R.id.tv_float_state);
        if (state != null) {
            state.setText(on ? "常驻控制台 · 运行中" : "常驻控制台 · 已关闭");
            state.setTextColor(on ? Theme.accent(this) : Theme.sub(this));
        }
    }

    /** 底部导航按下时轻微缩放，松手弹回。 */
    private void bindNavPress() {
        int[] ids = {R.id.btn_nav_penfix, R.id.btn_nav_keyboard, R.id.btn_nav_area,
                R.id.btn_nav_module, R.id.btn_nav_settings};
        for (int id : ids) {
            final View item = findViewById(id);
            if (item == null) continue;
            item.setOnTouchListener(new View.OnTouchListener() {
                @Override
                public boolean onTouch(View v, MotionEvent e) {
                    int action = e.getActionMasked();
                    if (action == MotionEvent.ACTION_DOWN) {
                        v.animate().scaleX(0.97f).scaleY(0.97f)
                                .setDuration(80).setInterpolator(Motion.EASE).start();
                    } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        v.animate().scaleX(1f).scaleY(1f)
                                .setDuration(160).setInterpolator(Motion.EASE).start();
                    }
                    return false;
                }
            });
        }
    }

    private void checkRoot() {
        tvNavRoot.setText("… 校验中");
        tvNavRoot.setTextColor(0xFFF2C94C);
        new Thread(new Runnable() {
            @Override
            public void run() {
                final boolean ok = RootShell.hasRoot();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (ok) {
                            tvNavRoot.setText("● su 可用");
                            tvNavRoot.setTextColor(0xFF5AE29A);
                        } else {
                            tvNavRoot.setText("● 无 su");
                            tvNavRoot.setTextColor(0xFFFF7B7B);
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
        // 外部 .jar 导入后回到前台，模块列表必须重读，否则看不到刚装的模块
        if (modules != null) modules.refreshInstalled();
        syncFloatSwitch();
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

    // ---------------- 开发者模式 ----------------

    /** 左上角品牌字是隐藏入口：点一下弹密钥框，密钥正确才进。 */
    private void bindDevEntry() {
        View.OnClickListener l = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (sp.getBoolean("dev_mode", false)) {
                    // 已解锁过：PF 就是开发者模式入口，不再重复弹密钥。
                    markDevMode();
                    if (modules != null) modules.refreshInstalled();
                    Toast.makeText(MainActivity.this, "开发者模式", Toast.LENGTH_SHORT).show();
                } else {
                    showDevDialog();
                }
            }
        };
        View t = findViewById(R.id.tv_app_title);
        View s = findViewById(R.id.tv_app_sub);
        View brand = findViewById(R.id.tv_nav_brand);
        if (t != null) t.setOnClickListener(l);
        if (s != null) s.setOnClickListener(l);
        if (brand != null) brand.setOnClickListener(l);
        if (sp.getBoolean("dev_mode", false)) markDevMode();
    }

    private void markDevMode() {
        TextView sub = (TextView) findViewById(R.id.tv_app_sub);
        if (sub != null) {
            sub.setText("PENFIX · DEV MODE");
            sub.setTextColor(Theme.accent(this));
        }
        TextView brand = (TextView) findViewById(R.id.tv_nav_brand);
        if (brand != null) brand.setTextColor(Theme.accent(this));
    }

    private void showDevDialog() {
        final android.app.Dialog d = new android.app.Dialog(this);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);

        float den = getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(18), dp(18), dp(14));
        box.setBackground(Theme.ghost(this, 16));

        final EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setHint("密钥");
        et.setHintTextColor(Theme.sub(this));
        et.setTextColor(Theme.text(this));
        et.setTextSize(14);
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        et.setBackground(Theme.ghost(this, 10));
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        box.addView(et, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button ok = new Button(this);
        ok.setText("确认");
        ok.setAllCaps(false);
        ok.setTextSize(14);
        ok.setTextColor(Theme.accent(this));
        ok.setBackground(Theme.ghost(this, 10));
        ok.setStateListAnimator(null);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        olp.topMargin = dp(12);
        box.addView(ok, olp);

        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final String input = et.getText().toString();
                ok.setEnabled(false);
                ok.setText("校验中…");
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final int result = DevKey.verify(MainActivity.this, input);
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (!d.isShowing()) return;
                                if (result == DevKey.OK) {
                                    d.dismiss();
                                    enterDevMode();
                                } else {
                                    ok.setEnabled(true);
                                    ok.setText("确认");
                                    String msg = result == DevKey.ERR_KEY ? "密钥不对"
                                            : result == DevKey.ERR_SOFTWARE ? "签名/内置文件校验失败"
                                            : result == DevKey.ERR_TOKEN ? "设备绑定校验失败"
                                            : "校验异常";
                                    Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
                                }
                            }
                        });
                    }
                }, "penfix-dev-key").start();
            }
        });

        d.setContentView(box);
        android.view.Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            w.setLayout((int) (280 * den), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    private void enterDevMode() {
        sp.edit().putBoolean("dev_mode", true).apply();
        markDevMode();
        if (modules != null) modules.refreshInstalled();
        Toast.makeText(this, "开发者模式已开启", Toast.LENGTH_SHORT).show();
        installDevModule();
    }

    /** 应用生成 / 构建排障 / 网易云登录这三个模块随 APK 分发，启动后在后台装进模块页。 */
    private void ensureBuiltinModules() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final int n = com.penfix.BuiltinModules.ensure(MainActivity.this);
                if (n > 0) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (modules != null) modules.refreshInstalled();
                        }
                    });
                }
            }
        }, "penfix-builtin-modules").start();
    }

    /** 开发者模块内置在 APK assets 里，本地安装，不走公开仓库。 */
    private void installDevModule() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                String msg;
                try {
                    com.penfix.module.ModuleInfo have = null;
                    for (com.penfix.module.ModuleInfo m : com.penfix.module.ModuleManager.installed(MainActivity.this)) {
                        if ("dev".equals(m.id)) have = m;
                    }
                    if (have != null) {
                        msg = "开发者模块 v" + have.version + " 已在";
                    } else {
                        java.io.InputStream in = getAssets().open("modules/dev-1.pmod");
                        java.io.File tmp = new java.io.File(getCacheDir(), "dev_builtin.pmod");
                        java.io.FileOutputStream fo = new java.io.FileOutputStream(tmp);
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
                        fo.close();
                        in.close();
                        com.penfix.module.ModuleInfo m =
                                com.penfix.module.ModuleManager.install(MainActivity.this, tmp, "");
                        tmp.delete();
                        msg = "开发者模块 v" + m.version + " 已就绪";
                    }
                } catch (Exception e) {
                    msg = "开发者模块安装失败：" + (e.getMessage() == null ? e.toString() : e.getMessage());
                }
                final String fmsg = msg;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(MainActivity.this, fmsg, Toast.LENGTH_LONG).show();
                        if (modules != null) modules.refreshInstalled();
                    }
                });
            }
        }, "penfix-dev-module").start();
    }
}
