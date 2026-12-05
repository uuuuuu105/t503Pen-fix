package com.penfix;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * 只读的极简 FileProvider：把 cache/updates 下的 APK 交给系统安装器。
 * 不引 androidx，所以自己写；除这个目录外一律拒绝，避免变成任意文件读取口子。
 */
public class UpdateFileProvider extends ContentProvider {

    static final String AUTHORITY = "com.penfix.updates";

    static Uri uriFor(Context c, File f) {
        return Uri.parse("content://" + AUTHORITY + "/" + f.getName());
    }

    private static File dir(Context c) {
        return new File(c.getCacheDir(), UpdateChecker.DIR);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode != null && mode.contains("w")) throw new FileNotFoundException("read-only");
        String name = uri.getLastPathSegment();
        if (name == null || name.contains("/") || name.contains("..")) {
            throw new FileNotFoundException("bad name");
        }
        File f = new File(dir(getContext()), name);
        try {
            if (!f.getCanonicalPath().startsWith(dir(getContext()).getCanonicalPath() + "/")) {
                throw new FileNotFoundException("outside");
            }
        } catch (Exception e) {
            throw new FileNotFoundException("bad path");
        }
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        String n = uri == null ? "" : uri.getLastPathSegment();
        if (n != null && n.toLowerCase().endsWith(".png")) return "image/png";
        return "application/vnd.android.package-archive";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
