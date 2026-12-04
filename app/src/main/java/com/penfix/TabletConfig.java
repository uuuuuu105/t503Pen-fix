package com.penfix;

import android.app.Activity;
import android.content.Context;
import android.graphics.Rect;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/**
 * 数位板有效区域设置（移植自厂商「数位板设置」1.0.0 的 HID 私有协议）。
 *
 * 协议（8 字节 feature report，report id = 8，SET_REPORT requestType=0x21 request=9
 * value = reportId | 0x300，index = 接口号）：
 *
 *   cmd 1  设置坐标范围：08 01 00 [xL] [xH<<4] 00 [yL] [yH<<4]
 *          Android 14+ 按屏幕宽高比下发，低版本发全 0（不限制）
 *   cmd 7  设置有效区域：08 07 [yH<<4|xH] [xL] [yL] [wH|x?] [wL] [hL]
 *          12 bit 打包：第二对是宽高，不是右下角
 *   cmd 6  设置区域模式与方向：08 06 00 [rotation] [mode] 00 00 00
 *          mode: 0 = 全部感应区域，1 = 自定义矩形，2 = 固件自带手机区域
 *          rotation: 横屏 0，竖屏 2
 *
 * 厂商用的是固定 2 号接口，这里优先复用；取不到再找 HID / 厂商自定义接口。
 */
public final class TabletConfig {

    public static final int VID = 2290;        // 0x08F2
    public static final int PID_T503 = 26641;  // 0x6811

    public static final int MODE_AUTO = 0;     // 自适应：等比铺满，居中留边
    public static final int MODE_MANUAL = 1;   // 手动比率
    public static final int MODE_STRETCH = 2;  // 拉伸：整块感应区铺满屏幕

    /** 型号 → 物理尺寸（毫米），来自厂商表 */
    private static final String[][] SIZE_TABLE = {
            {"T501", "254", "152"},
            {"1060", "254", "152"},
            {"T505S", "195", "122"},
            {"T505Q", "195", "122"},
            {"505", "193", "143"},
            {"608", "193", "143"},
            {"605", "170", "114"},
            {"906", "243", "152"},
            {"1161", "284", "184"},
            {"P3", "173", "114"},
            {"Q5", "195", "122"},
            {"P5", "195", "122"},
            {"i6", "284", "184"},
            {"G12", "238", "155"},
            {"T503", "155", "85"},
            {"T506", "284", "184"},
    };

    private TabletConfig() {
    }

    // ---------------- 设备 ----------------

    public static UsbDevice findTablet(UsbManager m) {
        if (m == null) return null;
        HashMap<String, UsbDevice> map = m.getDeviceList();
        UsbDevice byId = null;
        UsbDevice byName = null;
        for (UsbDevice d : map.values()) {
            if (d.getVendorId() == VID && d.getProductId() == PID_T503) {
                byId = d;
                break;
            }
            String n = d.getProductName();
            if (n != null && (n.contains("Driver Inside") || n.contains("T503"))) {
                byName = d;
            }
        }
        return byId != null ? byId : byName;
    }

    public static String modelOf(UsbDevice d) {
        if (d == null) return "";
        String n = d.getProductName();
        return n == null ? "" : n;
    }

    /** 返回 {宽mm, 高mm}，找不到返回 null */
    public static int[] sizeOf(String productName) {
        if (productName == null) return null;
        String up = productName.toUpperCase(Locale.US);
        for (String[] row : SIZE_TABLE) {
            if (up.contains(row[0].toUpperCase(Locale.US))) {
                return new int[]{Integer.parseInt(row[1]), Integer.parseInt(row[2])};
            }
        }
        return null;
    }

    private static UsbInterface pickInterface(UsbDevice d) {
        int count = d.getInterfaceCount();
        if (count > 2) {
            UsbInterface i2 = d.getInterface(2);
            if (i2 != null) return i2;
        }
        UsbInterface vendor = null;
        UsbInterface hid = null;
        for (int i = 0; i < count; i++) {
            UsbInterface it = d.getInterface(i);
            if (it == null) continue;
            if (it.getInterfaceClass() == 0xFF && vendor == null) vendor = it;
            if (it.getInterfaceClass() == 3 && hid == null) hid = it;
        }
        if (vendor != null) return vendor;
        if (hid != null) return hid;
        return count > 0 ? d.getInterface(0) : null;
    }

    // ---------------- 屏幕 ----------------

    public static DisplayMetrics metrics(Activity act) {
        DisplayMetrics dm = new DisplayMetrics();
        if (Build.VERSION.SDK_INT >= 30) {
            WindowManager wm = (WindowManager) act.getSystemService(Context.WINDOW_SERVICE);
            Rect b = wm.getMaximumWindowMetrics().getBounds();
            dm.widthPixels = b.width();
            dm.heightPixels = b.height();
        } else {
            WindowManager wm = (WindowManager) act.getSystemService(Context.WINDOW_SERVICE);
            wm.getDefaultDisplay().getRealMetrics(dm);
        }
        return dm;
    }

    // ---------------- 报文 ----------------

    private static byte[] reportRange(Activity act) {
        if (Build.VERSION.SDK_INT < 34) {
            return new byte[]{8, 1, 0, 0, 0, 0, 0, 0};
        }
        DisplayMetrics dm = metrics(act);
        int w = dm.widthPixels;
        int h = dm.heightPixels;
        int min = (int) ((Math.min(w, h) * 4095.0d) / Math.max(w, h));
        boolean land = w >= h;
        int xr = land ? 4095 : min;
        int yr = land ? min : 4095;
        return new byte[]{8, 1, 0,
                (byte) (xr & 255), (byte) ((xr >> 8) << 4), 0,
                (byte) (yr & 255), (byte) ((yr >> 8) << 4)};
    }

    private static byte[] reportRect(int x, int y, int w, int h) {
        return new byte[]{8, 7,
                (byte) (((y >> 8) << 4) | (x >> 8)),
                (byte) (x & 255),
                (byte) (y & 255),
                (byte) ((w >> 8) | ((h >> 8) << 4)),
                (byte) (w & 255),
                (byte) (h & 255)};
    }

    private static byte[] reportMode(int rotation, int areaMode) {
        return new byte[]{8, 6, 0, (byte) rotation, (byte) areaMode, 0, 0, 0};
    }

    /** 解析 "16:9" / "1.78" → 宽高比（>=1） */
    private static double parseRatio(String text) {
        if (text == null) return 0;
        String s = text.trim().replace('：', ':').replace('x', ':').replace('X', ':');
        try {
            if (s.contains(":")) {
                String[] p = s.split(":");
                double a = Double.parseDouble(p[0].trim());
                double b = Double.parseDouble(p[1].trim());
                if (a <= 0 || b <= 0) return 0;
                return Math.max(a, b) / Math.min(a, b);
            }
            double v = Double.parseDouble(s);
            return v > 0 ? v : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    /** 计算 12 bit 空间里的有效区域（居中，等比） */
    private static int[] fitRect(double tabletRatio, double screenRatio) {
        int w;
        int h;
        if (tabletRatio > screenRatio) {
            w = (int) Math.round(4095.0 * screenRatio / tabletRatio);
            h = 4095;
        } else {
            w = 4095;
            h = (int) Math.round(4095.0 * tabletRatio / screenRatio);
        }
        if (w < 1) w = 1;
        if (h < 1) h = 1;
        if (w > 4095) w = 4095;
        if (h > 4095) h = 4095;
        return new int[]{w, h};
    }

    // ---------------- 下发 ----------------

    public static final class Result {
        public final boolean ok;
        public final String msg;

        Result(boolean ok, String msg) {
            this.ok = ok;
            this.msg = msg;
        }
    }

    /**
     * 应用区域设置。必须在子线程调用。
     *
     * @param mode   MODE_AUTO / MODE_MANUAL / MODE_STRETCH
     * @param ratio  "16:9"，仅 MODE_MANUAL 使用
     */
    public static Result apply(Activity act, int mode, String ratio) {
        UsbManager um = (UsbManager) act.getSystemService(Context.USB_SERVICE);
        if (um == null) return new Result(false, "UsbManager 不可用");
        UsbDevice dev = findTablet(um);
        if (dev == null) return new Result(false, "没找到数位板（VID 0x08F2 / PID 0x6811）");
        if (!um.hasPermission(dev)) return new Result(false, "还没拿到 USB 访问权限，先点「扫描并申请」");

        String model = modelOf(dev);
        int[] mm = sizeOf(model);
        DisplayMetrics dm = metrics(act);
        boolean land = dm.widthPixels >= dm.heightPixels;
        int rotation = land ? 0 : 2;

        double screenRatio = (double) Math.max(dm.widthPixels, dm.heightPixels)
                / Math.min(dm.widthPixels, dm.heightPixels);

        List<byte[]> cmds = new ArrayList<byte[]>();
        cmds.add(reportRange(act));

        String detail;
        if (mode == MODE_STRETCH) {
            cmds.add(reportMode(rotation, 0));
            detail = "拉伸（全部感应区域）";
        } else {
            double target;
            if (mode == MODE_MANUAL) {
                double r = parseRatio(ratio);
                if (r <= 0) return new Result(false, "比率格式不对，写 16:9 或 1.78");
                target = r;
                detail = "手动 " + ratio.trim();
            } else {
                if (mm == null) {
                    return new Result(false, "型号「" + model + "」不在尺寸表里，无法算自适应比例，改用手动模式");
                }
                double tr = (double) Math.max(mm[0], mm[1]) / Math.min(mm[0], mm[1]);
                target = tr;
                detail = "自适应 " + mm[0] + "×" + mm[1] + "mm";
            }
            // 板子与屏幕比例取交集：谁更"窄"就按谁裁
            int[] wh = fitRect(Math.max(target, 1e-6), Math.max(screenRatio, 1e-6));
            int w = wh[0];
            int h = wh[1];
            int x = (4095 - w) / 2;
            int y = (4095 - h) / 2;
            cmds.add(reportRect(x, y, w, h));
            cmds.add(reportMode(rotation, 1));
            detail += String.format(Locale.US, "，区域 %d×%d @(%d,%d)", w, h, x, y);
        }

        UsbInterface itf = pickInterface(dev);
        if (itf == null) return new Result(false, "设备没有可用接口");

        UsbDeviceConnection conn = um.openDevice(dev);
        if (conn == null) return new Result(false, "openDevice 失败");

        StringBuilder log = new StringBuilder();
        try {
            if (!conn.claimInterface(itf, true)) {
                return new Result(false, "claimInterface(" + itf.getId() + ") 失败，可能被厂商应用占用");
            }
            for (byte[] cmd : cmds) {
                int value = (cmd[0] & 0xFF) | 0x300;
                int ret = conn.controlTransfer(0x21, 9, value, itf.getId(), cmd, cmd.length, 200);
                log.append(hex(cmd)).append(" → ").append(ret).append('\n');
                if (ret < 0) {
                    return new Result(false, "下发改写失败：\n" + log);
                }
                try {
                    Thread.sleep(200);
                } catch (InterruptedException ignored) {
                }
            }
            conn.releaseInterface(itf);
            return new Result(true, detail + "，方向 " + (land ? "横屏" : "竖屏") + "\n" + log);
        } catch (Exception e) {
            return new Result(false, "异常：" + e.getMessage() + "\n" + log);
        } finally {
            try {
                conn.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) {
            sb.append(String.format(Locale.US, "%02X ", x & 0xFF));
        }
        return sb.toString().trim();
    }
}
