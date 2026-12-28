package com.ld.dms.integration.api;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;

/**
 * 开放回调鉴权上下文：基于 ThreadLocal 传递验签后的渠道与事件信息，使用后必须清理。
 */
public final class OpenCallbackContext {

    private static final ThreadLocal<OpenCallbackPrincipal> HOLDER = new ThreadLocal<>();

    private OpenCallbackContext() {
    }

    public static void set(OpenCallbackPrincipal principal) {
        HOLDER.set(principal);
    }

    public static OpenCallbackPrincipal get() {
        return HOLDER.get();
    }

    public static OpenCallbackPrincipal require() {
        OpenCallbackPrincipal principal = HOLDER.get();
        if (principal == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        return principal;
    }

    public static void clear() {
        HOLDER.remove();
    }
}
