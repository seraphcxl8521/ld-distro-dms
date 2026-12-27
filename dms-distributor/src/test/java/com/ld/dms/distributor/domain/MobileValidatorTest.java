package com.ld.dms.distributor.domain;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MobileValidatorTest {

    @Test
    void acceptsMainlandElevenDigitMobileAndTrimsWhitespace() {
        assertThat(MobileValidator.isValid("13800138000")).isTrue();
        assertThat(MobileValidator.normalizeAndValidate(" 19912345678 ")).isEqualTo("19912345678");
    }

    @Test
    void rejectsInvalidMobileWithBadRequest() {
        for (String invalid : new String[]{null, "", "12800138000", "1380013800", "138001380001", "1380013800a", "  "}) {
            assertThat(MobileValidator.isValid(invalid)).isFalse();
            assertThatThrownBy(() -> MobileValidator.validate(invalid))
                    .isInstanceOf(BusinessException.class)
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(ErrorCode.BAD_REQUEST);
        }
    }
}
