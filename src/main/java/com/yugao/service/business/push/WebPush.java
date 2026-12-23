package com.yugao.service.business.push;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigInteger;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;

/**
 * 浏览器推送的加密和签名（RFC 8291、RFC 8292）。
 * 内容只有对方的浏览器能解开，中间的推送服务看不到。
 */
public final class WebPush {

    private WebPush() {}

    private static final Base64.Encoder URL = Base64.getUrlEncoder().withoutPadding();
    private static final int POINT = 65;

    public static KeyPair newKeys() throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        return generator.generateKeyPair();
    }

    /** 公钥的 65 字节写法：04、x、y。 */
    public static byte[] raw(ECPublicKey key) {
        byte[] out = new byte[POINT];
        out[0] = 4;
        copy(key.getW().getAffineX(), out, 1);
        copy(key.getW().getAffineY(), out, 33);
        return out;
    }

    private static void copy(BigInteger number, byte[] out, int at) {
        byte[] bytes = number.toByteArray();
        int length = Math.min(bytes.length, 32);
        System.arraycopy(bytes, bytes.length - length, out, at + 32 - length, length);
    }

    private static ECPublicKey publicKey(byte[] raw, ECPublicKey sameCurve) throws GeneralSecurityException {
        if (raw.length != POINT || raw[0] != 4)
            throw new GeneralSecurityException("Not an uncompressed P-256 point");
        ECPoint point = new ECPoint(new BigInteger(1, raw, 1, 32), new BigInteger(1, raw, 33, 32));
        return (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(point, sameCurve.getParams()));
    }

    private static byte[] hmac(byte[] key, byte[]... parts) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        for (byte[] part : parts)
            mac.update(part);
        return mac.doFinal();
    }

    private static byte[] derive(byte[] salt, byte[] secret, byte[] info, int length) throws GeneralSecurityException {
        return Arrays.copyOf(hmac(hmac(salt, secret), info, new byte[]{1}), length);
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    public static byte[] encrypt(byte[] message, String p256dh, String auth) throws GeneralSecurityException {
        byte[] theirs = Base64.getUrlDecoder().decode(p256dh);
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        KeyPair once = newKeys();
        byte[] ours = raw((ECPublicKey) once.getPublic());

        KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
        agreement.init(once.getPrivate());
        agreement.doPhase(publicKey(theirs, (ECPublicKey) once.getPublic()), true);
        byte[] info = ByteBuffer.allocate(14 + POINT * 2).put(ascii("WebPush: info\0")).put(theirs).put(ours).array();
        byte[] secret = derive(Base64.getUrlDecoder().decode(auth), agreement.generateSecret(), info, 32);
        byte[] key = derive(salt, secret, ascii("Content-Encoding: aes128gcm\0"), 16);
        byte[] nonce = derive(salt, secret, ascii("Content-Encoding: nonce\0"), 12);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        // 结尾的 2 表示这是最后一段
        byte[] padded = Arrays.copyOf(message, message.length + 1);
        padded[message.length] = 2;
        byte[] body = cipher.doFinal(padded);
        return ByteBuffer.allocate(16 + 4 + 1 + POINT + body.length)
                .put(salt).putInt(4096).put((byte) POINT).put(ours).put(body).array();
    }

    /** 证明是我们网站发的。 */
    public static String authorization(URI endpoint, String contact, KeyPair keys) throws GeneralSecurityException {
        String origin = endpoint.getScheme() + "://" + endpoint.getRawAuthority();
        long until = Instant.now().plusSeconds(12 * 3600).getEpochSecond();
        String head = URL.encodeToString(ascii("{\"typ\":\"JWT\",\"alg\":\"ES256\"}"));
        String claims = URL.encodeToString(ascii("{\"aud\":\"" + origin + "\",\"exp\":" + until + ",\"sub\":\"" + contact + "\"}"));
        Signature signature = Signature.getInstance("SHA256withECDSAinP1363Format");
        signature.initSign(keys.getPrivate());
        signature.update(ascii(head + "." + claims));
        return "vapid t=" + head + "." + claims + "." + URL.encodeToString(signature.sign())
                + ", k=" + URL.encodeToString(raw((ECPublicKey) keys.getPublic()));
    }
}
