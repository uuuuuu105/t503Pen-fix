package com.penfix.modules.netlogin;

import java.math.BigInteger;
import java.security.SecureRandom;
import java.util.Random;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import android.util.Base64;

/**
 * 网易云 weapi 加密：AES-128-CBC 两轮 + RSA。
 *
 * 第一轮用固定 nonce，第二轮用随机 16 位字母数字；RSA 把 secret 倒序后
 * 按大端整数做 modPow(65537, modulus)，输出 256 位十六进制。
 * 对应 netease_cookie.py 里的 aes_cbc_b64()/weapi()。
 */
final class Weapi {

    private static final byte[] NONCE = "0CoJUm6Qyw8W8jud".getBytes();
    private static final byte[] IV = "0102030405060708".getBytes();
    private static final String ALNUM =
            "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";

    private static final BigInteger MODULUS = new BigInteger(
            "00e0b509f6259df8642dbc35662901477df22677ec152b5ff68ace615bb7b72515"
                    + "2b3ab17a876aea8a5aa76d2e417629ec4ee341f56135fccf695280104e0312ecbd"
                    + "a92557c93870114af6c9d05c4f7f0c3685b7a46bee255932575cce10b424d813cf"
                    + "e4875d3e82047b97ddef52741d546b8e289dc6935b3ece0462db0a22b8e7", 16);
    private static final BigInteger PUBKEY = BigInteger.valueOf(0x010001);

    private static final Random RND = new SecureRandom();

    private Weapi() {
    }

    /** 返回 {params, encSecKey}。 */
    static String[] encrypt(String text) throws Exception {
        String secret = randomSecret();
        return encryptWith(text, secret);
    }

    /** 测试用：固定 secret，便于跟 Python 实现交叉验证。 */
    static String[] encryptWith(String text, String secret) throws Exception {
        String p1 = aesB64(text.getBytes("UTF-8"), NONCE);
        String p2 = aesB64(p1.getBytes("UTF-8"), secret.getBytes("UTF-8"));

        String reversed = new StringBuilder(secret).reverse().toString();
        BigInteger m = new BigInteger(1, reversed.getBytes("UTF-8"));
        String enc = m.modPow(PUBKEY, MODULUS).toString(16);
        while (enc.length() < 256) enc = "0" + enc;
        return new String[]{p2, enc};
    }

    private static String randomSecret() {
        StringBuilder sb = new StringBuilder(16);
        for (int i = 0; i < 16; i++) sb.append(ALNUM.charAt(RND.nextInt(ALNUM.length())));
        return sb.toString();
    }

    private static String aesB64(byte[] data, byte[] key) throws Exception {
        Cipher ci = Cipher.getInstance("AES/CBC/PKCS5Padding");
        ci.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"),
                new IvParameterSpec(IV));
        return Base64.encodeToString(ci.doFinal(data), Base64.NO_WRAP);
    }
}
