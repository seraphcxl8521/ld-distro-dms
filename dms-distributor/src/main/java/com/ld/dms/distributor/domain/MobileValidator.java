package com.ld.dms.distributor.domain;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;

import java.util.regex.Pattern;

/**
 * 中国大陆 11 位手机号规范化与校验工具。
 */
public final class MobileValidator {

    private static final Pattern MOBILE_PATTERN = Pattern.compile("^1[3-9]\\d{9}$");

    private MobileValidator() {
    }

    public static boolean isValid(String mobile) {
        return mobile != null && MOBILE_PATTERN.matcher(mobile.trim()).matches();
    }

    public static void validate(String mobile) {
        normalizeAndValidate(mobile);
    }

    public static String normalizeAndValidate(String mobile) {
        if (mobile == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "手机号不能为空");
        }
        String normalized = mobile.trim();
        if (!MOBILE_PATTERN.matcher(normalized).matches()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "手机号格式非法");
        }
        return normalized;
    }
}
