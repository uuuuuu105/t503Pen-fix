package com.penfix;

import android.content.Context;
import android.util.Log;

import com.penfix.module.ModuleInfo;
import com.penfix.module.ModuleManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * 随 APK 一起分发的内置模块：启动时按需装进模块页，装过且版本不旧就跳过。
 * 文件名约定 modules/<id>-<version>.pmod，版本比已装的高才会覆盖安装。
 */
public final class BuiltinModules {

    private static final String TAG = "PenFixBuiltin";

    private static final String[] ASSETS = {
            "modules/buildfix-1.pmod",
            "modules/appgen-1.pmod",
            "modules/netlogin-1.pmod"
    };

    private BuiltinModules() {
    }

    /** 返回本次新装/升级的个数；单个失败只记日志，不影响其它模块和启动。 */
    public static int ensure(Context c) {
        int done = 0;
        for (String asset : ASSETS) {
            try {
                if (installOne(c, asset)) done++;
            } catch (Throwable t) {
                Log.w(TAG, asset + " 安装失败：" + t);
            }
        }
        return done;
    }

    private static boolean installOne(Context c, String asset) throws Exception {
        String file = asset.substring(asset.lastIndexOf('/') + 1);
        int dash = file.indexOf('-');
        int dot = file.lastIndexOf('.');
        if (dash <= 0 || dot <= dash + 1) return false;
        String id = file.substring(0, dash);
        int ver = Integer.parseInt(file.substring(dash + 1, dot));

        ModuleInfo have = null;
        for (ModuleInfo m : ModuleManager.installed(c)) {
            if (id.equals(m.id)) have = m;
        }
        if (have != null && have.version >= ver) return false;

        File tmp = new File(c.getCacheDir(), "builtin_" + file);
        InputStream in = c.getAssets().open(asset);
        FileOutputStream fo = new FileOutputStream(tmp);
        try {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
        } finally {
            try {
                fo.close();
            } catch (Throwable ignored) {
            }
            try {
                in.close();
            } catch (Throwable ignored) {
            }
        }
        try {
            ModuleManager.install(c, tmp, "");
        } finally {
            tmp.delete();
        }
        return true;
    }
}
