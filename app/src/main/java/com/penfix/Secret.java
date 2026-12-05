package com.penfix;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * 本地小保险箱：cookie 这类凭据不落明文。
 *
 * 密钥放 AndroidKeyStore（不可导出），密文是 AES/GCM(iv||ct) 的 Base64。
 * Keystore 不可用时退化成明文存的标记位，至少不会崩。
 */
public final class Secret {

    private static final String ALIAS = "penfix_secret_v1";
    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";

    private Secret() {
    }

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance(ANDROID_KEYSTORE);
        ks.load(null);
        if (ks.containsAlias(ALIAS)) {
            return (SecretKey) ks.getKey(ALIAS, null);
        }
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE);
        kg.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return kg.generateKey();
    }

    public static void put(Context c, String k, String plain) {
        SharedPreferences sp = c.getSharedPreferences(FloatingService.PREFS, Context.MODE_PRIVATE);
        if (plain == null || plain.length() == 0) {
            sp.edit().remove(k).remove(k + "_plain").apply();
            return;
        }
        try {
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = ci.getIV();
            byte[] ct = ci.doFinal(plain.getBytes("UTF-8"));
            byte[] out = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(ct, 0, out, iv.length, ct.length);
            sp.edit().putString(k, Base64.encodeToString(out, Base64.NO_WRAP))
                    .remove(k + "_plain").apply();
        } catch (Throwable t) {
            // 系统 Keystore 坏了（改锁屏密码后偶发），退明文，不让功能整块崩
            sp.edit().putString(k + "_plain", plain).remove(k).apply();
        }
    }

    public static String get(Context c, String k) {
        SharedPreferences sp = c.getSharedPreferences(FloatingService.PREFS, Context.MODE_PRIVATE);
        String plain = sp.getString(k + "_plain", "");
        if (plain != null && plain.length() > 0) return plain;
        String enc = sp.getString(k, "");
        if (enc == null || enc.length() == 0) return "";
        try {
            byte[] all = Base64.decode(enc, Base64.NO_WRAP);
            byte[] iv = new byte[12];
            byte[] ct = new byte[all.length - 12];
            System.arraycopy(all, 0, iv, 0, 12);
            System.arraycopy(all, 12, ct, 0, ct.length);
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            return new String(ci.doFinal(ct), "UTF-8");
        } catch (Throwable t) {
            return "";
        }
    }
}
