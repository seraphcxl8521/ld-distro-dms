package com.ld.dms.common.security;

/**
 * 敏感字段脱敏工具。
 */
public final class DataMasker {

    private DataMasker() {
    }

    /**
     * 11 位手机号脱敏为 {@code 138****1234}；其他长度按首尾保留的兜底规则脱敏。
     * null 与空白字符串原样返回。
     */
    public static String maskMobile(String mobile) {
        if (mobile == null || mobile.isBlank()) {
            return mobile;
        }
        int length = mobile.length();
        if (length == 11 && isDigits(mobile)) {
            return mobile.substring(0, 3) + "****" + mobile.substring(7);
        }
        if (length <= 2) {
            return "*".repeat(length);
        }
        if (length <= 7) {
            return mobile.charAt(0) + "*".repeat(length - 2) + mobile.charAt(length - 1);
        }
        return mobile.substring(0, 3) + "*".repeat(length - 7) + mobile.substring(length - 4);
    }

    private static boolean isDigits(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (!Character.isDigit(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}
