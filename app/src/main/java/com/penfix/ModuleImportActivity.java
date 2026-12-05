package com.penfix;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import com.penfix.module.ModuleInfo;
import com.penfix.module.ModuleManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * 注册成 .jar 的「打开方式」：文件管理器里点模块 jar → 选 PenFix → 直接装成模块。
 *
 * 透明无界面，装完 toast 一句就退出；失败也只 toast，不留半截界面。
 * 只做导入，不执行：模块要等用户去模块页点「打开」才会 DexClassLoader 加载。
 */
public class ModuleImportActivity extends Activity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Uri uri = getIntent() == null ? null : getIntent().getData();
        if (uri == null) {
            finish();
            return;
        }
        String msg;
        try {
            msg = importFrom(uri);
        } catch (Throwable t) {
            String m = t.getMessage();
            msg = "导入失败：" + (m == null || m.length() == 0 ? t.getClass().getSimpleName() : m);
        }
        try {
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) {
        }
        finish();
    }

    private String importFrom(Uri uri) throws Exception {
        File tmp = new File(getCacheDir(), "import_module.jar");
        InputStream in = getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("读不到这个文件");
        try {
            FileOutputStream out = new FileOutputStream(tmp);
            try {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            } finally {
                out.close();
            }
        } finally {
            in.close();
        }
        try {
            ModuleInfo m = ModuleManager.install(this, tmp, "");
            FloatingService.reloadModules(this);
            String name = m.name == null || m.name.length() == 0 ? m.id : m.name;
            return "已装模块：" + name + " v" + m.version;
        } finally {
            tmp.delete();
        }
    }
}
