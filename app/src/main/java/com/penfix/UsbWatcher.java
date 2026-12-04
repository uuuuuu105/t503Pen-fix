package com.penfix;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * USB 外设联动。
 *
 * 这个弹窗（"允许 X 访问 [设备] 吗？"）是 Android 的 USB 设备权限请求：
 *   1. 应用在清单里声明 USB_DEVICE_ATTACHED + device_filter，插入设备时才会出现在选择框里
 *   2. 应用调用 UsbManager.requestPermission() 时，系统才弹出这条授权框
 *
 * 这里只申请「访问权」，不去 claimInterface —— 把 HID 接口抢过来会让系统拿不到笔事件，
 * 与 penfix 依赖 /dev/input 的工作方式冲突。
 */
public final class UsbWatcher {

    public static final String ACTION_PERM = "com.penfix.USB_PERMISSION";

    private final Activity act;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final TextView tv;

    private boolean registered = false;
    private String lastAttach = "";
    private Runnable onAttach;

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context ctx, Intent intent) {
            String action = intent.getAction();
            if (ACTION_PERM.equals(action)) {
                boolean granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false);
                UsbDevice d = null;
                try {
                    d = (UsbDevice) intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                } catch (Throwable ignored) {
                }
                String name = d == null ? "设备" : d.getDeviceName();
                toast(granted ? "已授权：" + name : "拒绝了：" + name);
                refresh();
                if (granted) fireAttach();
            } else if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(action)) {
                UsbDevice d = null;
                try {
                    d = (UsbDevice) intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                } catch (Throwable ignored) {
                }
                if (d != null) {
                    lastAttach = describe(d);
                    toast("检测到 USB 设备：" + d.getProductName());
                }
                refresh();
                requestMissing();
                fireAttach();
            } else if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(action)) {
                refresh();
            }
        }
    };

    public UsbWatcher(Activity act, TextView tv) {
        this.act = act;
        this.tv = tv;
    }

    public void bind(View root) {
        root.findViewById(R.id.btn_usb).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                refresh();
                requestMissing();
            }
        });
    }

    public void onResume() {
        if (!registered) {
            IntentFilter f = new IntentFilter();
            f.addAction(ACTION_PERM);
            f.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
            f.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
            if (Build.VERSION.SDK_INT >= 33) {
                act.registerReceiver(rx, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                act.registerReceiver(rx, f);
            }
            registered = true;
        }
        refresh();
    }

    public void onPause() {
        if (registered) {
            try {
                act.unregisterReceiver(rx);
            } catch (Exception ignored) {
            }
            registered = false;
        }
    }

    /** 由 MainActivity 在 USB 插入拉起时调用。 */
    public void onAttachIntent(Intent intent) {
        if (intent == null || !UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(intent.getAction())) return;
        UsbDevice d = null;
        try {
            d = (UsbDevice) intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
        } catch (Throwable ignored) {
        }
        if (d != null) {
            lastAttach = describe(d);
        }
        refresh();
        requestMissing();
        fireAttach();
    }

    /** 设备插入或授权成功时回调（用于自动下发区域设置）。 */
    public void setOnAttach(Runnable r) {
        this.onAttach = r;
    }

    private void fireAttach() {
        if (onAttach != null) ui.post(onAttach);
    }

    // ---------------- 设备枚举 ----------------

    private UsbManager mgr() {
        return (UsbManager) act.getSystemService(Context.USB_SERVICE);
    }

    private List<UsbDevice> devices() {
        List<UsbDevice> out = new ArrayList<UsbDevice>();
        UsbManager m = mgr();
        if (m == null) return out;
        HashMap<String, UsbDevice> map = m.getDeviceList();
        for (UsbDevice d : map.values()) out.add(d);
        return out;
    }

    private static String hex4(int v) {
        String s = Integer.toHexString(v);
        while (s.length() < 4) s = "0" + s;
        return s;
    }

    private static String describe(UsbDevice d) {
        String name = d.getProductName();
        if (name == null) name = d.getDeviceName();
        return name + "  [" + hex4(d.getVendorId()) + ":" + hex4(d.getProductId()) + "]";
    }

    private static boolean looksTablet(UsbDevice d) {
        String name = (d.getProductName() == null ? "" : d.getProductName()).toLowerCase();
        String manu = (d.getManufacturerName() == null ? "" : d.getManufacturerName()).toLowerCase();
        String s = name + " " + manu;
        String[] keys = {"pen", "tablet", "stylus", "t503", "driver", "huion", "wacom",
                "xp-pen", "xppen", "ugee", "gaomon", "veikk", "parblo", "xencelabs", "artisul"};
        for (String k : keys) {
            if (s.contains(k)) return true;
        }
        return false;
    }

    private void refresh() {
        final List<UsbDevice> list = devices();
        final StringBuilder sb = new StringBuilder();
        UsbManager m = mgr();
        int granted = 0;
        for (int i = 0; i < list.size() && i < 8; i++) {
            UsbDevice d = list.get(i);
            boolean ok = m != null && m.hasPermission(d);
            if (ok) granted++;
            sb.append(ok ? "✓ " : "○ ").append(looksTablet(d) ? "[疑似数位板] " : "")
                    .append(describe(d)).append('\n');
        }
        if (list.isEmpty()) {
            sb.append("未检测到 USB 设备。\n插上数位板后系统会弹出「允许访问」对话框。");
        } else {
            sb.append("已授权 ").append(granted).append(" / ").append(list.size());
        }
        if (lastAttach.length() > 0) {
            sb.append("\n最近插入：").append(lastAttach);
        }
        ui.post(new Runnable() {
            @Override
            public void run() {
                tv.setText(sb.toString());
            }
        });
    }

    /** 对疑似数位板且尚未授权的设备逐个发起系统授权请求。 */
    private void requestMissing() {
        UsbManager m = mgr();
        if (m == null) return;
        List<UsbDevice> targets = new ArrayList<UsbDevice>();
        for (UsbDevice d : devices()) {
            if (m.hasPermission(d)) continue;
            if (looksTablet(d)) targets.add(d);
        }
        if (targets.isEmpty()) {
            // 没有明显数位板名，就退化为全部未授权设备各问一次
            for (UsbDevice d : devices()) {
                if (!m.hasPermission(d)) targets.add(d);
            }
        }
        if (targets.isEmpty()) return;
        for (UsbDevice d : targets) {
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent pi = PendingIntent.getBroadcast(act, 0,
                    new Intent(ACTION_PERM).setPackage(act.getPackageName()), flags);
            try {
                m.requestPermission(d, pi);
            } catch (Exception e) {
                toast("申请权限失败：" + e.getMessage());
            }
        }
    }

    private void toast(final String s) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(act, s, Toast.LENGTH_SHORT).show();
            }
        });
    }
}
