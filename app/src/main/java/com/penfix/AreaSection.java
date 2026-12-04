package com.penfix;

import android.app.Activity;
import android.content.SharedPreferences;
import android.hardware.usb.UsbDevice;
import android.view.View;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.Toast;

/**
 * 「投射」面板：模式 / 比率 / 自动下发 / 插入后行为 / 悬浮窗可见性。
 * 配置改动即时写 prefs，真正下发由「立即下发」或插板时的 UsbAttachActivity 触发。
 */
public final class AreaSection {

    private final Activity act;
    private final SharedPreferences sp;

    private CompoundButton cbOn;
    private CompoundButton cbAuto;
    private CompoundButton cbOpenUi;
    private CompoundButton cbBall;
    private RadioGroup rgMode;
    private EditText etRatio;
    private TextView tvInfo;
    private TextView tvStatus;
    private TextView tvDetail;
    private AreaMapView map;
    private boolean applying = false;

    public AreaSection(Activity act) {
        this.act = act;
        this.sp = AreaConfig.sp(act);
    }

    public void bind(View root) {
        cbOn = (CompoundButton) root.findViewById(R.id.cb_area_on);
        cbAuto = (CompoundButton) root.findViewById(R.id.cb_area_auto);
        cbOpenUi = (CompoundButton) root.findViewById(R.id.cb_area_open_ui);
        cbBall = (CompoundButton) root.findViewById(R.id.cb_area_ball);
        rgMode = (RadioGroup) root.findViewById(R.id.rg_area);
        etRatio = (EditText) root.findViewById(R.id.et_ratio);
        tvInfo = (TextView) root.findViewById(R.id.tv_area_info);
        tvStatus = (TextView) root.findViewById(R.id.tv_area);
        tvDetail = (TextView) root.findViewById(R.id.tv_area_detail);
        map = (AreaMapView) root.findViewById(R.id.area_map);

        cbOn.setChecked(AreaConfig.isEnabled(act));
        cbAuto.setChecked(AreaConfig.isAuto(act));
        cbOpenUi.setChecked(AreaConfig.openUi(act));
        cbBall.setChecked(AreaConfig.showInBall(act));
        etRatio.setText(AreaConfig.ratio(act));
        etRatio.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                refreshMap();
            }
        });

        int mode = AreaConfig.mode(act);
        if (mode == TabletConfig.MODE_MANUAL) {
            rgMode.check(R.id.rb_area_manual);
        } else if (mode == TabletConfig.MODE_STRETCH) {
            rgMode.check(R.id.rb_area_stretch);
        } else {
            rgMode.check(R.id.rb_area_auto);
        }
        updateRatioEnabled();

        cbOn.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean v) {
                AreaConfig.setEnabled(act, v);
                refreshStatus();
            }
        });
        cbAuto.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean v) {
                sp.edit().putBoolean(AreaConfig.P_AUTO, v).apply();
            }
        });
        cbOpenUi.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean v) {
                sp.edit().putBoolean(AreaConfig.P_OPEN_UI, v).apply();
            }
        });
        cbBall.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean v) {
                sp.edit().putBoolean(AreaConfig.P_SHOW, v).apply();
            }
        });
        rgMode.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup g, int id) {
                sp.edit().putInt(AreaConfig.P_MODE, currentMode()).apply();
                updateRatioEnabled();
                refreshMap();
            }
        });
        root.findViewById(R.id.btn_apply_area).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                apply();
            }
        });

        refreshInfo();
        refreshStatus();
        refreshMap();
    }

    /** 按当前模式/比率重画感应区标尺。 */
    public void refreshMap() {
        if (map == null) return;
        UsbDevice d = TabletConfig.findTablet(act);
        String model = d == null ? "" : TabletConfig.modelOf(d);
        int[] mm = TabletConfig.sizeOf(model);
        float w = mm == null ? 155f : mm[0];
        float h = mm == null ? 85f : mm[1];
        map.setTablet(model, w, h);

        int mode = currentMode();
        String ratio = etRatio.getText() == null ? "" : etRatio.getText().toString();
        int[] r;
        if (mode == TabletConfig.MODE_MANUAL) {
            r = TabletConfig.previewRegion(mode, ratio, model, TabletConfig.metrics(act));
        } else {
            r = TabletConfig.previewRegion(mode, ratio, model, TabletConfig.metrics(act));
        }
        map.setRegion(r, TabletConfig.regionPercent(r));
    }

    private int currentMode() {
        int id = rgMode.getCheckedRadioButtonId();
        if (id == R.id.rb_area_manual) return TabletConfig.MODE_MANUAL;
        if (id == R.id.rb_area_stretch) return TabletConfig.MODE_STRETCH;
        return TabletConfig.MODE_AUTO;
    }

    private void updateRatioEnabled() {
        boolean manual = currentMode() == TabletConfig.MODE_MANUAL;
        etRatio.setEnabled(manual);
        etRatio.setAlpha(manual ? 1f : 0.45f);
    }

    public void refreshInfo() {
        if (tvInfo == null) return;
        UsbDevice d = TabletConfig.findTablet(act);
        android.util.DisplayMetrics dm = TabletConfig.metrics(act);
        StringBuilder sb = new StringBuilder();
        sb.append("屏幕 ").append(dm.widthPixels).append("×").append(dm.heightPixels)
                .append(dm.widthPixels >= dm.heightPixels ? " 横屏" : " 竖屏");
        if (d == null) {
            sb.append("\n设备：未连接");
        } else {
            sb.append("\n设备：").append(d.getProductName())
                    .append("  ").append(String.format("%04X:%04X", d.getVendorId(), d.getProductId()));
            int[] mm = TabletConfig.sizeOf(TabletConfig.modelOf(d));
            if (mm != null) sb.append("\n板面：").append(mm[0]).append("×").append(mm[1]).append(" mm");
            boolean perm = ((android.hardware.usb.UsbManager) act.getSystemService(Activity.USB_SERVICE))
                    .hasPermission(d);
            sb.append(perm ? "\n权限：已授权" : "\n权限：未授权（插拔一次或在 penfix 面板申请）");
        }
        tvInfo.setText(sb.toString());
        refreshMap();
    }

    public void refreshStatus() {
        if (tvStatus == null) return;
        tvStatus.setText(AreaConfig.statusLine(act));
        tvStatus.setTextColor(0xFF5AE29A);
        tvDetail.setText(AreaConfig.detail(act));
    }

    private void apply() {
        if (!cbOn.isChecked()) {
            toast("先打开「开启投射」总开关");
            return;
        }
        if (applying) {
            toast("正在下发，稍等");
            return;
        }
        applying = true;
        String ratio = etRatio.getText().toString().trim();
        sp.edit().putString(AreaConfig.P_RATIO, ratio)
                .putInt(AreaConfig.P_MODE, currentMode()).apply();
        tvStatus.setText("… 下发中（USB 控制传输）");
        tvStatus.setTextColor(0xFFF2C94C);
        new Thread(new Runnable() {
            @Override
            public void run() {
                final TabletConfig.Result r = AreaConfig.applyAndRemember(act);
                FloatingService.notifyState(act);
                act.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        applying = false;
                        refreshStatus();
                        refreshInfo();
                        if (!r.ok) toast(r.msg.split("\n")[0]);
                        else FloatingService.bubble(act, "已完成校准");
                    }
                });
            }
        }).start();
    }

    private void toast(String s) {
        Toast.makeText(act, s, Toast.LENGTH_SHORT).show();
    }
}
