package com.penfix;

/** 一个内置历史版本。数据来自 assets/history/index.json。 */
final class HistoryVersion {
    final String file;
    final String version;
    final int code;
    final long size;
    final String sha256;
    final String pkg;

    HistoryVersion(String file, String version, int code, long size, String sha256, String pkg) {
        this.file = file;
        this.version = version;
        this.code = code;
        this.size = size;
        this.sha256 = sha256;
        this.pkg = pkg;
    }

    String assetPath() {
        return "history/" + file;
    }

    String sizeText() {
        if (size >= 1024L * 1024L) {
            return String.format(java.util.Locale.US, "%.1f MB", size / 1048576.0);
        }
        return Math.max(1, size / 1024L) + " KB";
    }

    String codeText() {
        return code > 0 ? "versionCode " + code : "内置 APK";
    }
}
