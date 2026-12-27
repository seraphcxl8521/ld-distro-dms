package com.ld.dms.common.security;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PasswordPolicyTest {

    @ParameterizedTest
    @ValueSource(strings = {"abcd1234", "Abcdefg1", "A1b2c3d4e5f6", "a1234567"})
    void acceptsValidPasswords(String password) {
        assertThatCode(() -> PasswordPolicy.validate(password)).doesNotThrowAnyException();
    }

    @Test
    void acceptsBoundaryLengths() {
        assertThatCode(() -> PasswordPolicy.validate("abcd1234")).doesNotThrowAnyException();
        assertThatCode(() -> PasswordPolicy.validate("a1" + "x".repeat(62))).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"short1a", "12345678", "abcdefgh", "abcdefg", "密码密码密码12"})
    void rejectsInvalidPasswords(String password) {
        assertThatThrownBy(() -> PasswordPolicy.validate(password))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    void rejectsTooLongPassword() {
        assertThatThrownBy(() -> PasswordPolicy.validate("a1" + "x".repeat(63) + "9"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    void rejectsNull() {
        assertThatThrownBy(() -> PasswordPolicy.validate(null))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }
}
