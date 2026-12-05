package com.penfix;

import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.Key;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 开发者入口校验：
 * 1) 只保存 PBKDF2 派生的校验值，源码/dex 里没有明文密钥；
 * 2) 校验当前 APK 的签名证书和内置 dev_gate.dat 的 SHA-256，改包直接失效；
 * 3) 首次通过后把设备令牌用 Android Keystore 的 AES-GCM 密钥加密，写入应用私有文件。
 *    换机或恢复应用数据时 Keystore 密钥不在，令牌解不开，必须重新输入密钥。
 *
 * 这不是硬件级防破解：攻击者仍然可以改代码绕过判断；它的目标是防止明文密钥泄露、
 * 防止把 APK 改个包名直接复用，以及防止把应用数据整包复制到另一台设备后直接进开发者模式。
 */
public final class DevKey {

    private static final String TAG = "PenFixDevKey";

    // 密钥只以 PBKDF2-HMAC-SHA256 的结果存在；改密钥需要同时改 SALT/VERIFIER。
    private static final byte[] SALT =
            hex("4280ae16bed66b247d60994369766a8f");
    private static final byte[] VERIFIER =
            hex("8c0330fe7c124b513da554c8b05fb41b5347d20b467668ad246d373fff11c07c");
    private static final int ITERATIONS = 120000;

    // 内置文件校验：APK assets 里的随机 32 字节，签名 + 文件哈希双重校验。
    private static final String ASSET = "dev_gate.dat";
    private static final String ASSET_SHA =
            "4b5c0d4b294495118135b53bc371c179337f309bcb09138cfa947acb22d4c1f6";

    private static final String TOKEN_FILE = "dev_bind_v2.dat";
    private static final String KEY_ALIAS = "penfix_dev_bind_v2";
    private static final String TOKEN_VERSION = "v1";

    public static final int OK = 0;
    public static final int ERR_KEY = 1;
    public static final int ERR_SOFTWARE = 2;
    public static final int ERR_TOKEN = 3;
    public static final int ERR_INTERNAL = 4;

    private DevKey() {
    }

    /** 返回 OK / ERR_KEY / ERR_SOFTWARE / ERR_TOKEN / ERR_INTERNAL。 */
    public static int verify(Activity act, String input) {
        if (act == null || input == null) return ERR_KEY;
        String key = normalize(input);
        if (key.length() < 8 || key.length() > 128) return ERR_KEY;

        try {
            if (!softwareOk(act)) return ERR_SOFTWARE;

            byte[] hash = pbkdf2(key.getBytes("UTF-8"), SALT, ITERATIONS, 32);
            if (!MessageDigest.isEqual(hash, VERIFIER)) return ERR_KEY;

            try {
                String device = deviceId(act);
                byte[] token = hmac(hash,
                        ("device|" + device + "|" + ASSET_SHA).getBytes("UTF-8"));

                File f = new File(act.getFilesDir(), TOKEN_FILE);
                if (!f.exists()) {
                    writeToken(act, token);
                    return OK;
                }
                byte[] stored = readToken(act);
                if (stored == null) return ERR_TOKEN;
                return MessageDigest.isEqual(stored, token) ? OK : ERR_TOKEN;
            } catch (Throwable e) {
                Log.w(TAG, "device token failed", e);
                return ERR_TOKEN;
            }
        } catch (Throwable e) {
            Log.w(TAG, "dev key verify failed", e);
            return ERR_INTERNAL;
        }
    }

    /** 大小写不敏感，横线、空格、全角符号都忽略，避免输入法/手滑。 */
    private static String normalize(String s) {
        String n = Normalizer.normalize(s, Normalizer.Form.NFKC);
        StringBuilder b = new StringBuilder(n.length());
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')) {
                b.append(Character.toUpperCase(c));
            }
        }
        return b.toString();
    }

    // ---------------- 软件/内置文件校验 ----------------

    private static boolean softwareOk(Activity act) {
        try {
            String cert = UpdateChecker.installedCertSha256(act);
            if (cert == null || !UpdateChecker.CERT_SHA256.equalsIgnoreCase(cert)) {
                return false;
            }
            return ASSET_SHA.equalsIgnoreCase(assetSha256(act));
        } catch (Throwable e) {
            Log.w(TAG, "software check failed", e);
            return false;
        }
    }

    private static String assetSha256(Context c) throws Exception {
        InputStream in = null;
        try {
            in = c.getAssets().open(ASSET);
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            return hex(md.digest());
        } finally {
            if (in != null) {
                try { in.close(); } catch (Exception ignored) { }
            }
        }
    }

    // ---------------- 设备绑定 ----------------

    private static String deviceId(Context c) throws Exception {
        String id = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ANDROID_ID);
        if (id == null || id.length() == 0) id = Build.FINGERPRINT;
        String raw = id + "|" + Build.MANUFACTURER + "|" + Build.BRAND + "|"
                + Build.MODEL + "|" + Build.DEVICE + "|" + c.getPackageName();
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        return hex(md.digest(raw.getBytes("UTF-8")));
    }

    private static void writeToken(Activity act, byte[] token) throws Exception {
        SecretKey key = getOrCreateKeystoreKey();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key);
        byte[] iv = cipher.getIV();
        byte[] ct = cipher.doFinal(token);
        String body = TOKEN_VERSION + ":" + hex(iv) + ":" + hex(ct);

        File file = new File(act.getFilesDir(), TOKEN_FILE);
        File tmp = new File(act.getFilesDir(), TOKEN_FILE + ".tmp");
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(tmp);
            out.write(body.getBytes("US-ASCII"));
            out.flush();
            out.getFD().sync();
            out.close();
            out = null;
            if (!tmp.renameTo(file)) throw new IllegalStateException("rename token failed");
        } finally {
            if (out != null) {
                try { out.close(); } catch (Exception ignored) { }
            }
            if (tmp.exists()) tmp.delete();
        }
    }

    private static byte[] readToken(Activity act) throws Exception {
        File file = new File(act.getFilesDir(), TOKEN_FILE);
        if (!file.exists()) return null;
        FileInputStream in = null;
        byte[] raw;
        try {
            in = new FileInputStream(file);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            raw = bos.toByteArray();
        } finally {
            if (in != null) {
                try { in.close(); } catch (Exception ignored) { }
            }
        }
        String body = new String(raw, "US-ASCII");
        String[] parts = body.split(":");
        if (parts.length != 3 || !TOKEN_VERSION.equals(parts[0])) return null;

        SecretKey key = loadKeystoreKey();
        if (key == null) return null;
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key,
                new GCMParameterSpec(128, hex(parts[1])));
        return cipher.doFinal(hex(parts[2]));
    }

    private static SecretKey getOrCreateKeystoreKey() throws Exception {
        SecretKey existing = loadKeystoreKey();
        if (existing != null) return existing;

        KeyGenerator kg = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return kg.generateKey();
    }

    private static SecretKey loadKeystoreKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (!ks.containsAlias(KEY_ALIAS)) return null;
        Key key = ks.getKey(KEY_ALIAS, null);
        return key instanceof SecretKey ? (SecretKey) key : null;
    }

    // ---------------- 密码学小工具 ----------------

    private static byte[] pbkdf2(byte[] password, byte[] salt, int iterations, int len)
            throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(password, "HmacSHA256"));
        ByteArrayOutputStream first = new ByteArrayOutputStream();
        first.write(salt);
        first.write(new byte[]{0, 0, 0, 1});
        byte[] u = mac.doFinal(first.toByteArray());
        byte[] out = u.clone();
        for (int i = 1; i < iterations; i++) {
            u = mac.doFinal(u);
            for (int j = 0; j < out.length; j++) out[j] ^= u[j];
        }
        return len == out.length ? out : Arrays.copyOf(out, len);
    }

    private static byte[] hmac(byte[] key, byte[] data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(data);
    }

    private static byte[] hex(String s) {
        int n = s.length() / 2;
        byte[] out = new byte[n];
        for (int i = 0; i < n; i++) {
            int hi = Character.digit(s.charAt(i * 2), 16);
            int lo = Character.digit(s.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) throw new IllegalArgumentException("bad hex");
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }

    private static String hex(byte[] data) {
        char[] out = new char[data.length * 2];
        final char[] table = "0123456789abcdef".toCharArray();
        for (int i = 0; i < data.length; i++) {
            int v = data[i] & 0xFF;
            out[i * 2] = table[v >>> 4];
            out[i * 2 + 1] = table[v & 0x0F];
        }
        return new String(out);
    }
}
