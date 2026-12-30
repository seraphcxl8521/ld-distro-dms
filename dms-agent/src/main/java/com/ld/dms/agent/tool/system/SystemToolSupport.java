package com.ld.dms.agent.tool.system;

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
 * 系统诊断只读工具的参数解析与身份域校验辅助。
 */
final class SystemToolSupport {

    private static final DateTimeFormatter SPACE_DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private SystemToolSupport() {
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

    static int intArg(Map<String, Object> arguments, String key, int defaultValue, int min, int max) {
        Object raw = arguments == null ? null : arguments.get(key);
        int value;
        if (raw == null || (raw instanceof String text && text.isBlank())) {
            value = defaultValue;
        } else if (raw instanceof Number number) {
            value = number.intValue();
        } else {
            try {
                value = Integer.parseInt(String.valueOf(raw).trim());
            } catch (NumberFormatException ex) {
                throw AiException.badRequest(key + " must be an integer");
            }
        }
        if (value < min || value > max) {
            throw AiException.badRequest(key + " must be between " + min + " and " + max);
        }
        return value;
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
