package com.yugao.service.business.connect;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/** 猜不出来的字，和比较它们的办法。 */
final class Secrets {

    private static final String LETTERS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    /** 给人看着核对的码：没有元音，拼不出词；没有 0 和 O 这种看不清的 */
    private static final String CODE = "BCDFGHJKLMNPQRSTVWXZ";
    /** 32 个字节写成字母和数字，正好 43 个 */
    static final int LENGTH = 43;
    private static final SecureRandom RANDOM = new SecureRandom();

    private Secrets() {}

    static String random() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return letters(bytes);
    }

    static String letters(byte[] bytes) {
        BigInteger rest = new BigInteger(1, bytes), base = BigInteger.valueOf(LETTERS.length());
        char[] out = new char[LENGTH];
        for (int i = LENGTH - 1; i >= 0; i--) {
            BigInteger[] next = rest.divideAndRemainder(base);
            out[i] = LETTERS.charAt(next[1].intValue());
            rest = next[0];
        }
        return new String(out);
    }

    static String userCode() {
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < 8; i++)
            code.append(CODE.charAt(RANDOM.nextInt(CODE.length())));
        return code.toString();
    }

    /** PKCE 的 S256：开始时交来的是哈希，换令牌时要拿得出原文。 */
    static boolean proves(String verifier, String challenge) {
        if (verifier == null || challenge == null || !verifier.matches("[A-Za-z0-9._~-]{43,128}"))
            return false;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return same(Base64.getUrlEncoder().withoutPadding().encodeToString(hash), challenge);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static boolean same(String one, String other) {
        return MessageDigest.isEqual(one.getBytes(StandardCharsets.UTF_8), other.getBytes(StandardCharsets.UTF_8));
    }
}
