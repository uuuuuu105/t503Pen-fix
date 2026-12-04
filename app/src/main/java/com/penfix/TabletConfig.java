package com.penfix;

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
 * 8 字节 feature report，report id = 8，
 * controlTransfer(0x21, 9, reportId | 0x300, 接口号, buf, 8, 200)：
 *
 *   cmd 1  08 01 00 xL xH<<4 00 yL yH<<4     坐标范围（Android 14+ 按屏幕比）
 *   cmd 7  08 07 yH<<4|xH xL yL wH|h? wL hL  有效区域，第二对是宽高
 *   cmd 6  08 06 00 rot mode 00 00 00        0 全区域 / 1 自定义 / 2 固件手机区
 */
public final class TabletConfig {

    public static final int VID = 2290;        // 0x08F2
    public static final int PID_T503 = 26641;  // 0x6811

    public static final int MODE_AUTO = 0;
    public static final int MODE_MANUAL = 1;
    public static final int MODE_STRETCH = 2;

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
            } else {
                String n = d.getProductName();
                if (n != null && (n.contains("Driver Inside") || n.contains("T503"))) {
                    byName = d;
                }
            }
        }
        return byId != null ? byId : byName;
    }

    public static UsbDevice findTablet(Context c) {
        UsbManager m = (UsbManager) c.getSystemService(Context.USB_SERVICE);
        return findTablet(m);
    }

    public static String modelOf(UsbDevice d) {
        if (d == null) return "";
        String n = d.getProductName();
        return n == null ? "" : n;
    }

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

    /** 候选接口：厂商固定 2 号优先，其次厂商自定义类、HID，最后挨个试 */
    private static List<UsbInterface> candidateInterfaces(UsbDevice d) {
        List<UsbInterface> list = new ArrayList<UsbInterface>();
        int count = d.getInterfaceCount();
        if (count > 2) {
            UsbInterface i2 = d.getInterface(2);
            if (i2 != null) list.add(i2);
        }
        for (int i = 0; i < count; i++) {
            UsbInterface it = d.getInterface(i);
            if (it == null) continue;
            if (it.getInterfaceClass() == 0xFF && !list.contains(it)) list.add(it);
        }
        for (int i = 0; i < count; i++) {
            UsbInterface it = d.getInterface(i);
            if (it == null) continue;
            if (it.getInterfaceClass() == 3 && !list.contains(it)) list.add(it);
        }
        for (int i = 0; i < count; i++) {
            UsbInterface it = d.getInterface(i);
            if (it != null && !list.contains(it)) list.add(it);
        }
        return list;
    }

    // ---------------- 屏幕 ----------------

    public static DisplayMetrics metrics(Context ctx) {
        DisplayMetrics dm = new DisplayMetrics();
        try {
            WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
            if (Build.VERSION.SDK_INT >= 30) {
                Rect b = wm.getMaximumWindowMetrics().getBounds();
                dm.widthPixels = b.width();
                dm.heightPixels = b.height();
            } else {
                wm.getDefaultDisplay().getRealMetrics(dm);
            }
            if (dm.widthPixels > 0 && dm.heightPixels > 0) return dm;
        } catch (Throwable ignored) {
        }
        // Service / Application 上下文可能拿不到 WindowMetrics，退到资源里的尺寸
        dm = ctx.getResources().getDisplayMetrics();
        if (dm.widthPixels <= 0 || dm.heightPixels <= 0) {
            dm = android.content.res.Resources.getSystem().getDisplayMetrics();
        }
        return dm;
    }

    // ---------------- 报文 ----------------

    private static byte[] reportRange(Context c) {
        if (Build.VERSION.SDK_INT < 34) {
            return new byte[]{8, 1, 0, 0, 0, 0, 0, 0};
        }
        DisplayMetrics dm = metrics(c);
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

    public static double parseRatio(String text) {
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

    /**
     * 预览用：和 apply() 完全同一套算法，返回 {x,y,w,h}（0..4095）。
     * null 表示整块感应区都在用（拉伸模式或参数无效）。
     */
    public static int[] previewRegion(int mode, String ratio, String model, android.util.DisplayMetrics dm) {
        if (mode == MODE_STRETCH) return null;
        double screenRatio = (double) Math.max(dm.widthPixels, dm.heightPixels)
                / Math.min(dm.widthPixels, dm.heightPixels);
        double target;
        if (mode == MODE_MANUAL) {
            target = parseRatio(ratio);
            if (target <= 0) return null;
        } else {
            int[] mm = sizeOf(model);
            if (mm == null) return null;
            target = (double) Math.max(mm[0], mm[1]) / Math.min(mm[0], mm[1]);
        }
        int[] wh = fitRect(Math.max(target, 1e-6), Math.max(screenRatio, 1e-6));
        int w = wh[0];
        int h = wh[1];
        return new int[]{(4095 - w) / 2, (4095 - h) / 2, w, h};
    }

    /** 区域占整块板的百分比，用于图上标注。 */
    public static String regionPercent(int[] r) {
        if (r == null) return "全部感应区";
        int pw = Math.round(r[2] * 100f / 4095f);
        int ph = Math.round(r[3] * 100f / 4095f);
        return "取用 " + pw + "% × " + ph + "%";
    }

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

        public Result(boolean ok, String msg) {
            this.ok = ok;
            this.msg = msg;
        }
    }

    public static Result apply(Context ctx, int mode, String ratio) {
        UsbManager um = (UsbManager) ctx.getSystemService(Context.USB_SERVICE);
        if (um == null) return new Result(false, "UsbManager 不可用");
        UsbDevice dev = findTablet(um);
        if (dev == null) return new Result(false, "没找到数位板（VID 0x08F2 / PID 0x6811）");
        if (!um.hasPermission(dev)) return new Result(false, "没有 USB 访问权限（去 penfix 面板授权）");

        String model = modelOf(dev);
        int[] mm = sizeOf(model);
        DisplayMetrics dm = metrics(ctx);
        boolean land = dm.widthPixels >= dm.heightPixels;
        int rotation = land ? 0 : 2;
        double screenRatio = (double) Math.max(dm.widthPixels, dm.heightPixels)
                / Math.min(dm.widthPixels, dm.heightPixels);

        List<byte[]> cmds = new ArrayList<byte[]>();
        cmds.add(reportRange(ctx));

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
                    return new Result(false, "型号「" + model + "」不在尺寸表，无法算自适应，改手动比率");
                }
                target = (double) Math.max(mm[0], mm[1]) / Math.min(mm[0], mm[1]);
                detail = "自适应 " + mm[0] + "×" + mm[1] + "mm";
            }
            int[] wh = fitRect(Math.max(target, 1e-6), Math.max(screenRatio, 1e-6));
            int w = wh[0];
            int h = wh[1];
            int x = (4095 - w) / 2;
            int y = (4095 - h) / 2;
            cmds.add(reportRect(x, y, w, h));
            cmds.add(reportMode(rotation, 1));
            detail += String.format(Locale.US, "，区域 %d×%d @(%d,%d)", w, h, x, y);
        }

        UsbDeviceConnection conn = um.openDevice(dev);
        if (conn == null) return new Result(false, "openDevice 失败（权限或设备忙）");

        StringBuilder log = new StringBuilder();
        try {
            List<UsbInterface> cands = candidateInterfaces(dev);
            if (cands.isEmpty()) return new Result(false, "设备没有接口");
            int lastRet = -999;
            for (UsbInterface itf : cands) {
                log.setLength(0);
                boolean claimed = false;
                try {
                    claimed = conn.claimInterface(itf, true);
                } catch (Exception ignored) {
                }
                if (!claimed) {
                    log.append("接口 ").append(itf.getId()).append(" claim 失败\n");
                    continue;
                }
                boolean allOk = true;
                for (byte[] cmd : cmds) {
                    int value = (cmd[0] & 0xFF) | 0x300;
                    int ret = conn.controlTransfer(0x21, 9, value, itf.getId(), cmd, cmd.length, 500);
                    log.append("if").append(itf.getId()).append(' ').append(hex(cmd))
                            .append(" → ").append(ret).append('\n');
                    lastRet = ret;
                    if (ret < 0) {
                        allOk = false;
                        break;
                    }
                    try {
                        Thread.sleep(200);
                    } catch (InterruptedException ignored) {
                    }
                }
                try {
                    conn.releaseInterface(itf);
                } catch (Exception ignored) {
                }
                if (allOk) {
                    return new Result(true, detail + "，方向 " + (land ? "横屏" : "竖屏")
                            + "\n设备 " + model + "\n" + log);
                }
            }
            return new Result(false, "所有接口都下发失败（最后返回值 " + lastRet + "）\n" + log);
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
