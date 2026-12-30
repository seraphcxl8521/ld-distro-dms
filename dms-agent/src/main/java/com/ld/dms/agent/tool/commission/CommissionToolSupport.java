package com.ld.dms.agent.tool.commission;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.ld.dms.agent.scope.DmsAgentDomains;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 分润工具公共校验：操作人 RBAC 权限与授权业务域（domains）交集、租户解析与参数解析。
 */
final class CommissionToolSupport {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private CommissionToolSupport() {
    }

    static boolean isVisible(PrincipalContext principal, String authority) {
        return principal != null
                && principal.hasAuthority(authority)
                && principal.scopeValues(DmsAgentDomains.DIMENSION).contains(DmsAgentDomains.COMMISSION);
    }

    static void requireAllowed(AiToolContext context, String authority) {
        if (context == null || !isVisible(context.principal(), authority)) {
            throw AiException.forbidden("分润工具需要操作人具备对应只读权限且授权业务域包含 commission");
        }
    }

    static long requireTenantId(AiToolContext context) {
        if (context == null || context.principal() == null) {
            throw AiException.forbidden("分润工具仅支持租户运营账号调用");
        }
        String raw = context.principal().tenantId();
        try {
            long tenantId = Long.parseLong(raw);
            if (tenantId > 0) {
                return tenantId;
            }
        } catch (NumberFormatException ignored) {
            // fall through to forbidden
        }
        throw AiException.forbidden("分润工具仅支持租户运营账号调用");
    }

    static String stringArg(Map<String, Object> arguments, String key) {
        Object raw = value(arguments, key);
        if (raw == null) {
            return null;
        }
        String text = String.valueOf(raw).trim();
        return text.isEmpty() ? null : text;
    }

    static Long optionalLong(Map<String, Object> arguments, String key) {
        Object raw = value(arguments, key);
        if (blank(raw)) {
            return null;
        }
        return positiveLong(raw, key);
    }

    static long requireNonNegativeLong(Map<String, Object> arguments, String key) {
        Object raw = value(arguments, key);
        if (blank(raw)) {
            throw AiException.badRequest(key + " is required");
        }
        long parsed = parseLong(raw, key);
        if (parsed < 0) {
            throw AiException.badRequest(key + " must not be negative");
        }
        return parsed;
    }

    static long positiveLong(Object raw, String label) {
        long parsed = parseLong(raw, label);
        if (parsed <= 0) {
            throw AiException.badRequest(label + " must be positive");
        }
        return parsed;
    }

    static int positiveInt(Object raw, String label) {
        long parsed = parseLong(raw, label);
        if (parsed < 1 || parsed > Integer.MAX_VALUE) {
            throw AiException.badRequest(label + " must be a positive integer");
        }
        return (int) parsed;
    }

    static int intArgOrDefault(Map<String, Object> arguments, String key, int fallback) {
        Object raw = value(arguments, key);
        if (blank(raw)) {
            return fallback;
        }
        return positiveInt(raw, key);
    }

    static Boolean optionalBoolean(Map<String, Object> arguments, String key) {
        Object raw = value(arguments, key);
        if (blank(raw)) {
            return null;
        }
        if (raw instanceof Boolean bool) {
            return bool;
        }
        if (raw instanceof String text) {
            if ("true".equalsIgnoreCase(text.trim())) {
                return true;
            }
            if ("false".equalsIgnoreCase(text.trim())) {
                return false;
            }
        }
        throw AiException.badRequest(key + " must be boolean");
    }

    static LocalDateTime optionalDateTime(Map<String, Object> arguments, String key) {
        String text = stringArg(arguments, key);
        if (text == null) {
            return null;
        }
        try {
            return LocalDateTime.parse(text, DATE_TIME);
        } catch (DateTimeParseException ex) {
            throw AiException.badRequest(key + " must be ISO-8601 local date-time, e.g. 2026-12-30T10:00:00");
        }
    }

    static void validateRange(LocalDateTime from, LocalDateTime to) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw AiException.badRequest("from must be earlier than to");
        }
    }

    static <E extends Enum<E>> E optionalEnum(Map<String, Object> arguments, String key, Class<E> type) {
        String text = stringArg(arguments, key);
        if (text == null) {
            return null;
        }
        try {
            return Enum.valueOf(type, text.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw AiException.badRequest(key + " must be one of " + Arrays.toString(type.getEnumConstants()));
        }
    }

    static void validateAllowed(String raw, String key, Set<String> allowed) {
        if (raw != null && !allowed.contains(raw)) {
            throw AiException.badRequest(key + " must be one of " + allowed);
        }
    }

    static String normalizeSortDir(String raw) {
        if (raw == null) {
            return null;
        }
        String upper = raw.toUpperCase(Locale.ROOT);
        if (!"ASC".equals(upper) && !"DESC".equals(upper)) {
            throw AiException.badRequest("sortDir must be ASC or DESC");
        }
        return upper;
    }

    static String name(Enum<?> value) {
        return value == null ? null : value.name();
    }

    static String formatDateTime(LocalDateTime value) {
        return value == null ? null : DATE_TIME.format(value);
    }

    private static Object value(Map<String, Object> arguments, String key) {
        return arguments == null ? null : arguments.get(key);
    }

    private static boolean blank(Object raw) {
        return raw == null || (raw instanceof String text && text.isBlank());
    }

    private static long parseLong(Object raw, String label) {
        if (raw instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(raw).trim());
        } catch (NumberFormatException ex) {
            throw AiException.badRequest(label + " must be numeric");
        }
    }
}
