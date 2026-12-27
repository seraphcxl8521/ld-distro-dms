package com.ld.dms.common.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PiiCryptoServiceTest {

    private final PiiCryptoService service = new PiiCryptoService("test-master-key", "test-hmac-salt");

    @Test
    void encryptDecryptRoundTripWithRandomIv() {
        String plain = "13800138000";
        String c1 = service.encrypt(plain);
        String c2 = service.encrypt(plain);

        assertThat(c1).startsWith("v1:").isNotEqualTo(c2);
        assertThat(c1).doesNotContain(plain);
        assertThat(service.decrypt(c1)).isEqualTo(plain);
        assertThat(service.decrypt(c2)).isEqualTo(plain);
    }

    @Test
    void handlesNullAndEmptyInputs() {
        assertThat(service.encrypt(null)).isNull();
        assertThat(service.encrypt("")).isEmpty();
        assertThat(service.decrypt(null)).isNull();
        assertThat(service.decrypt("")).isEmpty();
        assertThat(service.hmacBlindIndex(null)).isNull();
    }

    @Test
    void tamperedCiphertextOrWrongKeyFails() {
        String c = service.encrypt("sensitive");
        String tampered = c.substring(0, c.length() - 2) + (c.endsWith("A") ? "BB" : "AA");
        assertThatThrownBy(() -> service.decrypt(tampered)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service.decrypt(c.substring(3))).isInstanceOf(IllegalArgumentException.class);

        PiiCryptoService other = new PiiCryptoService("another-master-key", "test-hmac-salt");
        assertThatThrownBy(() -> other.decrypt(c)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsMissingKeys() {
        assertThatThrownBy(() -> new PiiCryptoService(null, "salt")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PiiCryptoService(" ", "salt")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PiiCryptoService("key", "")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void blindIndexIsStableLowercaseHex64AndSalted() {
        String hash = service.hmacBlindIndex("13800138000");

        assertThat(hash).matches("[0-9a-f]{64}");
        assertThat(service.hmacBlindIndex("13800138000")).isEqualTo(hash);
        assertThat(service.hmacBlindIndex("13800138001")).isNotEqualTo(hash);

        PiiCryptoService otherSalt = new PiiCryptoService("test-master-key", "other-salt");
        assertThat(otherSalt.hmacBlindIndex("13800138000")).isNotEqualTo(hash);
    }
}
