package com.ld.dms.common.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DataMaskerTest {

    @Test
    void masksElevenDigitMobile() {
        assertThat(DataMasker.maskMobile("13812341234")).isEqualTo("138****1234");
        assertThat(DataMasker.maskMobile("13812341234")).doesNotContain("5678");
    }

    @Test
    void handlesNullBlankAndOtherLengths() {
        assertThat(DataMasker.maskMobile(null)).isNull();
        assertThat(DataMasker.maskMobile("")).isEmpty();
        assertThat(DataMasker.maskMobile("   ")).isEqualTo("   ");
        assertThat(DataMasker.maskMobile("12")).isEqualTo("**");
        assertThat(DataMasker.maskMobile("12345")).isEqualTo("1***5");
        assertThat(DataMasker.maskMobile("1381234123456")).isEqualTo("138******3456");
        assertThat(DataMasker.maskMobile("abcdefghijk")).isEqualTo("abc****hijk");
    }
}
