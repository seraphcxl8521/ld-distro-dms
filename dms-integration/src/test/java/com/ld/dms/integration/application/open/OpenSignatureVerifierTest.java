package com.ld.dms.integration.application.open;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class OpenSignatureVerifierTest {

    private static final long NOW_SEC = 1_800_000_000L;
    private static final String SECRET = "test-channel-secret";

    private final OpenSignatureVerifier verifier =
            new OpenSignatureVerifier(Clock.fixed(Instant.ofEpochSecond(NOW_SEC), ZoneOffset.UTC));

    @Test
    void buildsCanonicalStringWithUppercaseMethodAndEmptyBodyHash() {
        String canonical = verifier.buildCanonicalString(
                "post", "/api/open/v1/orders/paid", "1700000000", "nonce-1", null);

        // SHA256("") = e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855
        assertThat(canonical).isEqualTo(
                "POST\n/api/open/v1/orders/paid\n1700000000\nnonce-1\n"
                        + "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
    }

    @Test
    void hashesRawBodyBytesLowerHex() {
        String canonical = verifier.buildCanonicalString(
                "POST", "/p", "1", "n", "{\"a\":1}".getBytes(StandardCharsets.UTF_8));

        // SHA256("{\"a\":1}") = 015abd7f5cc57a2dd94b7590f04ad8084273905ee33ec5cebeae62276a97f862
        assertThat(canonical).endsWith("\n015abd7f5cc57a2dd94b7590f04ad8084273905ee33ec5cebeae62276a97f862");
    }

    @Test
    void computesAndVerifiesSignature() {
        byte[] body = "{\"externalOrderNo\":\"SO-1\"}".getBytes(StandardCharsets.UTF_8);
        String signature = verifier.computeSignature(SECRET, "post", "/api/open/v1/orders/paid",
                "1700000000", "nonce-1", body);

        assertThat(signature).matches("[0-9a-f]{64}");
        assertThat(verifier.verify(SECRET, "POST", "/api/open/v1/orders/paid",
                "1700000000", "nonce-1", body, signature)).isTrue();
    }

    @Test
    void rejectsTamperedPayloadOrSignature() {
        byte[] body = "{\"externalOrderNo\":\"SO-1\"}".getBytes(StandardCharsets.UTF_8);
        String signature = verifier.computeSignature(SECRET, "POST", "/api/open/v1/orders/paid",
                "1700000000", "nonce-1", body);

        assertThat(verifier.verify(SECRET, "POST", "/api/open/v1/orders/paid",
                "1700000000", "nonce-1", "{\"externalOrderNo\":\"SO-2\"}".getBytes(StandardCharsets.UTF_8), signature))
                .isFalse();
        assertThat(verifier.verify(SECRET, "POST", "/api/open/v1/orders/paid",
                "1700000001", "nonce-1", body, signature)).isFalse();
        assertThat(verifier.verify(SECRET, "POST", "/api/open/v1/orders/paid",
                "1700000000", "nonce-2", body, signature)).isFalse();
        assertThat(verifier.verify("other-secret", "POST", "/api/open/v1/orders/paid",
                "1700000000", "nonce-1", body, signature)).isFalse();
    }

    @Test
    void rejectsUppercaseSignature() {
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
        String signature = verifier.computeSignature(SECRET, "POST", "/p", "1", "n", body);

        assertThat(verifier.verify(SECRET, "POST", "/p", "1", "n", body, signature.toUpperCase())).isFalse();
    }

    @Test
    void rejectsBlankOrNullArguments() {
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
        String signature = verifier.computeSignature(SECRET, "POST", "/p", "1", "n", body);

        assertThat(verifier.verify(null, "POST", "/p", "1", "n", body, signature)).isFalse();
        assertThat(verifier.verify("", "POST", "/p", "1", "n", body, signature)).isFalse();
        assertThat(verifier.verify(SECRET, null, "/p", "1", "n", body, signature)).isFalse();
        assertThat(verifier.verify(SECRET, "", "/p", "1", "n", body, signature)).isFalse();
        assertThat(verifier.verify(SECRET, "POST", null, "1", "n", body, signature)).isFalse();
        assertThat(verifier.verify(SECRET, "POST", "/p", null, "n", body, signature)).isFalse();
        assertThat(verifier.verify(SECRET, "POST", "/p", "1", null, body, signature)).isFalse();
        assertThat(verifier.verify(SECRET, "POST", "/p", "1", "n", body, null)).isFalse();
        assertThat(verifier.verify(SECRET, "POST", "/p", "1", "n", body, "")).isFalse();
    }

    @Test
    void enforcesTimestampWindowBoundaries() {
        assertThat(verifier.isTimestampWithinWindow(NOW_SEC)).isTrue();
        assertThat(verifier.isTimestampWithinWindow(NOW_SEC - 300)).isTrue();
        assertThat(verifier.isTimestampWithinWindow(NOW_SEC + 300)).isTrue();
        assertThat(verifier.isTimestampWithinWindow(NOW_SEC - 301)).isFalse();
        assertThat(verifier.isTimestampWithinWindow(NOW_SEC + 301)).isFalse();
    }
}
