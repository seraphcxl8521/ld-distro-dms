package com.ld.dms.agent.tool.order;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.ld.dms.agent.scope.DmsAgentDomains;
import com.ld.dms.common.error.BusinessException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 订单/逆向只读工具的参数解析与身份域校验辅助。
 */
final class OrderToolSupport {

    private static final DateTimeFormatter SPACE_DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private OrderToolSupport() {
    }

    static PrincipalContext requirePrincipal(AiToolContext context) {
        if (context == null || context.principal() == null) {
            throw AiException.unauthorized("Missing authenticated agent principal");
        }
        return context.principal();
    }

    static long tenantId(PrincipalContext principal) {
        try {
            long tenantId = Long.parseLong(principal.tenantId().trim());
            if (tenantId > 0) {
                return tenantId;
            }
        } catch (RuntimeException ignored) {
            // fall through to unauthorized
        }
        throw AiException.unauthorized("Agent token is not bound to a tenant");
    }

    static boolean domainGranted(PrincipalContext principal, String domain) {
        return principal != null
                && principal.scopeValues(DmsAgentDomains.DIMENSION).contains(domain);
    }

    static <T> T callFacade(Supplier<T> action) {
        try {
            return action.get();
        } catch (BusinessException ex) {
            throw new AiException(ex.getErrorCode().httpStatus(), ex.getMessage());
        }
    }

    static String requireString(Map<String, Object> arguments, String key) {
        String value = optionalString(arguments, key);
        if (value == null) {
            throw AiException.badRequest(key + " is required");
        }
        return value;
    }

    static String optionalString(Map<String, Object> arguments, String key) {
        Object value = arguments == null ? null : arguments.get(key);
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }

    static Long optionalLong(Map<String, Object> arguments, String key) {
        Object value = arguments == null ? null : arguments.get(key);
        if (value == null || (value instanceof String text && text.isBlank())) {
            return null;
        }
        long parsed;
        if (value instanceof Number number) {
            parsed = number.longValue();
        } else {
            try {
                parsed = Long.parseLong(String.valueOf(value).trim());
            } catch (NumberFormatException ex) {
                throw AiException.badRequest(key + " must be numeric");
            }
        }
        if (parsed <= 0) {
            throw AiException.badRequest(key + " must be positive");
        }
        return parsed;
    }

    static Boolean optionalBoolean(Map<String, Object> arguments, String key) {
        Object value = arguments == null ? null : arguments.get(key);
        if (value == null || (value instanceof String text && text.isBlank())) {
            return null;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        String text = String.valueOf(value).trim();
        if ("true".equalsIgnoreCase(text)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(text)) {
            return Boolean.FALSE;
        }
        throw AiException.badRequest(key + " must be a boolean");
    }

    static LocalDateTime optionalDateTime(Map<String, Object> arguments, String key) {
        String text = optionalString(arguments, key);
        if (text == null) {
            return null;
        }
        try {
            if (text.length() == 10) {
                return LocalDate.parse(text).atStartOfDay();
            }
            if (text.indexOf('T') >= 0) {
                return LocalDateTime.parse(text);
            }
            return LocalDateTime.parse(text, SPACE_DATE_TIME);
        } catch (DateTimeParseException ex) {
            throw AiException.badRequest(key + " must be an ISO date-time, e.g. 2026-07-01T00:00:00");
        }
    }

    static <E extends Enum<E>> E optionalEnum(Map<String, Object> arguments, String key, Class<E> type) {
        String text = optionalString(arguments, key);
        if (text == null) {
            return null;
        }
        try {
            return Enum.valueOf(type, text);
        } catch (IllegalArgumentException ex) {
            throw AiException.badRequest(key + " must be one of " + Arrays.toString(type.getEnumConstants()));
        }
    }
}
