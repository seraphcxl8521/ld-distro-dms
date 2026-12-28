package com.ld.dms.integration.application.open;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;

/**
 * 开放回调 HMAC-SHA256 签名校验器，规范见 docs/design-docs/006-api-contract-and-auth.md。
 */
@Component
public class OpenSignatureVerifier {

    public static final long MAX_CLOCK_SKEW_SECONDS = 300L;

    private static final String HMAC_SHA256 = "HmacSHA256";
    private static final HexFormat LOWER_HEX = HexFormat.of();

    private final Clock clock;

    @Autowired
    public OpenSignatureVerifier() {
        this(Clock.systemUTC());
    }

    public OpenSignatureVerifier(Clock clock) {
        this.clock = clock;
    }

    public boolean isTimestampWithinWindow(long timestampEpochSec) {
        long nowSec = Instant.now(clock).getEpochSecond();
        long delta = nowSec - timestampEpochSec;
        return delta >= -MAX_CLOCK_SKEW_SECONDS && delta <= MAX_CLOCK_SKEW_SECONDS;
    }

    public String buildCanonicalString(String httpMethod, String requestPath, String timestamp, String nonce, byte[] rawBody) {
        String method = httpMethod == null ? "" : httpMethod.toUpperCase(Locale.ROOT);
        String path = requestPath == null ? "" : requestPath;
        String ts = timestamp == null ? "" : timestamp;
        String nonceValue = nonce == null ? "" : nonce;
        return method + "\n" + path + "\n" + ts + "\n" + nonceValue + "\n" + sha256LowerHex(rawBody);
    }

    public String computeSignature(String secret, String httpMethod, String requestPath, String timestamp, String nonce, byte[] rawBody) {
        if (secret == null || secret.isEmpty()) {
            return null;
        }
        String canonical = buildCanonicalString(httpMethod, requestPath, timestamp, nonce, rawBody);
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_SHA256));
            return LOWER_HEX.formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }

    public boolean verify(String secret, String httpMethod, String requestPath, String timestamp, String nonce,
                          byte[] rawBody, String providedSignature) {
        if (isBlank(secret) || isBlank(httpMethod) || isBlank(requestPath) || isBlank(timestamp)
                || isBlank(nonce) || isBlank(providedSignature)) {
            return false;
        }
        String expected = computeSignature(secret, httpMethod, requestPath, timestamp, nonce, rawBody);
        if (expected == null) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                providedSignature.getBytes(StandardCharsets.UTF_8));
    }

    private static String sha256LowerHex(byte[] rawBody) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] body = rawBody == null ? new byte[0] : rawBody;
            return LOWER_HEX.formatHex(digest.digest(body));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
