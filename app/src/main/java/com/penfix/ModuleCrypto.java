package com.penfix;

import java.io.File;
import java.io.FileInputStream;
import java.security.MessageDigest;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 模块包加密：PENFIXM1 + 12 字节 IV + AES/GCM(密文+16 字节 tag)。
 * 密钥 = SHA-256(本地密钥 || APK 签名证书 SHA-256 || "v1")。
 * 换签名/换密钥的包在别的机器上解不开，这是故意的。
 */
public final class ModuleCrypto {

    private static final byte[] MAGIC = {'P', 'E', 'N', 'F', 'I', 'X', 'M', '1'};
    private static final int IV_LEN = 12;
    private static final int TAG_BITS = 128;

    private ModuleCrypto() {
    }

    public static boolean isEncrypted(File f) {
        if (f == null || !f.exists() || f.length() < MAGIC.length + IV_LEN + 16) return false;
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            byte[] b = new byte[MAGIC.length];
            int n = in.read(b);
            return n == MAGIC.length && Arrays.equals(b, MAGIC);
        } catch (Throwable t) {
            return false;
        } finally {
            try {
                if (in != null) in.close();
            } catch (Throwable ignored) {
            }
        }
    }

    public static byte[] key(byte[] secret, byte[] sigSha) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update(secret);
        md.update(sigSha);
        md.update("v1".getBytes("UTF-8"));
        return md.digest();
    }

    public static byte[] decrypt(byte[] key, byte[] blob) throws Exception {
        if (blob == null || blob.length < MAGIC.length + IV_LEN + 16) {
            throw new Exception("加密模块包太短");
        }
        for (int i = 0; i < MAGIC.length; i++) {
            if (blob[i] != MAGIC[i]) throw new Exception("不是 PenFix 加密模块");
        }
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                new GCMParameterSpec(TAG_BITS, blob, MAGIC.length, IV_LEN));
        int off = MAGIC.length + IV_LEN;
        return c.doFinal(blob, off, blob.length - off);
    }
}
