package com.ld.dms.common.security;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * PII 字段加密与盲索引：AES-256-GCM（12 字节随机 IV + 128-bit Tag）与 HMAC-SHA256。
 * 主密钥与盲索引盐由调用方从外部安全配置注入，本类不提供默认密钥。
 */
public final class PiiCryptoService {

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final String PREFIX = "v1:";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int TAG_BYTES = TAG_BITS / 8;
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private final SecretKeySpec aesKey;
    private final SecretKeySpec hmacKey;
    private final SecureRandom secureRandom = new SecureRandom();

    public PiiCryptoService(String masterKey, String hmacSalt) {
        if (masterKey == null || masterKey.isBlank()) {
            throw new IllegalArgumentException("masterKey 不能为空");
        }
        if (hmacSalt == null || hmacSalt.isBlank()) {
            throw new IllegalArgumentException("hmacSalt 不能为空");
        }
        this.aesKey = new SecretKeySpec(sha256(masterKey), "AES");
        this.hmacKey = new SecretKeySpec(sha256(hmacSalt), HMAC_ALGORITHM);
    }

    public String encrypt(String plaintext) {
        if (plaintext == null || plaintext.isEmpty()) {
            return plaintext;
        }
        try {
            byte[] iv = new byte[IV_BYTES];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, aesKey, new GCMParameterSpec(TAG_BITS, iv));
            byte[] cipherText = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] payload = new byte[IV_BYTES + cipherText.length];
            System.arraycopy(iv, 0, payload, 0, IV_BYTES);
            System.arraycopy(cipherText, 0, payload, IV_BYTES, cipherText.length);
            return PREFIX + Base64.getEncoder().encodeToString(payload);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PII 加密失败", e);
        }
    }

    public String decrypt(String ciphertext) {
        if (ciphertext == null || ciphertext.isEmpty()) {
            return ciphertext;
        }
        if (!ciphertext.startsWith(PREFIX)) {
            throw new IllegalArgumentException("不支持的密文格式");
        }
        byte[] payload;
        try {
            payload = Base64.getDecoder().decode(ciphertext.substring(PREFIX.length()));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("密文 Base64 解码失败", e);
        }
        if (payload.length <= IV_BYTES + TAG_BYTES) {
            throw new IllegalArgumentException("密文长度非法");
        }
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, aesKey, new GCMParameterSpec(TAG_BITS, payload, 0, IV_BYTES));
            byte[] plain = cipher.doFinal(payload, IV_BYTES, payload.length - IV_BYTES);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PII 解密失败", e);
        }
    }

    public String hmacBlindIndex(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(hmacKey);
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("盲索引计算失败", e);
        }
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
